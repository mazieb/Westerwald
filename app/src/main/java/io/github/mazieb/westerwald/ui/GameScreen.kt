package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import io.github.mazieb.westerwald.game.Tech
import io.github.mazieb.westerwald.game.Trend
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import io.github.mazieb.westerwald.game.Measure
import io.github.mazieb.westerwald.game.NewsIcon
import io.github.mazieb.westerwald.game.Society
import kotlinx.coroutines.delay
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.Advisor
import io.github.mazieb.westerwald.game.AdviceKind
import io.github.mazieb.westerwald.game.Advice
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.GameEvent
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Workdays
import io.github.mazieb.westerwald.game.LayerGrid
import io.github.mazieb.westerwald.game.MapData
import io.github.mazieb.westerwald.game.MapLayer
import io.github.mazieb.westerwald.game.MapLayers
import io.github.mazieb.westerwald.game.Placement
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.Voltage
import io.github.mazieb.westerwald.game.MonthReport
import io.github.mazieb.westerwald.game.Outcome
import io.github.mazieb.westerwald.game.PlantRule
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.Rules
import io.github.mazieb.westerwald.game.Savings
import io.github.mazieb.westerwald.game.SavingsPlan
import io.github.mazieb.westerwald.game.Scenario

@Composable
fun GameRoute(viewModel: GameViewModel, modifier: Modifier = Modifier) {
    GameScreen(
        state = viewModel.state,
        map = viewModel.level.map,
        report = viewModel.report,
        selection = viewModel.selection,
        onSelect = viewModel::select,
        onNextDay = viewModel::nextDay,
        onSkip = viewModel::skip,
        decide = viewModel::decide,
        onPlace = viewModel::place,
        onRestart = viewModel::restart,
        onNextRound = viewModel::nextRound,
        modifier = modifier,
        showIntro = viewModel.showIntro,
        onDismissIntro = viewModel::dismissIntro,
        history = viewModel.history,
        onPolicy = viewModel::setPolicy,
        onMeasure = viewModel::measure,
        onZone = viewModel::zone,
        onResearch = viewModel::research,
        onAutomation = viewModel::setAutomation,
        onRule = viewModel::setRule,
        onLoan = viewModel::takeLoan,
        contracts = ContractActions(viewModel::setFee, viewModel::setContract, viewModel::fairContracts),
        saves = GameMenuActions(viewModel.slots, viewModel::readSlots, viewModel::saveTo, viewModel::loadFrom),
    )
}

