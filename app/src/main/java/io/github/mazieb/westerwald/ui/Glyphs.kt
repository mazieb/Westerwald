package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.NewsIcon
import io.github.mazieb.westerwald.game.NewsTone
import io.github.mazieb.westerwald.game.SettlementKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Farben der Ansiedlungen und Meldungen. */
object Pop {
    val Housing = Color(0xFFFFB74D)
    val Commerce = Color(0xFF4DD0E1)
    val Industry = Color(0xFFBA68C8)
    val Green = Color(0xFF69F0AE)
    val Sun = Color(0xFFFFEE58)
    val Pink = Color(0xFFFF80AB)
    val Angry = Color(0xFFFF5252)

    fun of(kind: SettlementKind) = when (kind) {
        SettlementKind.HOUSING -> Housing
        SettlementKind.COMMERCE -> Commerce
        SettlementKind.INDUSTRY -> Industry
    }

    fun of(tone: NewsTone) = when (tone) {
        NewsTone.GOOD -> Bp.Ok
        NewsTone.INFO -> Bp.Accent
        NewsTone.WARN -> Bp.Warn
        NewsTone.BAD -> Bp.Bad
    }

    fun glyph(kind: SettlementKind) = when (kind) {
        SettlementKind.HOUSING -> NewsIcon.HOUSE
        SettlementKind.COMMERCE -> NewsIcon.SHOP
        SettlementKind.INDUSTRY -> NewsIcon.FACTORY
    }
}

@Composable
fun GlyphIcon(icon: NewsIcon, tint: Color, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier.size(size)) { drawGlyph(icon, Offset(this.size.width / 2, this.size.height / 2), this.size.minDimension, tint) }
}

