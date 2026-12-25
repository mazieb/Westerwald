package io.github.mazieb.westerwald.ui

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.MapData
import io.github.mazieb.westerwald.world.AndroidInk
import io.github.mazieb.westerwald.world.Landscape
import io.github.mazieb.westerwald.world.Spot
import io.github.mazieb.westerwald.world.Terrain
import io.github.mazieb.westerwald.world.WorldPainter
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext

/** Wo die Landschaft gemalt wird. Tests malen sofort, damit das Bildschirmfoto nicht zu früh kommt. */
val LocalPaintDispatcher = staticCompositionLocalOf<CoroutineDispatcher> { Dispatchers.Default }

/** Blickwinkel und Überhöhung der Landschaftskarte. */
const val WORLD_TILT = 0.62f
private const val HILLS = 1.7f

fun terrainRelief(terrain: Terrain): Relief {
    val zero = terrain.height(0.0, 0.0)
    return Relief { x, y -> (terrain.height(x, y) - zero) * HILLS }
}

/** Ein fertig gemaltes Bild und die Ansicht, für die es gilt. */
class WorldFrame(val image: ImageBitmap, val t: MapTransform)

class WorldScene(state: GameState, map: MapData, terrain: Terrain, density: Float, known: Map<Int, Spot>) {
    val land = Landscape(state, map, terrain, known)

    /** Derselbe Spielstand, aber die Kraftwerke stehen an ihrem Platz in der Landschaft. */
    val shown: GameState = land.sites.associate { it.plant.id to it.main }.let { at ->
        state.copy(plants = state.plants.map { p -> at[p.id]?.let { p.copy(x = it.x, y = it.y) } ?: p })
    }

    // Auf sehr feinen Bildschirmen reicht eine geringere Auflösung. Das spart Zeit und Speicher.
    private val quality = min(1f, 2.2f / density)
    private val still = WorldPainter(state, map, land, density * quality)
    val live = WorldPainter(state, map, land, density)

    fun paint(view: MapTransform): WorldFrame {
        // Etwas Rand, damit beim Verschieben nicht sofort eine Lücke entsteht.
        val margin = if (view.widthPx * view.heightPx > 3_000_000) 1.12f else 1.3f
        val t = view.copy(widthPx = view.widthPx * quality * margin, heightPx = view.heightPx * quality * margin, pxPerM = view.pxPerM * quality)
        val began = android.os.SystemClock.elapsedRealtime()
        val bitmap = Bitmap.createBitmap(t.widthPx.roundToInt().coerceAtLeast(1), t.heightPx.roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        still.paint(AndroidInk(android.graphics.Canvas(bitmap)), t)
        android.util.Log.i("Westerwald", "Landschaft ${bitmap.width}x${bitmap.height} in ${android.os.SystemClock.elapsedRealtime() - began} ms")
        return WorldFrame(bitmap.asImageBitmap(), t)
    }
}

/** Ändert sich nur bei Dingen, die man in der Landschaft sieht, nicht bei jeder Gebührenänderung. */
@Composable
fun rememberWorldScene(state: GameState, map: MapData, enabled: Boolean, density: Float): WorldScene? {
    val known = remember(map) { HashMap<Int, Spot>() }
    val terrain = map.terrain
    return remember(enabled, map, density, state.month, state.plants, state.stations, state.lines, state.settlements, state.trendKw) {
        if (!enabled || terrain == null) null
        else WorldScene(state, map, terrain, density, known).also { scene ->
            known.clear()
            scene.land.sites.forEach { known[it.plant.id] = it.main }
        }
    }
}

/** Malt im Hintergrund neu, sobald sich Ansicht oder Landschaft ändern. Bis dahin wird das alte Bild verschoben gezeigt. */
@Composable
fun rememberWorldFrame(scene: WorldScene?, view: State<MapTransform?>): State<WorldFrame?> {
    val frame = remember { mutableStateOf<WorldFrame?>(null) }
    val dispatcher = LocalPaintDispatcher.current
    LaunchedEffect(scene) {
        if (scene == null) { frame.value = null; return@LaunchedEffect }
        snapshotFlow { view.value }.filterNotNull().conflate().collect { t ->
            if (t.relief == null || t.widthPx < 1 || t.heightPx < 1) return@collect
            frame.value = withContext(dispatcher) { scene.paint(t) }
            delay(60)
        }
    }
    return frame
}

fun DrawScope.drawWorld(frame: WorldFrame, t: MapTransform) {
    val k = t.pxPerM / frame.t.pxPerM
    drawImage(
        frame.image,
        dstOffset = IntOffset(t.screenX(frame.t.worldX(0f)).roundToInt(), t.screenY(frame.t.worldY(0f)).roundToInt()),
        dstSize = IntSize((frame.image.width * k).roundToInt(), (frame.image.height * k).roundToInt()),
        filterQuality = FilterQuality.Low,
    )
}
