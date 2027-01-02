package io.github.mazieb.westerwald.ui

import io.github.mazieb.westerwald.game.Ground
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.DayPlan
import io.github.mazieb.westerwald.game.Economy
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.StorageMode
import io.github.mazieb.westerwald.game.TradePlan
import io.github.mazieb.westerwald.game.CrewFocus
import io.github.mazieb.westerwald.game.CrewSize
import io.github.mazieb.westerwald.game.Workdays
import kotlin.math.abs
import kotlin.math.roundToInt

typealias Decide = ((GameState) -> GameState) -> Unit

/** Ab dieser Lücke lohnt es sich, den Spieler zu warnen. */
private fun matters(p: DayPlan) = abs(p.gapKw) > 0.03 * p.loadKw

private fun gapText(p: DayPlan): String {
    val trade = p.blockKw + p.dayAheadKw
    return when {
        matters(p) && p.gapKw > 0 -> "${Texts.power(p.gapKw)} fehlen"
        matters(p) -> "${Texts.power(-p.gapKw)} zu viel"
        trade > 1 -> "Zukauf ${Texts.power(trade)}"
        trade < -1 -> "Verkauf ${Texts.power(-trade)}"
        else -> "Strom reicht"
    }
}

/** Leiste am unteren Rand: der nächste Tag auf einen Blick und die Knöpfe zum Weiterspielen. */
@Composable
internal fun DayBar(state: GameState, open: Boolean, onOpen: (Int) -> Unit, onNextDay: () -> Unit, onSkip: () -> Unit) {
    val plan = remember(state) { Workdays.traded(state) }
    val notes = state.ops.last?.notes.orEmpty()
    val top = notes.firstOrNull { it.warn } ?: notes.firstOrNull()
    val tight = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        val c = if (matters(plan)) Bp.Warn else Bp.Ok
        Row(Modifier.fillMaxWidth().clickable { onOpen(0) }.padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Fact(if (matters(plan)) Pic.WARN else Pic.CHECK, gapText(plan), "Plan für ${Workdays.label(state.ops.day)}", color = c, tint = c)
            Fact(Pic.COIN, "${plan.priceEur} €/MWh", "Börsenpreis", color = Bp.TextDim)
        }
        if (top != null) Text(
            top.text, style = MaterialTheme.typography.labelSmall, color = if (top.warn) Bp.Warn else Bp.TextDim, maxLines = 2,
            modifier = Modifier.fillMaxWidth().clickable { onOpen(0) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton({ onOpen(-1) }, Modifier.weight(1.1f), contentPadding = tight) {
                PicIcon(if (open) Pic.CROSS else Pic.CONTROL, Bp.Accent, Modifier.padding(end = 6.dp), size = 20.dp)
                Text(if (open) "Zu" else "Betrieb", maxLines = 1, softWrap = false)
            }
            Button(onNextDay, Modifier.weight(1.5f), contentPadding = tight) {
                PicIcon(Pic.PLAY, Bp.Background, Modifier.padding(end = 6.dp), size = 16.dp)
                Text("Nächster Tag", maxLines = 1, softWrap = false)
            }
            OutlinedButton(onSkip, Modifier.weight(0.6f).semantics { contentDescription = "Vorspulen" }, contentPadding = tight) { PicIcon(Pic.FAST, Bp.Accent, size = 22.dp) }
        }
    }
}

/** Betrieb: Du gibst die Linie vor, der Alltag läuft von allein. */
@Composable
internal fun OpsMenu(state: GameState, sub: Int, onSub: (Int) -> Unit, decide: Decide) = Column(Modifier.fillMaxSize()) {
    SubTabs(listOf("Vorgaben", "Kraftwerke"), sub, onSub, listOf(Pic.CONTROL, Pic.PLANT))
    val plan = remember(state) { Workdays.traded(state) }
    Box(Modifier.weight(1f)) {
        key(sub) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (sub == 0) RulesPanel(state, plan, decide) else PlantsPanel(state, plan, decide)
            }
        }
    }
}

@Composable
private fun Line(label: String, value: String, color: Color = Bp.Text, bold: Boolean = false, pic: Pic? = null) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    if (pic != null) PicIcon(pic, Bp.TextDim, Modifier.padding(end = 8.dp), size = 17.dp)
    val w = if (bold) FontWeight.Bold else FontWeight.Normal
    Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = w, modifier = Modifier.weight(1f))
    Text(value, style = MaterialTheme.typography.bodySmall, color = color, fontWeight = w)
}

/** Erklärungen stehen hinter dem Fragezeichen, Warnungen (mit Farbe) sind immer zu sehen. */
@Composable
private fun Hint(text: String, color: Color? = null) =
    if (color == null) Why(text) else Text(text, style = MaterialTheme.typography.labelSmall, color = color)

private fun power(kw: Double) = (if (kw < -0.5) "−" else "") + Texts.power(abs(kw))

