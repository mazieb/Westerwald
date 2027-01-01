package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.Tech
import io.github.mazieb.westerwald.game.TechFit
import io.github.mazieb.westerwald.game.TechMatch
import io.github.mazieb.westerwald.game.Match
import io.github.mazieb.westerwald.game.TechBranch
import io.github.mazieb.westerwald.game.TechStage

private val nodeW = 140.dp
private val nodeH = 62.dp
private val colW = 164.dp
private val laneH = 70.dp
private val headH = 26.dp

private fun branchPic(b: TechBranch) = when (b) {
    TechBranch.GRID -> Pic.GRID
    TechBranch.DIGITAL -> Pic.CONTROL
    TechBranch.STORAGE -> Pic.BATTERY
    TechBranch.POWER -> Pic.BOLT
    TechBranch.HEAT -> Pic.FLAME
}

private fun stageColor(s: TechStage) = when (s) {
    TechStage.IN_USE -> Pop.Green
    TechStage.ROLLOUT -> Pop.Sun
    TechStage.RESEARCH -> Pop.Pink
}

private fun matchPic(m: Match) = when (m) {
    Match.NOW -> Pic.CHECK
    Match.LATER -> Pic.CLOCK
    Match.LOW -> Pic.CROSS
}

private fun matchColor(m: Match) = when (m) {
    Match.NOW -> Bp.Ok
    Match.LATER -> Bp.TextDim
    Match.LOW -> Pop.Pink
}

private fun nodeX(t: Tech) = colW * t.tier
private fun nodeY(t: Tech) = laneH * t.lane + headH * (t.branch.ordinal + 1)

/** Warum eine Technik gerade nicht erforscht werden kann, oder null, wenn es losgehen kann. */
fun techBlocker(state: GameState, t: Tech): String? {
    val missing = t.requires.filter { !state.has(it) }
    return when {
        state.has(t) -> "Erforscht"
        t in state.research -> "Läuft, noch ${state.research[t]} Monate"
        missing.isNotEmpty() -> "Braucht ${missing.joinToString(" und ") { it.label }}"
        state.month < t.fromMonth -> "Marktreif ab Jahr ${t.fromMonth / 12 + 1}"
        state.research.size >= Tech.MAX_PARALLEL -> "Es laufen schon ${Tech.MAX_PARALLEL} Projekte"
        t.costMio > state.budgetMio -> "Geld fehlt"
        else -> null
    }
}

