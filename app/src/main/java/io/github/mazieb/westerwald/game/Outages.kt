package io.github.mazieb.westerwald.game

import java.util.Locale
import kotlin.math.ceil

enum class OutageCause { GRID_FAULT, BROKEN, FULL, SHORTAGE }

/** Ein zusammenhängendes Gebiet, in dem im letzten Monat Strom fehlte, mit der Ursache. */
data class Outage(
    val cause: OutageCause,
    /** Betroffene Ortsnetze, das mit der größten Lücke zuerst. */
    val stationIds: List<String>,
    val missingKw: Int,
    /** Ein vollständiger Satz zur Ursache. */
    val reason: String,
    /** Was jetzt hilft. */
    val advice: String,
    val lineId: Int? = null,
    val causeStationId: String? = null,
    val fixes: List<Fix> = emptyList(),
)

/**
 * Erklärt Stromausfälle aus dem Monatsbericht. Der Bericht zeigt das Netz, wie es während des Monats war. Der Spielstand
 * ist schon einen Monat weiter: Eine Störung von damals kann dort behoben sein.
 *
 * Von einem Ort ohne Strom aus wird das Gebiet gesucht, das über freie Leitungen und Trafos verbunden ist. Alles, was es
 * dort an Erzeugung gab, ist verbraucht. Die Ursache liegt also am Rand (volle oder defekte Teile) oder in zu wenig Strom.
 */
object Outages {
    private const val FULL = 0.999

    fun kw(v: Int) = if (v >= 1000) String.format(Locale.GERMANY, "%.1f MW", v / 1000.0) else "$v kW"

    /** Stationen, deren Trafo oder Anschluss im Monat des Berichts außer Betrieb war. */
    private fun wasDown(report: MonthReport, st: Station) = st.transformerKw > 0 && st.id !in report.transformerUtilization

    fun analyze(state: GameState, report: MonthReport?): List<Outage> {
        if (report == null || report.stations.isEmpty()) return emptyList()
        val byId = state.stations.associateBy { it.id }
        val missing = LinkedHashMap<String, Int>()
        for (r in report.stations) if (r.demandKw > r.servedKw && r.stationId in byId) missing[GameEngine.bus(r.stationId, Voltage.LV)] = r.demandKw - r.servedKw
        // Was außerhalb der Ortsnetze fehlt, betrifft das Umland am Umspannwerk.
        val around = (report.demandKw - report.servedKw) - missing.values.sum()
        val sub = state.stations.firstOrNull { it.kind == StationKind.SUBSTATION }
        if (around > 0 && sub != null) missing[GameEngine.bus(sub.id, Voltage.MV)] = around

        val seen = HashSet<String>()
        val out = mutableListOf<Outage>()
        for (start in missing.keys) {
            if (start in seen) continue
            out += explain(state, report, start, missing, seen)
        }
        return out.sortedByDescending { it.missingKw }
    }

    private class Edge(val a: String, val b: String, val down: Boolean, val full: Boolean, val line: Line? = null, val station: Station? = null)

    private fun edges(state: GameState, report: MonthReport): List<Edge> {
        val list = mutableListOf<Edge>()
        for (l in state.lines) {
            val u = report.lineUtilization[l.id]
            val down = l.id in report.brokenLines
            // Frisch gebaute Leitungen gab es im Monat des Berichts noch nicht.
            if (u == null && !down) continue
            list += Edge(GameEngine.bus(l.from, l.voltage), GameEngine.bus(l.to, l.voltage), down, (u ?: 0.0) >= FULL, line = l)
        }
        for (st in state.stations) {
            val (upper, lower) = when (st.kind) {
                StationKind.SUBSTATION -> Voltage.HV to Voltage.MV
                StationKind.SECONDARY -> Voltage.MV to Voltage.LV
                StationKind.INFEED -> continue
            }
            list += Edge(GameEngine.bus(st.id, upper), GameEngine.bus(st.id, lower), wasDown(report, st), (report.transformerUtilization[st.id] ?: 0.0) >= FULL, station = st)
        }
        return list
    }

