package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.Deal
import io.github.mazieb.westerwald.game.Deals
import io.github.mazieb.westerwald.game.FullCost
import io.github.mazieb.westerwald.game.Region
import io.github.mazieb.westerwald.game.mwh
import io.github.mazieb.westerwald.game.Ground
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.Economy
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.KwRange
import io.github.mazieb.westerwald.game.LifeRule
import io.github.mazieb.westerwald.game.Placement
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.PlantCost
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.Financing
import io.github.mazieb.westerwald.game.Station
import io.github.mazieb.westerwald.game.distanceM

/** Schieberegler über einem Leistungsbereich mit festen Schritten. */
@Composable
private fun KwSlider(label: String, range: KwRange, value: Float, onChange: (Float) -> Unit) {
    Text("$label: ${Texts.power(value.roundToInt())}", modifier = Modifier.padding(top = 8.dp))
    // Kein „steps“: die vielen Rastpunkte überdecken sonst die Leiste. Gerastet wird in onValueChange.
    // Mit − und + lässt sich auch bei großen Bereichen genau ein Schritt einstellen.
    fun step(dir: Int) = onChange((value.roundToInt() + dir * range.step).coerceIn(range.min, range.max).toFloat())
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { step(-1) }, enabled = value.roundToInt() > range.min) { Text("−", style = MaterialTheme.typography.titleLarge) }
        Slider(
            modifier = Modifier.weight(1f),
            value = value,
            onValueChange = { raw ->
                val snapped = range.min + ((raw - range.min) / range.step).roundToInt() * range.step
                onChange(snapped.coerceIn(range.min, range.max).toFloat())
            },
            valueRange = range.min.toFloat()..range.max.toFloat(),
        )
        TextButton(onClick = { step(1) }, enabled = value.roundToInt() < range.max) { Text("+", style = MaterialTheme.typography.titleLarge) }
    }
}