/** Der Technologiebaum: von links nach rechts bauen die Techniken aufeinander auf. Antippen zeigt Details. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TechTree(state: GameState, onResearch: (Tech) -> RejectReason?) {
    var open by remember { mutableStateOf<Tech?>(null) }

    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TechStage.entries.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(8.dp).background(stageColor(s), CircleShape))
                Text(s.label, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
            }
        }
    }
    Box(Modifier.horizontalScroll(rememberScrollState())) {
        val lanes = Tech.entries.maxOf { it.lane } + 1
        val tiers = Tech.entries.maxOf { it.tier } + 1
        Box(Modifier.size(colW * tiers, laneH * lanes + headH * TechBranch.entries.size)) {
            Canvas(Modifier.matchParentSize()) {
                for (t in Tech.entries) for (r in t.requires) {
                    val from = Offset((nodeX(r) + nodeW).toPx(), (nodeY(r) + nodeH / 2).toPx())
                    val to = Offset(nodeX(t).toPx(), (nodeY(t) + nodeH / 2).toPx())
                    // Abstand je Quelle, damit parallele Linien nicht aufeinander liegen.
                    val bend = to.x - (6 + 3 * (r.lane % 6)).dp.toPx()
                    val p = Path().apply { moveTo(from.x, from.y); lineTo(bend, from.y); lineTo(bend, to.y); lineTo(to.x, to.y) }
                    drawPath(p, if (state.has(r)) Pop.Green.copy(alpha = 0.8f) else Bp.GridMajor, style = Stroke(1.5.dp.toPx()))
                }
            }
            TechBranch.entries.forEach { b ->
                val lane = Tech.entries.filter { it.branch == b }.minOf { it.lane }
                Text(
                    b.label, style = MaterialTheme.typography.labelMedium, color = Bp.Accent, maxLines = 1,
                    modifier = Modifier.offset(0.dp, laneH * lane + headH * b.ordinal + 6.dp),
                )
            }
            Tech.entries.forEach { t -> TechNode(state, t, Modifier.offset(nodeX(t), nodeY(t))) { open = t } }
        }
    }

    open?.let { t -> TechDialog(state, t, onResearch) { open = null } }
}

@Composable
private fun TechDialog(state: GameState, t: Tech, onResearch: (Tech) -> RejectReason?, onClose: () -> Unit) {
        val blocker = techBlocker(state, t)
        val match = TechFit.of(state, t)
        AlertDialog(
            onDismissRequest = onClose,
            icon = { PicIcon(branchPic(t.branch), stageColor(t.stage), size = 32.dp) },
            title = { Text(t.label) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Stand heute: ${t.stage.label}", style = MaterialTheme.typography.labelMedium, color = stageColor(t.stage))
                    Text(t.effect, style = MaterialTheme.typography.bodyMedium)
                    if (!state.has(t)) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PicIcon(matchPic(match.match), matchColor(match.match), size = 20.dp)
                        Column {
                            Text(match.match.label, style = MaterialTheme.typography.labelMedium, color = matchColor(match.match))
                            Text(match.why, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Why(t.today, style = MaterialTheme.typography.bodySmall)
                    if (!state.has(t)) {
                        Text("${Texts.mio(t.costMio)}, ${t.months} Monate" + if (t.stage == TechStage.RESEARCH) ". Rückschläge sind möglich." else "",
                            style = MaterialTheme.typography.bodyMedium)
                    }
                    if (blocker != null) Text(blocker, style = MaterialTheme.typography.bodyMedium, color = if (state.has(t)) Bp.Ok else Bp.Warn)
                }
            },
            confirmButton = {
                if (!state.has(t) && t !in state.research) {
                    TextButton(onClick = { onResearch(t); onClose() }, enabled = blocker == null) { Text("Erforschen") }
                }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Schließen") } },
        )
}

/** Empfohlene Technik: Name, der Grund aus deinem Netz und der Preis. */
@Composable
internal fun TechTip(state: GameState, t: Tech, m: TechMatch, onResearch: (Tech) -> RejectReason?) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { open = true }.background(Bp.SurfaceHigh).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        PicIcon(branchPic(t.branch), Bp.Ok, size = 26.dp)
        Column(Modifier.weight(1f)) {
            Text(t.label, style = MaterialTheme.typography.bodyMedium)
            Text(m.why, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
        }
        Fact(Pic.COIN, Texts.mio(t.costMio), "Kosten")
    }
    if (open) TechDialog(state, t, onResearch) { open = false }
}

@Composable
private fun TechNode(state: GameState, t: Tech, modifier: Modifier, onClick: () -> Unit) {
    val done = state.has(t)
    val left = state.research[t]
    val match = remember(state, t) { TechFit.of(state, t).match }
    val tip = remember(state, t) { TechFit.best(state).any { it.first == t } }
    val reachable = done || left != null || (t.requires.all { state.has(it) } && state.month >= t.fromMonth)
    val border: Color = when {
        done -> Bp.Ok
        left != null -> Pop.Sun
        reachable -> Bp.Accent
        else -> Bp.GridMajor
    }
    Row(
        modifier.size(nodeW, nodeH)
            .background(if (done) Color(0xFF1B4D3A) else Bp.SurfaceHigh, RoundedCornerShape(8.dp))
            .border(if (reachable) 1.5.dp else 1.dp, border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PicIcon(branchPic(t.branch), stageColor(t.stage), size = 20.dp)
        Column(Modifier.weight(1f).alpha(if (reachable) 1f else 0.6f)) {
            Text(t.label, style = MaterialTheme.typography.labelSmall, color = Bp.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    done -> "erforscht"
                    left != null -> "noch $left Mon."
                    state.month < t.fromMonth -> "ab Jahr ${t.fromMonth / 12 + 1}"
                    else -> "%.1f Mio. €".format(java.util.Locale.GERMANY, t.costMio)
                },
                style = MaterialTheme.typography.labelSmall, color = Bp.TextDim, maxLines = 1,
            )
        }
        // Haken: Nilays Empfehlung. Kreuz: passt nicht zu deiner Lage.
        if (!done && left == null && (tip || match == Match.LOW)) PicIcon(matchPic(match), matchColor(match), size = 14.dp, label = match.label)
    }
}
