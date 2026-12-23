package io.github.mazieb.westerwald.game

import kotlin.math.max

/** Eine Handlungsmöglichkeit mit einem Tipp, was sie bringt. */
data class Fix(val label: String, val order: BuildOrder)

enum class BottleneckKind { LINE, TRAFO }

/** Ein Flaschenhals im Netz mit einfachen Lösungsvorschlägen. */
data class Bottleneck(
    val kind: BottleneckKind,
    val title: String,
    /** Auslastung heute (0..1+), oder null bei defekten Teilen. */
    val util: Double?,
    val broken: Boolean,
    /** Erster Monat, in dem ein Ortsnetz-Trafo ohne Ausbau zu klein wird, falls absehbar. */
    val forecastMonth: Int?,
    val lineId: Int? = null,
    val stationId: String? = null,
    val fixes: List<Fix> = emptyList(),
    /** Monate (0 = Januar), in denen die Netto-Last den Trafo übersteigt, und die Stunde der Spitze im schlimmsten Monat. */
    val criticalMonths: List<Int> = emptyList(),
    val criticalHour: Int? = null,
) {
    /** Sortierwert: defekt und voll zuerst. */
    val severity: Double get() = if (broken) 10.0 else (util ?: 0.0) + if (forecastMonth != null) 0.2 else 0.0
}

/** Findet Engpässe und schlägt Leitungsausbau, Trafos, Batterien, Dach-PV und dezentrale Kraftwerke vor. */
object Bottlenecks {
    const val WATCH_LEVEL = 0.7

    private fun kw(v: Int) = if (v >= 1000) java.lang.String.format(java.util.Locale.GERMANY, "%.1f MW", v / 1000.0) else "$v kW"

    private fun round(range: KwRange, v: Int) = ((v / range.step) * range.step).coerceIn(range.min, range.max)

    fun lineFixes(state: GameState, line: Line): List<Fix> {
        val range = Placement.lineRange(line.voltage)
        val add = round(KwRange(range.step, range.max, range.step), max(range.step, line.capacityKw))
        return listOf(Fix(if (add == line.capacityKw) "Leitung verdoppeln (+${kw(add)})" else "Leitung verstärken (+${kw(add)})", BuildOrder.UpgradeLine(line.id, add)))
    }

    /** Läuft für diese Stelle schon ein Ausbau? */
    fun inProgress(state: GameState, b: Bottleneck): Boolean = state.projects.any { p ->
        when (val o = p.order) {
            is BuildOrder.UpgradeLine -> o.lineId == b.lineId
            is BuildOrder.UpgradeTransformer -> o.stationId == b.stationId
            else -> false
        }
    }

    /** Ausbauten für alle kritischen Engpässe, an denen noch nicht gebaut wird. */
    fun criticalUpgrades(state: GameState, list: List<Bottleneck>): List<Fix> =
        list.filter { !it.broken && ((it.util ?: 0.0) >= 0.9 || it.forecastMonth != null) && !inProgress(state, it) }
            .mapNotNull { b -> b.fixes.firstOrNull { it.order is BuildOrder.UpgradeLine || it.order is BuildOrder.UpgradeTransformer } }

    fun stationFixes(state: GameState, st: Station): List<Fix> {
        val fixes = mutableListOf<Fix>()
        val up = Placement.upgradeRange(st.kind)
        val add = round(up, st.transformerKw / 2)
        fixes += Fix("Trafo +${kw(add)}", BuildOrder.UpgradeTransformer(st.id, add))
        val rooftop = st.kind == StationKind.SECONDARY
        val battKw = if (rooftop) 150 else 3_000
        val solarKw = if (rooftop) 100 else 3_000
        Placement.plantRange(PlantType.BATTERY, st.kind)?.let {
            fixes += Fix("Batterie ${kw(round(it, battKw))}", BuildOrder.BuildPlant(PlantType.BATTERY, st.id, round(it, battKw)))
        }
        Placement.plantRange(PlantType.SOLAR, st.kind)?.let {
            fixes += Fix((if (rooftop) "Dach-PV " else "Solarpark ") + kw(round(it, solarKw)), BuildOrder.BuildPlant(PlantType.SOLAR, st.id, round(it, solarKw)))
        }
        if (st.kind == StationKind.SUBSTATION) {
            Placement.plantRange(PlantType.WIND, st.kind)?.let {
                fixes += Fix("Windpark ${kw(round(it, 3_000))}", BuildOrder.BuildPlant(PlantType.WIND, st.id, round(it, 3_000)))
            }
        }
        return fixes
    }

    /** Ohne [withTimes] fehlen die kritischen Monate und Stunden, dafür geht es schneller. */
    fun analyze(state: GameState, report: MonthReport?, withTimes: Boolean = true): List<Bottleneck> {
        val out = mutableListOf<Bottleneck>()
        fun name(id: String) = state.station(id)?.name ?: id
        val lineUtil = report?.lineUtilization.orEmpty()
        for (l in state.lines) {
            val broken = l.outageMonthsLeft > 0
            val u = lineUtil[l.id]
            if (!broken && (u == null || u < WATCH_LEVEL)) continue
            out += Bottleneck(
                BottleneckKind.LINE, "Leitung ${name(l.from)} – ${name(l.to)} (${l.voltage.label})", if (broken) null else u, broken, null,
                lineId = l.id, fixes = if (broken) emptyList() else lineFixes(state, l),
            )
        }
        val trafoUtil = report?.transformerUtilization.orEmpty()
        val forecast = Planner.stationOverloads(state, 36).associate { it.stationId to it.firstMonth }
        for (st in state.stations) {
            val broken = st.outageMonthsLeft > 0
            // Störungen im Überlandnetz behebt der Betreiber selbst.
            if (broken && st.kind == StationKind.INFEED) continue
            val u = trafoUtil[st.id]
            val fm = forecast[st.id]
            if (!broken && (u == null || u < WATCH_LEVEL) && fm == null) continue
            val prof = if (!withTimes || st.kind == StationKind.INFEED) null else Profiles.season(state, if (st.kind == StationKind.SECONDARY) st.id else null)
            val months = prof?.overloadMonths.orEmpty()
            out += Bottleneck(
                BottleneckKind.TRAFO, "Trafo ${st.name}", if (broken) null else u, broken, fm,
                stationId = st.id, fixes = if (broken) emptyList() else stationFixes(state, st),
                criticalMonths = months, criticalHour = if (prof == null || months.isEmpty()) null else prof.peakHour[prof.worstMonth],
            )
        }
        return out.sortedByDescending { it.severity }
    }
}