@Composable
private fun RulesPanel(state: GameState, p: DayPlan, decide: Decide) {
    val o = state.ops
    SectionTitle("Strom einkaufen")
    Card {
        Choices(TradePlan.entries, o.trade, { it.label }, { when (it) { TradePlan.SAFE -> Pic.CONTRACT; TradePlan.MIXED -> Pic.TRADE; TradePlan.SPOT -> Pic.CHART } }) { c -> decide { Workdays.setTrade(it, c) } }
        Text(o.trade.short, style = MaterialTheme.typography.bodySmall)
        Hint(o.trade.text)
    }
    SectionTitle("Trupps")
    Card {
        Choices(CrewFocus.entries, o.focus, { it.label }, { when (it) { CrewFocus.CARE -> Pic.WRENCH; CrewFocus.HELP -> Pic.BELL; CrewFocus.BUILD -> Pic.BUILD } }) { c -> decide { Workdays.setFocus(it, c) } }
        Text(o.focus.short, style = MaterialTheme.typography.bodySmall)
        Hint(o.focus.text)
        Choices(CrewSize.entries, o.crew, { it.label }, { null }) { c -> decide { Workdays.setCrew(it, c) } }
        val goal = Workdays.crewGoal(state)
        Line(if (o.teams.size == goal) "$goal Trupps" else "${o.teams.size} von $goal Trupps", "${Texts.money(Workdays.teamPayMio(state) * goal)} im Monat", pic = Pic.HELMET)
        WearLine("Verschleiß Netz", o.gridWear)
        WearLine("Verschleiß Kraftwerke", o.plantWear)
        Hint("Einteilen, ausruhen und einstellen läuft von allein. Einstellen kostet ${Texts.money(Workdays.HIRE_MIO)}, Verkleinern einen Monatslohn je Trupp.")
    }
    SectionTitle("Reparaturen")
    Card {
        Choices(listOf(true, false), o.repair, { if (it) "Sofort" else "Ich entscheide" }, { if (it) Pic.WRENCH else Pic.PAUSE }) { c -> decide { Workdays.setRepair(it, c) } }
        Text(if (o.repair) "Die Trupps reparieren, solange Geld da ist." else "Du beauftragst jede Reparatur unter Bauen.", style = MaterialTheme.typography.bodySmall)
    }
    TreeNode("Zahlen", Pic.CHART, "Plan für morgen und Vorhersage") {
        Card {
            Text("Plan für ${Workdays.label(o.day)}", style = MaterialTheme.typography.titleSmall)
            Line("Verbrauch", power(p.loadKw), pic = Pic.HOUSE)
            Line("Wind und Sonne", power(p.renewKw), pic = Pic.WIND)
            if (state.plants.any { Workdays.controllable(it.type) }) Line("Kraftwerke", power(p.plantKw), pic = Pic.PLANT)
            if (state.plants.any { it.type.isStorage }) Line(if (p.storageKw < 0) "Speicher laden" else "Speicher", power(p.storageKw), pic = Pic.BATTERY)
            if (p.blockKw != 0.0) Line("Vorwoche gekauft", power(p.blockKw), pic = Pic.CONTRACT)
            if (p.dayAheadKw != 0.0) Line(if (p.dayAheadKw > 0) "Für morgen gekauft" else "Für morgen verkauft", power(abs(p.dayAheadKw)), pic = Pic.TRADE)
            if (matters(p)) Line(if (p.gapKw > 0) "Fehlt noch" else "Zu viel", power(abs(p.gapKw)), Bp.Warn, bold = true, pic = Pic.WARN)
        }
        val days = remember(state) { Workdays.outlook(state) }
        val usual = Economy.importPrice(state)
        Card {
            days.forEach { d ->
                Row(Modifier.fillMaxWidth()) {
                    Text(Workdays.WEEKDAYS[d.day % Workdays.WEEK], style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(0.5f))
                    Fact(Pic.WIND, strength(d.weather.wind), "Wind", modifier = Modifier.weight(1f))
                    Fact(Pic.SUN, strength(d.weather.sun), "Sonne", modifier = Modifier.weight(1f))
                    Text("${d.priceEur} €", style = MaterialTheme.typography.bodySmall, color = if (d.priceEur >= 1.2 * usual) Bp.Warn else if (d.priceEur <= 0.85 * usual) Bp.Ok else Bp.Text)
                }
            }
            Hint("Wind und Sonne in Prozent des Üblichen für diesen Monat. Je weiter weg, desto unsicherer. Üblicher Preis: $usual €/MWh.")
        }
        if (o.doneDays > 0) Card {
            Text("Diesen Monat bisher", style = MaterialTheme.typography.titleSmall)
            Line("Handel", Texts.money(-o.tradeMio), pic = Pic.TRADE)
            if (o.fuelMio != 0.0) Line("Kraftwerke und Speicher", Texts.money(-o.fuelMio), pic = Pic.FLAME)
            Line("Löhne", Texts.money(-o.staffMio), pic = Pic.HELMET)
            Hint("Das Geld aus den Verträgen kommt am Monatsende.")
        }
    }
}

