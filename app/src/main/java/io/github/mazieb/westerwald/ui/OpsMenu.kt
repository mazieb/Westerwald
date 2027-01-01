package io.github.mazieb.westerwald.ui

import io.github.mazieb.westerwald.game.Ground
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.DayPlan
import io.github.mazieb.westerwald.game.Economy
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.StorageMode
import io.github.mazieb.westerwald.game.Team
import io.github.mazieb.westerwald.game.TeamTask
import io.github.mazieb.westerwald.game.Workdays
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

typealias Decide = ((GameState) -> GameState) -> Unit

/** Ab dieser Lücke lohnt es sich, den Spieler zu warnen. */
private fun matters(p: DayPlan) = abs(p.gapKw) > 0.03 * p.loadKw

private fun gapText(p: DayPlan) = when {
    !matters(p) -> "Strom reicht"
    p.gapKw > 0 -> "${Texts.power(p.gapKw)} fehlen"
    else -> "${Texts.power(-p.gapKw)} zu viel"
}

/** Leiste am unteren Rand: der nächste Tag auf einen Blick und die Knöpfe zum Weiterspielen. */
@Composable
internal fun DayBar(state: GameState, open: Boolean, onOpen: (Int) -> Unit, onNextDay: () -> Unit, onSkip: () -> Unit) {
    val plan = remember(state) { Workdays.plan(state) }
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
            modifier = Modifier.fillMaxWidth().clickable { onOpen(if ("Trupp" in top.text) 3 else 0) },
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

/** Tagesgeschäft: Handel, Kraftwerke, Speicher und Personal. */
@Composable
internal fun OpsMenu(state: GameState, sub: Int, onSub: (Int) -> Unit, decide: Decide, onPlace: (BuildOrder) -> RejectReason?) = Column(Modifier.fillMaxSize()) {
    SubTabs(listOf("Handel", "Werke", "Speicher", "Personal"), sub, onSub, listOf(Pic.TRADE, Pic.PLANT, Pic.BATTERY, Pic.HELMET))
    val plan = remember(state) { Workdays.plan(state) }
    Box(Modifier.weight(1f)) {
        key(sub) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (sub) {
                    0 -> TradePanel(state, plan, decide)
                    1 -> SchedulePanel(state, plan, decide)
                    2 -> StoragePanel(state, plan, decide)
                    else -> StaffPanel(state, decide, onPlace)
                }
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
private fun BalanceCard(state: GameState, p: DayPlan) = Card {
    Text("Plan für ${Workdays.label(state.ops.day)}", style = MaterialTheme.typography.titleSmall)
    Line("Verbrauch", power(p.loadKw), pic = Pic.HOUSE)
    Line("Wind und Sonne", power(p.renewKw), pic = Pic.WIND)
    if (state.plants.any { Workdays.controllable(it.type) }) Line("Kraftwerke", power(p.plantKw), pic = Pic.PLANT)
    if (state.plants.any { it.type.isStorage }) Line(if (p.storageKw < 0) "Speicher laden" else "Speicher", power(p.storageKw), pic = Pic.BATTERY)
    if (p.blockKw != 0.0) Line("Wochenblock", power(p.blockKw), pic = Pic.CONTRACT)
    if (p.dayAheadKw != 0.0) Line(if (p.dayAheadKw > 0) "Gekauft" else "Verkauft", power(p.dayAheadKw), pic = Pic.TRADE)
    Line(if (p.gapKw >= 0 || !matters(p)) "Fehlt noch" else "Zu viel", if (matters(p)) power(abs(p.gapKw)) else "nichts", if (matters(p)) Bp.Warn else Bp.Ok, bold = true, pic = if (matters(p)) Pic.WARN else Pic.CHECK)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TradePanel(state: GameState, p: DayPlan, decide: Decide) {
    BalanceCard(state, p)
    val price = p.priceEur
    Card {
        Text("Morgen: $price €/MWh", style = MaterialTheme.typography.titleSmall)
        Hint("Was am Ende fehlt, kostet ${(price * Workdays.SHORT_FACTOR).roundToInt()} €. Was übrig bleibt, bringt nur ${(price * Workdays.LONG_FACTOR).roundToInt()} €. Vorab verkaufter Strom bringt ${(price * Workdays.SELL_FACTOR).roundToInt()} €.")
        if (p.importRoomKw < 1) Hint("Das Überlandnetz ist gestört, es gibt keinen Handel.", Bp.Warn)
        else {
            Button({ decide(Workdays::closeGap) }, Modifier.fillMaxWidth(), enabled = matters(p)) {
                Text(if (p.gapKw >= 0) "Lücke kaufen (${Texts.money(Workdays.dayMwh(max(0.0, p.gapKw)) * price / 1e6)})" else "Überschuss verkaufen", maxLines = 1)
            }
            val step = if (p.loadKw > 20_000) 1000.0 else if (p.loadKw > 5000) 500.0 else 100.0
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(-step, step).forEach { d ->
                    OutlinedButton({ decide { Workdays.setDayAhead(it, it.ops.dayAheadKw + d) } }) { Text((if (d < 0) "− " else "+ ") + Texts.power(step), maxLines = 1) }
                }
                if (state.ops.dayAheadKw != 0.0) TextButton({ decide { Workdays.setDayAhead(it, 0.0) } }) { Text("Zurücksetzen", maxLines = 1) }
            }
        }
    }
    val gap = remember(state) { Workdays.nextWeekGapKw(state) }
    val block = remember(state) { Workdays.blockPrice(state) }
    Card {
        Text("Nächste Woche: $block €/MWh", style = MaterialTheme.typography.titleSmall)
        Hint("Gleich viel Strom für alle fünf Tage, zum heute festen Preis. Er schützt vor teuren Tagen. Voraussichtlich fehlen nächste Woche im Schnitt noch ${Texts.power(max(0.0, gap))}.")
        val bought = state.ops.blocks.filter { it.week == Workdays.nextWeek(state) }
        if (bought.isNotEmpty()) Line("Schon gekauft", "${Texts.power(bought.sumOf { it.kw })}, im Schnitt ${(bought.sumOf { it.kw * it.eur } / bought.sumOf { it.kw }).roundToInt()} €")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(0.25, 0.5, 1.0).forEach { f ->
                OutlinedButton({ decide { Workdays.buyBlock(it, gap * f) } }, enabled = gap > 100 && p.importRoomKw > 1, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("${(f * 100).toInt()} % davon", maxLines = 1) }
            }
        }
    }
    SectionTitle("Vorhersage")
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
    state.ops.last?.let { r ->
        SectionTitle("Letzter Tag (${Workdays.label(r.day)})")
        Card {
            Line("Handel", Texts.money(-r.tradeMio), pic = Pic.TRADE)
            if (r.fuelMio > 0) Line("Brennstoff und CO₂", Texts.money(-r.fuelMio), pic = Pic.FLAME)
            if (abs(r.storageMio) > 0.00005) Line("Speicher", Texts.money(r.storageMio), pic = Pic.BATTERY)
            Line("Löhne", Texts.money(-r.staffMio), pic = Pic.HELMET)
            Line("Ungeplant ${Texts.power(abs(r.imbalanceKw))}", Texts.money(-r.balancingMio), pic = Pic.WARN)
            Line("Vorteil deiner Planung", Texts.money(r.advantageMio), if (r.advantageMio >= 0) Bp.Ok else Bp.Warn, bold = true, pic = Pic.CHART)
            Hint("Verglichen mit einem Betrieb, der nichts vorab kauft und Kraftwerke nur nach dem Tagespreis laufen lässt. Im laufenden Monat zusammen: ${Texts.money(state.ops.advantageMio)}. Das Geld aus den Verträgen kommt am Monatsende.")
            r.notes.forEach { Text("• ${it.text}", style = MaterialTheme.typography.bodySmall, color = if (it.warn) Bp.Warn else Bp.Text) }
        }
    }
    Hint("Vorspulen: Ein Händlerdienst schließt jeden Tag die Lücke und nimmt dafür ${Workdays.SERVICE_EUR.roundToInt()} € je MWh. Es stoppt, sobald etwas passiert.")
}

private fun strength(f: Double) = "${(f * 20).roundToInt() * 5} %"

private fun modePic(m: StorageMode) = when (m) {
    StorageMode.CYCLE -> Pic.TRADE
    StorageMode.CHARGE -> Pic.SAVING
    StorageMode.HOLD -> Pic.PAUSE
    StorageMode.DISCHARGE -> Pic.UP
}

@Composable
private fun PlantTitle(state: GameState, p: Plant) = PlantName(p, if (Ground.isFar(state, p.stationId)) " ${Texts.at(state, p)}" else "")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchedulePanel(state: GameState, p: DayPlan, decide: Decide) {
    BalanceCard(state, p)
    val (own, weather) = state.plants.filter { !it.type.isStorage }.partition { Workdays.steerable(it) }
    SectionTitle("Fahrplan")
    if (own.isEmpty()) Card { Hint("Du hast keine Kraftwerke zum Hoch- und Herunterfahren.", Bp.TextDim) }
    own.forEach { x ->
        Card {
            PlantTitle(state, x)
            if (x.outageMonthsLeft > 0) { Hint("Defekt. Reparatur unter Personal.", Bp.Warn); return@Card }
            val cost = Economy.marginalCost(state, x)
            val level = Workdays.level(state, x)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.0 to "Aus", 0.5 to "Halbe Last", 1.0 to "Volllast").forEach { (l, name) ->
                    FilterChip(level == l, { decide { Workdays.setLevel(it, x.id, l) } }, label = { Text(name, maxLines = 1) })
                }
            }
            Line("Leistung", Texts.power(Workdays.possibleKw(state, x, p.weather) * level), pic = Pic.BOLT)
            Line("Kosten je MWh", "$cost €, Börse ${p.priceEur} €", if (cost <= p.priceEur) Bp.Ok else Bp.Warn, pic = Pic.COIN)
            if (x.id !in state.ops.running) Hint("Anfahren kostet ${Texts.money(Workdays.startEur(x) / 1e6)}. Ständiges An und Aus wird teuer.")
        }
    }
    if (own.isNotEmpty()) Hint("Der Fahrplan gilt, bis du ihn änderst.")
    if (weather.isNotEmpty()) {
        SectionTitle("Läuft von selbst")
        weather.forEach { x -> Card { PlantTitle(state, x); Line("Vorhersage", if (x.outageMonthsLeft > 0) "defekt" else Texts.power(Workdays.possibleKw(state, x, p.weather) * if (Workdays.controllable(x.type)) Workdays.level(state, x) else 1.0)) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoragePanel(state: GameState, p: DayPlan, decide: Decide) {
    BalanceCard(state, p)
    Card { Line("Börse", "${p.priceEur} €/MWh, üblich ${Economy.importPrice(state)} €", if (p.priceEur > Economy.importPrice(state)) Bp.Warn else Bp.Ok, pic = Pic.COIN) }
    val list = state.plants.filter { it.type.isStorage }
    if (list.isEmpty()) Card { Hint("Du hast noch keinen Speicher.", Bp.TextDim); Hint("Batterien und Pumpspeicher baust du im Menü Bauen. Private Heimspeicher steuern sich selbst.") }
    list.forEach { x ->
        val full = Workdays.capacityMwh(x)
        val now = Workdays.storedMwh(state, x)
        val mode = Workdays.mode(state, x)
        Card {
            PlantTitle(state, x)
            if (x.outageMonthsLeft > 0) { Hint("Defekt. Reparatur unter Personal.", Bp.Warn); return@Card }
            Line("Füllstand", "${Texts.energy(now * 1000)} von ${Texts.energy(full * 1000)}")
            LinearProgressIndicator({ if (full <= 0) 0f else (now / full).toFloat() }, Modifier.fillMaxWidth().height(6.dp), color = Bp.Accent, trackColor = Bp.Background)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StorageMode.entries.forEach { m -> FilterChip(mode == m, { decide { Workdays.setMode(it, x.id, m) } }, label = { Text(m.label, maxLines = 1) }, leadingIcon = { PicIcon(modePic(m), if (mode == m) Bp.Accent else Bp.TextDim, size = 18.dp) }) }
            }
            Hint(mode.text)
            val kw = Workdays.storageKw(state, x)
            when (mode) {
                StorageMode.CYCLE -> Workdays.cycleEur(state, x, p.priceEur, p.weather).let { Line("Erwarteter Gewinn", if (it < 1) "keiner, er bleibt stehen" else Texts.money(it / 1e6)) }
                StorageMode.CHARGE -> Line("Nimmt auf", if (kw > -1) "nichts, er ist voll" else Texts.power(-kw))
                StorageMode.DISCHARGE -> Line("Liefert", if (kw < 1) "nichts, er ist leer" else Texts.power(kw))
                StorageMode.HOLD -> Unit
            }
            Hint("Beim Laden gehen ${((1 - x.type.storageEfficiency) * 100).roundToInt()} % verloren.")
        }
    }
}

@Composable
private fun WearLine(label: String, wear: Double) {
    val c = if (wear > 75) Bp.Bad else if (wear > 55) Bp.Warn else Bp.Ok
    Line(label, "${wear.roundToInt()} % · Risiko × ${String.format(java.util.Locale.GERMANY, "%.1f", Workdays.wearFactor(wear))}", c)
    LinearProgressIndicator({ (wear / 100).toFloat() }, Modifier.fillMaxWidth().height(5.dp), color = c, trackColor = Bp.Background)
}

@Composable
private fun StaffPanel(state: GameState, decide: Decide, onPlace: (BuildOrder) -> RejectReason?) {
    val teams = state.ops.teams
    Card {
        Text("${teams.size} von ${Workdays.teamsNeeded(state)} nötigen Trupps", style = MaterialTheme.typography.titleSmall)
        Line("Lohn je Trupp im Monat", Texts.money(Workdays.teamPayMio(state)), pic = Pic.COIN)
        WearLine("Verschleiß Netz", state.ops.gridWear)
        WearLine("Verschleiß Kraftwerke", state.ops.plantWear)
        Hint("Ein Trupp hat ${Workdays.teamSize(state)} Leute. Ohne Wartung steigt der Verschleiß jeden Tag.")
        val room = teams.size < Workdays.maxTeams(state)
        OutlinedButton({ decide(Workdays::hire) }, Modifier.fillMaxWidth(), enabled = room && state.budgetMio >= Workdays.HIRE_MIO) {
            Text(if (room) "Trupp einstellen (${Texts.money(Workdays.HIRE_MIO)})" else "Mehr Trupps gibt es gerade nicht", maxLines = 1)
        }
    }
    val faults = state.stations.filter { it.outageMonthsLeft > 0 && it.kind != StationKind.INFEED }.map { BuildOrder.RepairStation(it.id) } +
        state.lines.filter { it.outageMonthsLeft > 0 }.map { BuildOrder.RepairLine(it.id) } +
        state.plants.filter { it.needsRepair }.map { BuildOrder.RepairPlant(it.id) }
    if (faults.isNotEmpty()) SectionTitle("Defekt")
    faults.forEach { o ->
        Card {
            Text(Workdays.name(state, o), style = MaterialTheme.typography.bodyMedium, color = Bp.Bad)
            val project = state.projects.firstOrNull { it.order == o }
            if (project == null) {
                val cost = GameEngine.orderCost(state, o) ?: 0.0
                Button({ onPlace(o) }, Modifier.fillMaxWidth(), enabled = GameEngine.canPayRepair(state, cost)) { PicIcon(Pic.WRENCH, Bp.Background, Modifier.padding(end = 8.dp), size = 18.dp); Text("Reparieren (${Texts.money(cost)})", maxLines = 1) }
            } else {
                val busy = teams.filter { it.task == TeamTask.PROJECT && it.projectId == project.id }
                if (busy.isEmpty()) {
                    Hint("Kein Trupp da: dauert bis Monatsende.", Bp.Warn)
                    val free = teams.filter { it.sickDays == 0 && it.task != TeamTask.PROJECT }.minByOrNull { it.fatigue }
                    if (free != null) Button({ decide { Workdays.assign(it, free.id, TeamTask.PROJECT, project.id) } }, Modifier.fillMaxWidth()) { Text("${free.name} hinschicken", maxLines = 1) }
                } else Hint("${busy.joinToString(" und ") { it.name }} arbeitet daran: ${((state.ops.work[project.id] ?: 0.0) / Workdays.REPAIR_WORK * 100).roundToInt()} % geschafft.", Bp.Accent)
            }
        }
    }
    SectionTitle("Einsatzplan")
    teams.forEach { t -> key(t.id) { TeamCard(state, t, decide) } }
    Hint("Aufgaben gelten, bis du sie änderst. Am Wochenende erholen sich alle etwas.")
}

@Composable
private fun TeamCard(state: GameState, t: Team, decide: Decide) = Card {
    var pick by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth()) {
        Text(t.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Fact(Pic.STUDY, "${(t.skill * 100).roundToInt()} %", "Können")
    }
    val c = if (t.fatigue > Workdays.TIRED) Bp.Bad else if (t.fatigue > 50) Bp.Warn else Bp.Ok
    if (t.sickDays > 0) Hint("Krank, noch ${t.sickDays} ${if (t.sickDays == 1) "Tag" else "Tage"}.", Bp.Warn)
    Line("Erschöpfung", "${t.fatigue.roundToInt()} %" + if (t.fatigue > Workdays.TIRED) ", halbe Kraft" else "", c)
    LinearProgressIndicator({ (t.fatigue / 100).toFloat() }, Modifier.fillMaxWidth().height(5.dp), color = c, trackColor = Bp.Background)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TeamTask.entries.forEach { task ->
            val on = t.task == task
            val possible = task != TeamTask.PROJECT || state.projects.isNotEmpty()
            Box(
                Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Bp.Accent else Bp.Surface)
                    .selectable(on, enabled = possible, role = Role.RadioButton) { if (task == TeamTask.PROJECT) pick = !pick else { pick = false; decide { Workdays.assign(it, t.id, task) } } }
                    .semantics { contentDescription = task.label },
                contentAlignment = Alignment.Center,
            ) { PicIcon(Pic.of(task), if (on) Bp.Background else if (possible) Bp.Text else Bp.Disabled, size = 22.dp) }
        }
    }
    if (pick) {
        Hint("Auf welche Baustelle?", Bp.Accent)
        state.projects.forEach { p ->
            FilterChip(t.task == TeamTask.PROJECT && t.projectId == p.id, { pick = false; decide { Workdays.assign(it, t.id, TeamTask.PROJECT, p.id) } }, label = { Text(Texts.projectName(p.order, state), maxLines = 1) })
        }
    }
    val site = state.projects.firstOrNull { it.id == t.projectId }?.takeIf { t.task == TeamTask.PROJECT }
    Text(if (site != null) Texts.projectName(site.order, state) else t.task.label, style = MaterialTheme.typography.bodySmall, color = Bp.Accent)
    Hint(t.task.text)
    if (state.ops.teams.size > 1) {
        TextButton({ if (sure) decide { Workdays.dismiss(it, t.id) } else sure = true }) {
            Text(if (sure) "Wirklich entlassen? Abfindung ${Texts.money(Workdays.teamPayMio(state))}" else "Entlassen", maxLines = 1, color = if (sure) Bp.Bad else Bp.TextDim)
        }
    }
}
