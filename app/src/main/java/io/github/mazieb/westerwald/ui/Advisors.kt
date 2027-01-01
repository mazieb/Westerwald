package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.Advice
import io.github.mazieb.westerwald.game.AdviceKind
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.Rules
import io.github.mazieb.westerwald.game.Society
import io.github.mazieb.westerwald.game.Tech
import io.github.mazieb.westerwald.game.Workdays
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

// ---- Erklärungen auf Wunsch -------------------------------------------------------------

/** Erklärtexte sind ausgeblendet, bis der Spieler auf das Fragezeichen tippt. Der Schalter gilt überall. */
class Explain(val on: Boolean, val toggle: () -> Unit)

val LocalExplain = compositionLocalOf { Explain(false) {} }

/** Ein Erklärtext. Er erscheint nur, wenn Erklärungen eingeschaltet sind. */
@Composable
fun Why(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.labelSmall, color: Color = Bp.TextDim) {
    if (LocalExplain.current.on) Text(text, modifier, color = color, style = style)
}

@Composable
fun HelpToggle(modifier: Modifier = Modifier) {
    val e = LocalExplain.current
    Box(
        modifier.size(44.dp).clip(CircleShape).clickable(onClick = e.toggle).semantics { contentDescription = if (e.on) "Erklärungen ausblenden" else "Erklärungen einblenden" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(30.dp).background(if (e.on) Bp.Accent else Bp.SurfaceHigh, CircleShape), contentAlignment = Alignment.Center) {
            PicIcon(Pic.HELP, if (e.on) Bp.Background else Bp.Accent, size = 18.dp)
        }
    }
}

/** Symbol mit Wert. [label] sagt dem Bildschirmleser, was das Symbol heißt. */
@Composable
fun Fact(pic: Pic, value: String, label: String, color: Color = Bp.Text, tint: Color = Bp.TextDim, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PicIcon(pic, tint, size = 15.dp, label = label)
        Text(value, style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1)
    }
}

// ---- Berater ----------------------------------------------------------------------------

/** Was eine Person zu sagen hat. [color] ist null, wenn nichts anliegt. */
internal class Say(val short: String, val long: String = "", val mood: Mood = Mood.HAPPY, val color: Color? = null, val advice: Advice? = null)

internal fun speaker(k: AdviceKind): Person = when (k) {
    AdviceKind.REPAIR, AdviceKind.AGING -> Person.BRUNO
    AdviceKind.BLACKOUT, AdviceKind.OVERLOAD, AdviceKind.OK -> Person.GRETA
    AdviceKind.FEE, AdviceKind.MONEY -> Person.KLARA
    AdviceKind.ANGER -> Person.OTTO
    AdviceKind.SAVING -> Person.NILAY
}

private fun line(a: Advice): Say = when (a.kind) {
    AdviceKind.REPAIR, AdviceKind.BLACKOUT -> Say(a.short, a.text, Mood.ALARMED, Bp.Bad, a)
    AdviceKind.OVERLOAD, AdviceKind.AGING, AdviceKind.FEE, AdviceKind.MONEY, AdviceKind.ANGER -> Say(a.short, a.text, Mood.WORRIED, Bp.Warn, a)
    AdviceKind.OK, AdviceKind.SAVING -> Say(a.short, a.text, Mood.HAPPY, Bp.Ok, a)
}

/** Ein Satz zur Lage, wenn die Person keinen dringenden Hinweis hat. */
internal fun smallTalk(who: Person, state: GameState, report: MonthReport?): Say = when (who) {
    Person.GRETA -> Say(if (report == null) "Das Netz läuft. Noch habe ich keine Messwerte." else "Das Netz läuft rund.")
    Person.BRUNO -> state.projects.size.let { n -> Say(if (n == 0) "Alles heil. Sollen wir etwas bauen?" else if (n == 1) "Eine Baustelle läuft." else "$n Baustellen laufen.") }
    Person.KLARA -> report?.netMio.let { net ->
        if (net == null) Say("Die Kasse stimmt. Am Monatsende rechne ich ab.")
        else if (net < 0) Say("Letzten Monat: ${Texts.money(net)}. Das geht nicht lange gut.", mood = Mood.WORRIED)
        else Say("Letzten Monat blieben ${Texts.money(net)} übrig.")
    }
    Person.NILAY -> state.research.entries.minByOrNull { it.value }.let { r ->
        when {
            r != null -> Say("${r.key.label}: noch ${if (r.value == 1) "1 Monat" else "${r.value} Monate"}.")
            Tech.entries.any { techBlocker(state, it) == null } -> Say("Im Labor ist Platz. Was erforschen wir?")
            else -> Say("Ich beobachte die neue Technik.")
        }
    }
    Person.OTTO -> Rules.REELECTION_TRUST.roundToInt().let { goal ->
        if (state.mayorTrust >= goal) Say("Weiter so! Dann werden wir wiedergewählt.") else Say("Mir fehlen noch ${max(1, (goal - state.mayorTrust).roundToInt())} Punkte Vertrauen.", mood = Mood.WORRIED)
    }
}