@Composable
fun GameScreen(
    state: GameState,
    map: MapData,
    report: MonthReport?,
    selection: Selection?,
    onSelect: (Selection?) -> Unit,
    onPlace: (BuildOrder) -> RejectReason?,
    onRestart: (Scenario) -> Unit,
    modifier: Modifier = Modifier,
    onNextRound: () -> Unit = { onRestart(Scenario.STEADY) },
    focus: MapFocus? = null,
    showIntro: Boolean = false,
    onDismissIntro: () -> Unit = {},
    history: List<MonthReport> = emptyList(),
    onPolicy: (Trend, Int) -> Unit = { _, _ -> },
    onMeasure: (Measure) -> RejectReason? = { null },
    onZone: (Boolean) -> Unit = {},
    onResearch: (Tech) -> RejectReason? = { null },
    onAutomation: (Boolean, Double) -> Unit = { _, _ -> },
    onRule: (Int, PlantRule) -> Unit = { _, _ -> },
    onLoan: () -> Unit = {},
    onNextDay: () -> Unit = {},
    onSkip: () -> Unit = {},
    decide: Decide = {},
    contracts: ContractActions = ContractActions(),
    saves: GameMenuActions = GameMenuActions(),
    initialMenu: Menu? = null,
    initialSub: Int = 0,
    initialLayer: MapLayer? = null,
    initialExplain: Boolean = false,
) {
    var landscape by rememberSaveable { mutableStateOf(true) }
    val world = landscape && map.terrain != null
    var request by remember { mutableStateOf<BuildRequest?>(null) }
    var menu by remember { mutableStateOf(initialMenu) }
    var sub by remember { mutableIntStateOf(initialSub) }
    var layer by remember { mutableStateOf(initialLayer) }
    val layerGrid = remember(state, map, layer) { layer?.let { MapLayers.grid(state, map, it) } }
    var gameMenu by remember { mutableStateOf(false) }
    var explain by rememberSaveable { mutableStateOf(initialExplain) }
    // Der Sparplan rechnet das Netz viele Male durch, deshalb im Hintergrund und nur, wenn sich etwas Wichtiges ändert.
    val dispatcher = LocalPaintDispatcher.current
    val plan by produceState<SavingsPlan?>(null, state.month, state.plants, state.projects, state.budgetMio.toInt(), state.stations) {
        value = withContext(dispatcher) { Savings.plan(state) }
    }
    var jump by remember { mutableStateOf<MapFocus?>(null) }
    var jumpCount by remember { mutableIntStateOf(0) }
    val selectedStation = (selection as? Selection.OfStation)?.let { state.station(it.id) }
    var dismissedToast by remember { mutableIntStateOf(-1) }
    val toastMonth = report?.month ?: -1
    // Wer eine Meldung aufklappt, will sie in Ruhe lesen.
    var heldToast by remember { mutableIntStateOf(-2) }
    LaunchedEffect(toastMonth, heldToast) {
        if (heldToast == toastMonth) return@LaunchedEffect
        delay(9000)
        dismissedToast = toastMonth
    }
    val confettiKey = if (report != null && report.news.any { it.big }) report.month + 1 else 0

    /** Wählt etwas aus, schließt das Menü und zeigt die Stelle auf der Karte. */
    fun showOnMap(sel: Selection) {
        onSelect(sel)
        menu = null
        when (sel) {
            is Selection.OfStation -> state.station(sel.id)?.let { jump = MapFocus(it.x, it.y, 4f, ++jumpCount) }
            is Selection.OfSettlement -> state.settlements.firstOrNull { it.id == sel.id }?.let { jump = MapFocus(it.x, it.y, 5f, ++jumpCount) }
            is Selection.OfLine -> state.lines.firstOrNull { it.id == sel.id }?.let { l ->
                val n = l.path.size / 2
                jump = MapFocus(l.path[(n / 2) * 2], l.path[(n / 2) * 2 + 1], 12f, ++jumpCount)
            }
        }
    }

    // Die Zurück-Taste schließt erst das Menü, dann die Auswahl, und erst danach die App.
    BackHandler(enabled = gameMenu || menu != null || selection != null) {
        if (gameMenu) gameMenu = false else if (menu != null) menu = null else onSelect(null)
    }

    fun visit(who: Person) {
        sub = 0
        menu = when (who) {
            Person.GRETA -> Menu.NETWORK
            Person.BRUNO -> Menu.BUILD
            Person.KLARA -> Menu.COSTS
            Person.NILAY -> Menu.TECH
            Person.OTTO -> Menu.POLITICS
        }
    }

    /** Führt dorthin, wo sich der Hinweis lösen lässt. */
    fun follow(a: Advice) {
        val target = a.stationId?.let { Selection.OfStation(it) } ?: a.lineId?.let { Selection.OfLine(it) }
        when {
            a.bottlenecks -> visit(Person.GRETA)
            a.savings -> { sub = 3; menu = Menu.COSTS }
            a.kind == AdviceKind.FEE || a.kind == AdviceKind.MONEY -> { sub = 1; menu = Menu.COSTS }
            a.kind == AdviceKind.AGING || target == null -> visit(speaker(a.kind))
            else -> showOnMap(target)
        }
    }

    CompositionLocalProvider(LocalExplain provides Explain(explain) { explain = !explain }) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        // Ab Android 15 zeichnet die App unter Statusleiste und Navigationsleiste: Rand freihalten.
        Column(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
            StatusBar(state) { gameMenu = true }
            MenuBar(menu) { if (it != menu) sub = 0; menu = it }
            Box(modifier = Modifier.weight(1f)) {
                // Hinter einem offenen Menü ist die Karte verdeckt: Bildschirmleser sollen sie dann auch nicht vorlesen.
                Column(Modifier.fillMaxSize().then(if (menu != null) Modifier.clearAndSetSemantics {} else Modifier)) {
                    Box(modifier = Modifier.weight(1f)) {
                        MapView(state, map, report, selection, onSelect, focus = focus, jumpTo = jump, animate = menu == null, layer = layerGrid, landscape = world)
                        Column(
                            Modifier.align(Alignment.BottomStart).padding(start = 8.dp, end = 8.dp, bottom = 30.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (map.terrain != null) MapButton(if (world) Pic.SCHEMATIC else Pic.HILLS, if (world) "Zum Schaltplan" else "Zur Landschaft") { landscape = !landscape }
                            LayerPicker(layerGrid) { layer = it }
                            MapLegend(state)
                        }
                        if (menu == null && report != null && dismissedToast != report.month) {
                            NewsToasts(report.news, report.month, onDismiss = { dismissedToast = report.month }, onHold = { heldToast = report.month }, modifier = Modifier.align(Alignment.TopCenter))
                        }
                        Confetti(confettiKey)
                    }
                    InfoPanel(
                        state = state,
                        report = report,
                        selection = selection,
                        onBuildPlant = { selectedStation?.let { if (it.kind == StationKind.INFEED) { sub = 1; menu = Menu.BUILD } else request = BuildRequest(DialogKind.PLANT, it.id) } },
                        onBuildLine = { selectedStation?.let { request = BuildRequest(DialogKind.LINE, it.id) } },
                        onUpgrade = { selectedStation?.let { request = BuildRequest(DialogKind.UPGRADE, it.id) } },
                        onPlace = onPlace,
                        plan = plan,
                        onAdvice = ::follow,
                        onVisit = ::visit,
                    )
                }
                if (menu != null) {
                    Surface(Modifier.fillMaxSize(), color = Bp.Background) {
                        Column(Modifier.fillMaxSize()) {
                        menu?.let { PageGuide(it, sub, state, report) }
                        Box(Modifier.weight(1f)) { when (menu) {
                            Menu.BUILD -> BuildMenu(state, report, onRequest = { request = it }, onPlace = onPlace, onRule = onRule, sub = sub, onSub = { sub = it })
                            Menu.NETWORK -> Column(Modifier.fillMaxSize()) {
                                SubTabs(listOf("Engpässe", "Analyse", "Zustand"), sub, { sub = it }, listOf(Pic.WARN, Pic.CHART, Pic.CHECK))
                                Box(Modifier.weight(1f)) {
                                    if (sub == 0) BottleneckMenu(state, report, onPlace, onShow = ::showOnMap)
                                    else if (sub == 1) AnalysisMenu(state)
                                    else NetworkMenu(
                                        state, report,
                                        onSelectStation = { showOnMap(Selection.OfStation(it)) },
                                        onSelectLine = { showOnMap(Selection.OfLine(it)) },
                                    )
                                }
                            }
                            Menu.COSTS -> CostMenu(state, report, history, contracts, onLoan, sub, { sub = it }, plan, onRequest = { request = it }, onPlace = onPlace)
                            Menu.POLITICS -> PoliticsMenu(state, onPolicy, onZone, onMeasure)
                            Menu.TECH -> TechMenu(state, onResearch, onAutomation)
                            Menu.OPS -> OpsMenu(state, sub, { sub = it }, decide, onPlace)
                            null -> Unit
                        } }
                        }
                    }
                }
            }
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                DayBar(
                    state, menu == Menu.OPS,
                    onOpen = { tab -> if (tab < 0 && menu == Menu.OPS) menu = null else { sub = max(0, tab); menu = Menu.OPS } },
                    onNextDay = onNextDay, onSkip = onSkip,
                )
            }
        }
        if (gameMenu) Surface(Modifier.fillMaxSize(), color = Bp.Background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                GameMenu(saves, state.scenario, onNew = { gameMenu = false; menu = null; onRestart(it) }, onClose = { gameMenu = false })
            }
        }
    }

    request?.let { r ->
        val st = state.station(r.stationId)
        if (st == null) {
            request = null
        } else {
            val confirm: (BuildOrder) -> Unit = { order ->
                onPlace(order)
                request = null
            }
            when (r.kind) {
                DialogKind.PLANT -> BuildPlantDialog(state, st, onDismiss = { request = null }, onConfirm = confirm, initialType = r.plantType, initialKw = r.kw, region = r.region)
                DialogKind.LINE -> BuildLineDialog(state, st, onDismiss = { request = null }, onConfirm = confirm)
                DialogKind.UPGRADE -> UpgradeTransformerDialog(state, st, onDismiss = { request = null }, onConfirm = confirm)
            }
        }
    }

    if (showIntro && state.outcome == Outcome.RUNNING) {
        AlertDialog(
            onDismissRequest = onDismissIntro,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Texts.INTRO_TITLE, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    HelpToggle()
                }
            },
            text = { Welcome(state) },
            confirmButton = { TextButton(onClick = onDismissIntro) { Text("Los geht's") } },
        )
    }

    if (state.outcome != Outcome.RUNNING && !gameMenu) {
        AlertDialog(
            onDismissRequest = {},
            icon = { Face(Person.OTTO, if (state.outcome == Outcome.REELECTED) Mood.HAPPY else Mood.ALARMED, size = 96.dp) },
            title = { Text(Texts.outcomeTitle(state.outcome)) },
            text = { Text(Texts.outcomeText(state.outcome)) },
            confirmButton = {
                if (state.outcome == Outcome.REELECTED) TextButton(onClick = onNextRound) { Text("Nächste Runde") }
                else TextButton(onClick = { onRestart(state.scenario) }) { Text("Neu starten") }
            },
            dismissButton = { TextButton(onClick = { gameMenu = true }) { Text("Spielmenü") } },
        )
    }
    }
}

