package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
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
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.BuildingType
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.LanduseKind
import io.github.mazieb.westerwald.game.LayerGrid
import io.github.mazieb.westerwald.game.Line
import io.github.mazieb.westerwald.game.MapLayer
import io.github.mazieb.westerwald.game.MapLayers
import io.github.mazieb.westerwald.game.MapData
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.Station
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.NewsIcon
import io.github.mazieb.westerwald.game.SettlementKind
import io.github.mazieb.westerwald.game.Voltage

/** Ab welchem Maßstab (Meter pro dp) welche Ebene sichtbar wird. Kleinere Zahl heißt näher dran. */
object MapLod {
    const val MV_VISIBLE = 14f
    const val STREETS_MINOR = 10f
    const val BUILDINGS_VISIBLE = 4.5f
    const val PATHS = 4f
    const val LV_LINKS = 3f
    const val ROOFTOP_PLANTS = 10f
    const val MIN_M_PER_DP = 0.4f
    const val MAX_M_PER_DP = 40f
}

fun moodColor(mood: Double): Color =
    if (mood < 50) lerp(Bp.Bad, Bp.Warn, (mood / 50).toFloat().coerceIn(0f, 1f))
    else lerp(Bp.Warn, Bp.Ok, ((mood - 50) / 50).toFloat().coerceIn(0f, 1f))

fun utilizationColor(util: Double): Color = when {
    util >= 0.999 -> Bp.Bad
    util >= 0.7 -> Bp.Warn
    else -> Bp.Ok
}

fun voltageColor(v: Voltage): Color = when (v) {
    Voltage.HV -> Bp.Hv
    Voltage.MV -> Bp.Mv
    Voltage.LV -> Bp.Lv
}

fun plantColor(type: PlantType): Color = when (type) {
    PlantType.COAL -> Color(0xFF9AA5AE)
    PlantType.GAS -> Color(0xFFFF9A3C)
    PlantType.WIND -> Color(0xFF5DB8FF)
    PlantType.OFFSHORE -> Color(0xFF2FA4C7)
    PlantType.SOLAR -> Color(0xFFFFD84D)
    PlantType.BATTERY -> Color(0xFF69F0AE)
    PlantType.SEASONAL -> Color(0xFFE040FB)
    PlantType.PUMPED -> Color(0xFF80D8FF)
    PlantType.FLOW -> Color(0xFF1DE9B6)
    PlantType.LIQUID_AIR -> Color(0xFFB2EBF2)
    PlantType.CARNOT -> Color(0xFFFF7043)
    PlantType.HYDRO -> Color(0xFF2979FF)
    PlantType.BIOGAS -> Color(0xFF8BC34A)
    PlantType.GEOTHERMAL -> Color(0xFFFF5252)
    PlantType.SMR -> Color(0xFFB388FF)
    PlantType.FUSION -> Color(0xFFFF80AB)
}

/** Farbstufen einer Kartenebene: ein Farbton, von dunkel (wenig) nach hell (viel). */
fun layerColor(layer: MapLayer, step: Int): Color {
    val hue = when (layer) {
        MapLayer.PV -> Color(0xFFFFD84D)
        MapLayer.HEAT_PUMP -> Color(0xFFFF9A6B)
        MapLayer.CARS -> Color(0xFFC3B8FF)
        MapLayer.HOME_STORAGE -> Color(0xFF69F0AE)
        MapLayer.ENERGY -> Color(0xFF7FD6FF)
    }
    return lerp(Bp.SurfaceHigh, hue, listOf(0.28f, 0.45f, 0.62f, 0.8f, 1f)[step.coerceIn(0, 4)])
}

private fun buildingColor(type: BuildingType): Color = when (type) {
    BuildingType.HOUSE -> Color(0xFF6C8CA8)
    BuildingType.APARTMENTS -> Color(0xFF8DB4D4)
    BuildingType.COMMERCIAL -> Color(0xFFE3B341)
    BuildingType.INDUSTRIAL -> Color(0xFFE07B53)
    BuildingType.FARM -> Color(0xFF93B56A)
    BuildingType.OTHER -> Color(0xFF3B5062)
}

