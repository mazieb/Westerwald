package io.github.mazieb.westerwald.game

import kotlin.math.max
import kotlin.math.min

/** Wie weit Strom zeitlich verschoben wird. */
enum class Horizon(val label: String, val span: String) {
    SHORT("Kurzfristig", "Stunden: ein Wintertag"),
    MEDIUM("Mittelfristig", "Tage: zwei Winterwochen mit vier Tagen Dunkelflaute"),
    LONG("Langfristig", "Monate: vom Sommer in den Winter"),
}

/** Was eine Maßnahme zur Verschiebung beiträgt. */
data class ShiftPart(val label: String, val powerKw: Double, val movedKwh: Double)

/** Restbedarf (Verbrauch minus Wind und Sonne) ohne und mit Verschiebung, in kW je Zeitschritt. */
data class ShiftCurve(val horizon: Horizon, val before: List<Double>, val after: List<Double>, val parts: List<ShiftPart>) {
    val movedKwh: Double get() = parts.sumOf { it.movedKwh }
    val peakBefore: Double get() = before.max()
    val peakAfter: Double get() = after.max()
    /** Zahl der Zeitschritte mit Überschuss. */
    val surplusSteps: Int get() = before.count { it < 0 }
}

/** Verschiebung von Last über Stunden, Tage und Monate. Rechnet nur zur Veranschaulichung, nicht im Spielzug. */
object LoadShift {
    /** Speicher mit Leistung, Vorrat (kW mal Zeitschritte) und Wirkungsgrad. */
    data class Store(val powerKw: Double, val energy: Double, val efficiency: Double, val label: String = "")

    /**
     * Glättet [net]: entlädt in den höchsten Zeitschritten und lädt in den niedrigsten, einschließlich der Verluste.
     * Entladen wird nur, solange Bedarf besteht (über null).
     * Geladen wird nur bis zur Höhe [fillUpTo] (0 heißt: nur echter Überschuss). Positiv ist Entladen, negativ Laden.
     */
    fun level(net: List<Double>, store: Store, fillUpTo: Double = Double.MAX_VALUE): List<Double> {
        val p = store.powerKw
        if (p <= 0 || store.energy <= 0 || net.size < 2) return List(net.size) { 0.0 }
        val lo = net.min()
        val hi = net.max()
        if (hi <= 0) return List(net.size) { 0.0 }
        fun cut(top: Double) = net.sumOf { min(p, max(0.0, it - top)) }
        fun fill(bottom: Double) = net.sumOf { min(p, max(0.0, bottom - it)) }
        /** Findet die Höhe, bei der [f] den Wert [target] erreicht. */
        fun solve(target: Double, rising: Boolean, f: (Double) -> Double): Double {
            var a = lo; var b = hi
            repeat(STEPS) { val m = (a + b) / 2; if ((f(m) < target) == rising) a = m else b = m }
            return (a + b) / 2
        }
        var good = 0.0
        var bad = min(store.energy, min(cut(max(lo, 0.0)), fill(min(hi, fillUpTo)) * store.efficiency))
        fun levels(e: Double) = solve(e, false, ::cut) to solve(e / store.efficiency, true, ::fill)
        if (levels(bad).let { it.second <= it.first }) good = bad
        else repeat(STEPS) { val m = (good + bad) / 2; if (levels(m).let { it.second <= it.first }) good = m else bad = m }
        if (good <= 1e-6) return List(net.size) { 0.0 }
        val (top, bottom) = levels(good)
        return net.map { min(p, max(0.0, it - top)) - min(p, max(0.0, bottom - it)) }
    }

    /** Mehrere Speicher nacheinander, jeder glättet, was der vorige übrig lässt. */
    fun levelAll(net: List<Double>, stores: List<Store>): List<Double> {
        val each = levelEach(net, stores)
        return net.indices.map { i -> each.sumOf { it[i] } }
    }

    /** Wie [levelAll], aber einzeln für jeden Speicher. */
    fun levelEach(net: List<Double>, stores: List<Store>): List<List<Double>> {
        var rest = net
        return stores.map { s -> level(rest, s).also { x -> rest = rest.zip(x) { a, b -> a - b } } }
    }

    private const val STEPS = 30
    private const val WINTER = 0
    private val FLEX_TECHS = setOf(Tech.SMART_METER, Tech.DYNAMIC_TARIFF, Tech.V2G, Tech.DEMAND_RESPONSE)

