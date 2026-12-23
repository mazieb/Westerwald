package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.mazieb.westerwald.game.Profiles
import io.github.mazieb.westerwald.game.StationKind as SK
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mazieb.westerwald.game.Bottleneck
import io.github.mazieb.westerwald.game.BottleneckKind
import io.github.mazieb.westerwald.game.Bottlenecks
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.Fix
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Line
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.Outage
import io.github.mazieb.westerwald.game.Outages
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.Station
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.Tech
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Ein-Tipp-Knopf für einen Lösungsvorschlag mit Kosten und Bauzeit. */
@Composable
fun FixButton(state: GameState, fix: Fix, onPlace: (BuildOrder) -> RejectReason?, modifier: Modifier = Modifier) {
    val cost = GameEngine.orderCost(state, fix.order) ?: return
    val months = GameEngine.buildMonths(state, fix.order) ?: 0
    val running = state.projects.any { it.order == fix.order }
    val affordable = cost <= state.budgetMio
    Button(
        onClick = { onPlace(fix.order) },
        enabled = !running && affordable,
        modifier = modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = Bp.Accent, contentColor = Color(0xFF00212F)),
    ) {
        Text(
            when {
                running -> "${fix.label}: wird gebaut …"
                !affordable -> "${fix.label}: Geld fehlt (${Texts.mio(cost)})"
                else -> "${fix.label} · ${Texts.mio(cost)} · $months Mon."
            },
            maxLines = 2, style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** Zwei einfache Knöpfe zum Verstärken einer Leitung statt Stationen und Regler. */
@Composable
fun LineUpgradeButtons(state: GameState, line: Line, onPlace: (BuildOrder) -> RejectReason?) {
    Bottlenecks.lineFixes(state, line).forEach { FixButton(state, it, onPlace) }
}

private fun severityColor(b: Bottleneck): Color = when {
    b.broken -> Bp.Disabled
    (b.util ?: 0.0) >= 0.999 -> Bp.Bad
    (b.util ?: 0.0) >= Bottlenecks.WATCH_LEVEL -> Bp.Warn
    else -> Bp.Ok
}

/** Schaltplan: alle Stationen und Leitungen auf einen Blick, rot ist voll, gelb ist knapp. */
@Composable
fun GridSchematic(state: GameState, report: MonthReport?, onSelectStation: (String) -> Unit, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val lineUtil = report?.lineUtilization.orEmpty()
    val trafoUtil = report?.transformerUtilization.orEmpty()
    val dark = report?.stations?.filter { it.servedKw < it.demandKw }?.map { it.stationId }?.toSet().orEmpty()
    val core = state.stations.filter { it.kind != StationKind.INFEED }
    val minX = core.minOf { it.x }
    val maxX = core.maxOf { it.x }
    val minY = core.minOf { it.y }
    val maxY = core.maxOf { it.y }
    Canvas(
        modifier
            .fillMaxWidth()
            .height(230.dp)
            .background(Bp.Background, RoundedCornerShape(8.dp))
            .pointerInput(state.stations) {
                detectTapGestures { tap ->
                    val pad = 22 * density
                    fun px(x: Double) = (pad + (x - minX) / (maxX - minX).coerceAtLeast(1.0) * (size.width - 2 * pad)).toFloat()
                    fun py(y: Double) = (size.height - pad - (y - minY) / (maxY - minY).coerceAtLeast(1.0) * (size.height - 2 * pad)).toFloat()
                    val hit = core.minByOrNull { hypot(px(it.x) - tap.x, py(it.y) - tap.y) }
                    if (hit != null && hypot(px(hit.x) - tap.x, py(hit.y) - tap.y) < 30 * density) onSelectStation(hit.id)
                }
            },
    ) {
        val pad = 22 * density
        fun px(x: Double) = (pad + (x - minX) / (maxX - minX).coerceAtLeast(1.0) * (size.width - 2 * pad)).toFloat()
        fun py(y: Double) = (size.height - pad - (y - minY) / (maxY - minY).coerceAtLeast(1.0) * (size.height - 2 * pad)).toFloat()
        fun pos(st: Station): Offset =
            if (st.kind == StationKind.INFEED) Offset(8 * density, size.height / 2) else Offset(px(st.x), py(st.y))
        val maxCap = state.lines.maxOfOrNull { it.capacityKw }?.coerceAtLeast(1) ?: 1
        val byId = state.stations.associateBy { it.id }
        for (l in state.lines) {
            val a = byId[l.from] ?: continue
            val b = byId[l.to] ?: continue
            val u = lineUtil[l.id]
            val out = l.outageMonthsLeft > 0
            val color = when {
                out -> Bp.Disabled
                u == null -> voltageColor(l.voltage)
                u >= 0.999 -> Bp.Bad
                u >= 0.7 -> Bp.Warn
                else -> Bp.Ok.copy(alpha = 0.8f)
            }
            drawLine(
                color, pos(a), pos(b), (1.5f + 4.5f * l.capacityKw / maxCap) * density,
                pathEffect = if (out) PathEffect.dashPathEffect(floatArrayOf(8f * density, 6f * density)) else null,
            )
        }
        for (st in state.stations) {
            val c = pos(st)
            val u = trafoUtil[st.id]
            val color = when {
                st.outageMonthsLeft > 0 -> Bp.Disabled
                u == null -> Bp.TextDim
                u >= 0.999 -> Bp.Bad
                u >= 0.7 -> Bp.Warn
                else -> Bp.Ok
            }
            val r = (if (st.kind == StationKind.SECONDARY) 7f else 10f) * density
            if (st.kind == StationKind.SECONDARY) drawCircle(color, r, c) else drawRect(color, Offset(c.x - r, c.y - r), Size(2 * r, 2 * r))
            if (st.id in dark) drawCircle(Bp.Bad, r + 4 * density, c, style = Stroke(2.5f * density))
            val label = when (st.kind) {
                StationKind.SECONDARY -> st.id.removePrefix("ons")
                StationKind.SUBSTATION -> "UW"
                StationKind.INFEED -> "Netz"
            }
            val t = measurer.measure(label, TextStyle(fontSize = 9.sp, color = Color(0xFF0A141D), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold))
            if (st.kind == StationKind.SECONDARY || st.kind == StationKind.SUBSTATION) {
                drawText(t, topLeft = Offset(c.x - t.size.width / 2f, c.y - t.size.height / 2f))
            } else {
                val tt = measurer.measure(label, TextStyle(fontSize = 9.sp, color = Bp.Text, fontFamily = FontFamily.Monospace))
                drawText(tt, topLeft = Offset(c.x - tt.size.width / 2f, c.y + r + 2 * density))
            }
        }
    }
}

/** Stromausfall im letzten Monat: wer betroffen war, warum, und was hilft. */
@Composable
private fun OutageCard(state: GameState, o: Outage, onPlace: (BuildOrder) -> RejectReason?, onShow: (Selection) -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(8.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("Stromausfall im letzten Monat: ${Texts.power(o.missingKw)} fehlten", style = MaterialTheme.typography.titleSmall, color = Bp.Bad)
        Text(o.reason, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
        Text(o.advice, style = MaterialTheme.typography.bodySmall)
        val names = o.stationIds.mapNotNull { state.station(it)?.name }
        Text(
            if (names.isEmpty()) "Betroffen: das Umland am Umspannwerk."
            else "Betroffen: " + names.take(4).joinToString(", ") + (if (names.size > 4) " und ${names.size - 4} weitere" else "") + ".",
            style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
        )
        o.fixes.forEach { FixButton(state, it, onPlace) }
        val target = o.lineId?.let { Selection.OfLine(it) } ?: (o.causeStationId ?: o.stationIds.firstOrNull())?.let { Selection.OfStation(it) }
        if (target != null) TextButton(onClick = { onShow(target) }) { Text("Auf der Karte zeigen") }
    }
}

@Composable
fun BottleneckMenu(
    state: GameState,
    report: MonthReport?,
    onPlace: (BuildOrder) -> RejectReason?,
    onShow: (Selection) -> Unit,
) {
    val list = remember(state, report) { Bottlenecks.analyze(state, report) }
    val outages = remember(state, report) { Outages.analyze(state, report) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        outages.forEach { OutageCard(state, it, onPlace, onShow) }
        Text(
            "Der Schaltplan zeigt das ganze Netz. Rot ist voll, gelb knapp, grün frei, ein roter Ring heißt Stromausfall. Dicke Linien sind starke Leitungen. Tippe auf eine Station, um sie auf der Karte zu sehen.",
            style = MaterialTheme.typography.bodySmall, color = Bp.TextDim,
        )
        val critical = remember(list) { list.filter { !it.broken && ((it.util ?: 0.0) >= 0.9 || it.forecastMonth != null) } }
        val picks = critical.mapNotNull { b -> b.fixes.firstOrNull { it.order is BuildOrder.UpgradeLine || it.order is BuildOrder.UpgradeTransformer } }
            .filter { f -> state.projects.none { it.order == f.order || (it.order as? BuildOrder.UpgradeLine)?.lineId == (f.order as? BuildOrder.UpgradeLine)?.lineId && f.order is BuildOrder.UpgradeLine ||
                (it.order as? BuildOrder.UpgradeTransformer)?.stationId == (f.order as? BuildOrder.UpgradeTransformer)?.stationId && f.order is BuildOrder.UpgradeTransformer } }
        if (picks.isNotEmpty()) {
            val total = picks.sumOf { GameEngine.orderCost(state, it.order) ?: 0.0 }
            Button(
                onClick = { picks.forEach { onPlace(it.order) } },
                enabled = total <= state.budgetMio,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Alle kritischen Engpässe ausbauen (${picks.size}, ${Texts.mio(total)})", maxLines = 2) }
        }
        GridSchematic(state, report, onSelectStation = { onShow(Selection.OfStation(it)) })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(Bp.Ok to "frei", Bp.Warn to "knapp", Bp.Bad to "voll", Bp.Disabled to "defekt").forEach { (c, t) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    androidx.compose.foundation.layout.Box(Modifier.size(8.dp).background(c, RoundedCornerShape(4.dp)))
                    Text(t, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                }
            }
        }
        TimePanel(state, defaultScope = list.firstOrNull { it.kind == BottleneckKind.TRAFO && state.station(it.stationId ?: "")?.kind == SK.SECONDARY }?.stationId)
        Text(
            if (list.isEmpty() && outages.isNotEmpty()) "Leitungen und Trafos haben genug Platz. Die Ursache des Stromausfalls steht oben."
            else if (list.isEmpty()) "Keine Flaschenhälse. Plane trotzdem voraus: der Bedarf wächst."
            else "${list.size} Flaschenhälse, der schlimmste zuerst:",
            style = MaterialTheme.typography.titleSmall,
            color = if (list.isEmpty() && outages.isEmpty()) Bp.Ok else Bp.Warn,
        )
        list.forEach { b ->
            val color = severityColor(b)
            Column(
                Modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(8.dp)).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(b.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(
                        when {
                            b.broken -> "defekt"
                            b.util != null -> "${(b.util * 100).roundToInt()} %"
                            else -> ""
                        },
                        style = MaterialTheme.typography.labelMedium, color = color, fontWeight = FontWeight.Bold,
                    )
                }
                if (b.util != null) {
                    LinearProgressIndicator(
                        progress = { b.util.toFloat().coerceIn(0f, 1f) }, color = color, trackColor = Bp.Background,
                        modifier = Modifier.fillMaxWidth().height(6.dp),
                    )
                }
                val hint = when {
                    b.broken -> "Defekt: im Karten-Bereich antippen und reparieren."
                    b.kind == BottleneckKind.LINE -> "Die Leitung ist an der Grenze. Verstärken schafft Platz für mehr Strom."
                    b.forecastMonth != null && (b.util ?: 0.0) < 0.999 -> "Wird ab ${Texts.date(b.forecastMonth)} zu klein. Trafo, Batterie oder Dach-PV helfen."
                    else -> "Der Trafo ist an der Grenze. Größerer Trafo, Batterie (kappt Spitzen) oder Dach-PV (liefert vor Ort) entlasten ihn."
                }
                Text(hint, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                if (b.criticalMonths.isNotEmpty()) {
                    val h = b.criticalHour
                    Text(
                        "Wann es eng wird: ${Profiles.monthsText(b.criticalMonths, Texts.monthNames)}" +
                            (if (h != null) ", am schlimmsten gegen $h Uhr" else "") + ".",
                        style = MaterialTheme.typography.labelSmall, color = Bp.Warn,
                    )
                }
                b.fixes.forEach { FixButton(state, it, onPlace) }
                TextButton(onClick = {
                    onShow(b.lineId?.let { Selection.OfLine(it) } ?: Selection.OfStation(b.stationId!!))
                }) { Text("Auf der Karte zeigen") }
            }
        }
    }
}


internal data class Series(val values: List<Double>, val color: Color, val dashed: Boolean = false, val width: Float = 2f)

/** Verlauf mit Nulllinie (für Rückspeisung), Kapazitätslinie und Beschriftung der x-Achse. */
@Composable
internal fun ProfileChart(series: List<Series>, xLabel: (Int) -> String, labelEvery: Int, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 9.sp, color = Bp.TextDim, fontFamily = FontFamily.Monospace)
    Canvas(modifier.fillMaxWidth().height(170.dp)) {
        val n = series.maxOfOrNull { it.values.size } ?: 0
        if (n < 2) return@Canvas
        val all = series.flatMap { it.values }
        val top = max(all.max(), 1.0) * 1.1
        val bottomV = min(all.min(), 0.0) * 1.1
        val left = 46.dp.toPx()
        val bottom = 16.dp.toPx()
        val w = size.width - left
        val h = size.height - bottom
        fun x(i: Int) = left + w * i / (n - 1)
        fun y(v: Double) = (h - h * ((v - bottomV) / (top - bottomV))).toFloat()
        val marks = mutableListOf(0.0)
        for (v in listOf(top, bottomV, top / 2, bottomV / 2)) if (marks.all { kotlin.math.abs(y(it) - y(v)) > 14.dp.toPx() }) marks += v
        for (v in marks) {
            drawLine(if (v == 0.0) Bp.GridMajor else Bp.Grid, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            val t = measurer.measure(Texts.power(v.roundToInt()), style)
            drawText(t, topLeft = Offset(left - 4.dp.toPx() - t.size.width, y(v) - t.size.height / 2f))
        }
        for (s in series) {
            val p = Path()
            s.values.forEachIndexed { i, v -> if (i == 0) p.moveTo(x(i), y(v)) else p.lineTo(x(i), y(v)) }
            drawPath(p, s.color, style = Stroke(s.width.dp.toPx(), pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
        }
        for (i in 0 until n step labelEvery) {
            val t = measurer.measure(xLabel(i), style)
            drawText(t, topLeft = Offset((x(i) - t.size.width / 2f).coerceIn(left - 10f, size.width - t.size.width), h + 2.dp.toPx()))
        }
    }
}

internal val seasonChips = listOf("Winter" to 0, "Frühling" to 3, "Sommer" to 6, "Herbst" to 9)

/** Lastgänge einzelner Zonen gibt es erst, wenn dort Smart Meter messen. */
internal fun zonesMeasured(state: GameState) = state.has(Tech.SMART_METER)

/** Auswahl zwischen Gesamtnetz und einzelnen Ortsnetzen. */
@Composable
internal fun ScopeChips(state: GameState, scope: String?, onPick: (String?) -> Unit) {
    val measured = zonesMeasured(state)
    val stations = remember(state.stations) { state.stations.filter { it.kind == SK.SECONDARY } }
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = scope == null, onClick = { onPick(null) }, label = { Text("Gesamtnetz") })
        if (measured) stations.forEach { st ->
            FilterChip(selected = scope == st.id, onClick = { onPick(st.id) }, label = { Text(st.id.removePrefix("ons")) })
        }
    }
    if (!measured) Text(
        "Einzelne Zonen siehst du, sobald „${Tech.SMART_METER.label}“ erforscht ist (Menü Technik).",
        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
    )
}

/** Zeitliche Sicht: Tagesverlauf je Jahreszeit und Jahresverlauf für das Gesamtnetz oder eine Station. */
@Composable
fun TimePanel(state: GameState, defaultScope: String?) {
    var scope by remember { mutableStateOf(defaultScope.takeIf { zonesMeasured(state) }) }
    var yearMode by remember { mutableStateOf(false) }
    var moy by remember { mutableIntStateOf(0) }
    Column(
        Modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(8.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Zeitverlauf: wann wird es eng?", style = MaterialTheme.typography.titleSmall)
        ScopeChips(state, scope) { scope = it }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = !yearMode, onClick = { yearMode = false }, label = { Text("Tag") })
            FilterChip(selected = yearMode, onClick = { yearMode = true }, label = { Text("Jahr") })
        }
        val name = scope?.let { state.station(it)?.name } ?: "Gesamtnetz am Umspannwerk"
        if (!yearMode) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                seasonChips.forEach { (label, m) -> FilterChip(selected = moy == m, onClick = { moy = m }, label = { Text(label) }) }
            }
            val d = remember(state, scope, moy) { Profiles.day(state, scope, moy) }
            Text("$name · typischer Tag im ${seasonChips.first { it.second == moy }.first}", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
            ProfileChart(
                listOf(
                    Series(d.load, Bp.TextDim, dashed = true),
                    Series(d.solar, Pop.Sun),
                    Series(d.net, Bp.Accent, width = 3f),
                    Series(List(24) { d.capacityKw }, Bp.Bad, dashed = true),
                ),
                xLabel = { "$it h" }, labelEvery = 4,
            )
            ChartLegend()
            val peakPct = (d.peakUtil * 100).roundToInt()
            Text(
                "Spitze gegen ${d.peakHour} Uhr: ${Texts.power(d.peakNet.roundToInt())} = $peakPct % des Trafos.",
                style = MaterialTheme.typography.bodySmall,
                color = if (d.peakUtil > 1.0) Bp.Bad else if (d.peakUtil > 0.85) Bp.Warn else Bp.Ok,
            )
            if (d.minNet < -0.1 * d.capacityKw) Text("Mittags fließen ${Texts.power((-d.minNet).roundToInt())} Solarstrom zurück ins Netz.", style = MaterialTheme.typography.bodySmall, color = Pop.Sun)
            Text(dayAdvice(d), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
        } else {
            val y = remember(state, scope) { Profiles.season(state, scope) }
            Text("$name · Spitze und Minimum je Monat (unter 0 = Rückspeisung)", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
            ProfileChart(
                listOf(
                    Series(y.peakNet, Bp.Accent, width = 3f),
                    Series(y.minNet, Pop.Sun),
                    Series(List(12) { y.capacityKw }, Bp.Bad, dashed = true),
                ),
                xLabel = { Texts.monthNames[it] }, labelEvery = 2,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LegendDot(Bp.Accent, "Spitze"); LegendDot(Pop.Sun, "Minimum"); LegendDot(Bp.Bad, "Trafo")
            }
            val over = y.overloadMonths
            Text(
                if (over.isEmpty()) "Der Trafo reicht in allen Monaten." else "Zu klein im: ${Profiles.monthsText(over, Texts.monthNames)}, am schlimmsten ${Texts.monthNames[y.worstMonth]} gegen ${y.peakHour[y.worstMonth]} Uhr.",
                style = MaterialTheme.typography.bodySmall, color = if (over.isEmpty()) Bp.Ok else Bp.Bad,
            )
            val back = y.backflowMonths
            if (back.isNotEmpty()) Text("Rückspeisung im: ${Profiles.monthsText(back, Texts.monthNames)} (viel PV, wenig Verbrauch).", style = MaterialTheme.typography.bodySmall, color = Pop.Sun)
            Text(
                "Typisch: Im Winter ist es abends am engsten (Wärmepumpen, kaum Sonne). Im Sommer ist mittags Überschuss. Saisonspeicher und Wind helfen im Winter, Batterien am Tag.",
                style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
            )
        }
        Text("Veranschaulichung: skaliert auf die Spitzenlast, mit der das Spiel rechnet.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    }
}

private fun dayAdvice(d: io.github.mazieb.westerwald.game.DayProfile): String = when {
    d.peakUtil > 0.85 && d.peakHour in 16..22 -> "Abendspitze: Batterie oder Heimspeicher verschieben Strom vom Mittag in den Abend. PV hilft hier kaum."
    d.peakUtil > 0.85 -> "Tagesspitze: größerer Trafo oder Leitung verstärken. Dezentrale Erzeugung in der Nähe entlastet."
    d.minNet < -0.1 * d.capacityKw -> "Überschuss am Mittag: Batterie, Wallboxen und Speicher nutzen den Solarstrom."
    else -> "An diesem Tag reicht der Trafo."
}

@Composable
private fun ChartLegend() {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LegendDot(Bp.TextDim, "Last"); LegendDot(Pop.Sun, "Solar"); LegendDot(Bp.Accent, "Netto am Trafo"); LegendDot(Bp.Bad, "Trafo")
    }
}

@Composable
internal fun LegendDot(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        androidx.compose.foundation.layout.Box(Modifier.size(7.dp).background(color, RoundedCornerShape(4.dp)))
        Text(text, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    }
}