/** Quadratischer Knopf auf der Karte. */
@Composable
private fun MapButton(pic: Pic, label: String, tint: Color = Bp.TextDim, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Bp.Surface.copy(alpha = 0.88f)).clickable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { PicIcon(pic, tint, size = 22.dp) }
}

/** Begrüßung: Das Team stellt sich vor. Die ganze Anleitung steht hinter dem Fragezeichen. */
@Composable
private fun Welcome(state: GameState) {
    val goal = Rules.REELECTION_TRUST.roundToInt()
    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Face(Person.OTTO, Mood.HAPPY, size = 72.dp)
            Bubble(Person.OTTO, Say("Halte ${state.termMonths} Monate den Strom am Laufen! Mit $goal Punkten Vertrauen werden wir wiedergewählt."), Modifier.weight(1f))
        }
        (Person.entries - Person.OTTO).forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Face(p, Mood.HAPPY, size = 48.dp)
                Column {
                    NameAndRole(p, Bp.Text, MaterialTheme.typography.titleSmall)
                    Text(p.job, style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { PicIcon(Pic.HELP, Bp.Accent, size = 24.dp) }
            Text("zeigt überall Erklärungen", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        }
        Why(Texts.intro(state.termMonths, goal), style = MaterialTheme.typography.bodySmall, color = Bp.Text)
    }
}

