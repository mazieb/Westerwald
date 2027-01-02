package io.github.mazieb.westerwald.game

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.serialization.Serializable

/** Was ein Trupp heute macht. */
enum class TeamTask(val label: String, val text: String, val strain: Double) {
    STANDBY("Bereitschaft", "Behebt jede zweite Störung noch am selben Tag.", 3.0),
    GRID("Netz warten", "Senkt den Verschleiß von Leitungen und Trafos.", 9.0),
    PLANTS("Kraftwerke warten", "Senkt den Verschleiß der Kraftwerke und Speicher.", 9.0),
    PROJECT("Baustelle", "Repariert Defektes in rund 3 Tagen oder beschleunigt einen Bau.", 11.0),
    TRAINING("Schulung", "Der Trupp wird auf Dauer schneller.", 2.0),
    REST("Frei", "Der Trupp erholt sich.", -30.0),
}

@Serializable
data class Team(
    val id: Int, val name: String,
    /** 1 ist ein eingespielter Trupp. */
    val skill: Double = 1.0,
    /** 0 ausgeruht bis 100 erschöpft. */
    val fatigue: Double = 10.0,
    val sickDays: Int = 0,
    val task: TeamTask = TeamTask.STANDBY,
    val projectId: Int? = null,
) {
    val works: Boolean get() = sickDays == 0 && task != TeamTask.REST
    val power: Double get() = if (!works) 0.0 else skill * if (fatigue > Workdays.TIRED) 0.5 else 1.0
}

/** Vorgabe für den Handel: So viel vom erwarteten Bedarf wird schon in der Vorwoche zum festen Preis gekauft. */
enum class TradePlan(val label: String, val share: Double, val short: String, val text: String) {
    SAFE("Absichern", 0.8, "Viel zum festen Preis, kaum Überraschungen.", "80 % des Bedarfs werden eine Woche vorher gekauft, 3 % über dem üblichen Preis. Dunkelflauten und teure Tage treffen dich kaum."),
    MIXED("Gemischt", 0.4, "Etwas Sicherheit, etwas Tagespreis.", "40 % des Bedarfs werden eine Woche vorher gekauft, der Rest Tag für Tag."),
    SPOT("Tagesmarkt", 0.0, "Billig bei Wind und Sonne, teuer bei Flaute.", "Alles wird erst am Vortag gekauft. Das ist oft günstig, aber teure Tage zahlst du voll."),
}

/** Vorgabe für die Trupps: Worum sie sich zuerst kümmern. Reparaturen gehen immer vor. */
enum class CrewFocus(val label: String, val short: String, val text: String) {
    CARE("Vorsorge", "Warten das Netz, damit wenig ausfällt.", "Zwei von drei Trupps warten Netz und Kraftwerke, einer steht bereit. Das senkt den Verschleiß."),
    HELP("Bereitschaft", "Beheben Störungen sofort.", "Zwei von drei Trupps stehen bereit und beheben viele Störungen noch am selben Tag, einer wartet."),
    BUILD("Bauen", "Machen Baustellen schneller fertig.", "Zwei von drei Trupps helfen auf Baustellen, einer wartet. Ohne Baustelle arbeiten sie wie bei Vorsorge."),
}

enum class CrewSize(val label: String, val extra: Int) { SMALL("Klein", -1), NORMAL("Normal", 0), LARGE("Groß", 2) }

enum class StorageMode(val label: String, val text: String) {
    CYCLE("Auto", "Kauft mittags billig und verkauft abends teuer. Der Füllstand bleibt gleich."),
    CHARGE("Laden", "Nimmt den ganzen Tag Strom auf."),
    HOLD("Halten", "Hebt den Vorrat auf."),
    DISCHARGE("Entladen", "Gibt den Vorrat ab."),
}

/** Vorab gekaufter Strom für alle Tage einer Woche. */
@Serializable
data class Block(val week: Int, val kw: Double, val eur: Int)

@Serializable
data class DayNote(val text: String, val warn: Boolean = false)

/** Was am letzten Tag wirklich passiert ist. */
@Serializable
data class DayResult(
    val day: Int, val priceEur: Int, val loadKw: Double, val renewKw: Double,
    /** Fehlte Strom gegenüber dem Plan (positiv) oder war zu viel da? */
    val imbalanceKw: Double,
    val tradeMio: Double, val fuelMio: Double, val storageMio: Double, val staffMio: Double,
    /** Davon Aufpreis für ungeplante Mengen. */
    val balancingMio: Double,
    val shortKw: Double = 0.0,
    val notes: List<DayNote> = emptyList(),
)

