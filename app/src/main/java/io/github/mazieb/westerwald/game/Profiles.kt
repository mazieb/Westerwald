package io.github.mazieb.westerwald.game

import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/** Tagesverlauf einer Station (oder des Gesamtnetzes) in kW, jeweils 24 Stunden. */
data class DayProfile(
    val monthOfYear: Int,
    /** Last aller Verbraucher, skaliert auf die Spitzenlast des Monats. */
    val load: List<Double>,
    /** Erzeugung der Solaranlagen (Dach-PV und Solarparks). */
    val solar: List<Double>,
    /** Wind, Gas, Kohle und Saisonspeicher im Gebiet. */
    val otherGeneration: List<Double>,
    /** Speicher: positiv beim Entladen, negativ beim Laden. */
    val storage: List<Double>,
    /** Was am Trafo ankommt: Last minus Erzeugung minus Speicher. Negativ heißt Rückspeisung. */
    val net: List<Double>,
    val capacityKw: Double,
    /** Die Last nach Verbrauchern, zusammen ergibt sie [load]. */
    val households: List<Double> = emptyList(),
    val business: List<Double> = emptyList(),
    val heatPumps: List<Double> = emptyList(),
    val cars: List<Double> = emptyList(),
    /** Windanteil von [otherGeneration] in kW. */
    val windKw: Double = 0.0,
    /** Speicher für Stunden bis Tage, die im Gebiet laden und entladen. */
    val stores: List<LoadShift.Store> = emptyList(),
    /** Anteil der Dächer an [solar] (0..1), der Rest sind Solarparks. */
    val rooftopShare: Double = 1.0,
    /** Davon Wind auf See. */
    val offshoreKw: Double = 0.0,
    /** Davon Wind aus Fernkraftwerken, der über den Anschluss ans Überlandnetz kommt. */
    val farWindKw: Double = 0.0,
    /** Anteil des Solarstroms aus der Ferne. */
    val farSolarShare: Double = 0.0,
) {
    val peakHour: Int get() = net.indices.maxByOrNull { net[it] } ?: 0
    val peakNet: Double get() = net.max()
    val minNet: Double get() = net.min()
    val peakUtil: Double get() = if (capacityKw <= 0) 0.0 else peakNet / capacityKw
}

data class SeasonProfile(
    /** Höchste Netto-Last je Monat (Jan bis Dez). */
    val peakNet: List<Double>,
    /** Niedrigste Netto-Last je Monat, negativ bei Rückspeisung. */
    val minNet: List<Double>,
    val peakHour: List<Int>,
    val capacityKw: Double,
) {
    val overloadMonths: List<Int> get() = peakNet.indices.filter { peakNet[it] > capacityKw }
    val backflowMonths: List<Int> get() = minNet.indices.filter { minNet[it] < -0.1 * capacityKw }
    val worstMonth: Int get() = peakNet.indices.maxByOrNull { peakNet[it] } ?: 0
}

/**
 * Zeitliche Verläufe zur Veranschaulichung: Tag (Abendspitze, Solar-Mittag) und Jahr (Winterspitze, Sommer-Rückspeisung).
 * Die Last wird auf die Spitzenlast des Monats skaliert, mit der auch das Spiel rechnet.
 */
object Profiles {
    private val RESIDENTIAL = doubleArrayOf(.35, .30, .28, .27, .28, .33, .48, .62, .58, .48, .45, .47, .52, .48, .45, .47, .58, .80, .97, 1.0, .92, .78, .58, .44)
    private val BUSINESS = doubleArrayOf(.25, .24, .24, .24, .26, .35, .55, .80, .95, 1.0, 1.0, .97, .90, .97, 1.0, .97, .90, .75, .50, .38, .32, .30, .28, .26)
    private val HEAT_PUMP = doubleArrayOf(.70, .65, .65, .70, .80, .90, 1.0, .95, .85, .75, .70, .65, .65, .65, .70, .75, .85, .95, 1.0, .95, .90, .85, .80, .75)
    private val WALLBOX = doubleArrayOf(.55, .45, .35, .30, .25, .25, .25, .20, .15, .10, .10, .10, .10, .10, .12, .15, .25, .55, .85, 1.0, 1.0, .95, .85, .70)

