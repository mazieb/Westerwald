package io.github.mazieb.westerwald.game

import kotlin.math.max
import kotlin.math.min

/** Stromquellen im Lastgang der Erzeuger, in der Reihenfolge der gestapelten Flächen von unten nach oben. */
enum class Source(val label: String) {
    STEADY("Wasser, Biogas, Erdwärme"),
    NUCLEAR("Kernenergie"),
    FOSSIL("Kohle und Gas"),
    WIND("Wind"),
    SOLAR("Solar"),
    STORAGE("Speicher"),
    GRID("Überlandnetz"),
}

/**
 * Wer liefert wann? Je Stunde gilt: Summe der Quellen + [gap] = [load] + [charging] + [surplus].
 * Alle Werte in kW.
 */
data class SupplyProfile(
    val sources: Map<Source, List<Double>>,
    val load: List<Double>,
    /** Leistung, mit der Speicher laden. */
    val charging: List<Double>,
    /** Wind- und Solarstrom, den hier niemand braucht. */
    val surplus: List<Double>,
    /** Bedarf, den keine Quelle deckt. */
    val gap: List<Double>,
    /** Was über den Trafo fließen muss, negativ bei Rückspeisung. Beim Gesamtnetz ist das der Trafo im Umspannwerk. */
    val trafo: List<Double>,
    val capacityKw: Double,
    /** Die Quellen aufgeteilt nach Anlagen. */
    val details: Map<Source, Map<String, List<Double>>> = emptyMap(),
) {
    /** Zeitpunkt der höchsten Last am Trafo. Ist sie über Stunden gleich, zählt die mit dem höchsten Verbrauch. */
    val peakHour: Int get() {
        val limit = trafo.max() - 0.01 * capacityKw
        return trafo.indices.filter { trafo[it] >= limit }.maxBy { load[it] }
    }
}

/** Einsatz der Kraftwerke an einem typischen Tag. Rechnet nur zur Veranschaulichung, nicht im Spielzug. */
object Generation {
    internal fun sourceOf(t: PlantType): Source = when (t) {
        PlantType.COAL, PlantType.GAS -> Source.FOSSIL
        PlantType.HYDRO, PlantType.BIOGAS, PlantType.GEOTHERMAL -> Source.STEADY
        PlantType.SMR, PlantType.FUSION -> Source.NUCLEAR
        PlantType.WIND, PlantType.OFFSHORE -> Source.WIND
        PlantType.SOLAR -> Source.SOLAR
        else -> Source.STORAGE
    }

    private class PowerUnit(val source: Source, val label: String, val kw: Double, val cost: Int, /** Kommt über den Anschluss ans Überlandnetz. */ val far: Boolean = false)