/** Tagesgeschäft: Handel, Fahrplan, Speicher und Personal. */
@Serializable
data class Ops(
    /** Nächster Arbeitstag im Monat, 0 bis 19. */
    val day: Int = 0,
    val seed: Long = 0,
    // Vorgaben, nach denen der Betrieb von allein läuft
    val trade: TradePlan = TradePlan.MIXED,
    val focus: CrewFocus = CrewFocus.CARE,
    val crew: CrewSize = CrewSize.NORMAL,
    /** Defektes wird sofort repariert, solange Geld da ist. */
    val repair: Boolean = true,
    /** Kauf (positiv) oder Verkauf (negativ) für den nächsten Tag in kW. */
    val dayAheadKw: Double = 0.0,
    val blocks: List<Block> = emptyList(),
    /** Eingriffe in den Fahrplan: 0, 0,5 oder 1. Ohne Eintrag läuft das Kraftwerk von allein. */
    val levels: Map<Int, Double> = emptyMap(),
    val running: Set<Int> = emptySet(),
    val modes: Map<Int, StorageMode> = emptyMap(),
    val storedMwh: Map<Int, Double> = emptyMap(),
    val teams: List<Team> = listOf(
        Team(1, "Trupp Ahorn", task = TeamTask.GRID), Team(2, "Trupp Buche", task = TeamTask.PLANTS), Team(3, "Trupp Kiefer"),
    ),
    val nextTeam: Int = 4,
    /** Geleistete Truppen-Tage je Bauprojekt. */
    val work: Map<Int, Double> = emptyMap(),
    /** Verschleiß 0 bis 100. Bei 50 gilt das übliche Ausfallrisiko. */
    val gridWear: Double = 45.0, val plantWear: Double = 45.0,
    val last: DayResult? = null,
    // Summen des laufenden Monats
    val doneDays: Int = 0,
    val tradeMio: Double = 0.0, val fuelMio: Double = 0.0, val staffMio: Double = 0.0,
    val shortMwh: Double = 0.0, val loadMwh: Double = 0.0,
    val runKw: Map<Int, Double> = emptyMap(),
) {
    /** Alle Tage des Monats wurden einzeln gespielt. */
    val complete: Boolean get() = doneDays >= Workdays.DAYS
    val paidMio: Double get() = tradeMio + fuelMio + staffMio
    fun newMonth() = copy(day = 0, doneDays = 0, tradeMio = 0.0, fuelMio = 0.0, staffMio = 0.0, shortMwh = 0.0, loadMwh = 0.0, runKw = emptyMap())
}

/** Wetter eines Tages, jeweils als Faktor auf den Durchschnitt des Monats. */
data class Weather(val wind: Double, val sun: Double, val load: Double, val flaute: Boolean) {
    val storm: Boolean get() = wind >= Workdays.STORM
}

/** Plan für den nächsten Tag nach der Vorhersage. */
data class DayPlan(
    val weather: Weather, val priceEur: Int, val loadKw: Double, val renewKw: Double, val plantKw: Double, val storageKw: Double,
    val blockKw: Double, val dayAheadKw: Double,
    /** So viel passt über den Anschluss ans Überlandnetz. */
    val importRoomKw: Double, val exportRoomKw: Double,
) {
    val ownKw: Double get() = renewKw + plantKw + storageKw
    /** Fehlt noch (positiv) oder ist zu viel da (negativ). */
    val gapKw: Double get() = loadKw - ownKw - blockKw - dayAheadKw
}

/** Ausblick auf einen Tag. */
data class DayOutlook(val day: Int, val weather: Weather, val priceEur: Int)

data class DayStep(val state: GameState, val month: MonthReport? = null, val stopped: Boolean = false)

object Workdays {
    const val DAYS = 20
    const val WEEK = 5
    const val TIRED = 70.0
    const val STORM = 1.8
    const val REPAIR_WORK = 3.0
    /** Anteil des Unterhalts, der in Wahrheit Personal ist. Beim Tagesspiel zahlst du stattdessen deine Trupps. */
    const val LABOUR = 0.4
    const val SHORT_FACTOR = 1.35
    const val LONG_FACTOR = 0.55
    const val SELL_FACTOR = 0.9
    const val BLOCK_PREMIUM = 1.03
    /** Ab hier bekommt ein Trupp frei, und bis hier erholt er sich. */
    private const val REST_AT = 60.0
    private const val READY_AT = 25.0
    /** Darunter lohnt Wartung nicht mehr. */
    private const val WORN = 15.0
    const val HIRE_MIO = 0.01
    private const val MAX_LEVEL_EXTRA = 3
    private val NAMES = listOf("Ahorn", "Buche", "Kiefer", "Eiche", "Linde", "Erle", "Esche", "Tanne", "Birke", "Ulme", "Lärche", "Weide")
    val WEEKDAYS = listOf("Mo", "Di", "Mi", "Do", "Fr")

    fun dayMwh(kw: Double) = mwh(kw) / DAYS
    private fun kwOf(mwhDay: Double) = mwhDay / dayMwh(1.0)
    fun today(state: GameState) = state.month * DAYS + state.ops.day
    fun label(day: Int) = "${WEEKDAYS[day % WEEK]}, Woche ${day % DAYS / WEEK + 1}"
    fun seeded(state: GameState, seed: Long) = if (state.ops.seed != 0L) state else state.copy(ops = state.ops.copy(seed = seed))

    // ---- Wetter und Preise -----------------------------------------------------------------

    private fun rnd(state: GameState, a: Int, b: Int) = Random(state.ops.seed * 1_000_003L + a * 7919L + b * 104_729L)
    private fun Random.gauss() = (0 until 6).sumOf { nextDouble() } * 1.414 - 4.243

