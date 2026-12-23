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
)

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

    private class PowerUnit(val source: Source, val kw: Double, val cost: Int)

    /** [scope] ist eine Ortsnetzstation, oder null für das Gesamtnetz. [moy] ist der Monat (0 = Januar). */
    fun day(state: GameState, scope: String?, moy: Int): SupplyProfile {
        val d = Profiles.day(state, scope, moy)
        val hours = d.load.indices
        // Wind im Tagesmittel, damit die Energie über den Monat zum Spiel passt.
        val wind = d.windKw * Rules.LOAD_FACTOR
        val rest = hours.map { d.load[it] - d.solar[it] - wind }
        val storage = LoadShift.levelAll(rest, d.stores)
        val need = hours.map { max(0.0, rest[it] - storage[it]) }

        // Der Rest kommt aus den Quellen mit den niedrigsten Kosten zuerst, wie im Spielzug.
        val units = mutableListOf<PowerUnit>()
        for (p in state.plants) {
            if (p.outageMonthsLeft > 0 || (scope != null && p.stationId != scope)) continue
            val controllable = p.type == PlantType.SEASONAL || !(p.type.isStorage || p.type == PlantType.WIND || p.type == PlantType.SOLAR)
            if (!controllable) continue
            val charge = if (p.type == PlantType.SEASONAL) GameEngine.seasonalCharge(state) else 1.0
            units += PowerUnit(sourceOf(p.type), p.capacityKw * p.type.availability(moy) * GameEngine.techYield(state, p.type) * charge, GameEngine.marginalCost(state, p.type))
        }
        val gridKw = if (scope != null) d.capacityKw
        else state.stations.filter { it.kind == StationKind.INFEED && it.outageMonthsLeft == 0 }.sumOf { it.transformerKw }.toDouble()
        units += PowerUnit(Source.GRID, gridKw, Economy.importPrice(state))
        units.sortBy { it.cost }

        val out = Source.entries.associateWith { DoubleArray(d.load.size) }
        val gap = DoubleArray(d.load.size)
        for (h in hours) {
            out.getValue(Source.WIND)[h] = wind
            out.getValue(Source.SOLAR)[h] = d.solar[h]
            out.getValue(Source.STORAGE)[h] = max(0.0, storage[h])
            var open = need[h]
            for (u in units) {
                val x = min(open, u.kw)
                out.getValue(u.source)[h] += x
                open -= x
            }
            gap[h] = open
        }
        return SupplyProfile(
            out.mapValues { it.value.toList() }, d.load, hours.map { max(0.0, -storage[it]) },
            hours.map { max(0.0, storage[it] - rest[it]) }, gap.toList(),
        )
    }

    /** Mittlere Leistung je Monat, Januar bis Dezember. */
    fun year(state: GameState, scope: String?): SupplyProfile {
        val days = (0 until 12).map { day(state, scope, it) }
        return SupplyProfile(
            Source.entries.associateWith { s -> days.map { it.sources.getValue(s).average() } },
            days.map { it.load.average() }, days.map { it.charging.average() }, days.map { it.surplus.average() }, days.map { it.gap.average() },
        )
    }
}