private fun landuseColor(kind: LanduseKind): Color = when (kind) {
    LanduseKind.RESIDENTIAL -> Color(0xFF16283A)
    LanduseKind.COMMERCIAL -> Color(0xFF2A2A1A)
    LanduseKind.INDUSTRIAL -> Color(0xFF2E1E1C)
    LanduseKind.FARM -> Color(0xFF14231C)
    LanduseKind.GREEN -> Color(0xFF0F2519)
    LanduseKind.OTHER -> Color(0xFF111F2C)
}

/** Vorgegebener Startausschnitt der Karte (Mittelpunkt in Metern und Maßstab in Metern pro dp). */
data class MapFocus(val x: Double, val y: Double, val metersPerDp: Float, val nonce: Int = 0)

/** Ist die Leitung bei diesem Maßstab sichtbar und antippbar? */
private fun lineVisible(line: Line, mPerDp: Float) = line.voltage == Voltage.HV || mPerDp <= MapLod.MV_VISIBLE

/**
 * Kartenansicht mit Detailstufen nach Spannungsebene: weit weg nur 110 kV und Kraftwerke,
 * in der Mitte 20 kV mit Ortsnetzstationen, ganz nah Straßen, Häuser und 0,4 kV Hausanschlüsse.
 * Zoomen und Verschieben mit zwei Fingern, Antippen wählt Stationen und Leitungen.
 */