    /** Das Wetter steht für jeden Monat fest. Der Spieler sieht nur die Vorhersage. */
    internal fun month(state: GameState, month: Int): List<Weather> {
        val r = rnd(state, month, 0)
        fun series(spread: Double): List<Double> {
            var x = r.gauss()
            val raw = List(DAYS) { x = 0.65 * x + 0.76 * r.gauss(); exp(spread * x) }
            val mean = raw.average()
            return raw.map { it / mean }
        }
        val winter = month % 12 in listOf(10, 11, 0, 1)
        val level = 0.9 + 0.2 * r.nextDouble()
        val wind = series(0.38).map { (it * level).coerceIn(0.25, 2.2) }
        val sun = series(0.30)
        val load = series(if (winter) 0.05 else 0.03)
        val lull = if (winter && r.nextDouble() < 0.45) r.nextInt(DAYS - 5).let { it until it + 3 + r.nextInt(3) } else IntRange.EMPTY
        return List(DAYS) { i -> if (i in lull) Weather(0.2, 0.35, load[i] * 1.03, true) else Weather(wind[i], sun[i], load[i], false) }
    }

    internal fun actual(state: GameState, day: Int) = month(state, day / DAYS)[day % DAYS]

    /** Je weiter weg, desto unsicherer. */
    fun forecast(state: GameState, day: Int): Weather {
        val w = actual(state, day)
        val lead = (day - today(state) + 1).coerceIn(1, 7)
        val r = rnd(state, day, lead)
        fun off(perDay: Double) = 1 + (perDay * lead * r.gauss()).coerceIn(-0.6, 0.6)
        return w.copy(wind = w.wind * off(0.06), sun = w.sun * off(0.05), load = w.load * off(0.012))
    }

    private fun marketPrice(state: GameState, day: Int, w: Weather): Double {
        val summer = 1 - Rules.seasonFactor(day / DAYS % 12)
        return Economy.importPrice(state) * (1 + 2.0 * (w.load - 1) - 0.30 * (w.wind - 1) - 0.12 * summer.coerceIn(0.0, 1.5) * (w.sun - 1) + if (w.flaute) 0.25 else 0.0).coerceIn(0.35, 2.5)
    }

    /** Börsenpreis für den nächsten Tag. Er steht am Vortag fest. */
    fun dayPrice(state: GameState): Int {
        val d = today(state)
        return max(5, (marketPrice(state, d, forecast(state, d)) * (1 + 0.07 * rnd(state, d, 99).gauss())).roundToInt())
    }

    fun outlook(state: GameState, days: Int = WEEK): List<DayOutlook> = (today(state) until today(state) + days).mapIndexed { i, d ->
        val w = forecast(state, d)
        DayOutlook(d, w, if (i == 0) dayPrice(state) else marketPrice(state, d, w).roundToInt())
    }

    fun nextWeek(state: GameState) = today(state) / WEEK + 1

    /** Preis für einen Wochenblock: der übliche Preis plus Aufschlag für die Sicherheit, egal wie das Wetter wird. */
    fun blockPrice(state: GameState): Int = (Economy.importPrice(state) * BLOCK_PREMIUM).roundToInt()

    private fun weekDays(state: GameState) = nextWeek(state).let { it * WEEK until (it + 1) * WEEK }

    // ---- Kraftwerke und Speicher -----------------------------------------------------------

    fun controllable(t: PlantType) = when (t) {
        PlantType.COAL, PlantType.GAS, PlantType.BIOGAS, PlantType.GEOTHERMAL, PlantType.SMR, PlantType.FUSION -> true
        else -> false
    }

    /** Nur eigene Kraftwerke fährst du selbst. Der Verbund richtet sich nach dem Preis, Anbieter liefern durch. */
    fun steerable(p: Plant) = controllable(p.type) && p.deal == Deal.OWN

    /** Anfahren kostet Brennstoff und Material, Euro je MW. */
    fun startEur(p: Plant): Double = if (p.deal == Deal.SUPPLIER) 0.0 else p.capacityKw / 1000.0 * when (p.type) {
        PlantType.COAL -> 90.0
        PlantType.SMR, PlantType.FUSION -> 250.0
        PlantType.GAS -> 30.0
        else -> 15.0
    }

    /** Ohne Fahrplan läuft eine Anlage, wenn ihr Strom billiger ist als der durchschnittliche Zukauf. */
    fun level(state: GameState, p: Plant): Double =
        when {
            // Der Anbieter liefert immer, bezahlt wird jede gelieferte MWh.
            p.deal == Deal.SUPPLIER -> 1.0
            steerable(p) && p.id in state.ops.levels -> state.ops.levels.getValue(p.id)
            else -> if (Economy.marginalCost(state, p) <= Economy.importPrice(state)) 1.0 else 0.0
        }

    /** Mögliche Leistung einer Anlage bei diesem Wetter. */
    fun possibleKw(state: GameState, p: Plant, w: Weather): Double {
        if (p.outageMonthsLeft > 0 || p.type.isStorage) return 0.0
        if (Ground.isFar(state, p.stationId) && !connected(state)) return 0.0
        val f = when {
            p.type == PlantType.OFFSHORE -> 0.3 + 0.7 * w.wind
            p.type.isWind -> w.wind
            p.type == PlantType.SOLAR -> w.sun
            else -> 1.0
        }
        return p.capacityKw * min(0.95, GameEngine.avail(state, p) * f) * if (p.remainingMonths < 0) 0.75 else 1.0
    }