@Composable
fun BuildPlantDialog(
    state: GameState,
    station: Station,
    onDismiss: () -> Unit,
    onConfirm: (BuildOrder) -> Unit,
    initialType: PlantType? = null,
    initialKw: Int? = null,
    region: Region? = null,
) {
    val far = station.kind == StationKind.INFEED
    // Ohne Angabe die Gegend, in der diese Technik am besten passt.
    val place = if (far) region ?: Region.bestFor(initialType ?: PlantType.OFFSHORE).firstOrNull() else null
    fun rangeOf(t: PlantType, d: Deal) = Ground.range(state, t, station.id, region = place, deal = d)
    var wish by remember { mutableStateOf(Deal.OWN) }
    val options = PlantType.entries.filter { t -> GameEngine.unlocked(state, t) && Deal.entries.any { (far || it == Deal.OWN) && rangeOf(t, it) != null } }
    var type by remember { mutableStateOf(initialType?.takeIf { it in options } ?: options.firstOrNull() ?: PlantType.SOLAR) }
    val deals = Deal.entries.filter { (far || it == Deal.OWN) && rangeOf(type, it) != null }
    // Ist für eine eigene Anlage zu wenig Platz, bleibt oft noch ein Anteil.
    val deal = wish.takeIf { it in deals } ?: deals.firstOrNull() ?: Deal.OWN
    val range = rangeOf(type, deal) ?: KwRange(0, 0, 1)
    var kw by remember { mutableFloatStateOf((initialKw ?: 0).coerceIn(range.min, range.max).toFloat()) }
    var financing by remember { mutableStateOf(Financing.CASH) }
    val baseOrder = BuildOrder.BuildPlant(type, station.id, kw.roundToInt().coerceIn(range.min, range.max), region = place, deal = deal)
    val fullCost = GameEngine.orderCost(state, baseOrder) ?: 0.0
    val share = GameEngine.financingShare(financing, type, fullCost)
    val fin = if (share < 0) Financing.CASH else financing
    val order = baseOrder.copy(financing = fin)
    val upfront = fullCost * (1 - GameEngine.financingShare(fin, type, fullCost))

    BuildDialog(
        title = if (far) "Kraftwerk ${place?.place ?: "in der Ferne"}" else "Kraftwerk bei ${station.name}",
        state = state,
        order = order,
        upfrontMio = upfront,
        confirmLabel = if (deal == Deal.SUPPLIER) "Unterschreiben" else "Bauen",
        onDismiss = onDismiss,
        onConfirm = { onConfirm(order) },
    ) {
        options.forEach { option ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = type == option, onClick = {
                    type = option
                    kw = 0f // rastet auf die kleinste erlaubte Größe
                })
                PicIcon(Pic.of(option), plantColor(option), Modifier.padding(end = 10.dp), size = 24.dp)
                Column {
                    Text(option.label, style = MaterialTheme.typography.bodyLarge)
                    Why("${Texts.hint(option)}. Platz für ${Texts.power(Ground.freeKw(state, option, station.id, region = place))}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (far) DealPicker(deal, deals) { d -> wish = d; rangeOf(type, d)?.let { r -> kw = kw.roundToInt().coerceIn(r.min, r.max).toFloat() } }
        KwSlider("Leistung", range, kw.coerceIn(range.min.toFloat(), range.max.toFloat())) { kw = it }
        if (deal == Deal.SUPPLIER) SupplyInfo(state, type, order.capacityKw, place)
        else {
            PlantCostInfo(state, type, order.capacityKw, fullCost, station.id, region = place)
            FinancingPicker(state, type, fullCost, fin) { financing = it }
        }
        if (deal != Deal.SUPPLIER) GameEngine.plantCost(state, order)?.let { CostParts(it, far) }
    }
}

/** Wenige Möglichkeiten nebeneinander, mit Symbol und Namen. */
@Composable
internal fun <T> Choices(items: List<T>, selected: T, label: (T) -> String, pic: (T) -> Pic?, enabled: (T) -> Boolean = { true }, onChange: (T) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { d ->
            val ok = enabled(d)
            val on = d == selected
            val color = if (!ok) Bp.Disabled else if (on) Bp.Accent else Bp.TextDim
            Column(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Bp.Accent.copy(alpha = 0.16f) else Color.Transparent).border(1.dp, color, RoundedCornerShape(8.dp))
                    .selectable(on, enabled = ok, role = Role.RadioButton) { onChange(d) }.padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                pic(d)?.let { PicIcon(it, color, size = 24.dp) }
                Text(label(d), style = MaterialTheme.typography.labelMedium, color = if (ok) Bp.Text else Bp.Disabled, maxLines = 1)
            }
        }
    }
}

