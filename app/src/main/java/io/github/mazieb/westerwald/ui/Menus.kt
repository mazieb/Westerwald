package io.github.mazieb.westerwald.ui

import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import io.github.mazieb.westerwald.game.FullCost
import io.github.mazieb.westerwald.game.ResourceUse
import io.github.mazieb.westerwald.game.Resource
import io.github.mazieb.westerwald.game.Ground
import io.github.mazieb.westerwald.game.Economy
import io.github.mazieb.westerwald.game.Lessons
import io.github.mazieb.westerwald.game.PricePoint
import io.github.mazieb.westerwald.game.LifeRule
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.PlantRule
import io.github.mazieb.westerwald.game.Tech
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.AngerCause
import io.github.mazieb.westerwald.game.Measure
import io.github.mazieb.westerwald.game.NewsIcon
import io.github.mazieb.westerwald.game.Society
import io.github.mazieb.westerwald.game.SettlementKind
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.Placement
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.Region
import io.github.mazieb.westerwald.game.Grade
import io.github.mazieb.westerwald.game.Home
import io.github.mazieb.westerwald.game.Deal
import io.github.mazieb.westerwald.game.TechFit
import io.github.mazieb.westerwald.game.SavingsPlan
import io.github.mazieb.westerwald.game.Policy
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.Rules
import io.github.mazieb.westerwald.game.Station
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.Trend
import java.util.Locale
import kotlin.math.roundToInt

enum class Menu(val label: String, val pic: Pic) {
    BUILD("Bauen", Pic.BUILD),
    NETWORK("Netz", Pic.GRID),
    COSTS("Kosten", Pic.COIN),
    POLITICS("Politik", Pic.PEOPLE),
    TECH("Technik", Pic.FLASK),
    /** Öffnet sich über die Leiste am unteren Rand. */
    OPS("Betrieb", Pic.CONTROL),
}

enum class DialogKind { PLANT, LINE, UPGRADE }

/** Wunsch, einen Bau-Dialog für eine Station zu öffnen. */
data class BuildRequest(val kind: DialogKind, val stationId: String, val plantType: PlantType? = null, val kw: Int? = null, val region: Region? = null)

/** Zustand eines Netzbauteils für die Statusanzeige. */
enum class Health(val label: String, val color: Color) {
    GOOD("gut", Bp.Ok),
    TIGHT("knapp", Bp.Warn),
    FULL("voll", Bp.Bad),
    BROKEN("defekt", Bp.Disabled),
    UNKNOWN("–", Bp.TextDim),
}

fun healthOf(utilization: Double?, broken: Boolean): Health = when {
    broken -> Health.BROKEN
    utilization == null -> Health.UNKNOWN
    utilization >= 0.999 -> Health.FULL
    utilization >= 0.7 -> Health.TIGHT
    else -> Health.GOOD
}

// ---- Gemeinsame Bausteine ---------------------------------------------------------------

@Composable
fun MenuBar(selected: Menu?, onSelect: (Menu?) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Bp.Surface)) {
        val tabs: List<Menu?> = listOf(null) + (Menu.entries - Menu.OPS)
        tabs.forEach { m ->
            val active = m == selected
            Box(
                Modifier
                    .weight(1f)
                    .clickable { onSelect(m) }
                    .background(if (active) Bp.SurfaceHigh else Color.Transparent)
                    .padding(top = 5.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                PicIcon(m?.pic ?: Pic.MAP, if (active) Bp.Accent else Bp.TextDim, size = 22.dp)
                Text(
                    m?.label ?: "Karte",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                    color = if (active) Bp.Accent else Bp.TextDim,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
                }
                if (active) Box(Modifier.align(Alignment.BottomCenter).offset(y = 6.dp).fillMaxWidth().height(2.dp).background(Bp.Accent))
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text.uppercase(Locale.GERMANY), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
}

@Composable
internal fun Card(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(8.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) { content() }
}

@Composable
private fun StatusRow(title: String, detail: String, fraction: Float?, health: Health, onClick: (() -> Unit)?) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Bp.SurfaceHigh, RoundedCornerShape(6.dp))
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text(health.label, style = MaterialTheme.typography.labelSmall, color = health.color, fontWeight = FontWeight.Bold)
        }
        if (fraction != null) {
            LinearProgressIndicator(
                progress = { fraction.coerceIn(0f, 1f) },
                color = health.color,
                trackColor = Bp.Background,
                modifier = Modifier.fillMaxWidth().height(5.dp),
            )
        }
        Text(detail, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    }
}

// ---- Bauen: Baummenü --------------------------------------------------------------------

@Composable
private fun TreeNode(title: String, pic: Pic, subtitle: String? = null, tint: Color = Bp.Accent, startOpen: Boolean = false, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(startOpen) }
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { open = !open }
                .background(Bp.Surface, RoundedCornerShape(6.dp))
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PicIcon(pic, tint, size = 24.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                if (subtitle != null) Why(subtitle)
            }
            Text(if (open) "▾" else "▸", color = Bp.TextDim)
        }
        if (open) {
            Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
        }
    }
}

@Composable
private fun TreeLeaf(title: String, subtitle: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .background(Bp.SurfaceHigh, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodySmall)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
        }
        Text("+", color = Bp.Accent, style = MaterialTheme.typography.titleMedium)
    }
}

private fun stationDetail(st: Station, report: MonthReport?): String {
    val u = report?.transformerUtilization?.get(st.id)
    return "Trafo ${Texts.power(st.transformerKw)}" + (u?.let { ", ${Texts.percent(it)} ausgelastet" } ?: "") +
        if (st.outageMonthsLeft > 0) ", defekt" else ""
}

/** Bauen vor Ort und auf der Deutschlandkarte. */
@Composable
fun BuildMenu(
    state: GameState,
    report: MonthReport?,
    onRequest: (BuildRequest) -> Unit,
    onPlace: (BuildOrder) -> RejectReason?,
    onRule: (Int, PlantRule) -> Unit = { _, _ -> },
    sub: Int = 0,
    onSub: (Int) -> Unit = {},
) = Column(Modifier.fillMaxSize()) {
    SubTabs(listOf("Vor Ort", "Deutschland"), sub, onSub, listOf(Pic.HOUSE, Pic.MAP))
    val infeed = infeedOf(state)
    Box(Modifier.weight(1f)) {
        if (sub == 1 && infeed != null) RegionMenu(state, infeed, onRequest) else LocalBuild(state, report, onRequest, onPlace, onRule)
    }
}