    private fun renewKw(state: GameState, w: Weather) = state.plants.filter { !controllable(it.type) }.sumOf { possibleKw(state, it, w) } + roofKw(state) * w.sun
    private fun roofKw(state: GameState) = state.stations.filter { it.kind == StationKind.SECONDARY && it.outageMonthsLeft == 0 }.sumOf { GameEngine.stationPvKw(state, it.id) }

    /** Hat der Spieler in diese Anlage eingegriffen? */
    fun manual(state: GameState, p: Plant) = if (p.type.isStorage) state.ops.modes[p.id].let { it != null && it != StorageMode.CYCLE } else p.id in state.ops.levels

    /** Von allein nutzen kleine Speicher den Tag, große die billigen und teuren Tage. */
    fun mode(state: GameState, p: Plant): StorageMode {
        state.ops.modes[p.id]?.let { if (it != StorageMode.CYCLE) return it }
        if (p.type.storageHours <= 12) return StorageMode.CYCLE
        val usual = Economy.importPrice(state)
        val price = dayPrice(state)
        return if (price < p.type.storageEfficiency * usual) StorageMode.CHARGE else if (price > 1.15 * usual) StorageMode.DISCHARGE else StorageMode.HOLD
    }
    fun capacityMwh(p: Plant): Double = p.capacityKw / 1000.0 * p.type.storageHours
    fun storedMwh(state: GameState, p: Plant): Double = (state.ops.storedMwh[p.id] ?: (capacityMwh(p) / 2)).coerceIn(0.0, capacityMwh(p))

    /** Leistung ans Netz (positiv) oder aus dem Netz (negativ). */
    fun storageKw(state: GameState, p: Plant): Double {
        if (p.outageMonthsLeft > 0) return 0.0
        val most = dayMwh(p.capacityKw.toDouble())
        return kwOf(when (mode(state, p)) {
            StorageMode.CHARGE -> -min(most, (capacityMwh(p) - storedMwh(state, p)) / p.type.storageEfficiency)
            StorageMode.DISCHARGE -> min(most, storedMwh(state, p))
            else -> 0.0
        })
    }

    /** Gewinn aus dem Kaufen am Mittag und Verkaufen am Abend, in Euro. Lohnt es nicht, bleibt der Speicher stehen. */
    fun cycleEur(state: GameState, p: Plant, price: Int, w: Weather): Double {
        if (p.outageMonthsLeft > 0 || mode(state, p) != StorageMode.CYCLE) return 0.0
        val energy = min(capacityMwh(p), dayMwh(p.capacityKw / 2.0))
        val evening = 1.30 + 0.10 * (w.sun - 1).coerceIn(-1.0, 1.0)
        return max(0.0, energy * (price * (evening - 0.75 / p.type.storageEfficiency) - wearEur(state, p)))
    }

    private fun wearEur(state: GameState, p: Plant) = 0.25 * Economy.marginalCost(state, p)

    // ---- Plan ------------------------------------------------------------------------------

    private fun connected(state: GameState) = state.stations.any { it.kind == StationKind.INFEED && it.outageMonthsLeft == 0 }
    private fun linkKw(state: GameState) = state.stations.filter { it.kind == StationKind.INFEED && it.outageMonthsLeft == 0 }.sumOf { GameEngine.effTrafoKw(state, it) }.toDouble()
    private fun blockKw(state: GameState, week: Int) = state.ops.blocks.filter { it.week == week }.sumOf { it.kw }

    fun plan(state: GameState): DayPlan {
        val w = forecast(state, today(state))
        val far = state.plants.filter { Ground.isFar(state, it.stationId) }.sumOf { possibleKw(state, it, w) * if (controllable(it.type)) level(state, it) else 1.0 }
        val link = linkKw(state)
        val online = connected(state)
        return DayPlan(
            w, dayPrice(state), GameEngine.dispatch(state).servedKw * w.load, renewKw(state, w),
            state.plants.filter { controllable(it.type) }.sumOf { possibleKw(state, it, w) * level(state, it) },
            state.plants.filter { it.type.isStorage }.sumOf { storageKw(state, it) },
            if (online) blockKw(state, today(state) / WEEK) else 0.0, if (online) state.ops.dayAheadKw else 0.0,
            max(0.0, link - far), link,
        )
    }

    /** Was nächste Woche im Schnitt fehlt, wenn Fahrplan und Speicher so bleiben. Schon gekaufte Blöcke sind abgezogen. */
    fun nextWeekGapKw(state: GameState): Double {
        val load = GameEngine.dispatch(state).servedKw
        val plants = state.plants.filter { controllable(it.type) }
        return weekDays(state).map { d -> forecast(state, d).let { w -> load * w.load - renewKw(state, w) - plants.sumOf { possibleKw(state, it, w) * level(state, it) } } }.average() -
            blockKw(state, nextWeek(state))
    }

    // ---- Entscheidungen --------------------------------------------------------------------

    /** Der Plan, nachdem der Handel gekauft hat, was laut Vorhersage fehlt, oder den Überschuss verkauft hat. */
    fun traded(state: GameState): DayPlan = plan(state).let { p ->
        p.copy(dayAheadKw = (p.dayAheadKw + p.gapKw).coerceIn(min(0.0, -p.exportRoomKw - p.blockKw), max(0.0, p.importRoomKw - p.blockKw)))
    }