internal fun mayorMood(state: GameState): Mood = when {
    state.mayorTrust >= Rules.REELECTION_TRUST -> Mood.HAPPY
    state.mayorTrust >= Rules.REELECTION_TRUST - 15 -> Mood.WORRIED
    else -> Mood.ALARMED
}

/** Name und daneben die Funktion, zum Beispiel „Greta · Netzmeisterin“. */
@Composable
internal fun NameAndRole(who: Person, color: Color, style: TextStyle = MaterialTheme.typography.labelSmall) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(who.first, Modifier.alignByBaseline(), style = style, color = color, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(who.role, Modifier.alignByBaseline(), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim, maxLines = 1)
    }
}

/** Die Person sagt einen kurzen Satz. Mit eingeschalteten Erklärungen steht der ganze Hinweis darunter. */
@Composable
internal fun Bubble(who: Person, l: Say, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(topStart = 2.dp, topEnd = 12.dp, bottomStart = 12.dp, bottomEnd = 12.dp)
    Row(
        modifier.clip(shape).background(Bp.SurfaceHigh).let { if (onClick != null) it.clickable(onClick = onClick) else it }.heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            NameAndRole(who, l.color ?: Bp.TextDim)
            Text(l.short, style = MaterialTheme.typography.bodySmall, color = Bp.Text)
            if (l.long.isNotEmpty() && l.long != l.short) Why(l.long)
        }
        if (onClick != null) PicIcon(if (l.advice?.kind == AdviceKind.REPAIR) Pic.WRENCH else Pic.NEXT, l.color ?: Bp.Accent, size = 20.dp)
    }
}