@Composable
fun MapView(
    state: GameState,
    map: MapData,
    report: MonthReport?,
    selection: Selection?,
    onSelect: (Selection?) -> Unit,
    modifier: Modifier = Modifier,
    focus: MapFocus? = null,
    jumpTo: MapFocus? = null,
    /** Nur wenn die Karte sichtbar ist, laufen die Animationen. Das spart Akku. */
    animate: Boolean = true,
    layer: LayerGrid? = null,
    /** Landschaft von schräg oben statt Schaltplan. Braucht Geländedaten. */
    landscape: Boolean = false,
) {
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    var size by remember { mutableStateOf(IntSize.Zero) }
    val viewState = remember { mutableStateOf<MapTransform?>(null) }
    var view by viewState
    val scene = rememberWorldScene(state, map, landscape, density.density)
    val frame by rememberWorldFrame(scene, viewState)
    val tilt = if (scene != null) WORLD_TILT else 1f
    val relief = remember(map, scene != null) { if (scene != null) map.terrain?.let(::terrainRelief) else null }
    var seconds by remember { mutableFloatStateOf(0f) }
    // Beim Umschalten bleibt derselbe Ort in der Mitte.
    androidx.compose.runtime.LaunchedEffect(relief) {
        view = view?.let { t ->
            if (t.relief === relief) t
            else t.copy(centerY = t.centerY - (t.relief?.at(t.centerX, t.centerY) ?: 0f) / t.tilt, tilt = tilt, relief = relief).let { it.centeredOn(it.centerX, it.centerY) }
        }
    }

    // Die Animation läuft mit etwa 8 Bildern pro Sekunde statt mit 60 und pausiert, sobald ein Menü die Karte verdeckt
    // oder die App im Hintergrund ist. Die Karte komplett neu zu zeichnen ist der größte Stromverbraucher.
    var phase by remember { mutableFloatStateOf(0f) }
    var resumed by remember { mutableStateOf(true) }
    @Suppress("DEPRECATION")
    val lifecycle = androidx.compose.ui.platform.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        }
        resumed = lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    androidx.compose.runtime.LaunchedEffect(animate && resumed) {
        if (animate && resumed) {
            while (true) {
                val now = System.currentTimeMillis()
                phase = (now % 2400L) / 2400f
                seconds = (now % 3_600_000L) / 1000f
                kotlinx.coroutines.delay(125)
            }
        }
    }
    val currentState by rememberUpdatedState(scene?.shown ?: state)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentView by rememberUpdatedState(view)

    androidx.compose.runtime.LaunchedEffect(jumpTo) {
        val j = jumpTo
        val t = view
        if (j != null && t != null) {
            view = t.copy(pxPerM = density.density / j.metersPerDp).centeredOn(j.x, j.y)
        }
    }

    val minPx = density.density / MapLod.MAX_M_PER_DP
    val maxPx = density.density / MapLod.MIN_M_PER_DP

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged {
                size = it
                if (it.width > 0 && it.height > 0) {
                    val old = view
                    view = if (old == null && focus != null) {
                        MapTransform(it.width.toFloat(), it.height.toFloat(), focus.x, focus.y, density.density / focus.metersPerDp, tilt, relief).centeredOn(focus.x, focus.y)
                    } else if (old == null) {
                        MapTransform.fit(map.core, it.width.toFloat(), it.height.toFloat(), 16 * density.density).copy(tilt = tilt, relief = relief).let { t -> t.centeredOn(t.centerX, t.centerY) }
                    } else {
                        old.copy(widthPx = it.width.toFloat(), heightPx = it.height.toFloat())
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { tap ->
                    val t = currentView ?: return@detectTapGestures
                    val s = currentState
                    val mPerDp = t.metersPerDp(density.density)
                    val touch = 22 * density.density
                    val settlement = if (mPerDp <= SETTLEMENTS_VISIBLE) s.settlements.firstOrNull {
                        kotlin.math.hypot(t.screenX(it.x) - tap.x, t.screenY(it.x, it.y) - tap.y) <= touch * 0.7f
                    } else null
                    val plant = hitPlant(s.plants.filter { it.type != PlantType.SOLAR || mPerDp <= MapLod.ROOFTOP_PLANTS }, t, tap.x, tap.y, touch * 0.7f)
                    val stations = s.stations.filter { it.kind != StationKind.SECONDARY || mPerDp <= MapLod.MV_VISIBLE }
                    val station = plant?.let { p -> s.station(p.stationId) } ?: hitStation(stations, t, tap.x, tap.y, touch)
                    val line = if (station == null) hitLine(s.lines, t, tap.x, tap.y, touch * 0.8f) { lineVisible(it, mPerDp) } else null
                    currentSelect(
                        when {
                            settlement != null && station == null -> Selection.OfSettlement(settlement.id)
                            station != null -> Selection.OfStation(station.id)
                            line != null -> Selection.OfLine(line.id)
                            else -> null
                        },
                    )
                }
            }
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoomChange, _ ->
                    val t = currentView ?: return@detectTransformGestures
                    view = t.gesture(centroid.x, centroid.y, pan.x, pan.y, zoomChange, minPx, maxPx)
                }
            },
    ) {
        drawRect(if (scene != null) Color(0xFF8FBF5A) else Bp.Background)
        val t = view ?: return@Canvas
        if (size.width == 0 || size.height == 0) return@Canvas
        val dp = density.density
        val mPerDp = t.metersPerDp(dp)
        val minor = mPerDp <= MapLod.STREETS_MINOR
        val bld = mPerDp <= MapLod.BUILDINGS_VISIBLE
        @Suppress("NAME_SHADOWING")
        val state = scene?.shown ?: state
        val stationsById = state.stations.associateBy { it.id }

        if (scene != null) {
            frame?.let { drawWorld(it, t) }
            drawIntoCanvas { scene.live.animate(io.github.mazieb.westerwald.world.AndroidInk(it.nativeCanvas), t, seconds) }
        } else {
        drawGrid(t, dp)
        for (area in map.landuse) fillPolygon(area.xy, t, landuseColor(area.kind))

        // Backdrop: weitere 110-kV-Leitungen der Umgebung
        for (path in map.hvBackdrop) polyline(path, t, Bp.Hv.copy(alpha = 0.35f), 1.5f * dp, PathEffect.dashPathEffect(floatArrayOf(6f * dp, 5f * dp)))

        // Straßen und Bahn
        for (street in map.streets) {
            when (street.category) {
                0 -> polyline(street.xy, t, Bp.StreetMain, (1.2f + 2.2f / (1 + mPerDp / 4f)) * dp)
                1 -> if (minor) polyline(street.xy, t, Bp.Street, (0.8f + 1.6f / (1 + mPerDp / 3f)) * dp)
                2 -> if (mPerDp <= MapLod.PATHS) polyline(street.xy, t, Bp.Street.copy(alpha = 0.6f), 0.7f * dp)
                3 -> polyline(street.xy, t, Bp.Rail, 1.2f * dp, PathEffect.dashPathEffect(floatArrayOf(8f * dp, 5f * dp)))
            }
        }

        // Gebäude und Hausanschlüsse (0,4 kV)
        if (bld) {
            for (b in map.buildings) {
                val sx = t.screenX(b.x)
                val sy = t.screenY(b.x, b.y)
                if (sx < -40 || sy < -40 || sx > size.width + 40 || sy > size.height + 40) continue
                if (mPerDp <= MapLod.LV_LINKS && b.stationId != null && b.peakKw > 0) {
                    val st = stationsById[b.stationId]
                    if (st != null) {
                        drawLine(Bp.Lv.copy(alpha = 0.28f), Offset(sx, sy), Offset(t.screenX(st.x), t.screenY(st.x, st.y)), 0.8f * dp)
                    }
                }
                fillBuilding(b.x, b.y, b.width, b.height, b.angleDeg, t, buildingColor(b.type), dp)
            }
        }

        }

        // Kartenebene: ein Feld je Hektar
        layer?.let { g ->
            val side = MapLayers.CELL_M.toFloat() * t.pxPerM
            val gap = if (side > 8 * dp) 1f * dp else 0f
            for (cell in g.cells) {
                val x = t.screenX(cell.x)
                val y = t.screenY(cell.x + MapLayers.CELL_M / 2, cell.y) - side * t.tilt
                if (x > size.width || y > size.height || x + side < 0 || y + side < 0) continue
                drawRect(layerColor(g.layer, g.layer.step(cell.value)).copy(alpha = if (bld) 0.5f else 0.72f), Offset(x, y), Size(side - gap, side * t.tilt - gap))
            }
        }

        // Leitungen: erst 20 kV, dann 110 kV darüber
        val lineUtil = report?.lineUtilization.orEmpty()
        for (voltage in listOf(Voltage.MV, Voltage.HV)) {
            for (line in state.lines) {
                if (line.voltage != voltage || !lineVisible(line, mPerDp)) continue
                val out = line.outageMonthsLeft > 0
                val util = lineUtil[line.id]
                val base = voltageColor(line.voltage)
                val color = when {
                    out -> Bp.Disabled
                    util != null && util >= 0.999 -> Bp.Bad
                    util != null && util >= 0.7 -> Bp.Warn
                    else -> base
                }
                val width = (if (voltage == Voltage.HV) 3f else 2f) * dp
                if (selection == Selection.OfLine(line.id)) polyline(line.path, t, Bp.Accent.copy(alpha = 0.35f), width + 9 * dp)
                if (scene != null) polyline(line.path, t, Color(0xB0203038), width + 2.4f * dp)
                polyline(line.path, t, color, width, if (out) PathEffect.dashPathEffect(floatArrayOf(8f * dp, 6f * dp)) else null)
                if (!out && (util ?: 0.0) > 0.05) {
                    // Strom fließt: wandernde Lichtpunkte, bei hoher Last dichter
                    val gap = if ((util ?: 0.0) >= 0.7) 10f else 18f
                    polyline(line.path, t, Color.White.copy(alpha = 0.6f), width * 0.55f,
                        PathEffect.dashPathEffect(floatArrayOf(2f * dp, gap * dp), -phase * (gap + 2f) * dp))
                }
            }
        }
        // Leitungen im Bau
        for (project in state.projects) {
            val o = project.order as? BuildOrder.BuildLine ?: continue
            val a = stationsById[o.from] ?: continue
            val b = stationsById[o.to] ?: continue
            drawLine(
                Bp.Accent.copy(alpha = 0.85f),
                Offset(t.screenX(a.x), t.screenY(a.x, a.y)), Offset(t.screenX(b.x), t.screenY(b.x, b.y)),
                2.5f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * dp, 7f * dp)),
            )
        }

        drawSettlements(state, t, mPerDp, dp, phase, selection, stationsById, size.width, size.height, scene == null)

        // Stationen
        val unserved = report?.stations?.filter { it.servedKw < it.demandKw }?.map { it.stationId }?.toSet().orEmpty()
        val trafoUtil = report?.transformerUtilization.orEmpty()
        for (st in state.stations) {
            if (st.kind == StationKind.SECONDARY && mPerDp > MapLod.MV_VISIBLE) continue
            val c = Offset(t.screenX(st.x), t.screenY(st.x, st.y))
            if (c.x < -60 || c.y < -60 || c.x > size.width + 60 || c.y > size.height + 60) continue
            val selected = selection == Selection.OfStation(st.id)
            val outline = if (st.outageMonthsLeft > 0) Bp.Disabled else trafoUtil[st.id]?.let(::utilizationColor) ?: voltageColor(
                if (st.kind == StationKind.SECONDARY) Voltage.MV else Voltage.HV,
            )
            if (selected) drawCircle(Bp.Accent.copy(alpha = 0.3f), 17 * dp, c)
            if (st.id in unserved) {
                drawCircle(Bp.Bad, 13 * dp, c, style = Stroke(2f * dp))
                drawCircle(Bp.Bad.copy(alpha = (1f - phase) * 0.8f), (13 + 16 * phase) * dp, c, style = Stroke(2f * dp))
            }
            if ((trafoUtil[st.id] ?: 0.0) >= 0.999 && st.outageMonthsLeft == 0) {
                drawCircle(Bp.Warn.copy(alpha = (1f - phase) * 0.7f), (11 + 12 * phase) * dp, c, style = Stroke(1.6f * dp))
            }
            when (st.kind) {
                StationKind.INFEED -> {
                    val r = 10 * dp
                    val p = Path().apply {
                        moveTo(c.x, c.y - r); lineTo(c.x + r, c.y + r * 0.8f); lineTo(c.x - r, c.y + r * 0.8f); close()
                    }
                    drawPath(p, Bp.Background)
                    drawPath(p, outline, style = Stroke(2.2f * dp, join = StrokeJoin.Round))
                }
                StationKind.SUBSTATION -> {
                    val h = 9 * dp
                    drawRect(Bp.Background, Offset(c.x - h, c.y - h), Size(2 * h, 2 * h))
                    drawRect(outline, Offset(c.x - h, c.y - h), Size(2 * h, 2 * h), style = Stroke(2.4f * dp))
                    drawCircle(Bp.Hv, 3.2f * dp, Offset(c.x - 2.6f * dp, c.y), style = Stroke(1.4f * dp))
                    drawCircle(Bp.Mv, 3.2f * dp, Offset(c.x + 2.6f * dp, c.y), style = Stroke(1.4f * dp))
                }
                StationKind.SECONDARY -> {
                    val h = (if (scene != null) 4.6f else if (mPerDp < 6) 6f else 4.5f) * dp
                    if (scene != null) drawRect(Color(0xE0203038), Offset(c.x - h - 2 * dp, c.y - h - 2 * dp), Size(2 * h + 4 * dp, 2 * h + 4 * dp))
                    val mood = state.mood[st.id] ?: 70.0
                    drawRect(moodColor(mood).copy(alpha = 0.85f), Offset(c.x - h, c.y - h), Size(2 * h, 2 * h))
                    drawRect(outline, Offset(c.x - h, c.y - h), Size(2 * h, 2 * h), style = Stroke(1.8f * dp))
                }
            }
        }

        // Kraftwerke
        for (p in state.plants) {
            if (p.type == PlantType.SOLAR && state.station(p.stationId)?.kind == StationKind.SECONDARY && mPerDp > MapLod.ROOFTOP_PLANTS) continue
            val c = Offset(t.screenX(p.x), t.screenY(p.x, p.y))
            if (c.x < -60 || c.y < -60 || c.x > size.width + 60 || c.y > size.height + 60) continue
            if (scene != null) {
                if (stationsById[p.stationId]?.kind == StationKind.INFEED) continue
                // In der Landschaft steht das Kraftwerk selbst da. Nur ein Defekt braucht ein Zeichen.
                if (p.outageMonthsLeft > 0) {
                    val q = 9 * dp
                    drawCircle(Color(0xD0203038), q * 1.25f, c)
                    drawLine(Bp.Bad, Offset(c.x - q * 0.6f, c.y - q * 0.6f), Offset(c.x + q * 0.6f, c.y + q * 0.6f), 2.5f * dp)
                    drawLine(Bp.Bad, Offset(c.x - q * 0.6f, c.y + q * 0.6f), Offset(c.x + q * 0.6f, c.y - q * 0.6f), 2.5f * dp)
                }
                continue
            }
            val r = 8 * dp
            val down = p.outageMonthsLeft > 0
            val col = if (down) Bp.Disabled else plantColor(p.type)
            drawLine(Bp.TextDim.copy(alpha = 0.5f), c, stationsById[p.stationId]?.let { Offset(t.screenX(it.x), t.screenY(it.x, it.y)) } ?: c, 1f * dp)
            drawCircle(Bp.Background, r, c)
            drawCircle(col, r, c, style = Stroke(2f * dp))
            if (!down && p.type.isVariable) {
                drawGlyph(if (p.type.isWind) NewsIcon.WIND else NewsIcon.SUN, c, r * 1.5f, col, phase)
            } else {
                val letter = textMeasurer.measure(p.type.letter, TextStyle(fontSize = 10.sp, color = col, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
                drawText(letter, topLeft = Offset(c.x - letter.size.width / 2f, c.y - letter.size.height / 2f))
            }
            if (down) {
                drawLine(Bp.Bad, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), 1.5f * dp)
                drawLine(Bp.Bad, Offset(c.x - r, c.y + r), Offset(c.x + r, c.y - r), 1.5f * dp)
            }
        }
        // Kraftwerke im Bau: gestrichelter Kreis an der Station
        for (project in state.projects) {
            val o = project.order as? BuildOrder.BuildPlant ?: continue
            val st = stationsById[o.stationId] ?: continue
            drawCircle(plantColor(o.type), 13 * dp, Offset(t.screenX(st.x), t.screenY(st.x, st.y)), style = Stroke(1.6f * dp, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3f * dp, 4f * dp))))
        }

        // Beschriftungen
        for (st in state.stations) {
            val show = when (st.kind) {
                StationKind.INFEED, StationKind.SUBSTATION -> true
                StationKind.SECONDARY -> mPerDp <= if (scene != null) 2.8f else 7f
            }
            if (!show) continue
            val short = st.name.removePrefix("ONS ")
            drawLabel(textMeasurer, short, Offset(t.screenX(st.x), t.screenY(st.x, st.y)), 13 * dp, Bp.Text)
        }
        for (p in state.plants.filter { it.name != null || (scene != null && mPerDp <= 9) }) {
            drawLabel(textMeasurer, p.name ?: p.type.label, Offset(t.screenX(p.x), t.screenY(p.x, p.y)), 12 * dp, Bp.TextDim)
        }

        if (scene != null && frame == null) drawLabel(textMeasurer, "Die Landschaft wird gemalt …", Offset(size.width / 2f, size.height / 2f), 0f, Bp.Text)
        drawOverlay(textMeasurer, t, mPerDp, dp, map.attribution.substringBefore(" Ortsnetzstationen") + if (scene != null) " Höhen: SRTM, EU-DEM." else "", scene != null)
    }
}