    fun closeGap(state: GameState): GameState = state.copy(ops = state.ops.copy(dayAheadKw = traded(state).dayAheadKw))

    fun setTrade(state: GameState, t: TradePlan) = state.copy(ops = state.ops.copy(trade = t))
    fun setFocus(state: GameState, f: CrewFocus) = state.copy(ops = state.ops.copy(focus = f))
    fun setCrew(state: GameState, c: CrewSize) = state.copy(ops = state.ops.copy(crew = c))
    /** Ein alter Wartungsvertrag aus früheren Spielständen endet mit. */
    fun setRepair(state: GameState, on: Boolean) = state.copy(ops = state.ops.copy(repair = on), autoRepair = state.autoRepair && on)

    /** Alles, was vor einem Arbeitstag nach den Vorgaben von allein passiert. */
    fun prepare(state: GameState): GameState {
        var s = if (state.ops.repair) GameEngine.autopilot(state, always = true).first else state
        s = schedule(resize(s))
        // Am Freitag wird für die nächste Woche eingekauft.
        if (s.ops.day % WEEK == WEEK - 1 && s.ops.trade.share > 0) {
            val bought = blockKw(s, nextWeek(s))
            buyBlock(s, (nextWeekGapKw(s) + bought) * s.ops.trade.share - bought).let { s = it }
        }
        return closeGap(s)
    }

    fun crewGoal(state: GameState) = (teamsNeeded(state) + state.ops.crew.extra).coerceIn(1, maxTeams(state))

    /** Je Tag kommt oder geht höchstens ein Trupp. */
    private fun resize(s: GameState): GameState = (s.ops.teams.size - crewGoal(s)).let { d ->
        if (d < 0) hire(s) else if (d > 0) dismiss(s, s.ops.teams.minBy { it.skill }.id) else s
    }

    private fun schedule(s: GameState): GameState {
        val teams = s.ops.teams
        val resting = teams.filter { it.sickDays == 0 && (it.fatigue > REST_AT || it.task == TeamTask.REST && it.fatigue >= READY_AT) }
            .sortedByDescending { it.fatigue }.take(max(1, teams.size / 2)).map { it.id }.toSet()
        val builds = s.projects.filter { !isRepair(it.order) && it.monthsLeft > 1 }.sortedBy { it.monthsLeft }
        val grid = TeamTask.GRID.takeIf { s.ops.gridWear > WORN }
        val plants = TeamTask.PLANTS.takeIf { s.ops.plantWear > WORN && s.plants.isNotEmpty() }
        val worst = if (s.ops.plantWear > s.ops.gridWear) plants ?: grid else grid ?: plants
        val focus = if (s.ops.focus == CrewFocus.BUILD && builds.isEmpty()) CrewFocus.CARE else s.ops.focus
        val turn = when (focus) {
            CrewFocus.CARE -> listOf(grid ?: plants, plants ?: grid, TeamTask.STANDBY)
            CrewFocus.HELP -> listOf(TeamTask.STANDBY, worst, TeamTask.STANDBY)
            CrewFocus.BUILD -> listOf(TeamTask.PROJECT, worst, TeamTask.PROJECT)
        }
        val repairs = ArrayDeque(s.projects.filter { isRepair(it.order) }.map { it.id })
        var i = 0
        val jobs = teams.filter { it.sickDays == 0 && it.id !in resting }.sortedBy { it.fatigue }.associate { t ->
            t.id to if (repairs.isNotEmpty()) TeamTask.PROJECT to repairs.removeFirst() else {
                // Ist nichts zu warten, lernt der Trupp dazu.
                val task = turn[i++ % turn.size] ?: if (t.skill < 1.2) TeamTask.TRAINING else TeamTask.STANDBY
                task to if (task == TeamTask.PROJECT) builds.first().id else null
            }
        }
        return s.copy(ops = s.ops.copy(teams = teams.map { t ->
            val (task, project) = jobs[t.id] ?: ((if (t.id in resting) TeamTask.REST else TeamTask.STANDBY) to null)
            t.copy(task = task, projectId = project)
        }))
    }

    fun buyBlock(state: GameState, kw: Double): GameState {
        val week = nextWeek(state)
        val room = linkKw(state) - blockKw(state, week)
        val amount = min(kw, room)
        if (amount < 1) return state
        return state.copy(ops = state.ops.copy(blocks = state.ops.blocks.filter { it.week >= week - 1 } + Block(week, amount, blockPrice(state))))
    }

    /** Ohne Wert läuft die Anlage wieder von allein. */
    fun setLevel(state: GameState, plantId: Int, level: Double?) =
        state.copy(ops = state.ops.copy(levels = if (level == null) state.ops.levels - plantId else state.ops.levels + (plantId to level.coerceIn(0.0, 1.0))))
    fun setMode(state: GameState, plantId: Int, mode: StorageMode?) =
        state.copy(ops = state.ops.copy(modes = if (mode == null) state.ops.modes - plantId else state.ops.modes + (plantId to mode)))