    const val HOURS = 24

    /** Heimspeicher liefern ihre Leistung etwa vier Stunden lang. */
    const val HOME_STORAGE_HOURS = 4

    private fun season(moy: Int) = Rules.seasonFactor(moy)

    /** Sonnenstand: Glocke zwischen Sonnenauf- und -untergang, im Winter kürzer. */
    fun sunBell(hour: Int, moy: Int): Double {
        val s = season(moy)
        val rise = 6.0 + 2.0 * s
        val set = 18.0 - 2.0 * s
        val t = hour + 0.5
        if (t <= rise || t >= set) return 0.0
        return sin(PI * (t - rise) / (set - rise))
    }

    /** Anteil der Nennleistung zur Mittagsspitze: Sommer hoch, Winter niedrig. */
    fun clearness(moy: Int) = 0.55 - 0.30 * season(moy)

    /** Umland-Last im Monat [moy] statt im laufenden Monat, ohne Wetterextreme. */
    private fun externalKw(state: GameState, sub: Station, moy: Int): Double {
        val calm = state.copy(market = state.market.copy(events = emptyMap()))
        val now = 1 + Rules.DEMAND_SEASON_AMPLITUDE * season(state.monthOfYear)
        return GameEngine.externalLoadKw(calm, sub) / now * (1 + Rules.DEMAND_SEASON_AMPLITUDE * season(moy))
    }

