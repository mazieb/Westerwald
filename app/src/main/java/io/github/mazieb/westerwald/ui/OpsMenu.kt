package io.github.mazieb.westerwald.ui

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
    p.gapKw > 0 -> "${Texts.power(p.gapKw)} fehlen noch"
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
        Text(
            "${Workdays.label(state.ops.day)}: ${gapText(plan)} · Börse ${plan.priceEur} €/MWh",
            style = MaterialTheme.typography.labelMedium, color = if (matters(plan)) Bp.Warn else Bp.Ok, maxLines = 1,
            modifier = Modifier.fillMaxWidth().clickable { onOpen(0) },
        )
        if (top != null) Text(
            top.text, style = MaterialTheme.typography.labelSmall, color = if (top.warn) Bp.Warn else Bp.TextDim, maxLines = 2,
            modifier = Modifier.fillMaxWidth().clickable { onOpen(if ("Trupp" in top.text) 3 else 0) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton({ onOpen(-1) }, Modifier.weight(1f), contentPadding = tight) { Text(if (open) "Schließen" else "Betrieb", maxLines = 1, softWrap = false) }
            Button(onNextDay, Modifier.weight(1.35f), contentPadding = tight) { Text("Nächster Tag", maxLines = 1, softWrap = false) }
            OutlinedButton(onSkip, Modifier.weight(1.05f), contentPadding = tight) { Text("Vorspulen", maxLines = 1, softWrap = false) }
        }
    }
}

/** Tagesgeschäft: Handel, Kraftwerke, Speicher und Personal. */
@Composable
internal fun OpsMenu(state: GameState, sub: Int, onSub: (Int) -> Unit, decide: Decide, onPlace: (BuildOrder) -> RejectReason?) = Column(Modifier.fillMaxSize()) {
    SubTabs(listOf("Handel", "Werke", "Speicher", "Personal"), sub, onSub)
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
private fun Line(label: String, value: String, color: Color = Bp.Text, bold: Boolean = false) = Row(Modifier.fillMaxWidth()) {
    val w = if (bold) FontWeight.Bold else FontWeight.Normal
    Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = w, modifier = Modifier.weight(1f))
    Text(value, style = MaterialTheme.typography.bodySmall, color = color, fontWeight = w)
}

@Composable
private fun Hint(text: String, color: Color = Bp.TextDim) = Text(text, style = MaterialTheme.typography.labelSmall, color = color)

private fun power(kw: Double) = (if (kw < -0.5) "−" else "") + Texts.power(abs(kw))

