package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Horizon
import io.github.mazieb.westerwald.game.LoadShift
import io.github.mazieb.westerwald.game.Profiles
import io.github.mazieb.westerwald.game.ShiftCurve
import kotlin.math.max
import kotlin.math.roundToInt

/** Farben der Verbraucher, geprüft auf Unterscheidbarkeit bei Farbfehlsichtigkeit auf dunklem Grund. */
private val HouseholdColor = Color(0xFF3987E5)
private val BusinessColor = Color(0xFFC98500)
private val CarColor = Color(0xFF9085E9)
private val HeatPumpColor = Color(0xFFD95926)

private data class Layer(val label: String, val color: Color, val values: List<Double>)

/** Auswertung der Lastgänge: wer verbraucht wann, und wie weit lässt sich Strom verschieben? */
@Composable
fun AnalysisMenu(state: GameState) {
    var scope by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ScopeChips(state, scope) { scope = it }
        LoadPanel(state, scope)
        ShiftPanel(state, scope)
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(8.dp)).padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp), content = content,
)

private fun scopeName(state: GameState, scope: String?) = scope?.let { state.station(it)?.name } ?: "Gesamtnetz"

/** Gestapelter Lastgang nach Verbrauchern, als Tag oder als Spitzen über das Jahr. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoadPanel(state: GameState, scope: String?) = Panel {
    var yearMode by remember { mutableStateOf(false) }
    var moy by remember { mutableIntStateOf(0) }
    var picked by remember(yearMode, moy, scope) { mutableStateOf<Int?>(null) }
    Text("Lastgang: wer verbraucht wann?", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        seasonChips.forEach { (label, m) ->
            FilterChip(selected = !yearMode && moy == m, onClick = { yearMode = false; moy = m }, label = { Text(label) })
        }
        FilterChip(selected = yearMode, onClick = { yearMode = true }, label = { Text("Jahr") })
    }
    val layers = remember(state, scope, yearMode, moy) {
        val d = if (yearMode) null else Profiles.day(state, scope, moy)
        // Im Jahr zählt je Monat die Stunde mit der höchsten Last.
        val months = if (yearMode) (0 until 12).map { m -> Profiles.day(state, scope, m).let { it to it.load.indices.maxBy { h -> it.load[h] } } } else emptyList()
        fun of(label: String, color: Color, f: (io.github.mazieb.westerwald.game.DayProfile) -> List<Double>) =
            Layer(label, color, d?.let(f) ?: months.map { (p, h) -> f(p)[h] })
        listOf(
            of("Haushalte", HouseholdColor) { it.households }, of(if (scope == null) "Gewerbe und Umland" else "Gewerbe", BusinessColor) { it.business },
            of("E-Autos", CarColor) { it.cars }, of("Wärmepumpen", HeatPumpColor) { it.heatPumps },
        )
    }
    val totals = layers.first().values.indices.map { i -> layers.sumOf { it.values[i] } }
    val at = (picked ?: totals.indices.maxBy { totals[it] }).coerceIn(totals.indices)
    val xLabel: (Int) -> String = { if (yearMode) Texts.monthNames[it] else "$it h" }
    Text(
        scopeName(state, scope) + if (yearMode) " · höchste Last je Monat" else " · typischer Tag im ${seasonChips.first { it.second == moy }.first}",
        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
    )
    StackChart(layers, totals, at, xLabel, if (yearMode) 2 else 4) { picked = it }
    Text(
        "${if (yearMode) Texts.monthNames[at] else "$at Uhr"}: ${Texts.power(totals[at].roundToInt())}" + if (picked == null) " (Spitze)" else "",
        style = MaterialTheme.typography.bodySmall,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        layers.forEach { LegendDot(it.color, "${it.label} ${Texts.power(it.values[at].roundToInt())}") }
    }
    Text("Tippe in das Diagramm, um andere Zeiten abzulesen.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
}

@Composable
private fun StackChart(layers: List<Layer>, totals: List<Double>, at: Int, xLabel: (Int) -> String, labelEvery: Int, onPick: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 9.sp, color = Bp.TextDim, fontFamily = FontFamily.Monospace)
    val n = totals.size
    Canvas(
        Modifier.fillMaxWidth().height(180.dp).pointerInput(n) {
            detectTapGestures { p ->
                val left = 46.dp.toPx()
                onPick(((p.x - left) / (size.width - left) * (n - 1)).roundToInt().coerceIn(0, n - 1))
            }
        },
    ) {
        val left = 46.dp.toPx()
        val h = size.height - 16.dp.toPx()
        val top = max(totals.max(), 1.0) * 1.1
        fun x(i: Int) = left + (size.width - left) * i / (n - 1)
        fun y(v: Double) = (h - h * v / top).toFloat()
        for (v in listOf(0.0, top / 2, top)) {
            drawLine(Bp.GridMajor, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            val t = measurer.measure(Texts.power(v.roundToInt()), style)
            drawText(t, topLeft = Offset(left - 4.dp.toPx() - t.size.width, (y(v) - t.size.height / 2f).coerceAtLeast(0f)))
        }
        var base = List(n) { 0.0 }
        for (l in layers) {
            val upper = base.zip(l.values) { a, b -> a + b }
            if (l.values.max() > 0) {
                val p = Path()
                upper.forEachIndexed { i, v -> if (i == 0) p.moveTo(x(i), y(v)) else p.lineTo(x(i), y(v)) }
                for (i in n - 1 downTo 0) p.lineTo(x(i), y(base[i]))
                p.close()
                drawPath(p, l.color)
                // Schmale Lücke in der Grundfarbe trennt die Flächen.
                val edge = Path()
                upper.forEachIndexed { i, v -> if (i == 0) edge.moveTo(x(i), y(v)) else edge.lineTo(x(i), y(v)) }
                drawPath(edge, Bp.SurfaceHigh, style = Stroke(1.5.dp.toPx()))
            }
            base = upper
        }
        drawLine(Bp.Text, Offset(x(at), 0f), Offset(x(at), h), 1.dp.toPx())
        for (i in 0 until n step labelEvery) {
            val t = measurer.measure(xLabel(i), style)
            drawText(t, topLeft = Offset((x(i) - t.size.width / 2f).coerceIn(left - 10f, size.width - t.size.width), h + 2.dp.toPx()))
        }
    }
}

/** Lastverschiebung auf drei Zeitskalen: Restbedarf vorher und nachher. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShiftPanel(state: GameState, scope: String?) = Panel {
    var horizon by remember { mutableStateOf(Horizon.SHORT) }
    Text("Lastverschiebung: wie weit kommst du?", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Horizon.entries.forEach { h -> FilterChip(selected = horizon == h, onClick = { horizon = h }, label = { Text(h.label) }) }
    }
    val c = remember(state, scope, horizon) { LoadShift.curve(state, scope, horizon) }
    Text("${scopeName(state, scope)} · ${horizon.span}", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    ProfileChart(
        listOf(Series(c.before, Bp.TextDim, dashed = true), Series(c.after, Bp.Accent, width = 3f)),
        xLabel = {
            when (horizon) {
                Horizon.SHORT -> "$it h"
                Horizon.MEDIUM -> "Tag ${it + 1}"
                Horizon.LONG -> Texts.monthNames[it]
            }
        },
        labelEvery = when (horizon) { Horizon.SHORT -> 4; Horizon.MEDIUM -> 3; Horizon.LONG -> 2 },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LegendDot(Bp.TextDim, "ohne Verschiebung")
        LegendDot(Bp.Accent, "mit Verschiebung")
    }
    val cut = c.peakBefore - c.peakAfter
    Text(
        if (c.movedKwh < 1) "Hier verschiebst du noch nichts."
        else "${Texts.energy(c.movedKwh)} verschoben, die Spitze sinkt um ${Texts.power(cut.roundToInt())}.",
        style = MaterialTheme.typography.bodySmall, color = if (c.movedKwh < 1) Bp.Warn else Bp.Ok,
    )
    c.parts.forEach { p ->
        Text("${p.label}: ${Texts.energy(p.movedKwh)}, bis ${Texts.power(p.powerKw.roundToInt())}", style = MaterialTheme.typography.labelSmall, color = Bp.Text)
    }
    Text(shiftAdvice(scope, c), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    Text("Restbedarf ist der Verbrauch minus Wind und Sonne. Unter null gibt es Überschuss. Beispielwetter zur Veranschaulichung.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
}

private fun shiftAdvice(scope: String?, c: ShiftCurve): String = when {
    c.peakBefore <= 0 -> "Wind und Sonne decken hier schon alles, es gibt nur Überschuss. Verschieben bringt nichts mehr."
    scope != null && c.horizon != Horizon.SHORT -> "In einer einzelnen Zone stehen nur Heimspeicher. Speicher für Tage und Monate stehen am Umspannwerk, sieh dir dafür das Gesamtnetz an."
    c.horizon == Horizon.SHORT -> "Über Stunden helfen dynamische Tarife, Heimspeicher, Auto-Akkus und Batterien."
    c.horizon == Horizon.MEDIUM -> "Über Tage zählt der Vorrat, nicht die Leistung: Pumpspeicher, Redox-Flow, Flüssigluft, Carnot-Batterie oder Eisen-Luft-Akkus."
    c.surplusSteps == 0 -> "Für den Winter speichern geht nur mit Überschuss. Dafür fehlen noch Wind und Sonne."
    else -> "In ${c.surplusSteps} Monaten gibt es Überschuss. Ein Saisonspeicher macht daraus Wasserstoff für den Winter, rund zwei Drittel gehen dabei verloren."
}
