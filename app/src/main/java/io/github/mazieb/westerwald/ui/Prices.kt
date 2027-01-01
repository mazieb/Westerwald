package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mazieb.westerwald.game.Savings
import io.github.mazieb.westerwald.game.PlantCosts
import io.github.mazieb.westerwald.game.Ground
import io.github.mazieb.westerwald.game.Advisor
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.CostParts
import io.github.mazieb.westerwald.game.Economy
import io.github.mazieb.westerwald.game.FullCost
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.MeritOrder
import io.github.mazieb.westerwald.game.MeritStep
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.Region
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.SavingStep
import io.github.mazieb.westerwald.game.SavingsPlan
import io.github.mazieb.westerwald.game.Source
import io.github.mazieb.westerwald.game.mwh
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private fun costText(c: CostParts, grid: Boolean = false): String = listOf(
    "Brennstoff" to c.fuel, "CO₂" to c.co2, (if (grid) "Erzeugung und Handel" else "Betrieb") to c.other,
).filter { it.second >= 0.5 }.joinToString(", ") { "${it.first} ${it.second.roundToInt()}" }

// ---- Auslastung -------------------------------------------------------------------------

/** Auslastung einer Anlage: kräftig, was sie liefert, blass, was sie gerade noch könnte. Darunter ihre eigenen Kosten je MWh. */
@Composable
internal fun PlantUsage(state: GameState, report: MonthReport?, p: Plant) = Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    val c = PlantCosts.of(state, p)
    val offer = report?.offers?.firstOrNull { it.plantId == p.id }
    if (p.outageMonthsLeft > 0 || offer == null) {
        Text(if (p.outageMonthsLeft > 0) "defekt" else "${c.fullEur.roundToInt()} €/MWh", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    } else {
        UsageBar(offer.usedKw, offer.availableKw, p.capacityKw)
        Text(
            "${Texts.power(offer.usedKw)} / ${Texts.power(p.capacityKw)} · ${c.fullEur.roundToInt()} €/MWh",
            style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
        )
    }
    if (p.capacityKw > 0 && c.mwhPerMonth < mwh(p.capacityKw * 0.01)) {
        Text("Läuft fast nie, kostet aber ${Texts.money(c.capitalMio + c.upkeepMio)} im Monat.", style = MaterialTheme.typography.labelSmall, color = Bp.Warn)
    } else Why(
        "Kosten ${c.fullEur.roundToInt()} €/MWh: Bau ${c.capitalEur.roundToInt()}, Wartung ${c.upkeepEur.roundToInt()}, laufend ${c.running.eur}" + if (c.expected) " (geschätzt)" else "",
        style = MaterialTheme.typography.labelSmall, color = Bp.Accent,
    )
}

@Composable
private fun UsageBar(used: Int, available: Int, capacity: Int) {
    val whole = max(1, capacity).toFloat()
    Box(Modifier.fillMaxWidth().height(6.dp).background(Bp.Background, RoundedCornerShape(3.dp))) {
        Box(Modifier.fillMaxWidth((available / whole).coerceIn(0f, 1f)).fillMaxHeight().background(Bp.Accent.copy(alpha = 0.35f), RoundedCornerShape(3.dp)))
        Box(Modifier.fillMaxWidth((used / whole).coerceIn(0f, 1f)).fillMaxHeight().background(Bp.Accent, RoundedCornerShape(3.dp)))
    }
}

