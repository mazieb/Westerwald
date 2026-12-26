package io.github.mazieb.westerwald.game

import kotlin.math.max
import kotlin.math.min

/**
 * Bedarf und Deckung für eine Zeitskala. Kurzfristig in kW (Spitzenstunde), sonst in kWh.
 * [plants] sind regelbare Kraftwerke, [renewable] Wind und Sonne. Alles zusammen mit [gap] ergibt [need].
 */
data class Adequacy(
    val horizon: Horizon,
    val need: Double,
    val plants: Double,
    val renewable: Double,
    val storage: Double,
    val grid: Double,
    val gap: Double,
    /** Bauvorschlag für die Lücke ohne Überlandnetz, in kW. Null, wenn nichts fehlt. */
    val addKw: Int?,
    val addType: PlantType,
    /** Kurzfristig: Anteil, zu dem Speicher am besten Tag genutzt werden. Langfristig: Füllstand des Saisonspeichers. Null ohne Speicher. */
    val storageUse: Double?,
    /** Wind- und Solarstrom, der keinen Platz findet, in kWh: kurzfristig an einem Tag, langfristig im Jahr. */
    val surplusKwh: Double,
) {
    /** Was ohne Überlandnetz fehlt. */
    val ownGap: Double get() = grid + gap
    val covered: Boolean get() = ownGap <= 0.02 * need
}

/** Prüft, ob Erzeugung und Speicher zum Bedarf passen. Rechnet mit intakten Anlagen und Beispielwetter, nicht im Spielzug. */
object AdequacyCheck {
    const val LULL_HOURS = 96
    /** So viel vom üblichen Wind und Sonnenstrom bleibt in einer Dunkelflaute. */
    private const val LULL_WIND = 0.2
    private const val LULL_SUN = 0.35
    private val WINTER_HALF = listOf(9, 10, 11, 0, 1, 2)
    private val SEASONS = listOf(0, 3, 6, 9)

    fun all(current: GameState): List<Adequacy> {
        val s = current.copy(
            // Fernkraftwerke hängen am Überlandnetz und zählen deshalb zu dessen Anteil.
            plants = current.plants.filter { !Ground.isFar(current, it.stationId) }.map { it.copy(outageMonthsLeft = 0) }, stations = current.stations.map { it.copy(outageMonthsLeft = 0) },
        )
        val days = (0 until 12).map { Profiles.day(s, null, it) }
        return listOf(short(s, days), medium(s, days), long(s, days))
    }

    private fun wind(d: DayProfile) = d.windKw * Rules.LOAD_FACTOR

    private fun plantsKw(s: GameState, moy: Int) = s.plants
        .filter { !it.type.isStorage && !it.type.isVariable }
        .sumOf { it.capacityKw * it.type.availability(moy) * GameEngine.techYield(s, it.type) }

    private fun seasonalKw(s: GameState, moy: Int) =
        s.plants.filter { it.type == PlantType.SEASONAL }.sumOf { it.capacityKw * it.type.availability(moy) } * GameEngine.seasonalCharge(s)

    private fun gridKw(s: GameState): Double = min(
        s.stations.filter { it.kind == StationKind.INFEED }.sumOf { it.transformerKw },
        s.stations.filter { it.kind == StationKind.SUBSTATION }.sumOf { GameEngine.effTrafoKw(s, it) },
    ).toDouble()

    private fun build(
        h: Horizon, need: Double, renewable: Double, plants: Double, storage: Double, grid: Double,
        add: PlantType, perKw: Double, use: Double?, surplus: Double,
    ): Adequacy {
        var open = need
        fun take(v: Double) = min(open, max(0.0, v)).also { open -= it }
        val r = take(renewable); val p = take(plants); val st = take(storage); val g = take(grid)
        val own = g + open
        val range = Placement.plantRange(add, StationKind.SUBSTATION)!!
        val kw = if (own <= 0.02 * need) null else (kotlin.math.ceil(own / perKw / range.step).toInt() * range.step).coerceAtLeast(range.min)
        return Adequacy(h, need, p, r, st, g, open, kw, add, use, surplus)
    }

    /** Die Stunde mit dem höchsten Restbedarf an einem Januartag. */
    private fun short(s: GameState, days: List<DayProfile>): Adequacy {
        val d = days[0]
        val h = d.load.indices.maxBy { d.load[it] - d.solar[it] }
        val capacity = d.stores.sumOf { it.energy }
        val supply = SEASONS.map { Generation.day(s, null, it) }
        val use = if (capacity <= 0) null else supply.maxOf { it.sources.getValue(Source.STORAGE).sum() } / capacity
        val type = PlantType.BATTERY
        return build(
            Horizon.SHORT, d.load[h], d.solar[h] + wind(d), plantsKw(s, 0), d.stores.sumOf { it.powerKw } + seasonalKw(s, 0), gridKw(s),
            type, 0.8 * GameEngine.techYield(s, type), use?.coerceAtMost(1.0), supply.maxOf { it.surplus.sum() },
        )
    }

    /** Vier Tage Dunkelflaute im Januar: Hier zählt der Vorrat der Speicher, nicht ihre Leistung. */
    private fun medium(s: GameState, days: List<DayProfile>): Adequacy {
        val d = days[0]
        val iron = s.has(Tech.IRON_AIR)
        val stored = d.stores.sumOf { min(it.powerKw * LULL_HOURS, if (iron && it.label == PlantType.BATTERY.label) it.powerKw * 100 else it.energy) }
        // Ein großer Speicher hilft über Tage weniger als ein kleines Kraftwerk, das durchläuft.
        val type = PlantType.BIOGAS
        return build(
            Horizon.MEDIUM, d.load.average() * LULL_HOURS, (wind(d) * LULL_WIND + d.solar.average() * LULL_SUN) * LULL_HOURS,
            plantsKw(s, 0) * LULL_HOURS, stored + seasonalKw(s, 0) * LULL_HOURS, gridKw(s) * LULL_HOURS,
            type, type.availability(0) * LULL_HOURS, null, 0.0,
        )
    }

    /** Das Winterhalbjahr: Reicht die Energie, auch mit dem Überschuss aus dem Sommer? */
    private fun long(s: GameState, days: List<DayProfile>): Adequacy {
        val hours = Rules.HOURS_PER_MONTH.toDouble()
        fun fresh(d: DayProfile) = wind(d) + d.solar.average()
        val surplus = days.sumOf { max(0.0, fresh(it) - it.load.average()) } * hours
        val seasonal = s.plants.filter { it.type == PlantType.SEASONAL }.sumOf { it.capacityKw }.toDouble()
        val capacity = seasonal * PlantType.SEASONAL.storageHours
        val stored = min(capacity, surplus * PlantType.SEASONAL.storageEfficiency)
        val type = PlantType.WIND
        val meanWind = WINTER_HALF.map { type.availability(it) }.average() * GameEngine.techYield(s, type) * Rules.LOAD_FACTOR
        return build(
            Horizon.LONG, WINTER_HALF.sumOf { days[it].load.average() } * hours,
            WINTER_HALF.sumOf { min(days[it].load.average(), fresh(days[it])) } * hours,
            WINTER_HALF.sumOf { plantsKw(s, it) } * hours, stored, gridKw(s) * hours * WINTER_HALF.size,
            type, meanWind * hours * WINTER_HALF.size, if (capacity <= 0) null else stored / capacity, surplus,
        )
    }
}
