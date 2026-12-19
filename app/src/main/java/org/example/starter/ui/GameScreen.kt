package org.example.starter.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.example.starter.game.BuildOrder
import org.example.starter.game.GameEvent
import org.example.starter.game.GameState
import org.example.starter.game.MonthReport
import org.example.starter.game.Outcome
import org.example.starter.game.Quality
import org.example.starter.game.RejectReason
import org.example.starter.game.Rules

private enum class DialogKind { PLANT, LINE }

@Composable
fun GameRoute(viewModel: GameViewModel, modifier: Modifier = Modifier) {
    GameScreen(
        state = viewModel.state,
        report = viewModel.report,
        selection = viewModel.selection,
        onSelect = viewModel::select,
        onEndMonth = viewModel::endMonth,
        onFeeChange = viewModel::setFee,
        onPlace = viewModel::place,
        onRestart = viewModel::restart,
        modifier = modifier,
    )
}

@Composable
fun GameScreen(
    state: GameState,
    report: MonthReport?,
    selection: Selection?,
    onSelect: (Selection?) -> Unit,
    onEndMonth: () -> Unit,
    onFeeChange: (Int) -> Unit,
    onPlace: (BuildOrder, Quality) -> RejectReason?,
    onRestart: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dialog by remember { mutableStateOf<DialogKind?>(null) }
    val selectedTown = (selection as? Selection.OfTown)?.let { state.town(it.id) }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(modifier = Modifier.fillMaxSize()) {
            StatusBar(state)
            Column(modifier = Modifier.weight(1f)) {
                MapView(state, report, selection, onSelect)
            }
            BottomPanel(
                state = state,
                report = report,
                selection = selection,
                onFeeChange = onFeeChange,
                onBuildPlant = { dialog = DialogKind.PLANT },
                onBuildLine = { dialog = DialogKind.LINE },
                onEndMonth = onEndMonth,
            )
        }
    }

    if (selectedTown != null) {
        when (dialog) {
            DialogKind.PLANT -> BuildPlantDialog(
                state = state,
                town = selectedTown,
                onDismiss = { dialog = null },
                onConfirm = { order, quality ->
                    onPlace(order, quality)
                    dialog = null
                },
            )
            DialogKind.LINE -> BuildLineDialog(
                state = state,
                from = selectedTown,
                onDismiss = { dialog = null },
                onConfirm = { order, quality ->
                    onPlace(order, quality)
                    dialog = null
                },
            )
            null -> Unit
        }
    }

    if (state.outcome != Outcome.RUNNING) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(Texts.outcomeTitle(state.outcome)) },
            text = { Text(Texts.outcomeText(state.outcome)) },
            confirmButton = { TextButton(onClick = onRestart) { Text("Neu starten") } },
        )
    }
}

@Composable
private fun StatusBar(state: GameState) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(Texts.date(state.month), fontWeight = FontWeight.Bold)
                Text(
                    "Budget: ${Texts.mio(state.budgetMio)}",
                    fontWeight = FontWeight.Bold,
                    color = if (state.budgetMio < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
            }
            Spacer(Modifier.padding(top = 4.dp))
            Meter("Stimmung", state.averageMood, moodColor(state.averageMood))
            Meter("Bürgermeister", state.mayorTrust, moodColor(state.mayorTrust))
            val left = (state.termMonths - state.month).coerceAtLeast(0)
            Text("Wahl in $left Monaten", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Meter(label: String, value: Double, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(end = 0.dp).heightIn(min = 20.dp))
        LinearProgressIndicator(
            progress = { (value / 100.0).toFloat().coerceIn(0f, 1f) },
            color = color,
            modifier = Modifier.weight(1f),
        )
        Text("${value.roundToInt()}", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun BottomPanel(
    state: GameState,
    report: MonthReport?,
    selection: Selection?,
    onFeeChange: (Int) -> Unit,
    onBuildPlant: () -> Unit,
    onBuildLine: () -> Unit,
    onEndMonth: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SelectionInfo(state, report, selection, onBuildPlant, onBuildLine)

            Text("Gebühr: ${state.feePerMwh} € pro MWh", style = MaterialTheme.typography.bodyMedium)
            Slider(
                value = state.feePerMwh.toFloat(),
                onValueChange = { onFeeChange((it / 10).roundToInt() * 10) },
                valueRange = Rules.MIN_FEE.toFloat()..Rules.MAX_FEE.toFloat(),
                steps = (Rules.MAX_FEE - Rules.MIN_FEE) / 10 - 1,
            )

            Button(onClick = onEndMonth, modifier = Modifier.fillMaxWidth()) { Text("Nächster Monat") }
            if (report != null) MonthSummary(state, report)
        }
    }
}

@Composable
private fun SelectionInfo(
    state: GameState,
    report: MonthReport?,
    selection: Selection?,
    onBuildPlant: () -> Unit,
    onBuildLine: () -> Unit,
) {
    when (selection) {
        is Selection.OfTown -> {
            val town = state.town(selection.id) ?: return
            val tr = report?.towns?.firstOrNull { it.townId == town.id }
            Text(town.name, style = MaterialTheme.typography.titleMedium)
            Text(
                "${town.population} Einwohner · Stimmung ${(state.mood[town.id] ?: 0.0).roundToInt()}" +
                    (tr?.let { " · Bedarf ${it.demandMw} MW, geliefert ${it.servedMw} MW" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
            )
            val plants = state.plants.filter { it.townId == town.id }
            if (plants.isNotEmpty()) {
                Text(
                    plants.joinToString(" · ") { p ->
                        "${p.type.label} ${p.capacityMw} MW" + if (p.outageMonthsLeft > 0) " (defekt)" else ""
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onBuildPlant) { Text("Kraftwerk bauen") }
                OutlinedButton(onClick = onBuildLine) { Text("Leitung bauen") }
            }
        }
        is Selection.OfLine -> {
            val line = state.lines.firstOrNull { it.id == selection.id } ?: return
            val from = state.town(line.from)?.name ?: line.from
            val to = state.town(line.to)?.name ?: line.to
            val util = report?.lineUtilization?.get(line.id)
            Text("Leitung $from – $to", style = MaterialTheme.typography.titleMedium)
            Text(
                "${line.capacityMw} MW · ${line.lengthKm.roundToInt()} km" +
                    (util?.let { " · Auslastung ${Texts.percent(it)}" } ?: "") +
                    (if (line.outageMonthsLeft > 0) " · defekt" else "") +
                    (if (line.quality == Quality.SHODDY) " · Pfusch" else ""),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        null -> Text("Tippe auf einen Ort oder eine Leitung.", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MonthSummary(state: GameState, report: MonthReport) {
    val net = report.netMio
    Text(
        "Letzter Monat: ${Texts.mio(net)} · geliefert ${report.servedMw} von ${report.demandMw} MW",
        style = MaterialTheme.typography.bodySmall,
        color = if (net < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    )
    val events = report.events.sortedBy { priority(it) }
    events.take(5).forEach {
        Text("• " + Texts.describe(it, state), style = MaterialTheme.typography.bodySmall)
    }
    if (events.size > 5) Text("… und ${events.size - 5} weitere", style = MaterialTheme.typography.bodySmall)
}

private fun priority(e: GameEvent): Int = when (e) {
    GameEvent.MayorWarning -> 0
    is GameEvent.Blackout -> 1
    is GameEvent.PlantFailed, is GameEvent.LineFailed -> 2
    is GameEvent.FeeProtest, is GameEvent.PollutionProtest -> 3
    is GameEvent.CongestedLine -> 4
    is GameEvent.ProjectFinished -> 5
}