private const val SETTLEMENTS_VISIBLE = 30f

/** Neue Wohngebiete, Gewerbe und Industrie mit Fußabdruck, Symbol, Anschlusslinie und Glühen für Neues. */
private fun DrawScope.drawSettlements(
    state: GameState, t: MapTransform, mPerDp: Float, dp: Float, phase: Float, selection: Selection?,
    stationsById: Map<String, Station>, width: Int, height: Int, footprint: Boolean,
) {
    if (mPerDp > SETTLEMENTS_VISIBLE) return
    for (s in state.settlements) {
        val c = Offset(t.screenX(s.x), t.screenY(s.x, s.y))
        if (c.x < -80 || c.y < -80 || c.x > width + 80 || c.y > height + 80) continue
        val col = Pop.of(s.kind)
        val isNew = state.month - s.monthBuilt <= 2
        stationsById[s.stationId]?.let {
            drawLine(col.copy(alpha = 0.4f), c, Offset(t.screenX(it.x), t.screenY(it.x, it.y)), 1.2f * dp,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f * dp, 5f * dp)))
        }
        if (footprint && mPerDp <= 8f) {
            val (wm, hm) = when (s.kind) {
                SettlementKind.HOUSING -> 46f to 32f
                SettlementKind.COMMERCE -> 30f to 20f
                SettlementKind.INDUSTRY -> 52f to 36f
            }
            val w = wm * t.pxPerM
            val h = hm * t.pxPerM
            drawRect(col.copy(alpha = 0.18f), Offset(c.x - w / 2, c.y - h / 2), Size(w, h))
            drawRect(col.copy(alpha = 0.8f), Offset(c.x - w / 2, c.y - h / 2), Size(w, h), style = Stroke(1.2f * dp))
            when (s.kind) {
                SettlementKind.HOUSING -> for (i in 0 until 3) for (j in 0 until 2) {
                    val bw = w / 5.2f
                    val bh = h / 3.4f
                    drawRect(col.copy(alpha = 0.85f), Offset(c.x - w / 2 + w * (0.12f + i * 0.3f), c.y - h / 2 + h * (0.12f + j * 0.45f)), Size(bw, bh))
                }
                SettlementKind.COMMERCE -> drawRect(col.copy(alpha = 0.7f), Offset(c.x - w * 0.35f, c.y - h * 0.3f), Size(w * 0.7f, h * 0.6f))
                SettlementKind.INDUSTRY -> {
                    drawRect(col.copy(alpha = 0.7f), Offset(c.x - w * 0.4f, c.y - h * 0.15f), Size(w * 0.8f, h * 0.5f))
                    drawRect(col, Offset(c.x + w * 0.2f, c.y - h * 0.45f), Size(w * 0.1f, h * 0.35f))
                    for (k in 0 until 3) {
                        val f = (phase + k / 3f) % 1f
                        drawCircle(Color.White.copy(alpha = (1f - f) * 0.45f), (2f + 4f * f) * dp,
                            Offset(c.x + w * 0.25f + 3f * f * dp, c.y - h * 0.45f - f * 22f * dp))
                    }
                }
            }
        }
        val r = (if (footprint) 10f else 7.5f) * dp
        if (isNew) {
            drawCircle(col.copy(alpha = (1f - phase) * 0.85f), r + (4f + 16f * phase) * dp, c, style = Stroke(2.2f * dp))
            drawCircle(col.copy(alpha = 0.25f), r + 5 * dp, c)
        }
        if (selection == Selection.OfSettlement(s.id)) drawCircle(Bp.Accent.copy(alpha = 0.35f), r + 7 * dp, c)
        drawCircle(Bp.Background, r, c)
        drawCircle(col, r, c, style = Stroke(2f * dp))
        drawGlyph(Pop.glyph(s.kind), c, r * 1.35f, col)
        if (isNew) drawGlyph(NewsIcon.STAR, Offset(c.x + r * 0.9f, c.y - r * 0.9f), (5f + 5f * kotlin.math.abs(kotlin.math.sin(phase * 6.28f))) * dp, Pop.Sun)
    }
}