@Composable
private fun BalanceCard(state: GameState, p: DayPlan) = Card {
    Text("Plan für ${Workdays.label(state.ops.day)}", style = MaterialTheme.typography.titleSmall)
    Line("Verbrauch", power(p.loadKw))
    Line("Wind, Sonne und Wasser", power(p.renewKw))
    if (state.plants.any { Workdays.controllable(it.type) }) Line("Kraftwerke nach Fahrplan", power(p.plantKw))
    if (state.plants.any { it.type.isStorage }) Line(if (p.storageKw < 0) "Speicher laden" else "Speicher", power(p.storageKw))
    if (p.blockKw != 0.0) Line("Wochenblock", power(p.blockKw))
    if (p.dayAheadKw != 0.0) Line(if (p.dayAheadKw > 0) "Für den Tag gekauft" else "Für den Tag verkauft", power(p.dayAheadKw))
    Line(if (p.gapKw >= 0 || !matters(p)) "Fehlt noch" else "Zu viel", if (matters(p)) power(abs(p.gapKw)) else "nichts", if (matters(p)) Bp.Warn else Bp.Ok, bold = true)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TradePanel(state: GameState, p: DayPlan, decide: Decide) {
    BalanceCard(state, p)
    val price = p.priceEur
    Card {
        Text("Tageshandel: $price €/MWh", style = MaterialTheme.typography.titleSmall)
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
        Text("Block für nächste Woche: $block €/MWh", style = MaterialTheme.typography.titleSmall)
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
                Text("Wind ${strength(d.weather.wind)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.7f), maxLines = 1)
                Text("Sonne ${strength(d.weather.sun)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1.8f), maxLines = 1)
                Text("${d.priceEur} €", style = MaterialTheme.typography.bodySmall, color = if (d.priceEur >= 1.2 * usual) Bp.Warn else if (d.priceEur <= 0.85 * usual) Bp.Ok else Bp.Text)
            }
        }
        Hint("Wind und Sonne in Prozent des Üblichen für diesen Monat. Je weiter weg, desto unsicherer. Üblicher Preis: $usual €/MWh.")
    }
    state.ops.last?.let { r ->
        SectionTitle("Letzter Tag (${Workdays.label(r.day)})")
        Card {
            Line("Handel", Texts.money(-r.tradeMio))
            if (r.fuelMio > 0) Line("Brennstoff, CO₂ und Anfahren", Texts.money(-r.fuelMio))
            if (abs(r.storageMio) > 0.00005) Line("Speicher", Texts.money(r.storageMio))
            Line("Löhne", Texts.money(-r.staffMio))
            Line("Ungeplant ${if (r.imbalanceKw >= 0) "nachgekauft" else "abgegeben"}: ${Texts.power(abs(r.imbalanceKw))}", "Aufpreis ${Texts.money(r.balancingMio)}")
            Line("Vorteil deiner Planung", Texts.money(r.advantageMio), if (r.advantageMio >= 0) Bp.Ok else Bp.Warn, bold = true)
            Hint("Verglichen mit einem Betrieb, der nichts vorab kauft und Kraftwerke nur nach dem Tagespreis laufen lässt. Im laufenden Monat zusammen: ${Texts.money(state.ops.advantageMio)}. Das Geld aus den Verträgen kommt am Monatsende.")
            r.notes.forEach { Text("• ${it.text}", style = MaterialTheme.typography.bodySmall, color = if (it.warn) Bp.Warn else Bp.Text) }
        }
    }
    Hint("Vorspulen: Ein Händlerdienst schließt jeden Tag die Lücke und nimmt dafür ${Workdays.SERVICE_EUR.roundToInt()} € je MWh. Es stoppt, sobald etwas passiert.")
}

private fun strength(f: Double) = "${(f * 20).roundToInt() * 5} %"

@Composable
private fun PlantTitle(state: GameState, p: Plant) =
    Text("${p.type.label} ${Texts.power(p.capacityKw)} ${Texts.at(state, p.stationId, p.type)}", style = MaterialTheme.typography.titleSmall)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchedulePanel(state: GameState, p: DayPlan, decide: Decide) {
    BalanceCard(state, p)
    val (own, weather) = state.plants.filter { !it.type.isStorage }.partition { Workdays.controllable(it.type) }
    SectionTitle("Fahrplan")
    if (own.isEmpty()) Card { Hint("Du hast keine Kraftwerke, die sich hoch- und herunterfahren lassen. Kohle, Gas, Biogas und Geothermie baust du im Menü Bauen.") }
    own.forEach { x ->
        Card {
            PlantTitle(state, x)
            if (x.outageMonthsLeft > 0) { Hint("Defekt. Reparatur unter Personal.", Bp.Warn); return@Card }
            val cost = Economy.marginalCost(state, x.type)
            val level = Workdays.level(state, x)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0.0 to "Aus", 0.5 to "Halbe Last", 1.0 to "Volllast").forEach { (l, name) ->
                    FilterChip(level == l, { decide { Workdays.setLevel(it, x.id, l) } }, label = { Text(name, maxLines = 1) })
                }
            }
            Line("Läuft mit", Texts.power(Workdays.possibleKw(state, x, p.weather) * level))
            Line("Kosten je MWh", "$cost € (Börse ${p.priceEur} €)", if (cost <= p.priceEur) Bp.Ok else Bp.Warn)
            if (x.id !in state.ops.running) Hint("Anfahren kostet ${Texts.money(Workdays.startEur(x) / 1e6)}. Ständiges An und Aus wird teuer.")
        }
    }
    if (own.isNotEmpty()) Hint("Der Fahrplan gilt, bis du ihn änderst.")
    if (weather.isNotEmpty()) {
        SectionTitle("Wetterabhängig")
        weather.forEach { x -> Card { PlantTitle(state, x); Line("Vorhersage", if (x.outageMonthsLeft > 0) "defekt" else Texts.power(Workdays.possibleKw(state, x, p.weather))) } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StoragePanel(state: GameState, p: DayPlan, decide: Decide) {
    BalanceCard(state, p)
    Card { Line("Börse heute", "${p.priceEur} €/MWh"); Line("Üblich", "${Economy.importPrice(state)} €/MWh") }
    val list = state.plants.filter { it.type.isStorage }
    if (list.isEmpty()) Card { Hint("Du hast noch keinen Speicher. Batterien und Pumpspeicher baust du im Menü Bauen. Private Heimspeicher steuern sich selbst.") }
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
                StorageMode.entries.forEach { m -> FilterChip(mode == m, { decide { Workdays.setMode(it, x.id, m) } }, label = { Text(m.label, maxLines = 1) }) }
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
    Line(label, "${wear.roundToInt()} % · Ausfallrisiko × ${String.format(java.util.Locale.GERMANY, "%.1f", Workdays.wearFactor(wear))}", c)
    LinearProgressIndicator({ (wear / 100).toFloat() }, Modifier.fillMaxWidth().height(5.dp), color = c, trackColor = Bp.Background)
}

@Composable
private fun StaffPanel(state: GameState, decide: Decide, onPlace: (BuildOrder) -> RejectReason?) {
    val teams = state.ops.teams
    Card {
        Text("${teams.size} Trupps mit je ${Workdays.teamSize(state)} Leuten", style = MaterialTheme.typography.titleSmall)
        Line("Lohn je Trupp im Monat", Texts.money(Workdays.teamPayMio(state)))
        WearLine("Verschleiß Netz", state.ops.gridWear)
        WearLine("Verschleiß Kraftwerke", state.ops.plantWear)
        Hint("Dein Netz braucht ungefähr ${Workdays.teamsNeeded(state)} Trupps. Ohne Wartung steigt der Verschleiß jeden Tag.")
        val room = teams.size < Workdays.maxTeams(state)
        OutlinedButton({ decide(Workdays::hire) }, Modifier.fillMaxWidth(), enabled = room && state.budgetMio >= Workdays.HIRE_MIO) {
            Text(if (room) "Trupp einstellen (${Texts.money(Workdays.HIRE_MIO)})" else "Mehr Trupps gibt es gerade nicht", maxLines = 1)
        }
    }
    val faults = state.stations.filter { it.outageMonthsLeft > 0 && it.kind != StationKind.INFEED }.map { BuildOrder.RepairStation(it.id) } +
        state.lines.filter { it.outageMonthsLeft > 0 }.map { BuildOrder.RepairLine(it.id) } +
        state.plants.filter { it.outageMonthsLeft > 0 }.map { BuildOrder.RepairPlant(it.id) }
    if (faults.isNotEmpty()) SectionTitle("Defekt")
    faults.forEach { o ->
        Card {
            Text(Workdays.name(state, o), style = MaterialTheme.typography.bodyMedium, color = Bp.Bad)
            val project = state.projects.firstOrNull { it.order == o }
            if (project == null) {
                val cost = GameEngine.orderCost(state, o) ?: 0.0
                Button({ onPlace(o) }, Modifier.fillMaxWidth(), enabled = GameEngine.canPayRepair(state, cost)) { Text("Reparatur beauftragen (${Texts.money(cost)})", maxLines = 1) }
            } else {
                val busy = teams.filter { it.task == TeamTask.PROJECT && it.projectId == project.id }
                if (busy.isEmpty()) {
                    Hint("Material ist da, aber kein Trupp arbeitet daran. So dauert es bis zum Monatsende.", Bp.Warn)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TeamCard(state: GameState, t: Team, decide: Decide) = Card {
    var pick by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth()) {
        Text(t.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Text("Können ${(t.skill * 100).roundToInt()} %", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    }
    val c = if (t.fatigue > Workdays.TIRED) Bp.Bad else if (t.fatigue > 50) Bp.Warn else Bp.Ok
    if (t.sickDays > 0) Hint("Krank, noch ${t.sickDays} ${if (t.sickDays == 1) "Tag" else "Tage"}.", Bp.Warn)
    Line("Erschöpfung", "${t.fatigue.roundToInt()} %" + if (t.fatigue > Workdays.TIRED) ", schafft nur die Hälfte" else "", c)
    LinearProgressIndicator({ (t.fatigue / 100).toFloat() }, Modifier.fillMaxWidth().height(5.dp), color = c, trackColor = Bp.Background)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TeamTask.entries.forEach { task ->
            FilterChip(
                t.task == task, { if (task == TeamTask.PROJECT) pick = !pick else { pick = false; decide { Workdays.assign(it, t.id, task) } } },
                enabled = task != TeamTask.PROJECT || state.projects.isNotEmpty(), label = { Text(task.label, maxLines = 1) },
            )
        }
    }
    if (pick) {
        Hint("Auf welche Baustelle?")
        state.projects.forEach { p ->
            FilterChip(t.task == TeamTask.PROJECT && t.projectId == p.id, { pick = false; decide { Workdays.assign(it, t.id, TeamTask.PROJECT, p.id) } }, label = { Text(Texts.projectName(p.order, state), maxLines = 1) })
        }
    }
    val site = state.projects.firstOrNull { it.id == t.projectId }?.takeIf { t.task == TeamTask.PROJECT }
    Hint(if (site != null) "Arbeitet an: ${Texts.projectName(site.order, state)}" else t.task.text)
    if (state.ops.teams.size > 1) {
        TextButton({ if (sure) decide { Workdays.dismiss(it, t.id) } else sure = true }) {
            Text(if (sure) "Wirklich entlassen? Abfindung ${Texts.money(Workdays.teamPayMio(state))}" else "Entlassen", maxLines = 1, color = if (sure) Bp.Bad else Bp.TextDim)
        }
    }
}
