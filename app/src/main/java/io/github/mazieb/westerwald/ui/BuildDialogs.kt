package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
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
import kotlin.math.roundToInt
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.KwRange
import io.github.mazieb.westerwald.game.Placement
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.Financing
import io.github.mazieb.westerwald.game.Quality
import io.github.mazieb.westerwald.game.Station
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.distanceM

/** Schieberegler über einem Leistungsbereich mit festen Schritten. */
@Composable
private fun KwSlider(label: String, range: KwRange, value: Float, onChange: (Float) -> Unit) {
    val steps = ((range.max - range.min) / range.step - 1).coerceAtLeast(0)
    Text("$label: ${Texts.power(value.roundToInt())}", modifier = Modifier.padding(top = 8.dp))
    Slider(
        value = value,
        onValueChange = { raw ->
            val snapped = range.min + ((raw - range.min) / range.step).roundToInt() * range.step
            onChange(snapped.coerceIn(range.min, range.max).toFloat())
        },
        valueRange = range.min.toFloat()..range.max.toFloat(),
        steps = steps,
    )
}

@Composable
fun BuildPlantDialog(
    state: GameState,
    station: Station,
    onDismiss: () -> Unit,
    onConfirm: (BuildOrder, Quality) -> Unit,
    initialType: PlantType? = null,
) {
    val options = PlantType.entries.filter { Placement.plantRange(it, station.kind) != null }
    var type by remember { mutableStateOf(initialType?.takeIf { it in options } ?: options.firstOrNull() ?: PlantType.SOLAR) }
    val range = Placement.plantRange(type, station.kind) ?: KwRange(0, 0, 1)
    var kw by remember { mutableFloatStateOf(Placement.plantRange(type, station.kind)?.min?.toFloat() ?: 0f) }
    val quality = Quality.SOLID
    var financing by remember { mutableStateOf(Financing.CASH) }
    val baseOrder = BuildOrder.BuildPlant(type, station.id, kw.roundToInt().coerceIn(range.min, range.max))
    val fullCost = GameEngine.orderCost(state, baseOrder) ?: 0.0
    val share = GameEngine.financingShare(financing, type, fullCost)
    val fin = if (share < 0) Financing.CASH else financing
    val order = baseOrder.copy(financing = fin)
    val upfront = fullCost * (1 - GameEngine.financingShare(fin, type, fullCost))

    BuildDialog(
        title = "Kraftwerk bei ${station.name}",
        state = state,
        order = order,
        quality = quality,
        upfrontMio = upfront,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(order, quality) },
    ) {
        options.forEach { option ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = type == option, onClick = {
                    type = option
                    kw = Placement.plantRange(option, station.kind)!!.min.toFloat()
                })
                Column {
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                    Text(Texts.hint(option), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        KwSlider("Leistung", range, kw) { kw = it }
        Text("Finanzierung", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Financing.entries.forEach { f ->
                val ok = GameEngine.financingShare(f, type, fullCost) >= 0
                androidx.compose.material3.FilterChip(
                    selected = fin == f, onClick = { financing = f }, enabled = ok,
                    label = { Text(if (f == Financing.CITIZENS) "Bürger" else f.label, maxLines = 1) },
                )
            }
        }
        Text(
            when (fin) {
                Financing.CASH -> "Alles sofort bezahlen. Kredit gibt es ab ${GameEngine.LOAN_MIN_COST_MIO.toInt()} Mio. €, Bürgerbeteiligung nur für grüne Technik ab ${GameEngine.CITIZENS_MIN_COST_MIO.toInt()} Mio. €."
                Financing.LOAN -> {
                    val n = GameEngine.LOAN_MONTHS
                    val rate = GameEngine.annuity(fullCost * 0.8, GameEngine.LOAN_RATE, n)
                    "Kredit: sofort ${Texts.mio(upfront)}, dann ${Texts.mio(rate)} pro Monat für ${n / 12} Jahre (6 % Zinsen)."
                }
                Financing.CITIZENS -> {
                    val n = GameEngine.CITIZENS_MONTHS
                    val rate = GameEngine.annuity(fullCost * 0.4, GameEngine.CITIZENS_RATE, n)
                    "Bürger zahlen 40 %: sofort ${Texts.mio(upfront)}, dann ${Texts.mio(rate)} pro Monat für ${n / 12} Jahre (3,5 % Zinsen). Das bringt Rückhalt und weniger Ärger beim Bauen."
                }
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun BuildLineDialog(
    state: GameState,
    from: Station,
    onDismiss: () -> Unit,
    onConfirm: (BuildOrder, Quality) -> Unit,
) {
    val others = state.stations
        .filter { it.id != from.id && Placement.lineVoltage(from.kind, it.kind) != null }
        .sortedBy { distanceM(from, it) }
    var targetId by remember { mutableStateOf(others.firstOrNull()?.id ?: "") }
    val target = others.firstOrNull { it.id == targetId }
    val voltage = target?.let { Placement.lineVoltage(from.kind, it.kind) }
    val range = voltage?.let { Placement.lineRange(it) } ?: KwRange(1000, 1000, 1000)
    var kw by remember { mutableFloatStateOf(range.min.toFloat()) }
    val quality = Quality.SOLID
    val order = BuildOrder.BuildLine(from.id, targetId, kw.roundToInt().coerceIn(range.min, range.max))

    BuildDialog(
        title = "Leitung ab ${from.name}",
        state = state,
        order = order,
        quality = quality,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(order, quality) },
    ) {
        Text("Ziel:", style = MaterialTheme.typography.labelLarge)
        Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
            others.forEach { o ->
                val v = Placement.lineVoltage(from.kind, o.kind)
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = targetId == o.id, onClick = {
                        targetId = o.id
                        kw = Placement.lineRange(v!!).min.toFloat()
                    })
                    Text("${o.name} (${Texts.distance(distanceM(from, o))}, ${v?.label})", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Text("Größe:", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        val steps = listOf("Klein" to range.min, "Mittel" to (range.min + range.max) / 2 / range.step * range.step, "Groß" to range.max)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            steps.forEach { (name, v) ->
                androidx.compose.material3.FilterChip(
                    selected = kw.roundToInt() == v, onClick = { kw = v.toFloat() },
                    label = { Text("$name ${Texts.power(v)}", maxLines = 1) },
                )
            }
        }
    }
}

@Composable
fun UpgradeTransformerDialog(
    state: GameState,
    station: Station,
    onDismiss: () -> Unit,
    onConfirm: (BuildOrder, Quality) -> Unit,
) {
    val range = Placement.upgradeRange(station.kind)
    var kw by remember { mutableFloatStateOf(range.min.toFloat()) }
    val quality = Quality.SOLID
    val order = BuildOrder.UpgradeTransformer(station.id, kw.roundToInt().coerceIn(range.min, range.max))

    BuildDialog(
        title = "Trafo ausbauen: ${station.name}",
        state = state,
        order = order,
        quality = quality,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(order, quality) },
    ) {
        Text(
            "Heute ${Texts.power(station.transformerKw)}. Ein größerer Trafo beseitigt Engpässe zwischen den Spannungsebenen.",
            style = MaterialTheme.typography.bodySmall,
        )
        KwSlider("Zusätzliche Leistung", range, kw) { kw = it }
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
    upfrontMio: Double? = null,
    content: @Composable () -> Unit,
) {
    val cost = GameEngine.orderCost(state, order)
    val months = GameEngine.buildMonths(state, order, quality) ?: 0
    val valid = cost != null
    val affordable = valid && (upfrontMio ?: cost!!) <= state.budgetMio
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                content()
                Text(
                    text = if (valid) "Kosten: ${Texts.mio(cost!!)} · Bauzeit: $months Monate" else "Kein gültiges Ziel.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (affordable) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (valid && !affordable) Text("Dafür fehlt das Geld.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, enabled = affordable) { Text("Bauen") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