    fun assign(state: GameState, teamId: Int, task: TeamTask, projectId: Int? = null): GameState {
        if (task == TeamTask.PROJECT && state.projects.none { it.id == projectId }) return state
        return state.copy(ops = state.ops.copy(teams = state.ops.teams.map { if (it.id == teamId) it.copy(task = task, projectId = projectId.takeIf { task == TeamTask.PROJECT }) else it }))
    }

    /** So viele Trupps braucht das Netz ungefähr. */
    fun teamsNeeded(state: GameState) = 3 + state.zone / 2
    fun maxTeams(state: GameState) = teamsNeeded(state) + MAX_LEVEL_EXTRA
    fun teamPayMio(state: GameState): Double = LABOUR * GameEngine.upkeepMio(state) / teamsNeeded(state)
    fun teamSize(state: GameState): Int = max(2, (teamPayMio(state) / 0.0045).roundToInt())

    fun hire(state: GameState): GameState {
        val o = state.ops
        if (o.teams.size >= maxTeams(state) || state.budgetMio < HIRE_MIO) return state
        val name = NAMES.firstOrNull { n -> o.teams.none { it.name.endsWith(n) } } ?: "Nr. ${o.nextTeam}"
        return state.copy(budgetMio = state.budgetMio - HIRE_MIO, spentOnMeasuresMio = state.spentOnMeasuresMio + HIRE_MIO,
            ops = o.copy(teams = o.teams + Team(o.nextTeam, "Trupp $name", skill = 0.8, fatigue = 0.0), nextTeam = o.nextTeam + 1))
    }

    /** Entlassen kostet einen Monatslohn. */
    fun dismiss(state: GameState, teamId: Int): GameState {
        if (state.ops.teams.size <= 1 || state.ops.teams.none { it.id == teamId }) return state
        val pay = teamPayMio(state)
        return state.copy(budgetMio = state.budgetMio - pay, spentOnMeasuresMio = state.spentOnMeasuresMio + pay, ops = state.ops.copy(teams = state.ops.teams.filter { it.id != teamId }))
    }

    /** So viele Truppen-Tage verkürzen einen Bau um einen Monat. */
    fun buildWork(state: GameState): Double = 20.0 * teamsNeeded(state) / 3

    fun isRepair(o: BuildOrder) = o is BuildOrder.RepairPlant || o is BuildOrder.RepairLine || o is BuildOrder.RepairStation

    // ---- Ablauf eines Tages ----------------------------------------------------------------

    /** Spielt einen Tag nach den Vorgaben. Ohne [auto] gelten nur die schon getroffenen Entscheidungen. */
    fun nextDay(state: GameState, random: Random = Random.Default, auto: Boolean = true): DayStep {
        if (state.outcome != Outcome.RUNNING) return DayStep(state, stopped = true)
        var s = if (auto) prepare(state) else state
        val notes = mutableListOf<DayNote>()
        val before = s
        val day = today(s)
        s = settle(s, actual(s, day))
        s = teamwork(s, random, notes)
        val broken = mutableListOf<String>()
        s = faults(s, actual(before, day), random, notes, broken)
        if (broken.isNotEmpty()) {
            val fixed = auto && s.ops.repair && GameEngine.autopilot(s, always = true).let { (next, _) -> s = next; unattended(s) == 0 }
            notes += DayNote("Defekt: ${broken.joinToString(", ")}. " + if (fixed) "Die Trupps kümmern sich darum." else if (s.ops.repair) "Für die Reparatur fehlt das Geld." else "Reparatur unter Bauen beauftragen.", !fixed)
        }
        if (s.ops.last!!.shortKw > 1) notes += DayNote("Strom fehlte: Der Anschluss ans Überlandnetz reichte nicht. Mehr Kraftwerke laufen lassen oder Speicher entladen.", true)
        s = s.copy(ops = s.ops.copy(day = s.ops.day + 1, dayAheadKw = 0.0))

        var report: MonthReport? = null
        if (s.ops.complete) {
            val r = GameEngine.endMonth(s, random)
            s = r.state.copy(ops = r.state.ops.newMonth())
            report = r.report
        }
        if (s.outcome == Outcome.RUNNING) ahead(before, s, notes)
        s = s.copy(ops = s.ops.copy(last = s.ops.last!!.copy(notes = notes)))
        return DayStep(s, report, stopped = notes.any { it.warn } || report != null)
    }

    /** Spult vor, bis etwas passiert, das eine Entscheidung braucht, höchstens bis zum Monatsende. */
    fun skip(state: GameState, random: Random = Random.Default): DayStep {
        var step = nextDay(state, random)
        while (!step.stopped) step = nextDay(step.state, random)
        return step
    }