    /** Vierzehn Wintertage: Tag 6 bis 9 sind Dunkelflaute. */
    private val WIND_DAYS = doubleArrayOf(1.2, 1.5, 1.3, 1.4, 0.8, 0.2, 0.15, 0.15, 0.2, 0.9, 1.5, 1.6, 1.4, 1.2)
    private val SUN_DAYS = doubleArrayOf(1.1, 0.9, 1.2, 1.0, 0.8, 0.4, 0.3, 0.3, 0.4, 1.0, 1.3, 1.2, 1.1, 1.2)
    val LULL_DAYS = 5..8

    fun curve(state: GameState, scope: String?, horizon: Horizon): ShiftCurve = when (horizon) {
        Horizon.SHORT -> short(state, scope)
        Horizon.MEDIUM -> medium(state, scope)
        Horizon.LONG -> long(state, scope)
    }

    /** Sammelt die Maßnahmen, wendet sie nacheinander an und merkt sich die verschobene Energie. */
    private class Builder(val before: List<Double>, val hoursPerStep: Double) {
        var rest = before
        val parts = mutableListOf<ShiftPart>()
        fun add(label: String, kw: Double, hours: Double, eff: Double, fillUpTo: Double = Double.MAX_VALUE) {
            if (kw <= 0) return
            val x = level(rest, Store(kw, kw * hours / hoursPerStep, eff), fillUpTo)
            rest = rest.zip(x) { a, b -> a - b }
            parts += ShiftPart(label, kw, x.sumOf { max(0.0, it) } * hoursPerStep)
        }
    }

    /** Laufende Speicherkraftwerke im Gebiet nach Typ, in kW. Sie stehen am Umspannwerk, nicht in den Zonen. */
    private fun storagePlants(state: GameState, scope: String?): List<Pair<PlantType, Double>> =
        state.plants.filter { it.type.isStorage && it.outageMonthsLeft == 0 && (scope == null || it.stationId == scope) }
            .groupBy { it.type }.map { (t, ps) -> t to ps.sumOf { it.capacityKw } * GameEngine.techYield(state, t) }
            .sortedBy { it.first.storageHours }

    private fun windMeanKw(d: DayProfile) = d.windKw * Rules.LOAD_FACTOR

    private fun short(state: GameState, scope: String?): ShiftCurve {
        val rigid = Profiles.day(state.copy(techs = state.techs - FLEX_TECHS), scope, WINTER)
        val now = Profiles.day(state, scope, WINTER)
        val b = Builder(rigid.load.indices.map { rigid.load[it] - rigid.solar[it] - windMeanKw(rigid) }, 1.0)
        b.add("Tarife und flexible Verbraucher", rigid.load.max() - now.load.max(), 4.0, 1.0)
        val home = state.trendKw[Trend.HOME_STORAGE].orEmpty().filterKeys { scope == null || it == scope }.values.sum()
        b.add("Heimspeicher", home * GameEngine.storageShaving(state), Profiles.HOME_STORAGE_HOURS.toDouble(), 0.9)
        for ((t, kw) in storagePlants(state, scope)) if (t != PlantType.SEASONAL) b.add(t.label, kw, t.storageHours.toDouble(), t.storageEfficiency)
        return ShiftCurve(Horizon.SHORT, b.before, b.rest, b.parts)
    }

    private fun medium(state: GameState, scope: String?): ShiftCurve {
        val d = Profiles.day(state, scope, WINTER)
        val load = d.load.average()
        val b = Builder(WIND_DAYS.indices.map { load - windMeanKw(d) * WIND_DAYS[it] - d.solar.average() * SUN_DAYS[it] }, 24.0)
        for ((t, kw) in storagePlants(state, scope)) when {
            t == PlantType.BATTERY -> if (state.has(Tech.IRON_AIR)) b.add("Eisen-Luft-Akkus", kw, 100.0, 0.45)
            t != PlantType.SEASONAL -> b.add(t.label, kw, t.storageHours.toDouble(), t.storageEfficiency)
        }
        return ShiftCurve(Horizon.MEDIUM, b.before, b.rest, b.parts)
    }

    private fun long(state: GameState, scope: String?): ShiftCurve {
        val b = Builder((0 until 12).map { m -> Profiles.day(state, scope, m).let { d -> d.load.average() - windMeanKw(d) - d.solar.average() } }, Rules.HOURS_PER_MONTH.toDouble())
        // Wasserstoff entsteht nur aus echtem Überschuss.
        for ((t, kw) in storagePlants(state, scope)) if (t == PlantType.SEASONAL) b.add(t.label, kw, t.storageHours.toDouble(), t.storageEfficiency, fillUpTo = 0.0)
        return ShiftCurve(Horizon.LONG, b.before, b.rest, b.parts)
    }
}
