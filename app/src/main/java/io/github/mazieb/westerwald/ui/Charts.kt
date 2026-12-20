package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max

data class ChartLine(val values: List<Float>, val color: Color, val dashed: Boolean = false)

private val axisStyle = TextStyle(fontSize = 9.sp, color = Bp.TextDim, fontFamily = FontFamily.Monospace)

/** Einfaches Liniendiagramm mit gemeinsamer y-Achse ab 0. [xLabel] beschriftet den ersten und letzten Punkt. */
@Composable
fun LineChart(
    lines: List<ChartLine>,
    yLabel: (Float) -> String,
    xLabel: (Int) -> String,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.fillMaxWidth().height(140.dp)) {
        val n = lines.maxOfOrNull { it.values.size } ?: 0
        if (n < 2) return@Canvas
        val top = (lines.flatMap { it.values }.maxOrNull() ?: 1f) * 1.1f
        val left = 44.dp.toPx()
        val bottom = 16.dp.toPx()
        val w = size.width - left
        val h = size.height - bottom
        fun x(i: Int) = left + w * i / (n - 1)
        fun y(v: Float) = h - h * (v / top).coerceIn(0f, 1f)
        for (g in 0..3) {
            val v = top * g / 3
            drawLine(Bp.Grid, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            val t = measurer.measure(yLabel(v), axisStyle)
            drawText(t, topLeft = Offset(left - 4.dp.toPx() - t.size.width, y(v) - t.size.height / 2f))
        }
        for (line in lines) {
            val p = Path()
            line.values.forEachIndexed { i, v -> if (i == 0) p.moveTo(x(i), y(v)) else p.lineTo(x(i), y(v)) }
            drawPath(
                p, line.color,
                style = Stroke(2.dp.toPx(), pathEffect = if (line.dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null),
            )
        }
        val first = measurer.measure(xLabel(0), axisStyle)
        val last = measurer.measure(xLabel(n - 1), axisStyle)
        drawText(first, topLeft = Offset(left, h + 2.dp.toPx()))
        drawText(last, topLeft = Offset(size.width - last.size.width, h + 2.dp.toPx()))
    }
}

/** Balken pro Monat: links Einnahmen, rechts Ausgaben. */
@Composable
fun IncomeExpenseChart(income: List<Float>, expenses: List<Float>, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    Canvas(modifier.fillMaxWidth().height(120.dp)) {
        val n = max(income.size, expenses.size)
        if (n == 0) return@Canvas
        val top = (income + expenses).maxOrNull()?.takeIf { it > 0f }?.times(1.15f) ?: 1f
        val left = 36.dp.toPx()
        val h = size.height - 4.dp.toPx()
        val slot = (size.width - left) / n
        val bar = slot * 0.38f
        drawLine(Bp.GridMajor, Offset(left, h), Offset(size.width, h), 1f)
        val label = measurer.measure("%.1f".format(top), axisStyle)
        drawText(label, topLeft = Offset(left - 4.dp.toPx() - label.size.width, 0f))
        for (i in 0 until n) {
            val x0 = left + slot * i + slot * 0.08f
            val inc = income.getOrElse(i) { 0f }
            val exp = expenses.getOrElse(i) { 0f }
            drawRect(Bp.Ok, Offset(x0, h - h * inc / top), androidx.compose.ui.geometry.Size(bar, h * inc / top))
            drawRect(Bp.Bad, Offset(x0 + bar + 1.dp.toPx(), h - h * exp / top), androidx.compose.ui.geometry.Size(bar, h * exp / top))
        }
    }
}