private fun strength(f: Double) = "${(f * 20).roundToInt() * 5} %"

private fun modePic(m: StorageMode) = when (m) {
    StorageMode.CYCLE -> Pic.CONTROL
    StorageMode.CHARGE -> Pic.SAVING
    StorageMode.HOLD -> Pic.PAUSE
    StorageMode.DISCHARGE -> Pic.UP
}

@Composable
private fun PlantTitle(state: GameState, p: Plant) = PlantName(p, if (Ground.isFar(state, p.stationId)) " ${Texts.at(state, p)}" else "")

@Composable
private fun PlantsPanel(state: GameState, p: DayPlan, decide: Decide) {
    val (own, rest) = state.plants.filter { it.type.isStorage || Workdays.steerable(it) }.sortedBy { it.type.isStorage } to
        state.plants.filter { !it.type.isStorage && !Workdays.steerable(it) }
    Hint("Auf „Auto“ laufen Kraftwerke, solange ihr Strom billiger ist als der übliche Zukauf. Speicher laden billig und entladen teuer. Ein Eingriff gilt, bis du wieder „Auto“ wählst.")
    if (state.plants.isEmpty()) Text("Du hast noch keine Kraftwerke.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
    own.forEach { x ->
        key(x.id) {
            Card {
                PlantTitle(state, x)
                if (x.outageMonthsLeft > 0) Hint("Defekt", Bp.Warn)
                else {
                    if (x.type.isStorage) StorageBody(state, x, decide) else PlantBody(state, p, x, decide)
                }
            }
        }
    }
    if (rest.isNotEmpty()) TreeNode("Läuft immer von selbst (${rest.size})", Pic.WIND, "Wetter, Verbund und Anbieter") {
        rest.forEach { x -> Card { PlantTitle(state, x); Line("Vorhersage", if (x.outageMonthsLeft > 0) "defekt" else Texts.power(Workdays.possibleKw(state, x, p.weather) * if (Workdays.controllable(x.type)) Workdays.level(state, x) else 1.0)) } }
    }
}

@Composable
private fun PlantBody(state: GameState, p: DayPlan, x: Plant, decide: Decide) {
    val cost = Economy.marginalCost(state, x)
    val level = Workdays.level(state, x)
    val manual = Workdays.manual(state, x)
    Choices(listOf(null, 0.0, 0.5, 1.0), level.takeIf { manual }, { when (it) { null -> "Auto"; 0.0 -> "Aus"; 0.5 -> "Halb"; else -> "Voll" } }, { null }) { l -> decide { Workdays.setLevel(it, x.id, l) } }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Fact(Pic.BOLT, if (level == 0.0) "steht" else Texts.power(Workdays.possibleKw(state, x, p.weather) * level), "Leistung")
        Fact(Pic.COIN, "$cost €/MWh", "Kosten je MWh", color = if (cost <= p.priceEur) Bp.Ok else Bp.Warn)
    }
    if (x.id !in state.ops.running) Hint("Anfahren kostet ${Texts.money(Workdays.startEur(x) / 1e6)}. Ständiges An und Aus wird teuer.")
}

@Composable
private fun StorageBody(state: GameState, x: Plant, decide: Decide) {
    val full = Workdays.capacityMwh(x)
    val now = Workdays.storedMwh(state, x)
    val mode = Workdays.mode(state, x)
    val manual = Workdays.manual(state, x)
    Choices(StorageMode.entries, if (manual) mode else StorageMode.CYCLE, { it.label }, { null }) { m -> decide { Workdays.setMode(it, x.id, m.takeIf { it != StorageMode.CYCLE }) } }
    LinearProgressIndicator({ if (full <= 0) 0f else (now / full).toFloat() }, Modifier.fillMaxWidth().height(6.dp), color = Bp.Accent, trackColor = Bp.Background)
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Fact(Pic.BATTERY, "${Texts.energy(now * 1000)} von ${Texts.energy(full * 1000)}", "Füllstand")
        PicIcon(modePic(mode), Bp.TextDim, size = 17.dp, label = if (mode == StorageMode.CYCLE) "Lädt mittags, entlädt abends" else mode.label)
    }
    Hint(mode.text + " Beim Laden gehen ${((1 - x.type.storageEfficiency) * 100).roundToInt()} % verloren.")
}

@Composable
private fun WearLine(label: String, wear: Double) {
    val c = if (wear > 75) Bp.Bad else if (wear > 55) Bp.Warn else Bp.Ok
    Line(label, "${wear.roundToInt()} % · Risiko × ${String.format(java.util.Locale.GERMANY, "%.1f", Workdays.wearFactor(wear))}", c)
    LinearProgressIndicator({ (wear / 100).toFloat() }, Modifier.fillMaxWidth().height(5.dp), color = c, trackColor = Bp.Background)
}