    /** [scope] ist eine Ortsnetzstation, oder null für das Gesamtnetz. [moy] ist der Monat (0 = Januar). */
    fun day(state: GameState, scope: String?, moy: Int): SupplyProfile {
        val d = Profiles.day(state, scope, moy)
        val hours = d.load.indices
        // Wind im Tagesmittel, damit die Energie über den Monat zum Spiel passt.
        val wind = d.windKw * Rules.LOAD_FACTOR
        val rest = hours.map { d.load[it] - d.solar[it] - wind }
        val each = LoadShift.levelEach(rest, d.stores)
        val storage = hours.map { h -> each.sumOf { it[h] } }
        val need = hours.map { max(0.0, rest[it] - storage[it]) }

        // Der Rest kommt aus den Quellen mit den niedrigsten Kosten zuerst, wie im Spielzug.
        val units = mutableListOf<PowerUnit>()
        for (p in state.plants) {
            if (p.outageMonthsLeft > 0 || (scope != null && p.stationId != scope)) continue
            val controllable = p.type == PlantType.SEASONAL || !(p.type.isStorage || p.type.isVariable)
            val far = Ground.isFar(state, p.stationId)
            if (!controllable || far && state.station(p.stationId)?.outageMonthsLeft != 0) continue
            val charge = if (p.type == PlantType.SEASONAL) GameEngine.seasonalCharge(state) else 1.0
            units += PowerUnit(sourceOf(p.type), p.type.label, p.capacityKw * p.type.availability(moy) * GameEngine.techYield(state, p.type) * charge, GameEngine.marginalCost(state, p.type), far)
        }
        val gridKw = if (scope != null) d.capacityKw
        else state.stations.filter { it.kind == StationKind.INFEED && it.outageMonthsLeft == 0 }.sumOf { it.transformerKw }.toDouble()
        units += PowerUnit(Source.GRID, Source.GRID.label, gridKw, Economy.importPrice(state), far = scope == null)
        units.sortBy { it.cost }

        val out = Source.entries.associateWith { DoubleArray(d.load.size) }
        val gap = DoubleArray(d.load.size)
        val outside = DoubleArray(d.load.size)
        val details = Source.entries.associateWith { LinkedHashMap<String, DoubleArray>() }
        fun note(s: Source, label: String, h: Int, kw: Double) { if (kw > 0) details.getValue(s).getOrPut(label) { DoubleArray(d.load.size) }[h] += kw }
        for (h in hours) {
            out.getValue(Source.WIND)[h] = wind
            out.getValue(Source.SOLAR)[h] = d.solar[h]
            // Lädt ein Speicher den anderen, zählt nur, was unterm Strich ins Netz geht.
            val delivered = max(0.0, storage[h])
            out.getValue(Source.STORAGE)[h] = delivered
            val discharging = each.sumOf { max(0.0, it[h]) }
            d.stores.forEachIndexed { i, s -> if (discharging > 0) note(Source.STORAGE, s.label, h, max(0.0, each[i][h]) * delivered / discharging) }
            val offshore = d.offshoreKw * Rules.LOAD_FACTOR
            note(Source.WIND, PlantType.WIND.label, h, wind - offshore)
            note(Source.WIND, PlantType.OFFSHORE.label, h, offshore)
            note(Source.SOLAR, "Dach-PV", h, d.solar[h] * d.rooftopShare)
            note(Source.SOLAR, "Solarparks", h, d.solar[h] * (1 - d.rooftopShare))
            var open = need[h]
            // Fernkraftwerke und Zukauf teilen sich den Anschluss.
            outside[h] = d.farWindKw * Rules.LOAD_FACTOR + d.solar[h] * d.farSolarShare
            var room = max(0.0, gridKw - outside[h])
            for (u in units) {
                val x = min(open, if (u.far) min(u.kw, room) else u.kw)
                if (u.far) { room -= x; if (u.source != Source.GRID && u.source != Source.FOSSIL) outside[h] += x }
                out.getValue(u.source)[h] += x
                note(u.source, u.label, h, x)
                open -= x
            }
            gap[h] = open
        }
        val surplus = hours.map { max(0.0, storage[it] - rest[it]) }
        // Gas und Kohle speisen wie Fernkraftwerke in Hochspannung ein, ihr Strom läuft also auch über den Trafo im Umspannwerk.
        val trafo = hours.map { out.getValue(Source.GRID)[it] + out.getValue(Source.FOSSIL)[it] + outside[it] + gap[it] - surplus[it] }
        return SupplyProfile(
            out.mapValues { it.value.toList() }, d.load, hours.map { max(0.0, -storage[it]) },
            surplus, gap.toList(), trafo, d.capacityKw, details.mapValues { (_, m) -> m.mapValues { it.value.toList() } },
        )
    }

    /** Mittlere Leistung je Monat, Januar bis Dezember. Nur [SupplyProfile.trafo] ist die Spitze des Monats. */
    fun year(state: GameState, scope: String?): SupplyProfile {
        val days = (0 until 12).map { day(state, scope, it) }
        fun mean(f: (SupplyProfile) -> List<Double>) = days.map { f(it).average() }
        return SupplyProfile(
            Source.entries.associateWith { s -> mean { it.sources.getValue(s) } },
            mean { it.load }, mean { it.charging }, mean { it.surplus }, mean { it.gap }, days.map { it.trafo.max() }, days.first().capacityKw,
            Source.entries.associateWith { s ->
                days.flatMap { it.details.getValue(s).keys }.distinct().associateWith { k -> days.map { it.details.getValue(s)[k]?.average() ?: 0.0 } }
            },
        )
    }
}