    /** [scope] ist eine Ortsnetzstation, oder null für das Gesamtnetz am Umspannwerk. */
    fun day(state: GameState, scope: String?, moy: Int): DayProfile {
        val s = season(moy)
        val amp = 1.0 + Rules.DEMAND_SEASON_AMPLITUDE * s
        val secondary = state.stations.filter { it.kind == StationKind.SECONDARY && (scope == null || it.id == scope) }
        var res = 0.0; var biz = 0.0; var hp = 0.0; var wb = 0.0
        var pvTrend = 0.0; var shave = 0.0
        for (st in secondary) {
            for ((type, kw) in state.baseLoadKw[st.id].orEmpty()) {
                val v = kw * GameEngine.growth(type.growthPerMonth, state.month) * amp * Contracts.flex(state, CustomerGroup.of(type))
                if (type == BuildingType.HOUSE || type == BuildingType.APARTMENTS) res += v else biz += v
            }
            val home = Contracts.flex(state, CustomerGroup.PRIVATE)
            hp += home * (state.trendKw[Trend.HEAT_PUMP]?.get(st.id) ?: 0.0) * (0.5 + 0.5 * s) * (if (state.has(Tech.DISTRICT_HEAT)) 0.7 else 1.0)
            wb += home * (state.trendKw[Trend.WALLBOX]?.get(st.id) ?: 0.0) * (if (state.has(Tech.V2G)) 0.6 else 1.0)
            pvTrend += state.trendKw[Trend.PV]?.get(st.id) ?: 0.0
            shave += (state.trendKw[Trend.HOME_STORAGE]?.get(st.id) ?: 0.0) * GameEngine.storageShaving(state)
            for (se in state.settlements.filter { it.stationId == st.id }) {
                val kw = se.loadKw * Contracts.flex(state, CustomerGroup.of(se.kind))
                if (se.kind == SettlementKind.HOUSING) res += kw else biz += kw
            }
        }
        // Smart Meter und dynamische Tarife senken die Spitze in den Ortsnetzen.
        val flat = (if (state.has(Tech.SMART_METER)) 0.97 else 1.0) * (if (state.has(Tech.DYNAMIC_TARIFF)) 0.95 else 1.0)
        val used = flat * (1 - state.savingFraction)
        res *= used; biz *= used; hp *= used; wb *= used
        if (scope == null) {
            for (sub in state.stations.filter { it.kind == StationKind.SUBSTATION }) biz += externalKw(state, sub, moy)
        }
        val clear = clearness(moy)
        var solarKw = pvTrend
        var otherKw = 0.0
        var windKw = 0.0
        var offshoreKw = 0.0; var farWindKw = 0.0; var farSolarKw = 0.0
        val storages = mutableListOf(LoadShift.Store(shave, shave * HOME_STORAGE_HOURS, 0.9, "Heimspeicher"))
        val charge = GameEngine.seasonalCharge(state)
        for (p in state.plants.filter { (scope == null || it.stationId == scope) && it.outageMonthsLeft == 0 }) {
            val far = Ground.isFar(state, p.stationId)
            if (far && state.station(p.stationId)?.outageMonthsLeft != 0) continue
            when (p.type) {
                PlantType.SOLAR -> {
                    val kw = p.capacityKw * Ground.siteYield(state, p.type, p.stationId)
                    solarKw += kw
                    if (far) farSolarKw += kw
                }
                PlantType.SEASONAL -> otherKw += p.capacityKw * p.type.availability(moy) * charge
                else -> if (p.type.isStorage) {
                    val kw = p.capacityKw * 0.8 * GameEngine.techYield(state, p.type)
                    storages += LoadShift.Store(kw, kw * p.type.storageHours, p.type.storageEfficiency, p.type.label)
                } else {
                    val kw = p.capacityKw * p.type.availability(moy) * GameEngine.techYield(state, p.type) * Ground.siteYield(state, p.type, p.stationId)
                    otherKw += kw
                    if (p.type.isWind) windKw += kw
                    if (p.type == PlantType.OFFSHORE) offshoreKw += kw
                    if (p.type.isWind && far) farWindKw += kw
                }
            }
        }
        val raw = DoubleArray(HOURS) { h -> res * RESIDENTIAL[h] + biz * BUSINESS[h] + hp * HEAT_PUMP[h] + wb * WALLBOX[h] }
        val sumPeaks = res + biz + hp + wb
        val k = if ((raw.maxOrNull() ?: 0.0) > 0) sumPeaks / raw.max() else 1.0
        val load = raw.map { it * k }
        fun part(peak: Double, shape: DoubleArray) = shape.map { it * peak * k }
        val solar = (0 until HOURS).map { h -> solarKw * clear * sunBell(h, moy) * GameEngine.techYield(state, PlantType.SOLAR) }
        val other = (0 until HOURS).map { otherKw }
        // Speicher laden in den Stunden mit dem kleinsten Bedarf und entladen in der Spitze.
        val residual = (0 until HOURS).map { h -> load[h] - solar[h] - other[h] }
        val storage = LoadShift.levelAll(residual, storages)
        val net = (0 until HOURS).map { h -> residual[h] - storage[h] }
        val capacity = if (scope == null) state.stations.filter { it.kind == StationKind.SUBSTATION }.sumOf { GameEngine.effTrafoKw(state, it) }.toDouble()
        else (state.station(scope)?.let { GameEngine.effTrafoKw(state, it) } ?: 0).toDouble()
        return DayProfile(moy, load, solar, other, storage, net, capacity,
            part(res, RESIDENTIAL), part(biz, BUSINESS), part(hp, HEAT_PUMP), part(wb, WALLBOX), windKw, storages,
            if (solarKw > 0) pvTrend / solarKw else 1.0, offshoreKw, farWindKw, if (solarKw > 0) farSolarKw / solarKw else 0.0)
    }

    fun season(state: GameState, scope: String?): SeasonProfile {
        val days = (0 until 12).map { Generation.day(state, scope, it) }
        return SeasonProfile(days.map { it.trafo.max() }, days.map { it.trafo.min() }, days.map { it.peakHour }, days.first().capacityKw)
    }

    /** Monatsnamen kompakt: zusammenhängende Monate als Bereich (zum Beispiel Nov–Feb). */
    fun monthsText(months: List<Int>, names: List<String>): String {
        if (months.isEmpty()) return ""
        if (months.size == 12) return "ganzjährig"
        val set = months.toSet()
        val start = months.firstOrNull { (it + 11) % 12 !in set } ?: return names[months.first()]
        var end = start
        while ((end + 1) % 12 in set && (end + 1) % 12 != start) end = (end + 1) % 12
        val run = (if (end >= start) end - start else end + 12 - start) + 1
        return if (run == months.size) (if (run == 1) names[start] else "${names[start]}–${names[end]}") else months.joinToString(", ") { names[it] }
    }
}