@Composable
private fun StatusBar(state: GameState, onMenu: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val color = if (state.budgetMio < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                PicIcon(Pic.COIN, if (state.budgetMio < 0) color else Pop.Sun, size = 24.dp, label = "Kontostand")
                Text(
                    Texts.mio(state.budgetMio), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                val left = (state.termMonths - state.month).coerceAtLeast(0)
                PicIcon(Pic.HOURGLASS, Bp.TextDim, size = 18.dp, label = "Monate bis zur Wahl")
                Text("$left", style = MaterialTheme.typography.bodyMedium, color = Bp.TextDim, modifier = Modifier.padding(start = 4.dp))
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onMenu).semantics { contentDescription = "Spielmenü" }, contentAlignment = Alignment.Center) {
                    PicIcon(Pic.MENU, Bp.Accent, size = 24.dp)
                }
            }
            Row(Modifier.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Face(Person.OTTO, mayorMood(state), size = 40.dp, ring = trustColor(state.mayorTrust))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        (if (state.round > 1) "Runde ${state.round} · " else "") + "${Texts.date(state.month)} · ${Workdays.label(state.ops.day)}",
                        style = MaterialTheme.typography.bodySmall, color = Bp.TextDim, maxLines = 1,
                    )
                    TrustBar(state)
                }
            }
            KpiChips(state)
        }
    }
}

