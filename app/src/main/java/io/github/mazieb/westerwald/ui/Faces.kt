package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Wie eine Person gerade dreinschaut. */
enum class Mood(internal val brows: String, internal val mouth: String) {
    HAPPY("M17.500 19.500q2.500-1.500 4.500-.3 M26 19.200q2-1.200 4.500.3", "M19.500 28.300q4.500 4.200 9 0"),
    WORRIED("M17.500 20q2-1 4.500-1.500 M26 18.500q2.500.5 4.500 1.500", "M20.500 30h7"),
    ALARMED("M17.500 20.500l4.500-2.500 M26 18l4.500 2.500", "M20 31q4-4 8 0"),
}

/** Eine Fläche (oder mit [width] ein Strich) des Gesichts auf einem Raster von 48 x 48. */
internal class Shape(val color: Long, d: String, val width: Float = 0f) {
    val path: Path by lazy { PathParser().parsePathString(d).toPath() }
}

private const val HEAD = "M24 10c7 0 10 5 10 12s-4 13-10 13-10-6-10-13 3-12 10-12z"
private const val NECK = "M20 31h8v8c-2 2-6 2-8 0z"
private const val BODY = "M7 48c0-9 7-12 17-12s17 3 17 12z"

/** Das Beraterteam. [back] liegt hinter dem Gesicht, [front] davor. */
enum class Person(
    val first: String, val role: String, val job: String, internal val ink: Long,
    internal val back: List<Shape>, internal val front: List<Shape>,
) {
    GRETA(
        "Greta", "Netzmeisterin", "Leitungen, Trafos, Ausfälle", 0xFF3B2314,
        listOf(
            Shape(0xFF24506B, "M0 0h48v48H0z"),
            Shape(0xFFE0A93B, "M13 18c-3 8-3 14-2 19h5V18z M35 18c3 8 3 14 2 19h-5V18z"),
            Shape(0xFFE8703A, BODY), Shape(0xFFF4E04D, "M14 37l4 11h-4l-3-9.500z M34 37l-4 11h4l3-9.500z"),
            Shape(0xFFE0A583, NECK), Shape(0xFFF3C3A2, HEAD),
        ),
        listOf(Shape(0xFFFFD23F, "M12 17C12 8 17 4 24 4s12 4 12 13z"), Shape(0xFFE0AE1E, "M9.500 16h29v2.500h-29z"), Shape(0xFFFFE68A, "M22 4.200h4V15h-4z")),
    ),
    BRUNO(
        "Bruno", "Bauleiter", "Bauen, Reparaturen, Trupps", 0xFF1D110B,
        listOf(Shape(0xFF5A4326, "M0 0h48v48H0z"), Shape(0xFF3E7CB1, BODY), Shape(0xFF2C5C86, "M15 37h4v11h-4z M29 37h4v11h-4z"), Shape(0xFF6E4630, NECK), Shape(0xFF8D5B3E, HEAD)),
        listOf(
            Shape(0xFF1D110B, "M14 22c-.5 10 4 15.500 10 15.500S34.500 32 34 22c-1 3-2 4-4 4.200-4-1.200-8-1.200-12 0-2-.2-3-1.200-4-4.200z"),
            Shape(0xFFF2F2F2, "M12 17C12 8 17 4 24 4s12 4 12 13z"), Shape(0xFFC9D1D6, "M9.500 16h29v2.500h-29z"), Shape(0xFFE8703A, "M21 8h6v5h-6z"),
        ),
    ),
    KLARA(
        "Klara", "Finanzchefin", "Geld, Verträge, Stromhandel", 0xFF2B2B33,
        listOf(
            Shape(0xFF4A3A66, "M0 0h48v48H0z"), Shape(0xFFB9BEC8, "M24 1.500a4.800 4.800 0 1 0 0 9.600a4.800 4.800 0 1 0 0-9.600z"),
            Shape(0xFFB9BEC8, "M12.500 24C11 12 16 7 24 7s13 5 11.500 17z"), Shape(0xFF7E57A8, BODY), Shape(0xFFF5F5F5, "M19 36l5 7 5-7 2 1-7 11-7-11z"),
            Shape(0xFFDDA78A, NECK), Shape(0xFFF1C9AE, HEAD),
        ),
        listOf(
            Shape(0xFFB9BEC8, "M13.500 21C14 13 18 9 24 9s10 4 10.500 12c-2-4-5-7-9-7.500-4 .5-10 2.500-12 7.500z"),
            Shape(0xFF2B2B33, "M19.500 20a3.300 3.300 0 1 0 0 6.600a3.300 3.300 0 1 0 0-6.600z M28.500 20a3.300 3.300 0 1 0 0 6.600a3.300 3.300 0 1 0 0-6.600z M22.800 23h2.400", 1.1f),
        ),
    ),
    NILAY(
        "Nilay", "Forscherin", "Technik, Klima, Sparen", 0xFF1B1210,
        listOf(
            Shape(0xFF1F5B4A, "M0 0h48v48H0z"),
            Shape(0xFF2A1A17, "M24 3a8 8 0 0 1 8 3a7 7 0 0 1 6 8a7 7 0 0 1 1 10a6 6 0 0 1-4 9H13a6 6 0 0 1-4-9a7 7 0 0 1 1-10a7 7 0 0 1 6-8a8 8 0 0 1 8-3z"),
            Shape(0xFFF4F7F8, BODY), Shape(0xFF3DDC84, "M19 36l5 12 5-12z"), Shape(0xFFB57F5C, NECK), Shape(0xFFD09A74, HEAD),
        ),
        listOf(Shape(0xFF2A1A17, "M13.500 20c0-8 4-11.500 10.500-11.500S34.500 12 34.500 20c-1.500-2-2-4-3.500-5a4 4 0 0 1-5 .3a4 4 0 0 1-5 .2a4 4 0 0 1-4 0c-1.500 1-2 2.500-3.500 4.500z")),
    ),
    OTTO(
        "Otto", "Bürgermeister", "Vertrauen, Bürger, Politik", 0xFF4A3B35,
        listOf(
            Shape(0xFF6B2E3A, "M0 0h48v48H0z"), Shape(0xFFECECEC, "M12.500 17c-2 4-1.500 9 1.500 11h20c3-2 3.500-7 1.500-11z"),
            Shape(0xFF27303B, BODY), Shape(0xFFFFFFFF, "M19 36l5 9 5-9z"), Shape(0xFFC2383F, "M22.500 38.500h3l1 7-2.500 2.500-2.500-2.500z"),
            Shape(0xFFE9B949, "M12 38.500q12 13 24 0", 1.8f), Shape(0xFFDC9F80, NECK), Shape(0xFFF0BC9C, HEAD),
        ),
        listOf(Shape(0xFFECECEC, "M18 28c1-2.500 4-3 6-1.500 2-1.500 5-1 6 1.500-2 1-4 .8-6-.3-2 1.100-4 1.300-6 .3z")),
    ),
    ;

    companion object {
        internal val eyes: Path by lazy { PathParser().parsePathString("M19.500 21.800a1.400 1.400 0 1 0 0 2.800a1.400 1.400 0 1 0 0-2.800z M28.500 21.800a1.400 1.400 0 1 0 0 2.800a1.400 1.400 0 1 0 0-2.800z").toPath() }
        internal val round: Path by lazy { PathParser().parsePathString("M24 0a24 24 0 1 0 0 48a24 24 0 1 0 0-48z").toPath() }
        internal val brows: Map<Mood, Path> by lazy { Mood.entries.associateWith { PathParser().parsePathString(it.brows).toPath() } }
        internal val mouths: Map<Mood, Path> by lazy { Mood.entries.associateWith { PathParser().parsePathString(it.mouth).toPath() } }
    }
}

