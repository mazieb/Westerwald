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
import androidx.compose.foundation.rememberScrollState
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
import io.github.mazieb.westerwald.game.Quality
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.Station
import io.github.mazieb.westerwald.game.StationKind
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Ein-Tipp-Knopf für einen Lösungsvorschlag mit Kosten und Bauzeit. */
@Composable
fun FixButton(state: GameState, fix: Fix, onPlace: (BuildOrder, Quality) -> RejectReason?, modifier: Modifier = Modifier) {
    val cost = GameEngine.orderCost(state, fix.order) ?: return
    val months = GameEngine.buildMonths(state, fix.order, Quality.SOLID) ?: 0
    val running = state.projects.any { it.order == fix.order }
    val affordable = cost <= state.budgetMio
    Button(
        onClick = { onPlace(fix.order, Quality.SOLID) },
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
fun LineUpgradeButtons(state: GameState, line: Line, onPlace: (BuildOrder, Quality) -> RejectReason?) {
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

@Composable
fun BottleneckMenu(
    state: GameState,
    report: MonthReport?,
    onPlace: (BuildOrder, Quality) -> RejectReason?,
    onShow: (Selection) -> Unit,
) {
    val list = remember(state, report) { Bottlenecks.analyze(state, report) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Der Schaltplan zeigt das ganze Netz. Rot ist voll, gelb knapp, grün frei. Dicke Linien sind starke Leitungen. Tippe auf eine Station, um sie auf der Karte zu sehen.",
            style = MaterialTheme.typography.bodySmall, color = Bp.TextDim,
        )
        GridSchematic(state, report, onSelectStation = { onShow(Selection.OfStation(it)) })
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(Bp.Ok to "frei", Bp.Warn to "knapp", Bp.Bad to "voll", Bp.Disabled to "defekt").forEach { (c, t) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    androidx.compose.foundation.layout.Box(Modifier.size(8.dp).background(c, RoundedCornerShape(4.dp)))
                    Text(t, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                }
            }
        }
        Text(
            if (list.isEmpty()) "Keine Flaschenhälse. Plane trotzdem voraus: der Bedarf wächst."
            else "${list.size} Flaschenhälse, der schlimmste zuerst:",
            style = MaterialTheme.typography.titleSmall,
            color = if (list.isEmpty()) Bp.Ok else Bp.Warn,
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
                b.fixes.forEach { FixButton(state, it, onPlace) }
                TextButton(onClick = {
                    onShow(b.lineId?.let { Selection.OfLine(it) } ?: Selection.OfStation(b.stationId!!))
                }) { Text("Auf der Karte zeigen") }
            }
        }
    }
}