/** Vertrauen des Bürgermeisters mit einer Marke bei der Wiederwahl. */
@Composable
private fun TrustBar(state: GameState) {
    val goal = (Rules.REELECTION_TRUST / 100).toFloat()
    val color = trustColor(state.mayorTrust)
    Row(Modifier.fillMaxWidth().semantics { contentDescription = "Vertrauen" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.weight(1f).height(12.dp)) {
            val h = 6.dp.toPx()
            val y = (size.height - h) / 2
            val r = CornerRadius(h / 2)
            drawRoundRect(Bp.Background, Offset(0f, y), Size(size.width, h), r)
            drawRoundRect(color, Offset(0f, y), Size(size.width * (state.mayorTrust / 100).toFloat().coerceIn(0.02f, 1f), h), r)
            drawLine(Bp.Text, Offset(size.width * goal, 0f), Offset(size.width * goal, size.height), 2.dp.toPx())
        }
        Text("${state.mayorTrust.roundToInt()}", style = MaterialTheme.typography.bodyMedium, color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun KpiChips(state: GameState) {
    val m = state.metrics
    val co2 = m.co2ReductionPct.roundToInt()
    val angry = Society.angryTotal(state)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, end = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Kpi(NewsIcon.LEAF, if (co2 >= 0) Pop.Green else Bp.Bad, (if (co2 > 0) "−" else if (co2 < 0) "+" else "") + "${kotlin.math.abs(co2)} %", "CO₂ gegenüber Spielbeginn")
        Kpi(NewsIcon.BOLT, Pop.Sun, "${(m.autarky * 100).roundToInt()} %", "Eigenversorgung")
        Kpi(NewsIcon.FACTORY, Pop.Industry, "${m.jobs}", "Arbeitsplätze")
        Kpi(NewsIcon.ANGRY, if (angry == 0) Bp.TextDim else if (angry <= 4) Bp.Warn else Pop.Angry, "$angry", "Wutbürger")
    }
}

@Composable
private fun Kpi(icon: NewsIcon, tint: Color, text: String, label: String) {
    Row(Modifier.semantics(mergeDescendants = true) { contentDescription = label }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        GlyphIcon(icon, tint, size = 17.dp)
        Text(text, style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1)
    }
}

private fun trustColor(trust: Double): Color = when {
    trust >= Rules.REELECTION_TRUST -> Bp.Ok
    trust >= Rules.REELECTION_TRUST - 15 -> Bp.Warn
    else -> Bp.Bad
}

@Composable
private fun InfoPanel(
    state: GameState,
    report: MonthReport?,
    selection: Selection?,
    onBuildPlant: () -> Unit,
    onBuildLine: () -> Unit,
    onUpgrade: () -> Unit,
    onPlace: (BuildOrder) -> RejectReason?,
    plan: SavingsPlan?,
    onAdvice: (Advice) -> Unit,
    onVisit: (Person) -> Unit,
) {
    val advice = remember(state, report, plan) { Advisor.advise(state, report, max = 99, plan = plan) }
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 250.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AdvisorTeam(state, report, advice, onAdvice, onVisit)
            SelectionInfo(state, report, selection, onBuildPlant, onBuildLine, onUpgrade, onPlace)
            if (report != null) MonthSummary(state, report)
        }
    }
}

