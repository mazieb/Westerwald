package org.example.starter.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.example.starter.game.BuildOrder
import org.example.starter.game.GameState
import org.example.starter.game.MonthReport
import org.example.starter.game.Plant
import org.example.starter.game.PlantType
import org.example.starter.game.Town

private val Red = Color(0xFFD64545)
private val Yellow = Color(0xFFE8B931)
private val Green = Color(0xFF3DA35D)
private val Orange = Color(0xFFE67E22)

fun moodColor(mood: Double): Color =
    if (mood < 50) lerp(Red, Yellow, (mood / 50).toFloat().coerceIn(0f, 1f))
    else lerp(Yellow, Green, ((mood - 50) / 50).toFloat().coerceIn(0f, 1f))

fun utilizationColor(util: Double): Color = when {
    util >= 0.999 -> Red
    util >= 0.7 -> Orange
    else -> Green
}

fun plantColor(type: PlantType): Color = when (type) {
    PlantType.COAL -> Color(0xFF444444)
    PlantType.GAS -> Color(0xFFB0651E)
    PlantType.WIND -> Color(0xFF2E86C1)
    PlantType.SOLAR -> Color(0xFFD4AC0D)
}

/** Kartenansicht: Zoomen und Verschieben mit zwei Fingern, Antippen wählt Orte und Leitungen. */
@Composable
fun MapView(
    state: GameState,
    report: MonthReport?,
    selection: Selection?,
    onSelect: (Selection?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val bounds = remember(state.towns) { MapBounds.of(state.towns) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    val currentState by rememberUpdatedState(state)
    val currentSelect by rememberUpdatedState(onSelect)

    fun transform() = MapTransform(
        widthPx = size.width.toFloat(),
        heightPx = size.height.toFloat(),
        bounds = bounds,
        paddingPx = with(density) { 56.dp.toPx() },
        zoom = zoom,
        panX = panX,
        panY = panY,
    )

    fun townRadius(t: Town): Float = with(density) { (9 + sqrt(t.population.toFloat()) / 11f).dp.toPx() }

    val background = MaterialTheme.colorScheme.surfaceVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val neutralLine = MaterialTheme.colorScheme.outline
    val highlight = MaterialTheme.colorScheme.primary

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val t = transform()
                    val s = currentState
                    val touch = with(density) { 24.dp.toPx() }
                    val town = hitTown(s.towns, t, tap.x, tap.y) { maxOf(townRadius(it), touch) }
                    val line = if (town == null) hitLine(s.lines, s.towns, t, tap.x, tap.y, touch) else null
                    currentSelect(
                        when {
                            town != null -> Selection.OfTown(town.id)
                            line != null -> Selection.OfLine(line.id)
                            else -> null
                        },
                    )
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoomChange, _ ->
                    val next = transform().gesture(centroid.x, centroid.y, pan.x, pan.y, zoomChange)
                    zoom = next.zoom
                    panX = next.panX
                    panY = next.panY
                }
            },
    ) {
        drawRect(background)
        if (size.width == 0 || size.height == 0) return@Canvas
        val t = transform()
        val towns = state.towns.associateBy { it.id }

        // Leitungen
        for (line in state.lines) {
            val a = towns[line.from] ?: continue
            val b = towns[line.to] ?: continue
            val from = Offset(t.screenX(a.xKm), t.screenY(a.yKm))
            val to = Offset(t.screenX(b.xKm), t.screenY(b.yKm))
            val width = (2f + line.capacityMw / 25f).coerceAtMost(10f).dp.toPx()
            val out = line.outageMonthsLeft > 0
            val util = report?.lineUtilization?.get(line.id)
            val color = when {
                out -> Color.Gray
                util != null -> utilizationColor(util)
                else -> neutralLine
            }
            if (selection == Selection.OfLine(line.id)) {
                drawLine(highlight.copy(alpha = 0.35f), from, to, strokeWidth = width + 10.dp.toPx())
            }
            drawLine(
                color = color,
                start = from,
                end = to,
                strokeWidth = width,
                pathEffect = if (out) PathEffect.dashPathEffect(floatArrayOf(14f, 14f)) else null,
            )
        }
        // Leitungen im Bau
        for (project in state.projects) {
            val o = project.order as? BuildOrder.BuildLine ?: continue
            val a = towns[o.from] ?: continue
            val b = towns[o.to] ?: continue
            drawLine(
                color = highlight.copy(alpha = 0.7f),
                start = Offset(t.screenX(a.xKm), t.screenY(a.yKm)),
                end = Offset(t.screenX(b.xKm), t.screenY(b.yKm)),
                strokeWidth = 3.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 16f)),
            )
        }

        // Orte mit Kraftwerken
        val unserved = report?.towns?.filter { it.servedMw < it.demandMw }?.map { it.townId }?.toSet().orEmpty()
        for (town in state.towns) {
            val center = Offset(t.screenX(town.xKm), t.screenY(town.yKm))
            val r = townRadius(town)
            if (town.id in unserved) {
                drawCircle(Red, r + 7.dp.toPx(), center, style = Stroke(3.dp.toPx()))
            }
            drawCircle(moodColor(state.mood[town.id] ?: 0.0), r, center)
            drawCircle(
                color = if (selection == Selection.OfTown(town.id)) highlight else Color.Black.copy(alpha = 0.55f),
                radius = r,
                center = center,
                style = Stroke(if (selection == Selection.OfTown(town.id)) 4.dp.toPx() else 1.5f.dp.toPx()),
            )
            drawPlantMarkers(state, town, center, r)
            drawLabel(textMeasurer, town.name, center, r + 16.dp.toPx(), labelColor, background)
        }
    }
}