@Composable
private fun LocalBuild(
    state: GameState,
    report: MonthReport?,
    onRequest: (BuildRequest) -> Unit,
    onPlace: (BuildOrder) -> RejectReason?,
    onRule: (Int, PlantRule) -> Unit,
) {
    val substations = state.stations.filter { it.kind == StationKind.SUBSTATION }
    val secondary = state.stations.filter { it.kind == StationKind.SECONDARY }
        .sortedByDescending { report?.transformerUtilization?.get(it.id) ?: 0.0 }
    val broken = buildList<Pair<String, BuildOrder>> {
        state.stations.filter { it.outageMonthsLeft > 0 && it.kind != StationKind.INFEED }.forEach { add("Trafo ${it.name}" to BuildOrder.RepairStation(it.id)) }
        state.plants.filter { it.needsRepair }.forEach { p ->
            add("${p.type.label} (${Texts.power(p.capacityKw)}) ${Texts.at(state, p)}" to BuildOrder.RepairPlant(p.id))
        }
        state.lines.filter { it.outageMonthsLeft > 0 }.forEach { l ->
            add("Leitung ${state.station(l.from)?.name} – ${state.station(l.to)?.name}" to BuildOrder.RepairLine(l.id))
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TreeNode(
            "Reparaturen (${broken.size})", Pic.WRENCH,
            if (broken.isEmpty()) "Alles heil" else "Defektes kostet wenig und ist in 1 Monat wieder da",
            tint = if (broken.isEmpty()) Bp.TextDim else Bp.Bad, startOpen = broken.isNotEmpty(),
        ) {
            if (broken.isEmpty()) Text("Nichts defekt.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
            if (broken.size > 1) {
                val total = broken.sumOf { (_, o) -> if (GameEngine.isBeingRepaired(state, o)) 0.0 else GameEngine.orderCost(state, o) ?: 0.0 }
                Button(
                    onClick = { broken.forEach { (_, o) -> if (!GameEngine.isBeingRepaired(state, o)) onPlace(o) } },
                    enabled = total > 0.0 && GameEngine.canPayRepair(state, total),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Alles reparieren (${Texts.mio(total)})", maxLines = 1) }
            }
            broken.forEach { (name, order) ->
                val cost = GameEngine.orderCost(state, order)
                val running = GameEngine.isBeingRepaired(state, order)
                Column(Modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(6.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(name, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { onPlace(order) },
                        enabled = !running && cost != null && GameEngine.canPayRepair(state, cost),
                        colors = ButtonDefaults.buttonColors(containerColor = Bp.Warn, contentColor = Color(0xFF1A1200)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (running) "wird repariert …" else "Reparieren (${Texts.mio(cost ?: 0.0)})", maxLines = 1)
                    }
                }
            }
        }

        // Zugeklappt, solange nichts zu entscheiden ist.
        val undecided = state.plants.count { it.remainingMonths <= 24 && it.rule.kind == LifeRule.ASK && !GameEngine.plantBusy(state, it.id) }
        if (state.plants.isNotEmpty()) TreeNode(
            "Kraftwerke (${state.plants.size})", Pic.PLANT,
            when (undecided) {
                0 -> "Auslastung, Kosten je MWh und Regeln fürs Lebensende"
                1 -> "1 Anlage braucht bald eine Entscheidung"
                else -> "$undecided Anlagen brauchen bald eine Entscheidung"
            },
            tint = if (undecided > 0) Bp.Warn else Bp.Accent, startOpen = undecided > 0,
        ) {
            Why(
                "Die Regel startet rechtzeitig vor dem Lebensende und gilt, bis du sie änderst. Reicht das Geld nicht, wartet sie.",
                style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
            )
            state.plants.sortedBy { it.remainingMonths }.forEach { p -> key(p.id) { PlantLifeCard(state, report, p, onPlace, onRule) } }
            RoofCard(state, report)
        }

        TreeNode("In Bau (${state.projects.size})", Pic.HOURGLASS, if (state.projects.isEmpty()) "Keine Baustellen" else "Fortschritt der Aufträge", startOpen = state.projects.isNotEmpty()) {
            if (state.projects.isEmpty()) Text("Es wird gerade nichts gebaut.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
            state.projects.forEach { p ->
                val done = (p.totalMonths - p.monthsLeft).coerceAtLeast(0)
                Column(Modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(6.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    ProjectName(state, p.order)
                    LinearProgressIndicator(
                        progress = { done.toFloat() / p.totalMonths.coerceAtLeast(1) },
                        color = Bp.Accent,
                        trackColor = Bp.Background,
                        modifier = Modifier.fillMaxWidth().height(5.dp),
                    )
                    Text(
                        "noch ${p.monthsLeft} Mon. · ${Texts.mio(p.costMio)}",
                        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
                    )
                }
            }
        }

        SectionTitle("Neu bauen")
        TreeNode("Platz in der Region", Pic.AREA, Ground.use(state).filter { it.resource == Resource.LAND || it.resource == Resource.WIND }.joinToString(", ") { "${it.resource.label}: ${amount(it, it.free)} frei" }) {
            GroundCard(state)
        }
        TreeNode("Vor Ort bauen", Pic.BUILD, "am Umspannwerk. Dach-PV wächst über die Politik", startOpen = true) {
            substations.forEach { uw -> PlantLeaves(state, uw, onRequest) }
        }
        TreeNode("Leitungen", Pic.GRID, "von welcher Station soll sie ausgehen?") {
            (substations + secondary).forEach { st ->
                val v = if (st.kind == StationKind.SUBSTATION) "110 kV und 20 kV" else "20 kV"
                TreeLeaf("ab ${st.name}", v) { onRequest(BuildRequest(DialogKind.LINE, st.id)) }
            }
        }
        TreeNode("Trafos ausbauen", Pic.SCHEMATIC, "sortiert nach Auslastung") {
            state.stations.filter { it.kind == StationKind.INFEED }.forEach { st ->
                TreeLeaf(st.name, "Anschluss ans Überlandnetz: ${Texts.power(st.transformerKw)}") { onRequest(BuildRequest(DialogKind.UPGRADE, st.id)) }
            }
            substations.forEach { st -> TreeLeaf(st.name, stationDetail(st, report)) { onRequest(BuildRequest(DialogKind.UPGRADE, st.id)) } }
            secondary.forEach { st -> TreeLeaf(st.name, stationDetail(st, report)) { onRequest(BuildRequest(DialogKind.UPGRADE, st.id)) } }
        }
    }
}

private fun amount(u: ResourceUse, v: Double) =
    if (u.resource == Resource.LAND) "${v.roundToInt()} ha" else String.format(java.util.Locale.GERMANY, "%.1f MW", v)

/** Baubare Anlagen einer Station. Was keinen Platz mehr hat, steht darunter, damit klar ist, warum es fehlt. */
@Composable
private fun PlantLeaves(state: GameState, st: Station, onRequest: (BuildRequest) -> Unit) {
    val (fits, full) = Ground.offered(state, st.id).partition { Ground.range(state, it, st.id) != null }
    val graded = fits.associateWith { Ground.grade(state, it, st.id) }
    @Composable
    fun Leaf(type: PlantType) {
        val range = Ground.range(state, type, st.id)!!
        val cost = GameEngine.orderCost(state, BuildOrder.BuildPlant(type, st.id, range.min)) ?: 0.0
        val yield = Ground.newYield(state, type, st.id, range.min)
        val full1 = FullCost.perMwh(state, type, range.min, cost, yield)
        PlantLeaf(type, graded.getValue(type), state, st.id, cost, yield, full1) { onRequest(BuildRequest(DialogKind.PLANT, st.id, type)) }
    }
    fits.filter { graded[it] != Grade.POOR }.sortedBy { graded[it] }.forEach { key(it) { Leaf(it) } }
    fits.filter { graded[it] == Grade.POOR }.let { poor ->
        if (poor.isNotEmpty()) TreeNode("Passt hier schlecht (${poor.size})", Pic.WARN, poor.joinToString(", ") { it.label }, tint = Pop.Pink) { poor.forEach { key(it) { Leaf(it) } } }
    }
    if (full.isNotEmpty()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp).semantics(mergeDescendants = true) { contentDescription = "Kein Platz mehr für: ${full.joinToString(", ") { it.label }}" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PicIcon(Pic.AREA, Bp.Warn, size = 20.dp)
            PicIcon(Pic.CROSS, Bp.Warn, size = 12.dp)
            full.forEach { PicIcon(Pic.of(it), Bp.Disabled, size = 20.dp) }
        }
        Why("Kein Platz mehr für: ${full.joinToString(", ") { it.label }}." + " Schau auf die Deutschlandkarte.", color = Bp.Warn)
    }
}

/** Eine baubare Anlage: Symbol, Name und darunter Preis, Bauzeit, Stromkosten und Platz. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlantLeaf(type: PlantType, grade: Grade, state: GameState, stationId: String, cost: Double, yield: Double, perMwh: Double?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).background(Bp.SurfaceHigh, RoundedCornerShape(6.dp)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PicIcon(Pic.of(type), plantColor(type), size = 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(type.label, style = MaterialTheme.typography.bodyMedium)
            GradeTag(grade)
            Home.fits[type]?.let { Text(if (type == PlantType.WIND && grade != it.grade) "Die besten Höhen sind vergeben" else it.why, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Fact(Pic.COIN, "ab ${Texts.mio(cost)}", "Baukosten")
                Fact(Pic.CLOCK, "${type.buildMonths} Mon.", "Bauzeit")
                if (perMwh != null) Fact(Pic.BOLT, "${perMwh.roundToInt()} €/MWh", "Stromkosten")
                Fact(Pic.AREA, Texts.power(Ground.freeKw(state, type, stationId)), "Platz")
            }
            Why(
                "${Texts.hint(type)}." + (if (type.isVariable) " ${Ground.fullLoadHours(state, type, yield)} Volllaststunden." else "") +
                    (if (perMwh != null) " Von den Stromkosten sind ${Economy.marginalCost(state, type)} € laufend." else ""),
            )
        }
        Text("+", color = Bp.Accent, style = MaterialTheme.typography.titleLarge)
    }
}

/** Baustelle mit dem Symbol ihrer Art. */
@Composable
internal fun ProjectName(state: GameState, o: BuildOrder, color: Color = Bp.Text) {
    val pic = when (o) {
        is BuildOrder.BuildPlant -> Pic.of(o.type)
        is BuildOrder.Repower -> Pic.of(o.type)
        is BuildOrder.BuildLine, is BuildOrder.UpgradeLine -> Pic.GRID
        is BuildOrder.UpgradeTransformer -> Pic.SCHEMATIC
        is BuildOrder.Decommission -> Pic.CROSS
        else -> Pic.WRENCH
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PicIcon(pic, Bp.Accent, size = 18.dp)
        Text(Texts.projectName(o, state), style = MaterialTheme.typography.bodySmall, color = color)
    }
}

/** Kraftwerk mit Symbol und Leistung. */
@Composable
internal fun PlantName(p: Plant, where: String = "") {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PicIcon(Pic.of(p.type), if (p.outageMonthsLeft > 0) Bp.Bad else plantColor(p.type), size = 20.dp)
        Text("${p.type.label} ${Texts.power(p.capacityKw)}$where", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        if (p.outageMonthsLeft > 0) PicIcon(Pic.WRENCH, Bp.Bad, size = 18.dp, label = "defekt")
    }
}

/** Belegte und freie Flächen und Vorkommen. */
@Composable
private fun GroundCard(state: GameState) = Card {
    Ground.use(state).forEach { u ->
        val share = if (u.total <= 0) 1f else (u.used / u.total).toFloat().coerceIn(0f, 1f)
        Row(Modifier.fillMaxWidth()) {
            Text(u.resource.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            Text("${amount(u, u.used)} von ${amount(u, u.total)}", style = MaterialTheme.typography.bodySmall)
        }
        LinearProgressIndicator(progress = { share }, color = if (share >= 0.9f) Bp.Warn else Bp.Accent, trackColor = Bp.Background, modifier = Modifier.fillMaxWidth().height(5.dp))
    }
    val next = state.stations.firstOrNull { it.kind == StationKind.SUBSTATION }?.let { Ground.fullLoadHours(state, PlantType.WIND, Ground.newYield(state, PlantType.WIND, it.id, 1500)) }
    Why(
        "Freie Flächen teilen sich Solar, Kohle, Gas und Speicher. Windräder kommen zuerst auf die windigen Kuppen, danach bleiben schwächere Lagen" +
            (next?.let { ": Das nächste käme auf $it Volllaststunden im Jahr" } ?: "") + ". Mit jedem Ort, der sich anschließt, kommt Platz dazu.",
        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
    )
}

/** Dach-PV aller Haushalte als ein Kraftwerk: Du bezahlst die Einspeisung und legst sie auf die Verträge um. */
@Composable
private fun RoofCard(state: GameState, report: MonthReport?) {
    val kw = state.trendKw[Trend.PV].orEmpty().values.sum()
    if (kw < 1) return
    Column(Modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(6.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Dach-PV der Haushalte (${Texts.power(kw)})", style = MaterialTheme.typography.bodySmall)
        Why(
            "Zählt wie ein eigenes Kraftwerk. Bau und Wartung zahlen die Haushalte, du vergütest die Einspeisung mit ${Economy.ROOF_EUR.roundToInt()} €/MWh und legst das auf alle Verträge um." +
                (report?.let { " Zuletzt ${Texts.power(it.pvKw)} für ${Texts.money(it.roofMio)}." } ?: ""),
            style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
        )
    }
}

// ---- Netz: Status -----------------------------------------------------------------------

@Composable
fun NetworkMenu(
    state: GameState,
    report: MonthReport?,
    onSelectStation: (String) -> Unit,
    onSelectLine: (Int) -> Unit,
) {
    val stationUtil = report?.transformerUtilization.orEmpty()
    val lineUtil = report?.lineUtilization.orEmpty()
    val big = state.stations.filter { it.kind != StationKind.SECONDARY }
    val secondary = state.stations.filter { it.kind == StationKind.SECONDARY }
        .sortedByDescending { stationUtil[it.id] ?: 0.0 }
    val lines = state.lines.sortedByDescending { if (it.outageMonthsLeft > 0) 2.0 else lineUtil[it.id] ?: 0.0 }

    val all = big.map { healthOf(stationUtil[it.id], it.outageMonthsLeft > 0) } +
        secondary.map { healthOf(stationUtil[it.id], it.outageMonthsLeft > 0) } +
        lines.map { healthOf(lineUtil[it.id], it.outageMonthsLeft > 0) } +
        state.plants.map { if (it.outageMonthsLeft > 0) Health.BROKEN else Health.GOOD }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Card {
            Text("Zustand des Netzes", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(Health.GOOD, Health.TIGHT, Health.FULL, Health.BROKEN).forEach { h ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(9.dp).background(h.color, RoundedCornerShape(5.dp)))
                        Text("${all.count { it == h }} ${h.label}", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            if (report == null) Text("Messwerte gibt es nach dem ersten Monat.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
        }

        SectionTitle("Umspannwerke und Einspeisung")
        big.forEach { st ->
            val u = stationUtil[st.id]
            StatusRow(st.name, "${st.kind.label} · Trafo ${Texts.power(st.transformerKw)}" + (u?.let { " · ${Texts.percent(it)}" } ?: ""), u?.toFloat()?.takeIf { st.outageMonthsLeft == 0 }, healthOf(u, st.outageMonthsLeft > 0)) { onSelectStation(st.id) }
        }

        SectionTitle("Leitungen")
        lines.forEach { l ->
            val u = lineUtil[l.id]
            StatusRow(
                "${state.station(l.from)?.name} – ${state.station(l.to)?.name}",
                "${l.voltage.label} · ${Texts.power(l.capacityKw)} · ${Texts.distance(l.lengthM)}" + (u?.let { " · ${Texts.percent(it)}" } ?: ""),
                u?.toFloat()?.takeIf { l.outageMonthsLeft == 0 }, healthOf(u, l.outageMonthsLeft > 0),
            ) { onSelectLine(l.id) }
        }

        SectionTitle("Kraftwerke")
        if (state.plants.isEmpty()) Text("Keine eigenen Kraftwerke.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        if (state.plants.isNotEmpty() && report != null) Card { FleetUsage(state, report) }
        state.plants.forEach { p ->
            Column(
                Modifier.fillMaxWidth().clickable { onSelectStation(p.stationId) }.background(Bp.SurfaceHigh, RoundedCornerShape(6.dp)).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                PlantName(p, p.name?.let { " · $it" } ?: "")
                PlantUsage(state, report, p)
            }
        }
        val pvKw = state.trendKw[Trend.PV].orEmpty().values.sum()
        if (pvKw > 0) {
            Text("Dach-PV der Haushalte: ${Texts.power(pvKw)} installiert" + (report?.let { ", liefert ${Texts.power(it.pvKw)}" } ?: ""), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
        }

        SectionTitle("Ortsnetzstationen")
        secondary.forEach { st ->
            val u = stationUtil[st.id]
            val sr = report?.stations?.firstOrNull { it.stationId == st.id }
            StatusRow(
                st.name,
                Texts.power(st.transformerKw) + (u?.let { " · ${Texts.percent(it)}" } ?: "") + (sr?.takeIf { it.servedKw < it.demandKw }?.let { " · ${Texts.power(it.demandKw - it.servedKw)} fehlen" } ?: ""),
                u?.toFloat()?.takeIf { st.outageMonthsLeft == 0 }, healthOf(u, st.outageMonthsLeft > 0),
            ) { onSelectStation(st.id) }
        }
    }
}

// ---- Kosten -----------------------------------------------------------------------------

@Composable
fun CostMenu(
    state: GameState, report: MonthReport?, history: List<MonthReport>, contracts: ContractActions, onLoan: () -> Unit = {},
    sub: Int = 0, onSub: (Int) -> Unit = {}, plan: SavingsPlan? = null,
    onRequest: (BuildRequest) -> Unit = {}, onPlace: (BuildOrder) -> RejectReason? = { null },
) = Column(Modifier.fillMaxSize()) {
    SubTabs(listOf("Übersicht", "Verträge", "Preis", "Sparen"), sub, onSub, listOf(Pic.COIN, Pic.CONTRACT, Pic.CHART, Pic.SAVING))
    Box(Modifier.weight(1f)) {
        if (sub == 0) CostOverview(state, report, history, onLoan) { onSub(1) }
        else key(sub) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when (sub) {
                    1 -> ContractsPanel(state, report, contracts)
                    2 -> PricePanel(state, report)
                    else -> SavingsPanel(state, plan, onRequest, onPlace)
                }
            }
        }
    }
}

@Composable
private fun CostOverview(state: GameState, report: MonthReport?, history: List<MonthReport>, onLoan: () -> Unit, onContracts: () -> Unit) {
    fun m(v: Double) = Texts.mio(v)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Card {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Fact(Pic.CONTRACT, "${state.feePerMwh} €/MWh", "Strompreis im Schnitt")
                Fact(Pic.PEOPLE, "fair bis ${state.fairFee} €", "Fairer Preis", color = if (state.feePerMwh > state.fairFee) Bp.Warn else Bp.Ok)
            }
            Button(onClick = onContracts, modifier = Modifier.fillMaxWidth()) { PicIcon(Pic.CONTRACT, Bp.Background, Modifier.padding(end = 8.dp), size = 18.dp); Text("Preise ändern", maxLines = 1) }
            val debt = state.debts.sumOf { it.remainingMio }
            OutlinedButton(onClick = onLoan, enabled = Economy.bankLoanAllowed(state), modifier = Modifier.fillMaxWidth()) {
                Text(if (Economy.bankLoanAllowed(state)) "${Texts.mio(Economy.bankLoanMio(state))} leihen" else "Schulden zu hoch", maxLines = 1)
            }
            val amount = Economy.bankLoanMio(state)
            val rate = Economy.loanRate(state, false)
            Text(
                "Rate ${Texts.money(GameEngine.annuity(amount, rate, GameEngine.LOAN_MONTHS))} im Monat · ${GameEngine.LOAN_MONTHS / 12} Jahre · ${Texts.rate(rate)}" +
                    if (debt > 0) " · Schulden ${m(debt)}" else "",
                style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
            )
        }

        SectionTitle(if (report == null) "Letzter Monat" else "Letzter Monat (${Texts.date(report.month)})")
        if (report == null) {
            Text("Noch kein Monat gespielt.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        } else {
            Card {
                if (report.sales.isEmpty()) CostLine("Verträge", report.revenueMio, Pic.CONTRACT, income = true)
                report.sales.forEach { (g, mio) -> CostLine(g.label, mio, Pic.of(g), income = true) }
                CostLine("Steuern", report.taxMio, Pic.PEOPLE)
                CostLine("Klimaprämie", report.premiumMio, Pic.LEAF)
                if (report.servicesMio > 0) CostLine("Systemdienste", report.servicesMio, Pic.BATTERY)
                CostLine(if (report.staffMio > 0) "Stromhandel" else "Fernstrom", -report.importCostMio, Pic.TRADE)
                CostLine("Netzentgelt", -report.gridFeeMio, Pic.GRID)
                if (report.feedInFeeMio > 0) CostLine("Einspeiseentgelt", -report.feedInFeeMio, Pic.GRID)
                CostLine("Brennstoff und CO₂", -report.localFuelMio, Pic.FLAME)
                if (report.roofMio > 0) CostLine("Dach-PV", -report.roofMio, Pic.SUN)
                CostLine("Kraftwerke", -report.upkeepPlantsMio, Pic.PLANT)
                CostLine("Leitungen", -report.upkeepLinesMio, Pic.GRID)
                CostLine("Trafos", -report.upkeepStationsMio, Pic.SCHEMATIC)
                CostLine("Löhne", -report.staffMio, Pic.HELMET)
                CostLine("Förderung", -report.policyCostMio, Pic.MEGAPHONE)
                CostLine("Bürger-Dividende", -report.dividendMio, Pic.PEOPLE)
                if (report.clawbackMio > 0) CostLine("Rückzahlung", -report.clawbackMio, Pic.CONTRACT)
                if (report.debtMio > 0) CostLine("Kreditraten", -report.debtMio, Pic.HOURGLASS)
                Why("Kraftwerke, Leitungen und Trafos kosten Unterhalt. Das Netzentgelt hängt an deiner höchsten Lastspitze. Die Klimaprämie gibt es, wenn dein Strom sauberer ist als der aus dem Fernnetz. Wer am Jahresende sehr viel übrig hat, muss den Kunden etwas zurückzahlen.")
                Box(Modifier.fillMaxWidth().height(1.dp).background(Bp.GridMajor))
                CostLine("Ergebnis", report.netMio, Pic.COIN, bold = true)
            }
        }

        MarketSection(state)

        if (history.isNotEmpty()) {
            SectionTitle("Verlauf in Mio. €")
            val last = history.takeLast(12)
            IncomeExpenseChart(
                income = last.map { it.revenueMio.toFloat() },
                expenses = last.map { it.expensesMio.toFloat() },
            )
            Why(
                "Seit Spielbeginn: Einnahmen ${m(history.sumOf { it.revenueMio })}, laufende Kosten ${m(history.sumOf { it.expensesMio })}",
                style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
            )
        }

        SectionTitle("Bauen")
        Card {
            CostLine("Aufträge bisher", -state.spentOnBuildingMio, Pic.BUILD)
            CostLine("Bürger bisher", -state.spentOnMeasuresMio, Pic.MEGAPHONE)
            val committed = state.projects.sumOf { it.costMio }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Fact(Pic.HOURGLASS, "${state.projects.size} in Bau", "Laufende Baustellen")
                Fact(Pic.CHECK, "${m(committed)} bezahlt", "Schon bezahlt")
            }
        }

        val programs = Trend.entries.filter { Policy.costMioPerMonth(it, state.policy[it] ?: 1) > 0 }
        if (programs.isNotEmpty()) {
            SectionTitle("Laufende Förderprogramme")
            Card {
                programs.forEach { t ->
                    val lvl = state.policy[t] ?: 1
                    CostLine("${t.label}: ${Policy.levelNames[lvl]}", -Policy.costMioPerMonth(t, lvl), Pic.of(t))
                }
            }
        }
    }
}

@Composable
private fun CostLine(label: String, mio: Double, pic: Pic? = null, income: Boolean = false, bold: Boolean = false) {
    if (!income && !bold && kotlin.math.abs(mio) < 0.00005) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (pic != null) PicIcon(pic, Bp.TextDim, size = 17.dp)
        Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
        Text(
            (if (mio > 0.00005) "+" else "") + Texts.money(mio),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = when { income || mio > 0.00005 -> Bp.Ok; mio < -0.00005 -> Bp.Text; else -> Bp.TextDim },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlantLifeCard(state: GameState, report: MonthReport?, p: Plant, onPlace: (BuildOrder) -> RejectReason?, onRule: (Int, PlantRule) -> Unit) {
    val st = state.station(p.stationId) ?: return
    val left = p.remainingMonths
    val color = when {
        left < 0 -> Bp.Bad
        left <= 24 -> Bp.Warn
        else -> Bp.TextDim
    }
    val status = when {
        left < 0 -> "zu alt"
        left <= 24 -> "$left Mon."
        else -> "${left / 12} J."
    }
    // null: kein Dialog, true: Regel festlegen, false: sofort bauen
    var dialogForRule by remember { mutableStateOf<Boolean?>(null) }
    Column(Modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(6.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PlantName(p) }
            Fact(Pic.HOURGLASS, status, if (p.deal == Deal.SUPPLIER) "Restliche Vertragszeit" else "Restliche Lebensdauer", color = color, tint = color)
        }
        if (p.region != null) Text(Texts.at(state, p), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
        Why((if (p.region == null) Texts.at(state, p) else "") + if (left < 0) ". Sie fällt oft aus, liefert 25 % weniger und wird bald stillgelegt." else "")
        PlantUsage(state, report, p)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LifeRule.entries.filter { p.deal != Deal.SUPPLIER || it == LifeRule.ASK || it == LifeRule.EXTEND }.forEach { k ->
                FilterChip(
                    selected = p.rule.kind == k,
                    onClick = { if (k == LifeRule.REBUILD) dialogForRule = true else onRule(p.id, PlantRule(k)) },
                    label = { Text(if (p.deal != Deal.SUPPLIER) k.label else if (k == LifeRule.ASK) "Auslaufen" else "Verlängern", maxLines = 1) },
                )
            }
        }
        val busy = GameEngine.plantBusy(state, p.id)
        val order = GameEngine.ruleOrder(state, p)
        if (busy) {
            Text("Arbeiten laufen (siehe In Bau).", style = MaterialTheme.typography.labelSmall, color = Bp.Accent)
        } else if (order != null) {
            val wait = left - GameEngine.ruleLeadMonths(state, p)
            val what = when (order) {
                is BuildOrder.Repower -> "Neubau ${order.type.label} (${Texts.power(order.capacityKw)})"
                is BuildOrder.Extend -> if (p.deal == Deal.SUPPLIER) "Vertrag verlängern, +3 Jahre zum neuen Preis" else "Revision, +3 Jahre"
                else -> "Abbruch"
            }
            // Die Revision hat erst kurz vor dem Lebensende einen Preis.
            val cost = GameEngine.orderCost(state, order)?.takeIf { it > 0 }?.let { ", heute ${Texts.mio(it)}" } ?: ""
            Text(
                "$what$cost, " + if (wait > 0) "in $wait Mon." else "sobald das Geld reicht",
                style = MaterialTheme.typography.labelSmall, color = Bp.Accent,
            )
        } else if (left <= 24 && p.deal != Deal.SUPPLIER) {
            Text("Oder einmalig jetzt:", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
            Button(onClick = { dialogForRule = false }, modifier = Modifier.fillMaxWidth()) { Text("Neubau planen …", maxLines = 1) }
            listOf("Revision +3 J." to BuildOrder.Extend(p.id), "Abbruch" to BuildOrder.Decommission(p.id)).forEach { (label, o) ->
                GameEngine.orderCost(state, o)?.let { c ->
                    Button(
                        onClick = { onPlace(o) },
                        enabled = c <= state.budgetMio,
                        colors = ButtonDefaults.buttonColors(containerColor = Bp.Surface, contentColor = Bp.Text),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("$label (${Texts.mio(c)})", maxLines = 1) }
                }
            }
        }
    }
    dialogForRule?.let { asRule ->
        RebuildDialog(state, p, st, asRule, onDismiss = { dialogForRule = null }) { o ->
            if (asRule) {
                val same = o.type == p.type && o.capacityKw == p.capacityKw
                onRule(p.id, PlantRule(LifeRule.REBUILD, if (same) null else o.type, if (same) null else o.capacityKw, o.financing))
            } else {
                onPlace(o)
            }
            dialogForRule = null
        }
    }
}

// ---- Planung ----------------------------------------------------------------------------

/** Politik auf einer Seite: Anfragen, Bürger, Programme und Hintergründe, zum Auf- und Zuklappen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PoliticsMenu(state: GameState, onPolicy: (Trend, Int) -> Unit, onZone: (Boolean) -> Unit, onMeasure: (Measure) -> RejectReason?) {
    val m = state.metrics
    val a = m.attractiveness

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (state.zoneOffer) {
            Card {
                Text("Nachbarort bittet um Anschluss", style = MaterialTheme.typography.titleSmall, color = Pop.Green)
                Text("Neue Kunden, aber den Ausbau zahlst du.", style = MaterialTheme.typography.bodySmall)
                Why(
                    "Deine gute Arbeit überzeugt. Nimmst du an, wächst die Zone um neue Ortsnetzstationen mit Wohnungen und Gewerbe. " +
                        "Die erste Leitung zahlt die Gemeinde, den Ausbau dahinter du. Lehnst du ab, kommt frühestens in 2 Jahren eine neue Anfrage.",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onZone(true) }, modifier = Modifier.weight(1f)) { Text("Annehmen", maxLines = 1) }
                    Button(
                        onClick = { onZone(false) },
                        colors = ButtonDefaults.buttonColors(containerColor = Bp.SurfaceHigh, contentColor = Bp.Text),
                        modifier = Modifier.weight(1f),
                    ) { Text("Ablehnen", maxLines = 1) }
                }
            }
        }
        TreeNode("Wutbürger (${Society.angryTotal(state)})", Pic.MEGAPHONE, if (Society.angryTotal(state) == 0) "Alle sind friedlich" else "Ursachen und Gegenmaßnahmen", startOpen = Society.angryTotal(state) >= 4) {
            Card {
                AngerCause.entries.forEach { c ->
                    val n = state.anger[c] ?: 0
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            repeat(Society.ANGER_MAX) { i -> GlyphIcon(NewsIcon.ANGRY, if (i < n) Pop.Angry else Bp.Disabled.copy(alpha = 0.5f), size = 16.dp, modifier = Modifier.padding(start = 2.dp)) }
                        }
                        if (n > 0) Why(c.hint, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                    }
                }
                Why("Jeder Wutbürger senkt das Vertrauen des Bürgermeisters etwas.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
            }
            Measure.entries.forEach { me ->
                val status: String? = when (me) {
                    Measure.IMAGE_CAMPAIGN -> if (state.campaignMonthsLeft > 0) "läuft noch ${state.campaignMonthsLeft} Monate" else null
                    Measure.COOPERATIVE -> if (state.cooperative) "gegründet" else null
                    Measure.ROUND_TABLE -> when {
                        state.roundTableCooldown > 0 -> "Pause: noch ${state.roundTableCooldown} Monate"
                        Society.angryTotal(state) == 0 -> "keine Wutbürger"
                        else -> null
                    }
                }
                val affordable = me.costMio <= state.budgetMio
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlyphIcon(if (me == Measure.COOPERATIVE) NewsIcon.HEART else NewsIcon.MEGAPHONE, Pop.Pink, size = 22.dp)
                        Text(me.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        Text(Texts.mio(me.costMio), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                    }
                    Why(me.text, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                    Button(
                        onClick = { onMeasure(me) },
                        enabled = status == null && affordable,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(status ?: if (affordable) "Starten" else "Geld fehlt", maxLines = 1)
                    }
                }
            }
        }
        TreeNode("Zufriedenheit ${m.satisfaction.total.roundToInt()}", Pic.PEOPLE, "Preise, Netzsicherheit, CO₂ und Image", startOpen = false) {
            Card {
                val sat = m.satisfaction
                Why("Gesamt ${sat.total.roundToInt()} von 100: das Ziel der Stimmung in den Ortsnetzen.")
                ScoreBar("Preise (${(Society.W_FEE * 100).roundToInt()} %)", sat.fee, "Im Schnitt bis ${state.fairFee} € pro MWh ist alles gut. Jede Kundengruppe hat ihre eigene Grenze.")
                ScoreBar("Netzsicherheit (${(Society.W_SECURITY * 100).roundToInt()} %)", sat.security, "Keine Ausfälle, jetzt und über die letzten Monate.")
                ScoreBar("CO₂-Neutralität (${(Society.W_CLIMATE * 100).roundToInt()} %)", sat.climate, "Weniger CO₂ als zu Beginn, saubere Luft, Wärmepumpen und Wallboxen.")
                ScoreBar("Image (${(Society.W_IMAGE * 100).roundToInt()} %)", sat.image, "Wenige Wutbürger, dazu Image-Kampagne und Genossenschaft.")
            }
        }
        TreeNode("Förderprogramme", Pic.COIN, "Bestimme, wie schnell sich die Gemeinde verändert", startOpen = true) {
            Trend.entries.forEach { trend ->
                val level = state.policy[trend] ?: Policy.DEFAULT_LEVEL
                Card {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PicIcon(Pic.of(trend), if (level > 1) Pop.Green else if (level == 0) Bp.Warn else Bp.Accent, size = 24.dp)
                        Text(trend.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    }
                    Why(trend.effect, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Policy.levelNames.forEachIndexed { i, name ->
                            val active = i == level
                            Row(
                                Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(6.dp)).background(if (active) Bp.Accent else Bp.Surface)
                                    .selectable(active, role = Role.RadioButton) { onPolicy(trend, i) }.semantics { contentDescription = name },
                                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val c = if (active) Bp.Background else Bp.Text
                                when (i) {
                                    0 -> PicIcon(Pic.PAUSE, c, size = 18.dp)
                                    1 -> PicIcon(Pic.PLAY, c, size = 16.dp)
                                    2 -> PicIcon(Pic.UP, c, size = 18.dp)
                                    else -> repeat(2) { PicIcon(Pic.UP, c, size = 18.dp) }
                                }
                            }
                        }
                    }
                    val cost = Policy.costMioPerMonth(trend, level)
                    val trust = Policy.trustPerMonth(trend, level)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Fact(Pic.COIN, if (cost > 0) "${Texts.money(cost)}/Mon." else "0 €", "Kosten im Monat")
                        Fact(Pic.PEOPLE, "${if (trust > 0) "+" else ""}${trust.roundToInt()}", "Beliebtheit", color = if (trust > 0) Bp.Ok else if (trust < 0) Bp.Bad else Bp.Text)
                        Fact(Pic.FAST, "${Policy.multiplier(level).roundToInt()}×", "Tempo")
                    }
                    Why("Gewählt: ${Policy.levelNames[level]}")
                    val now = when (trend) {
                        Trend.PV -> "${Texts.power(state.trendKw[Trend.PV].orEmpty().values.sum())} auf Dächern"
                        Trend.WALLBOX -> "+${Texts.power(state.trendKw[Trend.WALLBOX].orEmpty().values.sum())} Spitzenlast"
                        Trend.HEAT_PUMP -> "+${Texts.power(state.trendKw[Trend.HEAT_PUMP].orEmpty().values.sum())} im Winter"
                        Trend.HOUSING -> "${state.settlements.count { it.kind == SettlementKind.HOUSING }} Gebiete, ${Society.settlementResidents(state)} Einwohner"
                        Trend.COMMERCE -> "${state.settlements.count { it.kind != SettlementKind.HOUSING }} Betriebe, ${Society.settlementJobs(state)} Jobs"
                        Trend.HOME_STORAGE -> "${Texts.power(state.trendKw[Trend.HOME_STORAGE].orEmpty().values.sum() * GameEngine.STORAGE_PEAK_SHAVING)} weniger Spitze"
                        Trend.SAVING -> "−${(state.savingFraction * 100).roundToInt()} % Last"
                    }
                    Text(now, style = MaterialTheme.typography.labelSmall, color = Bp.Accent)
                    benefit(trend, state)?.let { Why("Nutzen: $it", style = MaterialTheme.typography.labelSmall, color = Bp.Ok) }
                }
            }
        }
        TreeNode("Klima und Wirtschaft", Pic.LEAF, "CO₂, Eigenversorgung, Arbeitsplätze, Steuern", startOpen = false) {
            Card {
                val co2 = m.co2ReductionPct.roundToInt()
                KpiLine(NewsIcon.LEAF, if (co2 >= 0) Pop.Green else Bp.Bad, "CO₂ seit Beginn", (if (co2 > 0) "−" else if (co2 < 0) "+" else "") + "${kotlin.math.abs(co2)} %")
                KpiLine(NewsIcon.BOLT, Pop.Sun, "Eigenversorgung", "${(m.autarky * 100).roundToInt()} %")
                KpiLine(NewsIcon.SUN, Pop.Sun, "Ökostrom", "${(m.renewableShare * 100).roundToInt()} %")
                KpiLine(NewsIcon.FACTORY, Pop.Industry, "Arbeitsplätze", "${m.jobs}")
                KpiLine(NewsIcon.HOUSE, Pop.Housing, "Einwohner", "${m.residents}")
                KpiLine(NewsIcon.CASH, Bp.Ok, "Steuern und Prämie", Texts.mio(m.taxMio + m.premiumMio))
                Why(
                    "Wärmepumpen und Wallboxen senken das CO₂ von Heizung und Verkehr und machen Bewohner zufriedener. " +
                        "Eigene Erzeugung schützt, wenn das Überlandnetz ausfällt.",
                    style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
                )
            }
        }
        TreeNode("Zuzug", Pic.HOUSE, "Was den Ort attraktiv macht", startOpen = false) {
            Card {
                Why(
                    "Neue Wohngebiete, Gewerbe und Industrie suchen sich Orte mit guten Bedingungen. Je besser die Werte, desto öfter kommen sie. " +
                        "Die Förderprogramme (Wohngebiete, Gewerbe) legen fest, wie viel Fläche du freigibst.",
                    style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
                )
                ScoreBar("Zuverlässige Versorgung", a.reliability, "Wenig Ausfälle: repariere und baue aus.")
                ScoreBar("Günstiger Strom", (a.price + a.commercePrice + a.industryPrice) / 3, "Günstige Verträge locken an: für Haushalte neue Bewohner, für Gewerbe und Industrie neue Betriebe.")
                ScoreBar("Grüner Strom", a.green, "Weniger CO₂ pro kWh: Wind und Solar statt Zukauf und Kohle.")
                ScoreBar("Netzreserve am Umspannwerk", a.capacity, "Freie Trafo-Kapazität für große Betriebe.")
                ScoreBar("Eigenversorgung", a.independence, "Eigene Erzeugung schützt vor Störungen von außen.")
                ScoreBar("Stimmung im Ort", a.mood, "Zufriedene Bewohner ziehen weitere an.")
                Box(Modifier.fillMaxWidth().height(1.dp).background(Bp.GridMajor))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf(
                        Triple(NewsIcon.HOUSE, Pop.Housing, a.housing),
                        Triple(NewsIcon.SHOP, Pop.Commerce, a.commerce),
                        Triple(NewsIcon.FACTORY, Pop.Industry, a.industry),
                    ).forEach { (icon, col, v) ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            GlyphIcon(icon, col, size = 18.dp)
                            Text("${v.roundToInt()}", style = MaterialTheme.typography.bodySmall, color = col, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        TreeNode("Meldungen", Pic.BELL, "Was zuletzt passiert ist", startOpen = false) {
            if (state.news.isEmpty()) {
                Text("Noch nichts passiert. Spiele einen Monat.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
            } else {
                state.news.takeLast(15).reversed().forEach { NewsRow(it) }
            }
        }
    }
}

/** Was eine Entwicklung heute schon bringt: CO₂, Prämie, Stimmung. */
private fun benefit(trend: Trend, state: GameState): String? {
    fun sum(t: Trend) = state.trendKw[t].orEmpty().values.sum()
    return when (trend) {
        Trend.PV -> "Dachstrom ersetzt Zukauf (spart Geld) und CO₂. Erhöht die Eigenversorgung (${(state.metrics.autarky * 100).roundToInt()} %), die bei Störungen im Überlandnetz schützt."
        Trend.WALLBOX -> {
            val t = sum(Trend.WALLBOX) * 0.15
            "Elektroautos statt Benzin: −${t.roundToInt()} t CO₂ pro Monat. Bewohner mit Wallbox sind zufriedener."
        }
        Trend.HEAT_PUMP -> {
            val t = sum(Trend.HEAT_PUMP) * 0.25
            "Wärmepumpe statt Öl/Gas: −${t.roundToInt()} t CO₂ pro Monat. Mehr Verbrauch bringt auch mehr Einnahmen."
        }
        Trend.HOUSING -> "Neue Einwohner zahlen Strom und Steuern. Sie kommen eher, wenn Strom sicher, billig und grün ist."
        Trend.COMMERCE -> "Betriebe bringen Arbeitsplätze und Steuern. Sie kommen, wenn das Umspannwerk Reserven hat."
        Trend.HOME_STORAGE -> "Weniger Spitzenlast heißt weniger Trafo-Ausbau. Auch Großbatterien und Saisonspeicher sind dann ${(GameEngine.storageSubsidy(state) * 100).roundToInt()} % günstiger. Saisonspeicher brauchen Wind- und Solar-Überschuss."
        Trend.SAVING -> null
    }
}

// ---- Bürger -----------------------------------------------------------------------------

@Composable
private fun ScoreBar(label: String, value: Double, hint: String) {
    val color = when {
        value >= 70 -> Bp.Ok
        value >= 40 -> Bp.Warn
        else -> Bp.Bad
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text("${value.roundToInt()}", style = MaterialTheme.typography.bodySmall, color = color, fontWeight = FontWeight.Bold)
        }
        LinearProgressIndicator(progress = { (value / 100.0).toFloat().coerceIn(0f, 1f) }, color = color, trackColor = Bp.Background, modifier = Modifier.fillMaxWidth().height(5.dp))
        Why(hint)
    }
}

@Composable
private fun KpiLine(icon: NewsIcon, tint: Color, label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlyphIcon(icon, tint, size = 18.dp)
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = tint)
    }
}

/** Kleine Unterreiter innerhalb eines Menüs. */
@Composable
fun SubTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, pics: List<Pic> = emptyList()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        // Schmaler als FilterChip, damit auch vier Reiter auf ein kleines Handy passen.
        labels.forEachIndexed { i, l ->
            val shape = RoundedCornerShape(8.dp)
            Box(
                Modifier.weight(l.length + 2f).heightIn(min = 40.dp).clip(shape).background(if (i == selected) Bp.SurfaceHigh else Color.Transparent)
                    .border(1.dp, if (i == selected) Bp.Accent else Bp.TextDim, shape).selectable(i == selected, role = Role.Tab) { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                Column(Modifier.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    pics.getOrNull(i)?.let { PicIcon(it, if (i == selected) Bp.Accent else Bp.TextDim, size = 20.dp) }
                    Text(l, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium, color = if (i == selected) Bp.Text else Bp.TextDim)
                }
            }
        }
    }
}

@Composable
fun TechMenu(
    state: GameState,
    onResearch: (Tech) -> RejectReason?,
    onAutomation: (repair: Boolean, reserveMio: Double) -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Why(
            "Neue Technik wirkt dauerhaft. Tippe ein Feld an, um mehr zu erfahren, und wische nach links für spätere Technik. Zwei Projekte können gleichzeitig laufen.",
            style = MaterialTheme.typography.bodySmall, color = Bp.TextDim,
        )
        val best = remember(state) { TechFit.best(state) }
        if (best.isNotEmpty()) {
            SectionTitle("Nilay empfiehlt")
            best.forEach { (t, m) -> TechTip(state, t, m, onResearch) }
        }
        SectionTitle("Forschung")
        TechTree(state, onResearch)
        SectionTitle("Automatik")
        Card {
            if (!state.has(Tech.SMART_METER)) {
                Text("Wird mit „Smart Meter und Leitsystem“ freigeschaltet.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
            } else {
                Why(
                    "Der Wartungsvertrag repariert Defektes am Monatsanfang, solange die Geldreserve bleibt. Für alte Kraftwerke legst du Regeln unter Bauen › Kraftwerke fest.",
                    style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(state.autoRepair, { onAutomation(!state.autoRepair, state.reserveMio) }, label = { Text("Wartungsvertrag") })
                }
                Text("Geldreserve in Mio. €", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.0, 2.0, 5.0, 10.0).forEach { r ->
                        FilterChip(state.reserveMio == r, { onAutomation(state.autoRepair, r) }, label = { Text("${r.toInt()}", maxLines = 1) })
                    }
                }
            }
        }
        SectionTitle("Energiewende (${state.lessons.size} von ${Lessons.all.size})")
        Card {
            if (state.lessons.isEmpty()) {
                Text("Kommt, sobald ein Problem auftritt.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
            }
            Lessons.all.filter { it.id in state.lessons }.forEach { l ->
                var open by remember(l.id) { mutableStateOf(false) }
                Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PicIcon(Pic.BOOK, Pop.Sun, size = 20.dp)
                    Text(l.title, style = MaterialTheme.typography.titleSmall, color = Pop.Sun)
                }
                if (open) Text(l.text, style = MaterialTheme.typography.bodySmall) else Why(l.text)
            }
        }
    }
}


/** Weltlage, Preise mit Trend gegenüber dem Vorjahr und laufende Ereignisse. */
@Composable
private fun MarketSection(state: GameState) {
    val h = state.market.history
    SectionTitle("Märkte und Weltlage")
    Card {
        Text(state.scenario.label, style = MaterialTheme.typography.titleSmall, color = Pop.Sun)
        Why(state.scenario.text, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
        val events = Economy.lasting(state)
        events.forEach { (e, left) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                GlyphIcon(e.icon, Pop.of(e.tone), size = 16.dp)
                Text("${e.label}, noch etwa $left Monate", style = MaterialTheme.typography.bodySmall, color = Pop.of(e.tone))
            }
        }
        val now = h.lastOrNull()
        if (now == null) {
            Text("Preise erscheinen nach dem ersten Monat.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        } else {
            val before = h.getOrNull(h.size - 13) ?: h.first()
            PriceRow(Pic.GRID, "Fernstrom", "${now.importEur} €/MWh", now, before) { it.importEur.toDouble() }
            PriceRow(Pic.FLAME, "Gasstrom", "${now.gasEur} €/MWh", now, before) { it.gasEur.toDouble() }
            PriceRow(Pic.LEAF, "CO₂", "${now.co2Eur} €/t", now, before) { it.co2Eur.toDouble() }
            PriceRow(Pic.HELMET, "Löhne", "${(now.wage * 100).roundToInt()}", now, before) { it.wage }
            Why(
                "Netzentgelt: ${Economy.gridFeeEur(state).roundToInt()} € pro kW und Jahr für deine höchste Spitze der letzten 12 Monate (${Texts.power(state.importPeaks.maxOrNull() ?: 0)}).",
                style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
            )
            if (h.size >= 2) {
                LineChart(
                    lines = listOf(
                        ChartLine(h.map { it.importEur.toFloat() }, Pop.Commerce),
                        ChartLine(h.map { it.gasEur.toFloat() }, Pop.Housing),
                        ChartLine(h.map { it.co2Eur.toFloat() }, Pop.Pink),
                    ),
                    yLabel = { "${it.roundToInt()} €" },
                    xLabel = { Texts.date(h[it].month) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Fernnetz", style = MaterialTheme.typography.labelSmall, color = Pop.Commerce)
                    Text("Gas", style = MaterialTheme.typography.labelSmall, color = Pop.Housing)
                    Text("CO₂", style = MaterialTheme.typography.labelSmall, color = Pop.Pink)
                }
            }
        }
    }
}

@Composable
private fun PriceRow(pic: Pic, label: String, value: String, now: PricePoint, before: PricePoint, of: (PricePoint) -> Double) {
    val change = if (of(before) == 0.0) 0 else ((of(now) / of(before) - 1) * 100).roundToInt()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PicIcon(pic, Bp.TextDim, size = 17.dp)
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodySmall)
        Text(
            when { change > 0 -> "+$change %"; change < 0 -> "−${-change} %"; else -> "±0 %" },
            style = MaterialTheme.typography.bodySmall, color = if (change > 5) Bp.Bad else if (change < -5) Bp.Ok else Bp.TextDim,
        )
    }
}