/** Allein, im Verbund oder über einen Anbieter. */
@Composable
private fun DealPicker(deal: Deal, deals: List<Deal>, onChange: (Deal) -> Unit) {
    Text("Wer baut?", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
    Choices(Deal.entries, deal, { it.label }, ::dealPic, { it in deals }, onChange)
    Text(
        when (deal) {
            Deal.OWN -> "Gehört dir, du steuerst es."
            Deal.SHARED -> "12 % billiger, 6 Monate länger. Der Verbund steuert."
            Deal.SUPPLIER -> "Nichts vorab, 5 Jahre fester Preis."
        },
        style = MaterialTheme.typography.bodySmall,
    )
    Why(deal.text, style = MaterialTheme.typography.bodySmall)
}

/** Was ein Liefervertrag kostet. */
@Composable
private fun SupplyInfo(state: GameState, type: PlantType, kw: Int, region: Region?) {
    val eur = Deals.priceEur(state, type, region, kw)
    val yearly = mwh(kw * FullCost.yearlyYield(state, type, region?.fits?.get(type)?.yield ?: 1.0)) * 12 * eur / 1e6
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(Bp.SurfaceHigh, RoundedCornerShape(6.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Fact(Pic.CONTRACT, "$eur €/MWh", "Fester Preis", color = if (eur <= Economy.importPrice(state)) Bp.Ok else Bp.Warn)
            Fact(Pic.GRID, "${Economy.importPrice(state)} €/MWh", "Zum Vergleich Fernstrom")
        }
        Text("Rund ${Texts.mio(yearly)} im Jahr", style = MaterialTheme.typography.bodySmall)
        Why("Du zahlst jede gelieferte MWh, auch wenn der Strom an der Börse gerade billiger ist. Steigen die Preise, schützt dich der Vertrag.", style = MaterialTheme.typography.bodySmall)
    }
}

/** Wahl zwischen Bar, Kredit und Bürgerbeteiligung mit den Folgen für das Konto. */
@Composable
private fun FinancingPicker(state: GameState, type: PlantType, fullCost: Double, fin: Financing, onChange: (Financing) -> Unit) {
    val upfront = fullCost * (1 - GameEngine.financingShare(fin, type, fullCost))
    Text("Finanzierung", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Financing.entries.forEach { f ->
            val ok = GameEngine.financingShare(f, type, fullCost) >= 0
            FilterChip(
                selected = fin == f, onClick = { onChange(f) }, enabled = ok,
                label = { Text(if (f == Financing.CITIZENS) "Bürger" else f.label, maxLines = 1) },
            )
        }
    }
    Text(
        when (fin) {
            Financing.CASH -> "Alles sofort"
            Financing.LOAN -> {
                val n = GameEngine.LOAN_MONTHS
                val rate = GameEngine.annuity(fullCost * 0.8, Economy.loanRate(state, false), n)
                "Sofort ${Texts.mio(upfront)}, dann ${Texts.mio(rate)} im Monat, ${n / 12} Jahre (${Texts.rate(Economy.loanRate(state, false))})"
            }
            Financing.CITIZENS -> {
                val n = GameEngine.CITIZENS_MONTHS
                val rate = GameEngine.annuity(fullCost * 0.4, Economy.loanRate(state, true), n)
                "Sofort ${Texts.mio(upfront)}, dann ${Texts.mio(rate)} im Monat, ${n / 12} Jahre (${Texts.rate(Economy.loanRate(state, true))}). Weniger Ärger beim Bauen."
            }
        },
        style = MaterialTheme.typography.bodySmall,
    )
    Why("Kredit gibt es ab ${GameEngine.LOAN_MIN_COST_MIO.toInt()} Mio. €, Bürgerbeteiligung nur für grüne Technik ab ${GameEngine.CITIZENS_MIN_COST_MIO.toInt()} Mio. €. Beides zahlst du mit Zinsen zurück.")
}

/** Kostenposten: Anlage, Grundstück, Rückbau. */
@Composable
private fun CostParts(c: PlantCost, far: Boolean = false) {
    Why(
        "Anlage ${Texts.mio(c.buildMio)} · ${if (far) "Standort und Anschluss" else "Grundstück"} ${Texts.mio(c.landMio)}" + if (c.demolitionMio > 0) " · Abriss alt ${Texts.mio(c.demolitionMio)}" else "",
        style = MaterialTheme.typography.bodySmall, color = Bp.TextDim, modifier = Modifier.padding(top = 6.dp),
    )
}

/**
 * Neubau auf dem Grund einer bestehenden Anlage: Typ, Leistung und Finanzierung wählen.
 * Mit [asRule] wird daraus eine Regel fürs Lebensende statt eines sofortigen Auftrags.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RebuildDialog(
    state: GameState,
    plant: Plant,
    station: Station,
    asRule: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (BuildOrder.Repower) -> Unit,
) {
    fun rangeOf(t: PlantType) = Ground.range(state, t, station.id, plant)
    val options = PlantType.entries.filter { rangeOf(it) != null && GameEngine.unlocked(state, it) }
    val preset = plant.rule.takeIf { it.kind == LifeRule.REBUILD }
    var type by remember { mutableStateOf(preset?.type ?: plant.type) }
    val range = rangeOf(type) ?: KwRange(0, 0, 1)
    var kw by remember { mutableFloatStateOf((preset?.capacityKw ?: plant.capacityKw).coerceIn(range.min, range.max).toFloat()) }
    var financing by remember { mutableStateOf(preset?.financing ?: Financing.CASH) }
    val base = BuildOrder.Repower(plant.id, type, kw.roundToInt().coerceIn(range.min, range.max))
    val fullCost = GameEngine.orderCost(state, base) ?: 0.0
    val fin = if (GameEngine.financingShare(financing, type, fullCost) < 0) Financing.CASH else financing
    val order = base.copy(financing = fin)

    BuildDialog(
        title = if (asRule) "Regel: Neubau am Lebensende" else "Neubau statt ${plant.type.label}",
        state = state,
        order = order,
        upfrontMio = fullCost * (1 - GameEngine.financingShare(fin, type, fullCost)),
        confirmLabel = if (asRule) "Regel speichern" else "Bauen",
        needsMoney = !asRule,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(order) },
    ) {
        PlantName(plant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEach { t ->
                FilterChip(
                    selected = t == type,
                    onClick = {
                        type = t
                        rangeOf(t)?.let { r -> kw = kw.roundToInt().coerceIn(r.min, r.max).toFloat() }
                    },
                    label = { Text(t.label, maxLines = 1) }, leadingIcon = { PicIcon(Pic.of(t), plantColor(t), size = 18.dp) },
                )
            }
        }
        Why(Texts.hint(type), style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        KwSlider("Leistung", range, kw) { kw = it }
        PlantCostInfo(state, type, kw.roundToInt(), fullCost, station.id, plant)
        FinancingPicker(state, type, fullCost, fin) { financing = it }
        GameEngine.plantCost(state, order)?.let { CostParts(it) }
        GameEngine.orderCost(state, BuildOrder.BuildPlant(type, station.id, order.capacityKw, region = plant.region, deal = plant.deal))?.let { green ->
            Why(
                "Zum Vergleich auf der grünen Wiese: ${Texts.mio(green)} (mit Grundstück und neuem Netzanschluss, ohne Abriss).",
                style = MaterialTheme.typography.bodySmall, color = Bp.TextDim,
            )
        }
    }
}

@Composable
fun BuildLineDialog(
    state: GameState,
    from: Station,
    onDismiss: () -> Unit,
    onConfirm: (BuildOrder) -> Unit,
) {
    val others = state.stations
        .filter { it.id != from.id && Placement.lineVoltage(from.kind, it.kind) != null }
        .sortedBy { distanceM(from, it) }
    var targetId by remember { mutableStateOf(others.firstOrNull()?.id ?: "") }
    val target = others.firstOrNull { it.id == targetId }
    val voltage = target?.let { Placement.lineVoltage(from.kind, it.kind) }
    val range = voltage?.let { Placement.lineRange(it) } ?: KwRange(1000, 1000, 1000)
    var kw by remember { mutableFloatStateOf(range.min.toFloat()) }
    val order = BuildOrder.BuildLine(from.id, targetId, kw.roundToInt().coerceIn(range.min, range.max))

    BuildDialog(
        title = "Leitung ab ${from.name}",
        state = state,
        order = order,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(order) },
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
                FilterChip(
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
    onConfirm: (BuildOrder) -> Unit,
) {
    val range = Placement.upgradeRange(station.kind)
    var kw by remember { mutableFloatStateOf(range.min.toFloat()) }
    val order = BuildOrder.UpgradeTransformer(station.id, kw.roundToInt().coerceIn(range.min, range.max))

    BuildDialog(
        title = "Trafo ausbauen: ${station.name}",
        state = state,
        order = order,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(order) },
    ) {
        Why(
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
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    upfrontMio: Double? = null,
    confirmLabel: String = "Bauen",
    needsMoney: Boolean = true,
    content: @Composable () -> Unit,
) {
    val cost = GameEngine.orderCost(state, order)
    val months = GameEngine.buildMonths(state, order) ?: 0
    val valid = cost != null
    val affordable = valid && (upfrontMio ?: cost) <= state.budgetMio
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                HelpToggle()
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                content()
                val color = if (affordable || valid && !needsMoney) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error
                if (!valid) Text("Kein gültiges Ziel.", color = color, modifier = Modifier.padding(top = 8.dp))
                else Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PicIcon(Pic.COIN, color, size = 22.dp, label = "Kosten")
                    Text(Texts.mio(cost), style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.padding(end = 10.dp))
                    PicIcon(Pic.CLOCK, Bp.TextDim, size = 22.dp, label = "Bauzeit")
                    Text("$months Mon.", style = MaterialTheme.typography.bodyLarge)
                }
                if (valid && needsMoney && !affordable) Text("Dafür fehlt das Geld.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = onConfirm, enabled = affordable || valid && !needsMoney) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
