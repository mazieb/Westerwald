package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.Advisor
import io.github.mazieb.westerwald.game.Contract
import io.github.mazieb.westerwald.game.ContractKind
import io.github.mazieb.westerwald.game.Contracts
import io.github.mazieb.westerwald.game.CustomerGroup
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.GroupBill
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.Rules
import java.util.Locale
import kotlin.math.roundToInt

/** Was der Spieler an den Verträgen ändern kann. */
class ContractActions(
    val onFee: (Int) -> Unit = {},
    val onContract: (CustomerGroup, Contract) -> Unit = { _, _ -> },
    val onFair: () -> Unit = {},
)

private fun ct(v: Double) = String.format(Locale.GERMANY, "%.1f ct", v)

private fun euros(v: Double) = if (v < 100) String.format(Locale.GERMANY, "%.2f €", v) else String.format(Locale.GERMANY, "%,.0f €", v)

/** Verträge für Haushalte, Gewerbe und Industrie, jeweils mit Grundgebühr und Strompreis. */
@Composable
internal fun ContractsPanel(state: GameState, report: MonthReport?, actions: ContractActions) {
    val bills = Contracts.bills(state)
    Card {
        Text("Im Schnitt ${state.feePerMwh} € pro MWh", style = MaterialTheme.typography.titleSmall)
        Slider(
            value = state.feePerMwh.toFloat(),
            onValueChange = { actions.onFee((it / 5).roundToInt() * 5) },
            valueRange = Rules.MIN_FEE.toFloat()..Rules.MAX_FEE.toFloat(),
        )
        Text(
            "Der Regler ändert alle Verträge zusammen. Fair finden die Kunden im Schnitt bis ${state.fairFee} €. Die Grenze folgt langsam den Löhnen und Strompreisen. Alle Preise ohne Steuern und Abgaben.",
            style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
        )
        Button(onClick = actions.onFair, modifier = Modifier.fillMaxWidth()) { Text("Alle auf den fairen Preis", maxLines = 1) }
    }
    bills.forEach { ContractCard(state, report, it, actions) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContractCard(state: GameState, report: MonthReport?, b: GroupBill, actions: ContractActions) = Card {
    val g = b.group
    val c = b.contract
    Text(g.label, style = MaterialTheme.typography.titleSmall)
    Text(
        "${b.customers.roundToInt()} ${g.who} · Last ${Texts.power(b.loadKw)}" + (report?.sales?.get(g)?.let { " · brachten ${Advisor.euro(it)}" } ?: ""),
        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
    )
    val top = Contracts.maxBaseEur(g)
    val step = when (g) { CustomerGroup.PRIVATE -> 0.5; CustomerGroup.COMMERCE -> 5.0; CustomerGroup.INDUSTRY -> 50.0 }
    PriceSlider("Grundgebühr im Monat", euros(c.baseEur), c.baseEur, top) { actions.onContract(g, c.copy(baseEur = Math.rint(it / step) * step)) }
    PriceSlider("Strompreis je kWh", ct(c.energyCt), c.energyCt, 25.0) { actions.onContract(g, c.copy(energyCt = Math.rint(it * 5) / 5)) }
    if (c.kind == ContractKind.DYNAMIC) Text("Diesen Monat gilt ${ct(b.energyCt)}, weil der Marktpreis schwankt.", style = MaterialTheme.typography.labelSmall, color = Bp.Accent)
    val excess = Contracts.excess(b)
    Text("Übliche Rechnung: ${euros(b.billEur)} im Monat für ${Texts.energy(b.usageKwh)}", style = MaterialTheme.typography.bodySmall)
    Text(
        "Zusammen ${b.eurPerMwh.roundToInt()} € je MWh, fair bis ${b.fairEur.roundToInt()} €" + when {
            excess <= 0.0 -> ""
            b.eurPerMwh <= b.fairEur -> ". Die Grundgebühr ist ein zu großer Teil der Rechnung"
            else -> ". Das ärgert die Kunden"
        } + ".",
        style = MaterialTheme.typography.bodySmall, color = if (excess > 0.0) Bp.Warn else Bp.Ok,
    )
    val kinds = ContractKind.entries.filter { it.fits(g) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        kinds.forEach { k ->
            FilterChip(selected = c.kind == k, onClick = { actions.onContract(g, c.copy(kind = k)) }, enabled = Contracts.unlocked(state, k), label = { Text(k.label, maxLines = 1) })
        }
    }
    Text(c.kind.text, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    val locked = kinds.filter { !Contracts.unlocked(state, it) }
    if (locked.isNotEmpty()) Text(
        "Noch gesperrt: " + locked.joinToString(", ") { "${it.label} (Technik „${it.unlockedBy?.label}“)" },
        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
    )
}

@Composable
private fun PriceSlider(label: String, shown: String, value: Double, max: Double, onChange: (Double) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall)
        Text(shown, style = MaterialTheme.typography.bodyMedium)
    }
    Slider(value = value.coerceIn(0.0, max).toFloat(), onValueChange = { onChange(it.toDouble()) }, valueRange = 0f..max.toFloat())
}