/** Gezeichnetes Porträt in einem Kreis. [ring] zeigt, wie dringend die Person etwas sagen will. */
@Composable
fun Face(who: Person, mood: Mood, modifier: Modifier = Modifier, size: Dp = 44.dp, ring: Color? = null) {
    Canvas(modifier.size(size)) {
        val inset = if (ring != null) 3.dp.toPx() else 0f
        val k = (this.size.minDimension - 2 * inset) / 48f
        withTransform({ translate(inset, inset); scale(k, k, Offset.Zero) }) {
            fun paint(s: Shape) =
                if (s.width > 0) drawPath(s.path, Color(s.color), style = Stroke(s.width, cap = StrokeCap.Round)) else drawPath(s.path, Color(s.color))
            val pen = Stroke(1.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            clipPath(Person.round) {
                who.back.forEach(::paint)
                drawPath(Person.eyes, Color(who.ink))
                who.front.forEach(::paint)
                drawPath(Person.brows.getValue(mood), Color(who.ink), style = pen)
                // Im dunklen Bart wäre ein dunkler Mund unsichtbar.
                drawPath(Person.mouths.getValue(mood), if (who == Person.BRUNO) Color(0xFFF3C3A2) else Color(0xFF8E3B34), style = pen)
            }
        }
        if (ring != null) drawCircle(ring, this.size.minDimension / 2 - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
    }
}