/** Alle eigenen Anlagen und das Überlandnetz zusammen. */
@Composable
internal fun FleetUsage(state: GameState, report: MonthReport?) {
    val own = report?.offers?.filter { it.plantId != null }.orEmpty()
    val grid = report?.offers?.filter { it.type == null }.orEmpty()
    if (own.isEmpty() && grid.isEmpty()) return
    val capacity = state.plants.filter { p -> own.any { it.plantId == p.id } }.sumOf { it.capacityKw }
    if (own.isNotEmpty()) {
        Text("Eigene Anlagen: ${Texts.power(own.sumOf { it.usedKw })} geliefert, ${Texts.power(own.sumOf { it.freeKw })} frei", style = MaterialTheme.typography.bodySmall)
        UsageBar(own.sumOf { it.usedKw }, own.sumOf { it.availableKw }, capacity)
    }
    if (grid.isNotEmpty()) {
        Text("Überlandnetz: ${Texts.power(grid.sumOf { it.usedKw })} bezogen, ${Texts.power(grid.sumOf { it.freeKw })} frei", style = MaterialTheme.typography.bodySmall)
        UsageBar(grid.sumOf { it.usedKw }, grid.sumOf { it.availableKw }, grid.sumOf { it.availableKw })
    }
    Why("Kräftig: geliefert. Blass: wäre möglich gewesen. Dunkel: ging nicht, etwa weil Wind oder Sonne fehlten.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
}

/** Kosten je Megawattstunde einer Anlage, die gebaut werden soll. */
@Composable
internal fun PlantCostInfo(state: GameState, type: PlantType, kw: Int, buildMio: Double, stationId: String, replacing: Plant? = null, region: Region? = replacing?.region) {
    val c = Economy.marginalParts(state, type)
    val site = Ground.newYield(state, type, stationId, kw, replacing, region)
    val full = FullCost.perMwh(state, type, kw, buildMio, site)
    val energy = mwh(kw * FullCost.yearlyYield(state, type, site))
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(Bp.SurfaceHigh, RoundedCornerShape(6.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        if (full != null) {
            val build = Savings.rateMio(state, type, buildMio) * 1e6 / energy
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Fact(Pic.BOLT, "${full.roundToInt()} €/MWh", "Kosten rund", color = if (full <= Economy.importPrice(state)) Bp.Ok else Bp.Warn)
                Fact(Pic.GRID, "${Economy.importPrice(state)} €/MWh", "Zum Vergleich Fernstrom")
            }
            Why("Bau und Zinsen ${build.roundToInt()}, verteilt auf ${type.lifetimeMonths / 12} Jahre · Wartung ${(full - build - c.eur).roundToInt()} · laufend ${c.eur}", style = MaterialTheme.typography.bodySmall)
        }
        val parts = costText(c)
        if (parts.isNotEmpty()) Why("Laufend heißt: $parts. Das ist der Preis für jede weitere MWh.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        if (type.isVariable) Text(
            "${Ground.fullLoadHours(state, type, site)} Volllaststunden",
            style = MaterialTheme.typography.bodySmall, color = if (site < 0.8) Bp.Warn else Bp.Text,
        ) else if (!type.isStorage) Why("Gerechnet bei voller Auslastung. Läuft sie seltener, wird jede MWh teurer.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        Why("Zum Vergleich: Strom aus dem Überlandnetz kostet ${Economy.importPrice(state)} €/MWh.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
    }
}

// ---- Strompreis -------------------------------------------------------------------------

@Composable
internal fun PricePanel(state: GameState, report: MonthReport?) {
    val merit = remember(report) { report?.let { MeritOrder.of(it) } }
    if (report == null || merit == null) {
        Text("Der Strompreis erscheint nach dem nächsten Monat.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        return
    }
    SectionTitle("Wer setzt den Preis?")
    Card {
        val setter = merit.steps.firstOrNull { it.setsPrice }
        Text("${merit.priceEur} € pro MWh", style = MaterialTheme.typography.titleMedium)
        if (setter != null) Why("Den Preis setzt: ${setter.label}. Das ist die teuerste Quelle, die noch gebraucht wird.", style = MaterialTheme.typography.bodySmall)
        MeritChart(merit)
        Why(
            "Jede Säule ist eine Quelle: Breite = mögliche Leistung, gefüllte Höhe = laufende Kosten für eine weitere MWh. Blasse Teile bleiben ungenutzt. " +
                "Der weiße Strich zeigt die vollen Kosten mit Bau und Wartung. Wer zuerst liefert, entscheiden nur die laufenden Kosten (Merit-Order), " +
                "denn das Geld für den Bau ist schon ausgegeben, ob die Anlage läuft oder nicht.",
            style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
        )
    }
    Card {
        merit.steps.forEach { MeritRow(it) }
        Text(
            "Im Schnitt nur ${merit.averageEur.roundToInt()} €/MWh",
            style = MaterialTheme.typography.bodySmall, color = Bp.Ok,
        )
        if (merit.steps.any { it.blocked }) Text(
            "Ein Engpass hielt billigeren Strom auf.",
            style = MaterialTheme.typography.bodySmall, color = Bp.Warn,
        )
    }

    SectionTitle("Was eine MWh kostet")
    Card {
        val top = merit.parts.maxOfOrNull { abs(it.eurPerMwh) } ?: 1.0
        merit.parts.forEach { p ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(p.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    Text(euroPerMwh(p.eurPerMwh), style = MaterialTheme.typography.bodySmall, color = if (p.eurPerMwh < 0) Bp.Ok else Bp.Text)
                }
                Box(Modifier.fillMaxWidth((abs(p.eurPerMwh) / top).toFloat().coerceIn(0.01f, 1f)).height(4.dp).background(if (p.eurPerMwh < 0) Bp.Ok else Bp.Accent, RoundedCornerShape(2.dp)))
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Bp.GridMajor))
        val rest = report.revenueMio * 1e6 / max(1.0, mwh(report.servedKw.toDouble())) - merit.totalEur
        SumRow("Zusammen", euroPerMwh(merit.totalEur), Bp.Text)
        SumRow("Preis der Verträge", euroPerMwh(rest + merit.totalEur), Bp.Text)
        SumRow(if (rest >= 0) "Bleibt übrig" else "Fehlt", euroPerMwh(abs(rest)), if (rest >= 0) Bp.Ok else Bp.Bad)
        Why(
            "Der CO₂-Preis von ${Economy.co2Eur(state)} € je Tonne kostete dich ${Advisor.euro(merit.co2CostMio)}. Er trifft Kohle, Gas und den Fernstrom.",
            style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
        )
    }
}

private fun euroPerMwh(v: Double) = "${if (v <= -0.5) "−" else ""}${abs(v).roundToInt()} €"

@Composable
private fun SumRow(label: String, value: String, color: Color) = Row(Modifier.fillMaxWidth()) {
    Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
    Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = color)
}

@Composable
private fun MeritRow(s: MeritStep) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(Modifier.padding(top = 4.dp).size(9.dp).background(sourceColor(s.source), RoundedCornerShape(2.dp)))
    Column(Modifier.weight(1f)) {
        Text(s.label + if (s.setsPrice) " ◀ Preis" else "", style = MaterialTheme.typography.bodySmall, fontWeight = if (s.setsPrice) FontWeight.Bold else FontWeight.Normal)
        val parts = costText(s.cost, grid = s.label == Source.GRID.label)
        Text("${Texts.power(s.usedKw)} / ${Texts.power(s.availableKw)}", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
        Why(
            "liefert ${Texts.power(s.usedKw)}, ${Texts.power(max(0, s.availableKw - s.usedKw))} frei" + (if (parts.isEmpty()) "" else " · $parts") +
                if (s.fullEur > s.cost.eur + 0.5) " · mit Bau und Wartung ${s.fullEur.roundToInt()} €" else "",
            style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
        )
    }
    Text("${s.cost.eur} €", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
}

@Composable
private fun MeritChart(m: MeritOrder) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 9.sp, color = Bp.TextDim, fontFamily = FontFamily.Monospace)
    val strong = style.copy(color = Bp.Text, fontWeight = FontWeight.Bold)
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val left = 34.dp.toPx()
        val head = 16.dp.toPx()
        val h = size.height - 16.dp.toPx()
        // Der Anschluss ans Überlandnetz ist oft viel größer als der Bedarf und wird rechts abgeschnitten.
        var before = 0
        val lastUsed = m.steps.maxOf { s -> (if (s.usedKw > 0) before + s.usedKw else 0).also { before += s.availableKw } }
        val span = min(before.toFloat(), max(m.demandKw, lastUsed) * 1.35f).coerceAtLeast(1f)
        // Selten genutzte Anlagen haben riesige Kosten je MWh und würden alles andere platt drücken.
        val highest = m.steps.maxOf { it.cost.eur }
        val top = max(10f, max(highest.toFloat(), m.steps.maxOf { min(it.fullEur, 2.0 * highest) }.toFloat())) * 1.05f
        fun x(kw: Float) = left + (size.width - left) * (kw / span).coerceIn(0f, 1f)
        fun y(eur: Float) = h - (h - head) * eur / top
        for (v in listOf(0f, top / 2, top)) {
            drawLine(Bp.GridMajor, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            val t = measurer.measure("${v.roundToInt()} €", style)
            drawText(t, topLeft = Offset(left - 4.dp.toPx() - t.size.width, y(v) - t.size.height / 2f))
        }
        var from = 0
        for (s in m.steps) {
            val a = x(from.toFloat())
            val b = x((from + s.availableKw).toFloat())
            val u = x((from + s.usedKw).toFloat())
            val ty = min(y(s.cost.eur.toFloat()), h - 4.dp.toPx())
            val c = sourceColor(s.source)
            val gap = if (b - a > 6.dp.toPx()) 1.5.dp.toPx() else 0f
            if (b > a) drawRect(c.copy(alpha = 0.3f), Offset(a, ty), Size(max(1f, b - a - gap), h - ty))
            if (b > a && s.fullEur > s.cost.eur + 0.5) {
                val fy = y(min(s.fullEur.toFloat(), top))
                drawLine(Color.White, Offset(a, fy), Offset(max(a + 1f, b - gap), fy), 2.dp.toPx())
                drawLine(Color.White.copy(alpha = 0.35f), Offset((a + b - gap) / 2, fy), Offset((a + b - gap) / 2, ty), 1.dp.toPx())
            }
            if (u > a) drawRect(c, Offset(a, ty), Size(max(1f, min(u, b - gap) - a), h - ty))
            val t = measurer.measure("${s.cost.eur}", strong)
            if (b - a > t.size.width + 4.dp.toPx() && !s.setsPrice) drawText(t, topLeft = Offset((a + b - t.size.width) / 2, ty - t.size.height - 1.dp.toPx()))
            from += s.availableKw
        }
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        val py = y(m.priceEur.toFloat())
        drawLine(Bp.Text, Offset(left, py), Offset(size.width, py), 1.5.dp.toPx(), pathEffect = dash)
        val price = measurer.measure("Preis ${m.priceEur} €", strong)
        drawText(price, topLeft = Offset(left + 4.dp.toPx(), (py - price.size.height - 2.dp.toPx()).coerceAtLeast(0f)))
        val dx = x(m.demandKw.toFloat())
        drawLine(Bp.Text, Offset(dx, 0f), Offset(dx, h), 1.5.dp.toPx())
        val need = measurer.measure("Bedarf ${Texts.power(m.demandKw)}", strong)
        drawText(need, topLeft = Offset((dx - need.size.width / 2f).coerceIn(left, size.width - need.size.width), h + 2.dp.toPx()))
    }
}

