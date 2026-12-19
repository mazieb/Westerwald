package org.example.starter.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt
import org.example.starter.game.BuildOrder
import org.example.starter.game.GameEngine
import org.example.starter.game.GameState
import org.example.starter.game.PlantType
import org.example.starter.game.Quality
import org.example.starter.game.Town
import org.example.starter.game.distanceKm

@Composable
fun BuildPlantDialog(
    state: GameState,
    town: Town,
    onDismiss: () -> Unit,
    onConfirm: (BuildOrder, Quality) -> Unit,
) {
    var type by remember { mutableStateOf(PlantType.SOLAR) }
    var mw by remember { mutableFloatStateOf(50f) }
    var shoddy by remember { mutableStateOf(false) }
    val quality = if (shoddy) Quality.SHODDY else Quality.SOLID
    val order = BuildOrder.BuildPlant(type, town.id, mw.roundToInt())

    BuildDialog(
        title = "Kraftwerk in ${town.name}",
        state = state,
        order = order,
        quality = quality,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(order, quality) },
    ) {
        PlantType.entries.forEach { option ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = type == option, onClick = { type = option })
                Column {
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                    Text(Texts.hint(option), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text("Leistung: ${mw.roundToInt()} MW", modifier = Modifier.padding(top = 8.dp))
        Slider(value = mw, onValueChange = { mw = (it / 10).roundToInt().coerceAtLeast(1) * 10f }, valueRange = 10f..200f, steps = 18)
        ShoddySwitch(shoddy, { shoddy = it }, state, order)
    }
}

@Composable
fun BuildLineDialog(
    state: GameState,
    from: Town,
    onDismiss: () -> Unit,
    onConfirm: (BuildOrder, Quality) -> Unit,
) {
    val others = state.towns.filter { it.id != from.id }.sortedBy { distanceKm(from, it) }
    var targetId by remember { mutableStateOf(others.firstOrNull()?.id ?: "") }
    var mw by remember { mutableFloatStateOf(50f) }
    var shoddy by remember { mutableStateOf(false) }
    val quality = if (shoddy) Quality.SHODDY else Quality.SOLID
    val order = BuildOrder.BuildLine(from.id, targetId, mw.roundToInt())

    BuildDialog(
        title = "Leitung ab ${from.name}",
        state = state,
        order = order,
        quality = quality,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(order, quality) },
    ) {
        Text("Ziel:", style = MaterialTheme.typography.labelLarge)
        others.forEach { target ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = targetId == target.id, onClick = { targetId = target.id })
                Text("${target.name} (${String.format(Locale.GERMANY, "%.0f", distanceKm(from, target))} km)")
            }
        }
        Text("Kapazität: ${mw.roundToInt()} MW", modifier = Modifier.padding(top = 8.dp))
        Slider(value = mw, onValueChange = { mw = (it / 10).roundToInt().coerceAtLeast(1) * 10f }, valueRange = 10f..200f, steps = 18)
        ShoddySwitch(shoddy, { shoddy = it }, state, order)
    }
}

@Composable
private fun BuildDialog(
    title: String,
    state: GameState,
    order: BuildOrder,
    quality: Quality,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    content: @Composable () -> Unit,
) {
    val cost = GameEngine.orderCost(state, order) ?: 0.0
    val months = GameEngine.buildMonths(state, order, quality) ?: 0
    val affordable = cost <= state.budgetMio
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                content()
                Text(
                    text = "Kosten: ${Texts.mio(cost)} · Bauzeit: $months Monate",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (affordable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (!affordable) {
                    Text("Dafür fehlt das Geld.", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, enabled = affordable) { Text("Bauen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun ShoddySwitch(shoddy: Boolean, onChange: (Boolean) -> Unit, state: GameState, order: BuildOrder) {
    val solid = GameEngine.buildMonths(state, order, Quality.SOLID) ?: 0
    val quick = GameEngine.buildMonths(state, order, Quality.SHODDY) ?: 0
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Switch(checked = shoddy, onCheckedChange = onChange)
        Column {
            Text("Pfusch am Bau", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Fertig in $quick statt $solid Monaten, aber viel häufiger kaputt.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