    private fun explain(state: GameState, report: MonthReport, start: String, missing: Map<String, Int>, seen: MutableSet<String>): Outage {
        val edges = edges(state, report)
        val region = LinkedHashSet<String>().apply { add(start) }
        var grew = true
        while (grew) {
            grew = false
            for (e in edges) if (!e.down && !e.full && (e.a in region) != (e.b in region)) { region += e.a; region += e.b; grew = true }
        }
        seen += region
        val short = missing.filterKeys { it in region }
        val total = short.values.sum()
        val ids = state.stations.filter { it.kind == StationKind.SECONDARY && GameEngine.bus(it.id, Voltage.LV) in short }
            .sortedByDescending { short.getValue(GameEngine.bus(it.id, Voltage.LV)) }.map { it.id }

        // Ein Trafo ist nur dann schuld, wenn das Gebiet dahinter liegt (Seite b ist die niedrigere Spannung).
        val rim = edges.filter { (it.a in region) != (it.b in region) && (it.line != null || it.b in region) }
        val infeeds = state.stations.filter { it.kind == StationKind.INFEED && GameEngine.bus(it.id, Voltage.HV) in region }
        fun title(e: Edge) = e.station?.let { "Trafo ${it.name}" }
            ?: e.line!!.let { "Leitung ${state.station(it.from)?.name} – ${state.station(it.to)?.name}" }

        infeeds.firstOrNull { wasDown(report, it) }?.let { st ->
            return Outage(
                OutageCause.GRID_FAULT, ids, total, "Das Überlandnetz war gestört, von außen kam kein Strom.",
                (if (st.outageMonthsLeft == 0) "Die Störung ist vorbei, kann aber wiederkommen. " else "Die Störung behebt sich von selbst. ") +
                    "Eigene Kraftwerke und Speicher überbrücken so etwas.",
                causeStationId = st.id, fixes = supplyFixes(state, region, total),
            )
        }
        rim.firstOrNull { it.down }?.let { e ->
            val fixed = (e.line?.outageMonthsLeft ?: e.station?.outageMonthsLeft) == 0
            return Outage(
                OutageCause.BROKEN, ids, total, "${title(e)} war defekt.",
                when {
                    fixed -> "Inzwischen ist alles repariert."
                    GameEngine.isBeingRepaired(state, e.line?.let { BuildOrder.RepairLine(it.id) } ?: BuildOrder.RepairStation(e.station!!.id)) -> "Die Reparatur läuft."
                    else -> "Reparieren: auf der Karte antippen."
                },
                lineId = e.line?.id, causeStationId = e.station?.id,
            )
        }
        rim.filter { it.full }.maxByOrNull { if (it.line != null) 1 else 0 }?.let { e ->
            return Outage(
                OutageCause.FULL, ids, total, if (e.line != null) "${title(e)} ist voll." else "${title(e)} ist zu klein.",
                if (e.line != null) "Leitung verstärken." else "Trafo ausbauen.",
                lineId = e.line?.id, causeStationId = e.station?.id,
                fixes = (e.line?.let { Bottlenecks.lineFixes(state, it) } ?: Bottlenecks.stationFixes(state, e.station!!)).take(2),
            )
        }
        infeeds.firstOrNull { (report.transformerUtilization[it.id] ?: 0.0) >= FULL }?.let { st ->
            return Outage(
                OutageCause.FULL, ids, total, "Der Anschluss ans Überlandnetz ist voll.", "Anschluss ausbauen oder mehr eigenen Strom erzeugen.",
                causeStationId = st.id, fixes = Bottlenecks.stationFixes(state, st).take(1) + supplyFixes(state, region, total),
            )
        }
        return Outage(OutageCause.SHORTAGE, ids, total, "Es gab zu wenig Strom im Netz.", "Kraftwerk oder Speicher bauen, oder Dach-PV fördern (Politik).",
            fixes = supplyFixes(state, region, total))
    }

    /** Anlagen, die auch ohne Wind und Sonne liefern, passend zur Lücke. */
    private fun supplyFixes(state: GameState, region: Set<String>, missingKw: Int): List<Fix> {
        val sub = state.stations.firstOrNull { it.kind == StationKind.SUBSTATION && GameEngine.bus(it.id, Voltage.MV) in region } ?: return emptyList()
        return listOf(PlantType.GAS, PlantType.BIOGAS, PlantType.BATTERY).mapNotNull { type ->
            if (!GameEngine.unlocked(state, type) || GameEngine.bus(sub.id, Placement.voltage(type, sub.kind)) !in region) return@mapNotNull null
            val range = Ground.range(state, type, sub.id) ?: return@mapNotNull null
            val need = missingKw / GameEngine.avail(state.copy(renewFactor = 1.0), type)
            // Reicht der Platz vor Ort nicht für die Lücke, wäre der Vorschlag nur eine halbe Lösung.
            if (need > range.max && Ground.freeKw(state, type, sub.id) < Placement.plantRange(type, sub.kind)!!.max) return@mapNotNull null
            val size = (ceil(need / range.step).toInt() * range.step).coerceIn(range.min, range.max)
            Fix("${type.label} ${kw(size)}", BuildOrder.BuildPlant(type, sub.id, size))
        }
    }
}