    private fun settle(s: GameState, w: Weather): GameState {
        val o = s.ops
        val p = plan(s)
        val load = p.loadKw / p.weather.load * w.load
        val renew = renewKw(s, w)
        val plantKw = s.plants.filter { !it.type.isStorage }.associate { it.id to possibleKw(s, it, w) * if (controllable(it.type)) level(s, it) else 1.0 }
        val thermal = s.plants.filter { controllable(it.type) }
        val storages = s.plants.filter { it.type.isStorage }
        // Fehlt der Anschluss, gibt es weder Zukauf noch Verkauf.
        val need = load - renew - thermal.sumOf { plantKw.getValue(it.id) } - p.storageKw
        val short = max(0.0, need - p.importRoomKw)
        val traded = p.blockKw + p.dayAheadKw
        val imbalance = need.coerceIn(-p.exportRoomKw, p.importRoomKw) - traded
        val price = p.priceEur.toDouble()

        val blocksEur = if (p.blockKw == 0.0) 0.0 else o.blocks.filter { it.week == today(s) / WEEK }.sumOf { dayMwh(it.kw) * it.eur }
        val dayEur = dayMwh(p.dayAheadKw) * price * if (p.dayAheadKw < 0) SELL_FACTOR else 1.0
        val offEur = dayMwh(imbalance) * price * if (imbalance > 0) SHORT_FACTOR else LONG_FACTOR
        val tradeEur = blocksEur + dayEur + offEur
        val on = thermal.filter { plantKw.getValue(it.id) > 0 }
        val fuelEur = s.plants.filter { !it.type.isStorage }.sumOf { dayMwh(plantKw.getValue(it.id)) * Economy.marginalCost(s, it) } +
            on.filter { it.id !in o.running }.sumOf { startEur(it) }
        val storageEur = storages.sumOf { cycleEur(s, it, p.priceEur, w) - max(0.0, dayMwh(storageKw(s, it))) * wearEur(s, it) }
        val stored = o.storedMwh + storages.associate { x ->
            val e = dayMwh(storageKw(s, x))
            x.id to (storedMwh(s, x) + if (e < 0) -e * x.type.storageEfficiency else -e).coerceIn(0.0, capacityMwh(x))
        }
        val staff = teamPayMio(s) * o.teams.size / DAYS

        val fuel = (fuelEur - storageEur) / 1e6
        val trade = tradeEur / 1e6

        val result = DayResult(
            today(s), p.priceEur, load, renew, imbalance, trade, fuelEur / 1e6, storageEur / 1e6, staff,
            dayMwh(abs(imbalance)) * price * (if (imbalance > 0) SHORT_FACTOR - 1 else 1 - LONG_FACTOR) / 1e6, short,
        )
        return s.copy(
            budgetMio = s.budgetMio - trade - fuel - staff,
            ops = o.copy(
                last = result, storedMwh = stored, running = on.map { it.id }.toSet(), doneDays = o.doneDays + 1,
                tradeMio = o.tradeMio + trade, fuelMio = o.fuelMio + fuel, staffMio = o.staffMio + staff,
                shortMwh = o.shortMwh + dayMwh(short), loadMwh = o.loadMwh + dayMwh(load),
                runKw = plantKw.mapValues { (id, kw) -> (o.runKw[id] ?: 0.0) + kw },
            ),
        )
    }

    private fun teamwork(state: GameState, random: Random, notes: MutableList<DayNote>): GameState {
        var s = state
        val scale = teamsNeeded(s) / 3.0
        var grid = s.ops.gridWear + 1.3 * scale
        var plant = s.ops.plantWear + if (s.plants.isEmpty()) 0.0 else 0.9 * scale
        val work = s.ops.work.toMutableMap()
        val friday = s.ops.day % WEEK == WEEK - 1
        val done = mutableSetOf<Int>()
        for (t in s.ops.teams) when (t.task) {
            TeamTask.GRID -> grid -= 3.2 * t.power
            TeamTask.PLANTS -> plant -= 3.2 * t.power
            TeamTask.PROJECT -> t.projectId?.let { work[it] = (work[it] ?: 0.0) + t.power }
            else -> Unit
        }
        for (p in s.projects) {
            val w = work[p.id] ?: continue
            if (isRepair(p.order)) {
                if (w >= REPAIR_WORK) {
                    s = finishRepair(s, p)
                    done += p.id
                    work -= p.id
                    notes += DayNote("Repariert: ${name(s, p.order)}. Der Trupp ist wieder frei.")
                }
            } else if (p.monthsLeft <= 1) {
                done += p.id
                work -= p.id
            } else if (w >= buildWork(s)) {
                s = s.copy(projects = s.projects.map { if (it.id == p.id) it.copy(monthsLeft = it.monthsLeft - 1) else it })
                work[p.id] = w - buildWork(s)
                notes += DayNote("Deine Trupps haben eine Baustelle um einen Monat beschleunigt.")
            }
        }
        val alive = s.projects.map { it.id }.toSet() - done
        val teams = s.ops.teams.map { t ->
            var x = t
            if (t.sickDays > 0) {
                x = x.copy(sickDays = t.sickDays - 1, fatigue = max(0.0, t.fatigue - 15))
                if (x.sickDays == 0) notes += DayNote("${t.name} ist wieder gesund.")
            } else {
                x = x.copy(fatigue = (t.fatigue + t.task.strain - if (friday) 28.0 else 0.0).coerceIn(0.0, 100.0), skill = if (t.task == TeamTask.TRAINING) min(1.4, t.skill + 0.012) else t.skill)
                if (x.fatigue > TIRED && t.fatigue <= TIRED) notes += DayNote("${t.name} ist erschöpft und schafft nur noch die Hälfte.")
                if (t.task != TeamTask.REST && random.nextDouble() < if (t.fatigue > TIRED) 0.08 else 0.004) {
                    x = x.copy(sickDays = 2 + random.nextInt(4))
                    notes += DayNote("${t.name} ist krank und fällt ${x.sickDays} Tage aus.")
                }
            }
            if (x.task == TeamTask.PROJECT && x.projectId !in alive) x.copy(task = TeamTask.STANDBY, projectId = null) else x
        }
        return s.copy(ops = s.ops.copy(teams = teams, work = work.filterKeys { it in alive }, gridWear = grid.coerceIn(0.0, 100.0), plantWear = plant.coerceIn(0.0, 100.0)))
    }

