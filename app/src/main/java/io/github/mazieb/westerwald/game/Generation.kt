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
    val peakHour: Int get() = trafo.indices.maxByOrNull { trafo[it] } ?: 0

    companion object {
        /** Fasst jeden Tag in [days] mit [value] zu einem Punkt zusammen. */
        fun pick(days: List<SupplyProfile>, value: (SupplyProfile, List<Double>) -> Double) = SupplyProfile(
            Source.entries.associateWith { s -> days.map { value(it, it.sources.getValue(s)) } },
            days.map { value(it, it.load) }, days.map { value(it, it.charging) }, days.map { value(it, it.surplus) }, days.map { value(it, it.gap) },
            days.map { value(it, it.trafo) }, days.first().capacityKw,
            Source.entries.associateWith { s ->
                days.flatMap { it.details[s].orEmpty().keys }.distinct().associateWith { k -> days.map { d -> d.details[s]?.get(k)?.let { value(d, it) } ?: 0.0 } }
            },
        )
    }
}

/** Einsatz der Kraftwerke an einem typischen Tag. Rechnet nur zur Veranschaulichung, nicht im Spielzug. */
object Generation {
    private fun sourceOf(t: PlantType): Source = when (t) {
        PlantType.COAL, PlantType.GAS -> Source.FOSSIL
        PlantType.HYDRO, PlantType.BIOGAS, PlantType.GEOTHERMAL -> Source.STEADY
        PlantType.SMR, PlantType.FUSION -> Source.NUCLEAR
        PlantType.WIND -> Source.WIND
        PlantType.SOLAR -> Source.SOLAR
        else -> Source.STORAGE
    }

    private class PowerUnit(val source: Source, val label: String, val kw: Double, val cost: Int)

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
            val controllable = p.type == PlantType.SEASONAL || !(p.type.isStorage || p.type == PlantType.WIND || p.type == PlantType.SOLAR)
            if (!controllable) continue
            val charge = if (p.type == PlantType.SEASONAL) GameEngine.seasonalCharge(state) else 1.0
            units += PowerUnit(sourceOf(p.type), p.type.label, p.capacityKw * p.type.availability(moy) * GameEngine.techYield(state, p.type) * charge, GameEngine.marginalCost(state, p.type))
        }
        val gridKw = if (scope != null) d.capacityKw
        else state.stations.filter { it.kind == StationKind.INFEED && it.outageMonthsLeft == 0 }.sumOf { it.transformerKw }.toDouble()
        units += PowerUnit(Source.GRID, Source.GRID.label, gridKw, Economy.importPrice(state))
        units.sortBy { it.cost }

        val out = Source.entries.associateWith { DoubleArray(d.load.size) }
        val gap = DoubleArray(d.load.size)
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
            note(Source.WIND, PlantType.WIND.label, h, wind)
            note(Source.SOLAR, "Dach-PV", h, d.solar[h] * d.rooftopShare)
            note(Source.SOLAR, "Solarparks", h, d.solar[h] * (1 - d.rooftopShare))
            var open = need[h]
            for (u in units) {
                val x = min(open, u.kw)
                out.getValue(u.source)[h] += x
                note(u.source, u.label, h, x)
                open -= x
            }
            gap[h] = open
        }
        val surplus = hours.map { max(0.0, storage[it] - rest[it]) }
        // Gas und Kohle speisen in Hochspannung ein, ihr Strom läuft also auch über den Trafo im Umspannwerk.
        val trafo = hours.map { out.getValue(Source.GRID)[it] + out.getValue(Source.FOSSIL)[it] + gap[it] - surplus[it] }
        return SupplyProfile(
            out.mapValues { it.value.toList() }, d.load, hours.map { max(0.0, -storage[it]) },
            surplus, gap.toList(), trafo, d.capacityKw, details.mapValues { (_, m) -> m.mapValues { it.value.toList() } },
        )
    }

    /** Mittlere Leistung je Monat, Januar bis Dezember. */
    fun year(state: GameState, scope: String?): SupplyProfile =
        SupplyProfile.pick((0 until 12).map { day(state, scope, it) }) { _, v -> v.average() }

    /** Je Monat die Stunde, in der der Trafo am meisten leisten muss. */
    fun yearPeaks(state: GameState, scope: String?): SupplyProfile =
        SupplyProfile.pick((0 until 12).map { day(state, scope, it) }) { d, v -> v[d.peakHour] }
}