/** Kleine Symbole, ohne Bilddateien und ohne Schriftzeichen gezeichnet. [s] ist die Kantenlänge. */
fun DrawScope.drawGlyph(icon: NewsIcon, c: Offset, s: Float, color: Color, phase: Float = 0f) {
    val h = s / 2
    val w = (s / 11f).coerceAtLeast(1.2f)
    val stroke = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(c.x + x * h, c.y + y * h)
    fun path(vararg pts: Pair<Float, Float>, close: Boolean = true) = Path().apply {
        moveTo(p(pts[0].first, pts[0].second).x, p(pts[0].first, pts[0].second).y)
        for (i in 1 until pts.size) lineTo(p(pts[i].first, pts[i].second).x, p(pts[i].first, pts[i].second).y)
        if (close) close()
    }
    when (icon) {
        NewsIcon.HOUSE -> {
            drawPath(path(-0.8f to -0.1f, 0f to -0.85f, 0.8f to -0.1f), color, style = stroke)
            drawPath(path(-0.55f to -0.1f, -0.55f to 0.8f, 0.55f to 0.8f, 0.55f to -0.1f, close = false), color, style = stroke)
            drawRect(color, p(-0.15f, 0.25f), Size(0.3f * h, 0.55f * h))
        }
        NewsIcon.SHOP -> {
            drawPath(path(-0.85f to -0.2f, -0.65f to -0.8f, 0.65f to -0.8f, 0.85f to -0.2f), color)
            drawPath(path(-0.65f to -0.2f, -0.65f to 0.8f, 0.65f to 0.8f, 0.65f to -0.2f, close = false), color, style = stroke)
            drawRect(color, p(-0.3f, 0.2f), Size(0.6f * h, 0.6f * h))
        }
        NewsIcon.FACTORY -> {
            drawRect(color, p(0.35f, -0.9f), Size(0.3f * h, 0.8f * h))
            drawPath(path(-0.85f to 0.8f, -0.85f to -0.1f, -0.4f to -0.4f, -0.4f to -0.1f, 0.05f to -0.4f, 0.05f to -0.1f, 0.85f to -0.1f, 0.85f to 0.8f), color)
            drawRect(Bp.Background, p(-0.6f, 0.2f), Size(0.35f * h, 0.3f * h))
            drawRect(Bp.Background, p(0.1f, 0.2f), Size(0.35f * h, 0.3f * h))
        }
        NewsIcon.SUN -> {
            drawCircle(color, 0.42f * h, c)
            for (i in 0 until 8) {
                val a = (i * 45 + phase * 45) * PI.toFloat() / 180f
                drawLine(color, p(cos(a) * 0.65f, sin(a) * 0.65f), p(cos(a) * 0.95f, sin(a) * 0.95f), w, StrokeCap.Round)
            }
        }
        NewsIcon.WIND -> {
            drawLine(color, p(0f, 0f), p(0f, 0.95f), w, StrokeCap.Round)
            for (i in 0 until 3) {
                val a = (i * 120 - 90 + phase * 120) * PI.toFloat() / 180f
                drawLine(color, p(0f, 0f), p(cos(a) * 0.9f, sin(a) * 0.9f), w * 1.2f, StrokeCap.Round)
            }
            drawCircle(color, 0.13f * h, c)
        }
        NewsIcon.LEAF -> {
            val leaf = Path().apply {
                moveTo(p(-0.7f, 0.7f).x, p(-0.7f, 0.7f).y)
                cubicTo(p(-0.8f, -0.3f).x, p(-0.8f, -0.3f).y, p(0f, -0.9f).x, p(0f, -0.9f).y, p(0.8f, -0.8f).x, p(0.8f, -0.8f).y)
                cubicTo(p(0.9f, 0f).x, p(0.9f, 0f).y, p(0.2f, 0.8f).x, p(0.2f, 0.8f).y, p(-0.7f, 0.7f).x, p(-0.7f, 0.7f).y)
            }
            drawPath(leaf, color)
            drawLine(Bp.Background, p(-0.7f, 0.7f), p(0.3f, -0.4f), w * 0.8f, StrokeCap.Round)
        }
        NewsIcon.BOLT -> drawPath(path(0.2f to -0.95f, -0.55f to 0.15f, -0.05f to 0.15f, -0.2f to 0.95f, 0.6f to -0.2f, 0.05f to -0.2f), color)
        NewsIcon.FLAME -> {
            val f = Path().apply {
                moveTo(p(0f, -0.95f).x, p(0f, -0.95f).y)
                cubicTo(p(0.2f, -0.4f).x, p(0.2f, -0.4f).y, p(0.8f, -0.1f).x, p(0.8f, -0.1f).y, p(0.6f, 0.45f).x, p(0.6f, 0.45f).y)
                cubicTo(p(0.45f, 0.95f).x, p(0.45f, 0.95f).y, p(-0.45f, 0.95f).x, p(-0.45f, 0.95f).y, p(-0.6f, 0.45f).x, p(-0.6f, 0.45f).y)
                cubicTo(p(-0.75f, 0f).x, p(-0.75f, 0f).y, p(-0.2f, -0.3f).x, p(-0.2f, -0.3f).y, p(0f, -0.95f).x, p(0f, -0.95f).y)
            }
            drawPath(f, color)
        }
        NewsIcon.HEART -> {
            val hp = Path().apply {
                moveTo(p(0f, 0.85f).x, p(0f, 0.85f).y)
                cubicTo(p(-1.3f, -0.1f).x, p(-1.3f, -0.1f).y, p(-0.6f, -1.0f).x, p(-0.6f, -1.0f).y, p(0f, -0.35f).x, p(0f, -0.35f).y)
                cubicTo(p(0.6f, -1.0f).x, p(0.6f, -1.0f).y, p(1.3f, -0.1f).x, p(1.3f, -0.1f).y, p(0f, 0.85f).x, p(0f, 0.85f).y)
            }
            drawPath(hp, color)
        }
        NewsIcon.MEGAPHONE -> {
            drawPath(path(-0.8f to -0.2f, -0.1f to -0.2f, 0.7f to -0.8f, 0.7f to 0.8f, -0.1f to 0.2f, -0.8f to 0.2f), color)
            drawRect(color, p(-0.55f, 0.2f), Size(0.3f * h, 0.6f * h))
        }
        NewsIcon.ANGRY -> {
            drawCircle(color, 0.9f * h, c, style = stroke)
            drawLine(color, p(-0.55f, -0.5f), p(-0.15f, -0.25f), w, StrokeCap.Round)
            drawLine(color, p(0.55f, -0.5f), p(0.15f, -0.25f), w, StrokeCap.Round)
            drawCircle(color, 0.08f * h, p(-0.32f, -0.02f))
            drawCircle(color, 0.08f * h, p(0.32f, -0.02f))
            drawLine(color, p(-0.35f, 0.55f), p(0f, 0.35f), w, StrokeCap.Round)
            drawLine(color, p(0f, 0.35f), p(0.35f, 0.55f), w, StrokeCap.Round)
        }
        NewsIcon.CASH -> {
            drawCircle(color, 0.9f * h, c)
            drawCircle(Bp.Background, 0.6f * h, c, style = Stroke(w * 0.8f))
            drawLine(Bp.Background, p(-0.2f, 0.05f), p(0.2f, 0.05f), w * 0.8f)
            drawLine(Bp.Background, p(-0.2f, -0.2f), p(0.2f, -0.2f), w * 0.8f)
        }
        NewsIcon.WRENCH -> {
            drawLine(color, p(-0.8f, 0.8f), p(0.35f, -0.35f), w * 1.8f, StrokeCap.Round)
            drawCircle(color, 0.38f * h, p(0.5f, -0.5f), style = Stroke(w * 1.4f))
        }
        NewsIcon.CAR -> {
            drawPath(path(-0.9f to 0.35f, -0.8f to -0.05f, -0.4f to -0.1f, -0.2f to -0.5f, 0.45f to -0.5f, 0.65f to -0.1f, 0.9f to 0.05f, 0.9f to 0.35f), color)
            drawCircle(Bp.Background, 0.27f * h, p(-0.5f, 0.4f)); drawCircle(color, 0.2f * h, p(-0.5f, 0.4f))
            drawCircle(Bp.Background, 0.27f * h, p(0.5f, 0.4f)); drawCircle(color, 0.2f * h, p(0.5f, 0.4f))
        }
        NewsIcon.HEAT -> {
            for (i in -1..1) {
                val q = Path().apply {
                    moveTo(p(i * 0.5f, 0.8f).x, p(i * 0.5f, 0.8f).y)
                    cubicTo(p(i * 0.5f - 0.35f, 0.3f).x, p(i * 0.5f - 0.35f, 0.3f).y, p(i * 0.5f + 0.35f, -0.2f).x, p(i * 0.5f + 0.35f, -0.2f).y, p(i * 0.5f, -0.8f).x, p(i * 0.5f, -0.8f).y)
                }
                drawPath(q, color, style = stroke)
            }
        }
        NewsIcon.STAR -> {
            val pts = (0 until 10).map { i ->
                val r = if (i % 2 == 0) 0.95f else 0.4f
                val a = (-90 + i * 36) * PI.toFloat() / 180f
                (cos(a) * r) to (sin(a) * r)
            }
            drawPath(path(*pts.toTypedArray()), color)
        }
    }
}