private fun DrawScope.drawPlantMarkers(state: GameState, town: Town, center: Offset, townRadius: Float) {
    val existing = state.plants.filter { it.townId == town.id }
    val building = state.projects.mapNotNull { (it.order as? BuildOrder.BuildPlant)?.takeIf { o -> o.townId == town.id } }
    val total = existing.size + building.size
    if (total == 0) return
    val ringRadius = townRadius + 14.dp.toPx()
    val half = 5.dp.toPx()
    fun position(i: Int): Offset {
        val angle = (-90.0 + i * 360.0 / maxOf(total, 6)) * PI / 180.0
        return Offset(center.x + (ringRadius * cos(angle)).toFloat(), center.y + (ringRadius * sin(angle)).toFloat())
    }
    existing.forEachIndexed { i, p -> drawPlant(p, position(i), half) }
    building.forEachIndexed { j, o ->
        val pos = position(existing.size + j)
        drawRect(plantColor(o.type), Offset(pos.x - half, pos.y - half), Size(2 * half, 2 * half), style = Stroke(2.dp.toPx()))
    }
}

private fun DrawScope.drawPlant(p: Plant, pos: Offset, half: Float) {
    val color = if (p.outageMonthsLeft > 0) Color.Gray else plantColor(p.type)
    drawRect(color, Offset(pos.x - half, pos.y - half), Size(2 * half, 2 * half))
    if (p.outageMonthsLeft > 0) {
        val w = 1.5f.dp.toPx()
        drawLine(Red, Offset(pos.x - half, pos.y - half), Offset(pos.x + half, pos.y + half), w)
        drawLine(Red, Offset(pos.x - half, pos.y + half), Offset(pos.x + half, pos.y - half), w)
    }
}

private fun DrawScope.drawLabel(measurer: TextMeasurer, text: String, center: Offset, below: Float, color: Color, background: Color) {
    val layout = measurer.measure(text, TextStyle(fontSize = 12.sp, color = color))
    val topLeft = Offset(center.x - layout.size.width / 2f, center.y + below)
    val pad = 2.dp.toPx()
    drawRoundRect(
        color = background.copy(alpha = 0.8f),
        topLeft = Offset(topLeft.x - pad, topLeft.y - pad / 2),
        size = Size(layout.size.width + 2 * pad, layout.size.height + pad),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx()),
    )
    drawText(layout, topLeft = topLeft)
}