private fun DrawScope.drawGrid(t: MapTransform, dp: Float) {
    val spacing = listOf(50.0, 100.0, 500.0, 1000.0, 5000.0).firstOrNull { it * t.pxPerM >= 56 * dp } ?: 5000.0
    val w = size.width
    val h = size.height
    var x = floor(t.worldX(0f) / spacing) * spacing
    while (t.screenX(x) <= w) {
        val major = abs(x % (spacing * 5)) < 1e-6
        drawLine(if (major) Bp.GridMajor else Bp.Grid, Offset(t.screenX(x), 0f), Offset(t.screenX(x), h), 1f)
        x += spacing
    }
    var y = floor(t.worldY(h) / spacing) * spacing
    while (t.screenY(y) >= 0f) {
        val major = abs(y % (spacing * 5)) < 1e-6
        drawLine(if (major) Bp.GridMajor else Bp.Grid, Offset(0f, t.screenY(y)), Offset(w, t.screenY(y)), 1f)
        y += spacing
    }
}

private fun DrawScope.polyline(xy: DoubleArray, t: MapTransform, color: Color, width: Float, effect: PathEffect? = null) {
    if (xy.size < 4) return
    val p = Path()
    p.moveTo(t.screenX(xy[0]), t.screenY(xy[0], xy[1]))
    var i = 2
    var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE; var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
    while (i + 1 < xy.size) {
        val sx = t.screenX(xy[i]); val sy = t.screenY(xy[i], xy[i + 1])
        p.lineTo(sx, sy)
        if (sx < minX) minX = sx; if (sx > maxX) maxX = sx; if (sy < minY) minY = sy; if (sy > maxY) maxY = sy
        i += 2
    }
    if (maxX < 0 || minX > size.width || maxY < 0 || minY > size.height) return
    drawPath(p, color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect))
}