    private fun finishRepair(s: GameState, p: Project): GameState = s.copy(
        projects = s.projects.filter { it.id != p.id },
        plants = s.plants.map { if ((p.order as? BuildOrder.RepairPlant)?.plantId == it.id) it.copy(outageMonthsLeft = 0) else it },
        lines = s.lines.map { if ((p.order as? BuildOrder.RepairLine)?.lineId == it.id) it.copy(outageMonthsLeft = 0) else it },
        stations = s.stations.map { if ((p.order as? BuildOrder.RepairStation)?.stationId == it.id) it.copy(outageMonthsLeft = 0) else it },
    )

    fun name(s: GameState, o: BuildOrder): String = when (o) {
        is BuildOrder.RepairPlant -> s.plants.firstOrNull { it.id == o.plantId }?.type?.label ?: "Kraftwerk"
        is BuildOrder.RepairLine -> s.lines.firstOrNull { it.id == o.lineId }?.let { "Leitung ${s.station(it.from)?.name} – ${s.station(it.to)?.name}" } ?: "Leitung"
        is BuildOrder.RepairStation -> "Trafo ${s.station(o.stationId)?.name}"
        else -> "Bauprojekt"
    }

    /** Defekte Teile, um die sich noch niemand kümmert. */
    private fun unattended(s: GameState): Int {
        val orders = s.projects.map { it.order }.toSet()
        return s.stations.count { it.outageMonthsLeft > 0 && it.kind != StationKind.INFEED && BuildOrder.RepairStation(it.id) !in orders } +
            s.lines.count { it.outageMonthsLeft > 0 && BuildOrder.RepairLine(it.id) !in orders } + s.plants.count { it.needsRepair && BuildOrder.RepairPlant(it.id) !in orders }
    }

    /** Verschleiß 50 ist normal, 0 senkt das Risiko auf ein Fünftel, 100 fast auf das Doppelte. */
    fun wearFactor(wear: Double) = 0.2 + 0.016 * wear

    private fun faults(s: GameState, w: Weather, random: Random, notes: MutableList<DayNote>, broken: MutableList<String>): GameState {
        val daily = GameEngine.riskFactor(s) / DAYS
        val storm = if (w.storm) 10.0 else 1.0
        val grid = daily * wearFactor(s.ops.gridWear)
        // Jeder Trupp in Bereitschaft halbiert die Chance, dass eine Störung bleibt.
        val stays = 0.5.pow(s.ops.teams.filter { it.task == TeamTask.STANDBY }.sumOf { it.power })
        val months = GameEngine.outageMonths(s)
        fun hit(risk: Double, what: () -> String): Boolean {
            if (random.nextDouble() >= risk) return false
            if (random.nextDouble() >= stays) { notes += DayNote("Störung: ${what()}. Die Bereitschaft hat sie sofort behoben."); return false }
            broken += what()
            return true
        }
        return s.copy(
            plants = s.plants.map { p ->
                if (p.outageMonthsLeft == 0 && hit(Rules.PLANT_FAILURE_RISK * daily * wearFactor(s.ops.plantWear) * if (p.remainingMonths < 0) 3.0 else 1.0) { p.type.label }) p.copy(outageMonthsLeft = months) else p
            },
            lines = s.lines.map { l ->
                if (l.outageMonthsLeft == 0 && hit(Rules.LINE_FAILURE_RISK * grid * storm) { name(s, BuildOrder.RepairLine(l.id)) }) l.copy(outageMonthsLeft = months) else l
            },
            stations = s.stations.map { st ->
                if (st.kind != StationKind.INFEED && st.outageMonthsLeft == 0 && hit(Rules.TRANSFORMER_FAILURE_RISK * grid) { "Trafo ${st.name}" }) st.copy(outageMonthsLeft = months) else st
            },
        )
    }

    /** Warnt am Vortag, aber nur beim ersten Tag einer Lage. */
    private fun ahead(old: GameState, s: GameState, notes: MutableList<DayNote>) {
        val was = forecast(old, today(old))
        val w = forecast(s, today(s))
        if (w.storm && !was.storm) notes += DayNote("Sturm erwartet: Leitungen fallen leichter aus. Bereitschaft hilft.")
        if (w.flaute && !was.flaute) notes += DayNote("Dunkelflaute für 3 bis 5 Tage: kaum Wind und Sonne, der Strom wird teuer.", true)
        val usual = Economy.importPrice(s)
        val now = dayPrice(s)
        if (now >= 1.35 * usual && dayPrice(old) < 1.35 * usual && !w.flaute) notes += DayNote("Teurer Tag: $now €/MWh statt üblicher $usual €.")
    }
}