/** Das Team unter der Karte. Der Ring zeigt, wer etwas auf dem Herzen hat. Antippen lässt die Person sprechen, noch einmal den nächsten Hinweis. */
@Composable
internal fun AdvisorTeam(state: GameState, report: MonthReport?, advice: List<Advice>, onAdvice: (Advice) -> Unit, onVisit: (Person) -> Unit) {
    val lines = remember(state, report, advice) {
        val by = advice.filter { it.kind != AdviceKind.OK }.groupBy { speaker(it.kind) }
        Person.entries.associateWith { p -> by[p]?.map(::line) ?: listOf(smallTalk(p, state, report)) }
    }
    val urgent = advice.firstOrNull()?.let { speaker(it.kind) } ?: Person.GRETA
    // Kommt etwas Neues, meldet sich wieder die Person mit dem dringendsten Hinweis.
    val news = advice.firstOrNull()?.let { "${it.kind} ${it.stationId} ${it.lineId}" }
    var who by remember(news) { mutableStateOf(urgent) }
    var nr by remember(news) { mutableIntStateOf(0) }
    val own = lines.getValue(who)
    val l = own[nr % own.size]
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Person.entries.forEach { p ->
            val ls = lines.getValue(p)
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { if (p == who) nr++ else { who = p; nr = 0 } }
                    .background(if (p == who) Bp.SurfaceHigh else Color.Transparent).padding(vertical = 4.dp)
                    .semantics { contentDescription = "${p.first}, ${p.role}" },
                contentAlignment = Alignment.Center,
            ) {
                Box {
                    Face(p, if (p == Person.OTTO && ls[0].color == null) mayorMood(state) else ls[0].mood, size = 46.dp, ring = ls[0].color ?: Bp.GridMajor)
                    if (ls.size > 1) Box(Modifier.align(Alignment.TopEnd).size(18.dp).background(ls[0].color ?: Bp.Accent, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${ls.size}", style = MaterialTheme.typography.labelSmall, color = Bp.Background, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        HelpToggle()
    }
    Bubble(who, l, Modifier.fillMaxWidth()) { l.advice?.let(onAdvice) ?: onVisit(who) }
}

/** Wer in welchem Menü zuständig ist. */
internal fun guide(menu: Menu, sub: Int): Person = when (menu) {
    Menu.BUILD -> Person.BRUNO
    Menu.NETWORK -> Person.GRETA
    Menu.COSTS -> if (sub == 3) Person.NILAY else Person.KLARA
    Menu.POLITICS -> Person.OTTO
    Menu.TECH -> Person.NILAY
    Menu.OPS -> when (sub) { 0 -> Person.KLARA; 3 -> Person.BRUNO; else -> Person.GRETA }
}

private fun count(n: Int, one: String, many: String) = if (n == 1) "Ein $one" else "$n $many"

private fun guideLine(menu: Menu, sub: Int, state: GameState, report: MonthReport?): Say {
    val broken = state.stations.count { it.outageMonthsLeft > 0 } + state.lines.count { it.outageMonthsLeft > 0 } + state.plants.count { it.needsRepair }
    return when (menu) {
        Menu.BUILD -> if (sub == 1) Say("Wo passt es am besten? Tippe auf die Karte.") else if (broken > 0) Say("${count(broken, "Teil ist", "Teile sind")} kaputt!", mood = Mood.ALARMED) else smallTalk(Person.BRUNO, state, report)
        Menu.NETWORK -> when (sub) {
            0 -> {
                val full = report?.let { r -> (r.transformerUtilization.values + r.lineUtilization.values).count { it >= 0.999 } } ?: 0
                if (full > 0) Say("${count(full, "Teil ist", "Teile sind")} voll. Rot zuerst!", mood = Mood.WORRIED) else Say("Rot ist voll, gelb wird knapp.")
            }
            1 -> Say("Reicht der Strom zu jeder Zeit?")
            else -> if (broken > 0) Say("${count(broken, "Teil ist", "Teile sind")} kaputt!", mood = Mood.ALARMED) else Say("Alles heil.")
        }
        Menu.COSTS -> when (sub) {
            0 -> smallTalk(Person.KLARA, state, report)
            1 -> if (state.feePerMwh > state.fairFee) Say("Das ist den Leuten zu teuer.", mood = Mood.WORRIED) else Say("Damit sind die Kunden zufrieden.")
            2 -> Say("Die teuerste Quelle setzt den Preis.")
            else -> Say("So sparst du Geld und CO₂.")
        }
        Menu.POLITICS -> if (state.zoneOffer) Say("Ein Nachbarort will mitmachen!") else Society.angryTotal(state).let { n -> if (n > 0) Say("${count(n, "Bürger ist", "Bürger sind")} wütend.", mood = if (n >= 4) Mood.ALARMED else Mood.WORRIED) else smallTalk(Person.OTTO, state, report) }
        Menu.TECH -> smallTalk(Person.NILAY, state, report)
        Menu.OPS -> when (sub) {
            0 -> Workdays.plan(state).let { p ->
                if (abs(p.gapKw) <= 0.03 * p.loadKw) Say("Für morgen passt alles.")
                else if (p.gapKw > 0) Say("Uns fehlen ${Texts.power(p.gapKw)} für morgen.", mood = Mood.WORRIED) else Say("Wir haben ${Texts.power(-p.gapKw)} übrig. Verkaufen?")
            }
            1 -> Say("Was soll morgen laufen?")
            2 -> Say("Billig laden, teuer entladen.")
            else -> state.ops.teams.count { it.sickDays == 0 && it.fatigue > Workdays.TIRED }.let { n -> if (n > 0) Say("${count(n, "Trupp ist", "Trupps sind")} erschöpft.", mood = Mood.WORRIED) else Say("Die Trupps sind bereit.") }
        }
    }
}

/** Kopf jedes Menüs: Wer zuständig ist, sagt in einem Satz, wie es steht. Daneben das Fragezeichen für alle Erklärungen. */
@Composable
internal fun PageGuide(menu: Menu, sub: Int, state: GameState, report: MonthReport?) {
    val who = guide(menu, sub)
    val l = remember(menu, sub, state, report) { guideLine(menu, sub, state, report) }
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Face(who, l.mood, size = 46.dp)
        Bubble(who, l, Modifier.weight(1f))
        HelpToggle()
    }
}