private fun DrawScope.fillPolygon(xy: DoubleArray, t: MapTransform, color: Color) {
    if (xy.size < 6) return
    val p = Path()
    p.moveTo(t.screenX(xy[0]), t.screenY(xy[0], xy[1]))
    var i = 2
    while (i + 1 < xy.size) { p.lineTo(t.screenX(xy[i]), t.screenY(xy[i], xy[i + 1])); i += 2 }
    p.close()
    drawPath(p, color, style = Fill)
}

private fun DrawScope.fillBuilding(x: Double, y: Double, w: Float, h: Float, angleDeg: Float, t: MapTransform, color: Color, dp: Float) {
    val hw = maxOf(w * t.pxPerM, 2.2f * dp) / 2f
    val hh = maxOf(h * t.pxPerM, 2.2f * dp) / 2f
    val a = Math.toRadians(angleDeg.toDouble())
    // Bildschirm-y zeigt nach unten, die Karte nach Norden: Winkel umkehren.
    val ca = cos(-a).toFloat()
    val sa = sin(-a).toFloat()
    val cx = t.screenX(x)
    val cy = t.screenY(x, y)
    fun corner(dx: Float, dy: Float) = Offset(cx + dx * ca - dy * sa, cy + dx * sa + dy * ca)
    val p = Path()
    val c0 = corner(-hw, -hh)
    p.moveTo(c0.x, c0.y)
    for (c in listOf(corner(hw, -hh), corner(hw, hh), corner(-hw, hh))) p.lineTo(c.x, c.y)
    p.close()
    drawPath(p, color, style = Fill)
}

