package io.github.mazieb.westerwald.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.NewsItem
import io.github.mazieb.westerwald.game.NewsTone
import kotlin.math.sin
import kotlin.random.Random

/** Eine Meldung mit Symbol, Überschrift und Text. */
@Composable
fun NewsRow(n: NewsItem, modifier: Modifier = Modifier, showDate: Boolean = true, onOpen: () -> Unit = {}) {
    var open by remember(n) { mutableStateOf(false) }
    val full = open || LocalExplain.current.on
    val color = Pop.of(n.tone)
    Row(
        modifier.fillMaxWidth().clickable(enabled = !open) { open = true; onOpen() }.height(IntrinsicSize.Min).background(Bp.SurfaceHigh, RoundedCornerShape(8.dp)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(color, RoundedCornerShape(2.dp)))
        GlyphIcon(n.icon, color, size = 24.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(n.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = color)
            if (full) Text(n.text, style = MaterialTheme.typography.bodySmall, color = Bp.Text)
            if (showDate) Text(Texts.date(n.month), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
        }
    }
}

private fun toneRank(t: NewsTone) = when (t) {
    NewsTone.BAD -> 0
    NewsTone.WARN -> 1
    NewsTone.GOOD -> 2
    NewsTone.INFO -> 3
}

/** Die wichtigsten Meldungen des Monats als schwebende Karten über der Karte. Antippen klappt den Text auf, noch einmal antippen schließt alle. */
@Composable
fun NewsToasts(items: List<NewsItem>, month: Int, onDismiss: () -> Unit, onHold: () -> Unit = {}, modifier: Modifier = Modifier) {
    val top = items.sortedBy { toneRank(it.tone) }.take(3)
    if (top.isEmpty()) return
    val visible = remember(month) { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visible,
        enter = fadeIn(tween(250)) + slideInVertically(tween(350)) { -it / 2 },
        modifier = modifier,
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).clickable(onClick = onDismiss),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            top.forEach { NewsRow(it, Modifier.background(Bp.Background.copy(alpha = 0.92f), RoundedCornerShape(8.dp)), showDate = false, onOpen = onHold) }
            if (items.size > top.size) {
                Text(
                    "+ ${items.size - top.size}",
                    style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
        }
    }
}

private val confettiColors = listOf(Pop.Housing, Pop.Commerce, Pop.Industry, Pop.Green, Pop.Sun, Pop.Pink, Bp.Accent)

/** Konfetti für große Erfolge. [trigger] ändert sich, wenn es neu starten soll (0 = nie). */
@Composable
fun Confetti(trigger: Int, modifier: Modifier = Modifier) {
    val progress = remember(trigger) { Animatable(0f) }
    LaunchedEffect(trigger) {
        if (trigger > 0) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(2800, easing = LinearEasing))
        }
    }
    Canvas(modifier.fillMaxSize()) {
        val p = progress.value
        if (trigger <= 0 || p <= 0f || p >= 1f) return@Canvas
        val rnd = Random(trigger)
        val dp = density
        repeat(54) { i ->
            val x0 = rnd.nextFloat() * size.width
            val speed = 0.55f + rnd.nextFloat() * 0.7f
            val drift = (rnd.nextFloat() - 0.5f) * 60f * dp
            val w = (4f + rnd.nextFloat() * 4f) * dp
            val spin = rnd.nextFloat() * 720f
            val color = confettiColors[i % confettiColors.size]
            val x = x0 + sin(p * 9f + i) * drift
            val y = -20f * dp + p * speed * (size.height + 40f * dp)
            rotate(spin * p, Offset(x, y)) {
                drawRect(color.copy(alpha = (1f - p * 0.6f)), Offset(x - w / 2, y - w / 4), Size(w, w / 2))
            }
        }
    }
}