// ---- Sparen -----------------------------------------------------------------------------

@Composable
internal fun SavingsPanel(state: GameState, plan: SavingsPlan?, onRequest: (BuildRequest) -> Unit, onPlace: (BuildOrder) -> RejectReason?) {
    if (plan == null) {
        Text("Nilay rechnet …", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        return
    }
    SectionTitle("Nilays Sparplan")
    Card {
        if (plan.steps.isEmpty()) {
            Text("Gerade lohnt sich kein Umbau.", style = MaterialTheme.typography.bodySmall)
        } else {
            Why("Zusammen spart das jeden Monat", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Fact(Pic.COIN, "+${Advisor.euro(plan.savedMio)}/Mon.", "Ersparnis", color = Bp.Ok, tint = Bp.Ok)
                Fact(Pic.LEAF, "−${Advisor.tons(plan.co2Tons)}", "Weniger CO₂", color = Bp.Ok, tint = Bp.Ok)
            }
            Why(
                "Baukosten ${Texts.mio(plan.buildMio)}, als Monatsrate über die Lebensdauer schon abgezogen. " +
                    "Allein weniger CO₂ bringt ${Advisor.euro(max(0.0, plan.co2Mio))}: Jede Tonne kostet ${Economy.co2Eur(state)} €, und für sauberen Strom gibt es die Klimaprämie.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    plan.steps.forEachIndexed { i, s -> SavingCard(state, i + 1, s, onRequest, onPlace) }
    if (plan.missingMio > 0) Text("Es fehlen noch ${Texts.mio(plan.missingMio)}.", style = MaterialTheme.typography.bodySmall, color = Bp.Warn)
    if (plan.steps.isNotEmpty()) Why(
        "Gerechnet im Jahresmittel mit heutigen Preisen, ohne Krisen und Defekte. Bleibt am Jahresende sehr viel Geld übrig, holt die Behörde einen Teil für die Kunden zurück. Senke dann die Gebühr.",
        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
    )

    SectionTitle("Woher kommt dein CO₂?")
    Card {
        val whole = max(1.0, plan.powerTons + plan.heatTrafficTons)
        listOf("Strom" to plan.powerTons, "Heizungen und Autos" to plan.heatTrafficTons).forEach { (label, t) ->
            Row(Modifier.fillMaxWidth()) {
                Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                Text("${Advisor.tons(t)} im Monat", style = MaterialTheme.typography.bodySmall)
            }
            Box(Modifier.fillMaxWidth((t / whole).toFloat().coerceIn(0.01f, 1f)).height(5.dp).background(Bp.Accent, RoundedCornerShape(2.dp)))
        }
        Why("Beim Strom hilft der Sparplan. Bei Heizungen und Autos helfen Wärmepumpen und Wallboxen, die du unter Politik förderst.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    }
}

@Composable
private fun SavingCard(state: GameState, nr: Int, s: SavingStep, onRequest: (BuildRequest) -> Unit, onPlace: (BuildOrder) -> RejectReason?) = Card {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PicIcon(Pic.of(s.type), if (s.plantId == null) plantColor(s.type) else Bp.Disabled, size = 26.dp)
        Text("$nr. ${s.type.label} ${Texts.power(s.capacityKw)}" + if (s.plantId == null && Ground.isFar(state, s.stationId)) " ${s.region?.place ?: Texts.at(state, s.stationId, s.type)}" else "", style = MaterialTheme.typography.titleSmall)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Fact(Pic.COIN, "+${Advisor.euro(s.savedMio)}/Mon.", "Ersparnis", color = Bp.Ok)
        if (s.co2Tons >= 1) Fact(Pic.LEAF, "−${Advisor.tons(s.co2Tons)}", "Weniger CO₂", color = Bp.Ok)
    }
    Fact(if (s.plantId == null) Pic.BUILD else Pic.CROSS, Texts.mio(s.buildMio), "Baukosten")
    if (s.plantId != null) Why("Mit CO₂-Preis und Unterhalt ist sie teurer als der Strom, der sie ersetzt. Als Reserve bei einer Störung im Überlandnetz fehlt sie dann.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    val id = s.plantId
    Button(
        onClick = { if (id == null) onRequest(BuildRequest(DialogKind.PLANT, s.stationId, s.type, s.capacityKw, s.region)) else onPlace(BuildOrder.Decommission(id)) },
        enabled = id == null || s.buildMio <= state.budgetMio,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (id == null) "Bau planen …" else "Abschalten (${Texts.mio(s.buildMio)})", maxLines = 1) }
}