private fun DrawScope.drawLabel(measurer: TextMeasurer, text: String, center: Offset, below: Float, color: Color) {
    val layout = measurer.measure(text, TextStyle(fontSize = 10.sp, color = color, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace))
    val topLeft = Offset(center.x - layout.size.width / 2f, center.y + below)
    val pad = 2.dp.toPx()
    drawRoundRect(
        Bp.Background.copy(alpha = 0.78f),
        Offset(topLeft.x - pad, topLeft.y - pad / 2), Size(layout.size.width + 2 * pad, layout.size.height + pad),
        CornerRadius(3.dp.toPx()),
    )
    drawText(layout, topLeft = topLeft)
}

private fun DrawScope.drawOverlay(measurer: TextMeasurer, t: MapTransform, mPerDp: Float, dp: Float, attribution: String, plate: Boolean) {
    val mono = androidx.compose.ui.text.font.FontFamily.Monospace
    // Ebene oben links
    val level = measurer.measure(Texts.levelName(mPerDp), TextStyle(fontSize = 10.sp, color = Bp.Accent, fontFamily = mono))
    drawRoundRect(Bp.Background.copy(alpha = 0.8f), Offset(6 * dp, 6 * dp), Size(level.size.width + 10 * dp, level.size.height + 6 * dp), CornerRadius(3 * dp))
    drawText(level, topLeft = Offset(11 * dp, 9 * dp))

    // Maßstab unten rechts
    val target = 90 * dp / t.pxPerM
    val nice = listOf(10.0, 20.0, 50.0, 100.0, 200.0, 500.0, 1000.0, 2000.0, 5000.0).lastOrNull { it <= target } ?: 10.0
    val len = (nice * t.pxPerM).toFloat()
    val x1 = size.width - 8 * dp
    val x0 = x1 - len
    val y = size.height - 40 * dp
    if (plate) drawRoundRect(Bp.Background.copy(alpha = 0.6f), Offset(x0 - 6 * dp, y - 22 * dp), Size(len + 12 * dp, 28 * dp), CornerRadius(3 * dp))
    drawLine(Bp.Text, Offset(x0, y), Offset(x1, y), 1.5f * dp)
    drawLine(Bp.Text, Offset(x0, y - 4 * dp), Offset(x0, y + 4 * dp), 1.5f * dp)
    drawLine(Bp.Text, Offset(x1, y - 4 * dp), Offset(x1, y + 4 * dp), 1.5f * dp)
    val label = measurer.measure(Texts.distance(nice), TextStyle(fontSize = 10.sp, color = Bp.Text, fontFamily = mono))
    drawText(label, topLeft = Offset(x1 - label.size.width, y - 6 * dp - label.size.height))

    // Quellenangabe
    val attr = measurer.measure(
        attribution,
        TextStyle(fontSize = 8.sp, color = Bp.TextDim, fontFamily = mono),
        constraints = androidx.compose.ui.unit.Constraints(maxWidth = (size.width - 16 * dp).toInt().coerceAtLeast(1)),
    )
    if (plate) drawRect(Bp.Background.copy(alpha = 0.6f), Offset(size.width - 12 * dp - attr.size.width, size.height - 3 * dp - attr.size.height), Size(attr.size.width + 12 * dp, attr.size.height + 3 * dp))
    drawText(attr, topLeft = Offset(size.width - 8 * dp - attr.size.width, size.height - 2 * dp - attr.size.height))
}