/** Auswahl der Kartenebene. Ist eine aktiv, zeigt der Knopf ihre Farbskala. */
@Composable
private fun LayerPicker(grid: LayerGrid?, onPick: (MapLayer?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    if (grid == null && !open) return MapButton(Pic.LAYERS, "Ebenen") { open = true }
    Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f), shape = RoundedCornerShape(6.dp)) {
        if (open) Column(Modifier.padding(vertical = 4.dp)) {
            // Zwei Spalten, damit die Auswahl auch auf eine niedrige Karte passt.
            (listOf<MapLayer?>(null) + MapLayer.entries).chunked(2).forEach { pair ->
                Row {
                    pair.forEach { l ->
                        Text(
                            l?.label ?: "Keine Ebene",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (l == grid?.layer) Bp.Accent else Bp.Text,
                            modifier = Modifier.width(150.dp).clickable { onPick(l); open = false }.padding(horizontal = 12.dp, vertical = 11.dp),
                        )
                    }
                }
            }
        } else Column(Modifier.clickable { open = true }.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (grid != null) {
                val l = grid.layer
                val total = if (l == MapLayer.ENERGY) Texts.energy(grid.total * 1000) + " im Jahr" else Texts.power(grid.total.roundToInt())
                Text("${l.label}: $total", style = MaterialTheme.typography.labelSmall, color = Bp.Text)
                if (grid.cells.isEmpty()) Text("noch nichts installiert", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                else {
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        l.limits.forEachIndexed { i, from ->
                            Column(Modifier.size(width = 34.dp, height = 24.dp)) {
                                Box(Modifier.fillMaxWidth().height(8.dp).background(layerColor(l, i)))
                                Text(if (i == 4) "${from.roundToInt()}+" else "${from.roundToInt()}", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim, maxLines = 1)
                            }
                        }
                    }
                    Text(l.unit, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MapLegend(state: GameState, modifier: Modifier = Modifier) {
    // Eingeklappt nur ein kleiner Knopf, damit die Karte frei bleibt.
    var open by remember { mutableStateOf(false) }
    if (!open) return MapButton(Pic.LEGEND, "Legende") { open = true }
    Surface(
        modifier = modifier.clickable { open = false },
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(6.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            PicIcon(Pic.CROSS, Bp.Accent, Modifier.padding(vertical = 4.dp), size = 16.dp, label = "Legende schließen")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendItem(Bp.Hv, Voltage.HV.label, line = true)
                LegendItem(Bp.Mv, Voltage.MV.label, line = true)
                LegendItem(Bp.Lv, Voltage.LV.label, line = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendItem(utilizationColor(0.0), "frei", line = true)
                LegendItem(utilizationColor(0.8), "knapp", line = true)
                LegendItem(utilizationColor(1.0), "voll", line = true)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                PlantType.entries.filter { GameEngine.unlocked(state, it) }.forEach { t ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        PicIcon(Pic.of(t), plantColor(t), size = 14.dp)
                        Text(shortName(t), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendItem(Pop.Housing, "Wohnen")
                LegendItem(Pop.Commerce, "Gewerbe")
                LegendItem(Pop.Industry, "Industrie")
            }
        }
    }
}

private fun shortName(type: PlantType): String = when (type) {
    PlantType.COAL -> "Kohle"
    PlantType.GAS -> "Gas"
    PlantType.WIND -> "Wind"
    PlantType.OFFSHORE -> "Offshore"
    PlantType.SOLAR -> "Solar"
    PlantType.BATTERY -> "Akku"
    PlantType.SEASONAL -> "H₂-Speicher"
    PlantType.PUMPED -> "Pumpspeicher"
    PlantType.FLOW -> "Redox-Flow"
    PlantType.LIQUID_AIR -> "Flüssigluft"
    PlantType.CARNOT -> "Carnot"
    PlantType.HYDRO -> "Wasser"
    PlantType.BIOGAS -> "Biogas"
    PlantType.GEOTHERMAL -> "Erdwärme"
    PlantType.SMR -> "Kernkraft"
    PlantType.FUSION -> "Fusion"
}

@Composable
private fun LegendItem(color: Color, label: String, line: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier
                .size(width = if (line) 14.dp else 8.dp, height = if (line) 3.dp else 8.dp)
                .background(color),
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelectionInfo(
    state: GameState,
    report: MonthReport?,
    selection: Selection?,
    onBuildPlant: () -> Unit,
    onBuildLine: () -> Unit,
    onUpgrade: () -> Unit,
    onPlace: (BuildOrder) -> RejectReason?,
) {
    when (selection) {
        is Selection.OfStation -> {
            val st = state.station(selection.id) ?: return
            val sr = report?.stations?.firstOrNull { it.stationId == st.id }
            val trafoUtil = report?.transformerUtilization?.get(st.id)
            val voltages = when (st.kind) {
                StationKind.INFEED -> Voltage.HV.label
                StationKind.SUBSTATION -> "${Voltage.HV.label} / ${Voltage.MV.label}"
                StationKind.SECONDARY -> "${Voltage.MV.label} / ${Voltage.LV.label}"
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PicIcon(if (st.kind == StationKind.INFEED) Pic.GRID else Pic.SCHEMATIC, if (st.outageMonthsLeft > 0) Bp.Bad else Bp.Accent, size = 20.dp)
                Text(st.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (trafoUtil != null) Text(Texts.percent(trafoUtil), style = MaterialTheme.typography.titleSmall, color = healthOf(trafoUtil, st.outageMonthsLeft > 0).color)
            }
            Why("${st.kind.label} $voltages")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Fact(Pic.SCHEMATIC, Texts.power(st.transformerKw), "Trafo")
                if (st.kind == StationKind.SECONDARY) {
                    fun kw(t: Trend) = Texts.power((state.trendKw[t]?.get(st.id) ?: 0.0).roundToInt())
                    val mood = (state.mood[st.id] ?: 0.0).roundToInt()
                    Fact(Pic.PEOPLE, "${(state.residents[st.id] ?: 0.0).roundToInt()}", "Einwohner")
                    Fact(Pic.MEGAPHONE, "$mood", "Stimmung", color = if (mood >= 60) Bp.Ok else if (mood >= 40) Bp.Warn else Bp.Bad)
                    if (sr != null) Fact(Pic.BOLT, "${Texts.power(sr.servedKw)} / ${Texts.power(sr.demandKw)}", "Geliefert und gebraucht", color = if (sr.servedKw < sr.demandKw) Bp.Bad else Bp.Text)
                    listOf(Trend.PV, Trend.HEAT_PUMP, Trend.WALLBOX, Trend.HOME_STORAGE).forEach { Fact(Pic.of(it), kw(it), it.label) }
                }
            }
            if (st.estimated) Text("Lage und Daten geschätzt", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
            if (st.outageMonthsLeft > 0) {
                RepairButton(state, BuildOrder.RepairStation(st.id), "Trafo reparieren", onPlace)
            }
            state.plants.filter { it.stationId == st.id && it.needsRepair }.forEach { p ->
                RepairButton(state, BuildOrder.RepairPlant(p.id), "${p.type.label} reparieren", onPlace)
            }
            val plants = state.plants.filter { it.stationId == st.id }
            if (plants.isNotEmpty()) {
                plants.forEach { p ->
                    PlantName(p, if (st.kind == StationKind.INFEED) " ${Texts.at(state, p)}" else "")
                    PlantUsage(state, report, p)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val canPlant = PlantType.entries.any { Placement.plantRange(it, st.kind) != null }
                if (canPlant) OutlinedButton(onClick = onBuildPlant, contentPadding = PaddingValues(horizontal = 12.dp)) {
                    PicIcon(Pic.PLANT, Bp.Accent, Modifier.padding(end = 6.dp), size = 18.dp); Text(if (st.kind == StationKind.INFEED) "Fern" else "Werk", maxLines = 1, softWrap = false)
                }
                if (st.kind != StationKind.INFEED) OutlinedButton(onClick = onBuildLine, contentPadding = PaddingValues(horizontal = 12.dp)) { PicIcon(Pic.GRID, Bp.Accent, Modifier.padding(end = 6.dp), size = 18.dp); Text("Leitung", maxLines = 1, softWrap = false) }
                OutlinedButton(onClick = onUpgrade, contentPadding = PaddingValues(horizontal = 12.dp)) { PicIcon(Pic.SCHEMATIC, Bp.Accent, Modifier.padding(end = 6.dp), size = 18.dp); Text("Trafo", maxLines = 1, softWrap = false) }
            }
        }
        is Selection.OfSettlement -> {
            val se = state.settlements.firstOrNull { it.id == selection.id } ?: return
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlyphIcon(Pop.glyph(se.kind), Pop.of(se.kind), size = 22.dp)
                Text(se.name, style = MaterialTheme.typography.titleMedium)
            }
            Why("${se.kind.label} seit ${Texts.date(se.monthBuilt)}")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Fact(Pic.BOLT, Texts.power(se.loadKw.roundToInt()), "Last")
                if (se.jobs > 0) Fact(Pic.PLANT, "${se.jobs}", "Arbeitsplätze")
                if (se.residents > 0) Fact(Pic.PEOPLE, "${se.residents}", "Einwohner")
            }
            Why(
                "Angeschlossen an ${state.station(se.stationId)?.name ?: se.stationId}. Angesiedelt, ${se.reason}.",
                style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
            )
        }
        is Selection.OfLine -> {
            val line = state.lines.firstOrNull { it.id == selection.id } ?: return
            val from = state.station(line.from)?.name ?: line.from
            val to = state.station(line.to)?.name ?: line.to
            val util = report?.lineUtilization?.get(line.id)
            Text("Leitung $from – $to", style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Fact(Pic.GRID, line.voltage.label, "Spannung")
                Fact(Pic.BOLT, Texts.power(line.capacityKw), "Leistung")
                Fact(Pic.PIN, Texts.distance(line.lengthM), "Länge")
                if (util != null) Fact(Pic.CHART, Texts.percent(util), "Auslastung", color = healthOf(util, line.outageMonthsLeft > 0).color)
            }
            if (line.outageMonthsLeft > 0) RepairButton(state, BuildOrder.RepairLine(line.id), "Leitung reparieren", onPlace)
            else LineUpgradeButtons(state, line, onPlace)
        }
        null -> Why(
            "Tippe auf eine Station, Leitung oder Ansiedlung. Zoome mit zwei Fingern: weit weg siehst du das 110-kV-Netz, nah dran Straßen und Häuser.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun RepairButton(state: GameState, order: BuildOrder, label: String, onPlace: (BuildOrder) -> RejectReason?) {
    val cost = GameEngine.orderCost(state, order) ?: return
    val running = GameEngine.isBeingRepaired(state, order)
    val affordable = GameEngine.canPayRepair(state, cost)
    Button(
        onClick = { onPlace(order) },
        enabled = !running && affordable,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = Bp.Warn, contentColor = Color(0xFF1A1200)),
    ) {
        PicIcon(Pic.WRENCH, Color(0xFF1A1200), Modifier.padding(end = 8.dp), size = 18.dp)
        Text(
            when {
                running -> "$label: wird repariert …"
                !affordable -> "$label (${Texts.mio(cost)}): Geld fehlt"
                else -> "$label (${Texts.mio(cost)}, 1 Monat)"
            },
            maxLines = 2,
        )
    }
}

@Composable
private fun MonthSummary(state: GameState, report: MonthReport) {
    val net = report.netMio
    Why("Letzter Monat")
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Fact(Pic.COIN, (if (net > 0) "+" else "") + Texts.money(net), "Ergebnis im letzten Monat", color = if (net < 0) Bp.Bad else Bp.Ok)
        Fact(Pic.BOLT, "${Texts.power(report.servedKw)} / ${Texts.power(report.demandKw)}", "Geliefert und gebraucht", color = if (report.servedKw < report.demandKw) Bp.Bad else Bp.Text)
        Fact(Pic.GRID, Texts.power(report.importKw), "Zukauf aus dem Überlandnetz")
    }
    // Ausfälle und Engpässe melden schon die Berater.
    val events = report.events.filter { it is GameEvent.ProjectFinished || it is GameEvent.FeeProtest || it is GameEvent.PollutionProtest || it is GameEvent.MayorWarning }.sortedBy { priority(it) }
    events.take(2).forEach {
        val (pic, tint) = when (it) {
            is GameEvent.ProjectFinished -> Pic.CHECK to Bp.Ok
            else -> Pic.MEGAPHONE to Bp.Warn
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PicIcon(pic, tint, size = 15.dp)
            Text(Texts.describe(it, state), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (events.size > 2) Why("… und ${events.size - 2} weitere")
}

private fun priority(e: GameEvent): Int = when (e) {
    GameEvent.MayorWarning -> 0
    is GameEvent.Blackout -> 1
    is GameEvent.PlantFailed, is GameEvent.LineFailed, is GameEvent.TransformerFailed -> 2
    is GameEvent.FeeProtest, is GameEvent.PollutionProtest -> 3
    is GameEvent.CongestedLine, is GameEvent.CongestedTransformer -> 4
    is GameEvent.ProjectFinished -> 5
}
