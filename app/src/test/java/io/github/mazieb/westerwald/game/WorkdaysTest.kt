package io.github.mazieb.westerwald.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

class WorkdaysTest {
    private val fresh = Workdays.seeded(GameEngine.start(TestLevels.goldhausen()), 42)
    private val uw = fresh.stations.first { it.kind == StationKind.SUBSTATION }
    private fun GameState.with(vararg p: Pair<PlantType, Int>) = copy(plants = plants + p.mapIndexed { i, (t, kw) -> Plant(9000 + i, t, uw.id, kw, uw.x, uw.y, paidMio = 1.0) })
    /** Würfelt nie einen Schaden. */
    private val calm = object : Random() { override fun nextBits(bitCount: Int) = (-1 ushr (32 - bitCount)).let { if (bitCount == 0) 0 else it } }

    @Test
    fun twentyDaysMakeOneMonth() {
        var s = fresh
        repeat(19) { val r = Workdays.nextDay(s, calm); assertNull(r.month); s = r.state }
        assertEquals(0, s.month)
        val r = Workdays.nextDay(s, calm)
        assertNotNull(r.month)
        assertEquals(1, r.state.month)
        assertEquals(0, r.state.ops.day)
        assertEquals(0.0, r.state.ops.tradeMio, 0.0)
    }

    /** Kontostand vorher plus Monatsergebnis ist der Kontostand nachher: Nichts wird doppelt gebucht. */
    @Test
    fun moneyAddsUp() {
        var s = fresh.with(PlantType.GAS to 3000, PlantType.BATTERY to 1000)
        val start = s.budgetMio
        var report: MonthReport? = null
        while (report == null) Workdays.nextDay(Workdays.closeGap(s), calm, auto = false).let { s = it.state; report = it.month }
        assertEquals(start + report!!.netMio, s.budgetMio, 1e-9)
        assertTrue(report!!.staffMio > 0)
    }

    @Test
    fun planningBeatsLettingItSlide() {
        fun month(plan: (GameState) -> GameState): Double {
            var s = fresh
            var r: MonthReport? = null
            while (r == null) Workdays.nextDay(plan(s), calm, auto = false).let { s = it.state; r = it.month }
            return r!!.netMio
        }
        val careful = month(Workdays::closeGap)
        val lazy = month { it }
        assertTrue("$careful $lazy", careful > lazy + 0.01)
    }

    @Test
    fun forecastGetsBetter() {
        fun miss(ahead: Int) = (0 until 200).map { m ->
            val s = fresh.copy(month = m, ops = fresh.ops.copy(day = 10 - ahead))
            abs(Workdays.forecast(s, m * 20 + 10).wind - Workdays.actual(s, m * 20 + 10).wind)
        }.average()
        assertTrue(miss(0) < miss(3) && miss(3) < miss(6))
        val w = (0 until 48).flatMap { Workdays.month(fresh, it) }
        assertEquals(1.0, w.map { it.wind }.average(), 0.08)
        assertEquals(1.0, w.map { it.load }.average(), 0.02)
        assertTrue(w.any { it.flaute } && w.count { it.storm } in 5..150)
    }

    @Test
    fun plantsFollowTheScheduleAndTheMonthKnowsIt() {
        val s0 = fresh.with(PlantType.COAL to 3000)
        val off = Workdays.setLevel(s0, 9000, 0.0)
        assertEquals(0.0, Workdays.plan(off).plantKw - Workdays.plan(fresh).plantKw, 1e-6)
        assertTrue(Workdays.plan(Workdays.setLevel(s0, 9000, 1.0)).gapKw < Workdays.plan(off).gapKw - 2000)
        fun coal(s1: GameState): MonthReport { var s = s1; while (true) { val r = Workdays.nextDay(s, calm); s = r.state; r.month?.let { return it } } }
        assertEquals(0, coal(off).plantProductionKw[9000])
        val half = coal(Workdays.setLevel(s0, 9000, 0.5))
        assertEquals(1350.0, half.plantProductionKw.getValue(9000).toDouble(), 30.0)
        assertTrue(half.metrics.co2Tons > coal(off).metrics.co2Tons)
        // Anfahren kostet nur am ersten Tag.
        val on = Workdays.setLevel(s0, 9000, 1.0)
        assertTrue(Workdays.nextDay(on, calm).state.ops.running.contains(9000))
    }

    @Test
    fun storageMovesEnergyWithLosses() {
        val s0 = Workdays.setMode(fresh.with(PlantType.CARNOT to 1000), 9000, StorageMode.CHARGE)
        val p = s0.plants.first { it.id == 9000 }
        val before = Workdays.storedMwh(s0, p)
        val drawn = Workdays.dayMwh(-Workdays.storageKw(s0, p))
        val s1 = Workdays.nextDay(s0, calm, auto = false).state
        assertTrue(drawn > 0)
        assertEquals(before + drawn * p.type.storageEfficiency, Workdays.storedMwh(s1, p), 1e-6)
        var s = Workdays.setMode(s1, 9000, StorageMode.DISCHARGE)
        repeat(5) { s = Workdays.nextDay(s, calm, auto = false).state }
        assertEquals(0.0, Workdays.storedMwh(s, p), 1e-6)
        assertEquals("Leerer Speicher liefert nichts", 0.0, Workdays.storageKw(s, p), 1e-9)
    }

    @Test
    fun blocksDeliverNextWeek() {
        val s0 = Workdays.buyBlock(fresh, 2000.0)
        assertEquals(0.0, Workdays.plan(s0).blockKw, 0.0)
        var s = s0
        repeat(5) { s = Workdays.nextDay(s, calm, auto = false).state }
        assertEquals(2000.0, Workdays.plan(s).blockKw, 1e-6)
        repeat(5) { s = Workdays.nextDay(s, calm, auto = false).state }
        assertEquals(0.0, Workdays.plan(s).blockKw, 0.0)
    }

    @Test
    fun withoutLinkNobodyTrades() {
        val dark = fresh.copy(stations = fresh.stations.map { if (it.kind == StationKind.INFEED) it.copy(outageMonthsLeft = 1) else it })
        assertEquals(0.0, Workdays.closeGap(dark).ops.dayAheadKw, 0.0)
        assertEquals(0.0, Workdays.plan(dark).importRoomKw, 0.0)
        assertEquals(dark, Workdays.buyBlock(dark, 1000.0))
    }

    @Test
    fun teamRepairsInThreeDays() {
        val line = fresh.lines.first { it.voltage == Voltage.MV }
        val broken = fresh.copy(lines = fresh.lines.map { if (it.id == line.id) it.copy(outageMonthsLeft = 6) else it })
        var s = (GameEngine.place(broken, BuildOrder.RepairLine(line.id)) as PlaceResult.Placed).state
        s = Workdays.assign(s, 1, TeamTask.PROJECT, s.projects.single().id)
        repeat(3) { s = Workdays.nextDay(s, calm, auto = false).state }
        assertEquals(0, s.lines.first { it.id == line.id }.outageMonthsLeft)
        assertTrue(s.projects.isEmpty())
        assertEquals(TeamTask.STANDBY, s.ops.teams.first { it.id == 1 }.task)
    }

    @Test
    fun workTiresAndMaintenanceHelps() {
        fun play(task: TeamTask): GameState {
            var s = fresh.copy(ops = fresh.ops.copy(teams = listOf(Team(1, "A", task = task))))
            repeat(15) { s = Workdays.nextDay(s, calm, auto = false).state }
            return s
        }
        assertTrue(play(TeamTask.GRID).ops.gridWear < 45 && play(TeamTask.REST).ops.gridWear > 55)
        assertTrue(play(TeamTask.GRID).ops.teams.single().fatigue > play(TeamTask.STANDBY).ops.teams.single().fatigue)
        assertEquals(0.0, play(TeamTask.REST).ops.teams.single().fatigue, 0.0)
        assertTrue(play(TeamTask.TRAINING).ops.teams.single().skill > 1.1)
        assertEquals(1.0, Workdays.wearFactor(50.0), 1e-9)
    }

    @Test
    fun hiringAndDismissing() {
        var s = fresh
        repeat(10) { s = Workdays.hire(s) }
        assertEquals(Workdays.maxTeams(s), s.ops.teams.size)
        assertEquals(s.ops.teams.size, s.ops.teams.map { it.name }.toSet().size)
        repeat(20) { s = Workdays.dismiss(s, s.ops.teams.first().id) }
        assertEquals(1, s.ops.teams.size)
        assertTrue(s.budgetMio < fresh.budgetMio)
    }

    /** Wer nur vorspult, soll ungefähr so gut leben wie im alten Monatsspiel. Elf Monate, damit die Rückzahlung am Jahresende nichts verdeckt. */
    @Test
    fun skippingIsCloseToTheMonthlyGame() {
        fun play(park: List<Pair<PlantType, Int>>, daily: Boolean, seed: Int): Triple<Double, Double, Int> {
            var s = Workdays.seeded(GameEngine.start(TestLevels.goldhausen()), seed + 1L).with(*park.toTypedArray())
            s = GameEngine.setFee(s, 125)
            val rnd = Random(seed)
            var steps = 0
            while (s.month < 11) {
                if (!daily) s = GameEngine.repairAll(s)
                s = if (daily) Workdays.skip(s, rnd).state else GameEngine.endMonth(s, rnd).state
                steps++
            }
            return Triple(s.budgetMio, s.mayorTrust, steps)
        }
        val parks = mapOf(
            "ohne" to emptyList(), "Wind" to listOf(PlantType.WIND to 6000), "viel Wind" to listOf(PlantType.WIND to 15000),
            "Kohle" to listOf(PlantType.COAL to 6000), "Gas+Akku" to listOf(PlantType.GAS to 3000, PlantType.BATTERY to 3000),
            "Pump" to listOf(PlantType.PUMPED to 5000, PlantType.WIND to 6000), "Kern" to listOf(PlantType.SMR to 20000),
        )
        for ((name, park) in parks) {
            val a = (0 until 6).map { play(park, false, it) }
            val b = (0 until 6).map { play(park, true, it) }
            println("TAGE %-10s Monat: %.2f Mio. Vertrauen %.1f | Tage: %.2f Mio. Vertrauen %.1f, %d Klicks".format(name, a.map { it.first }.average(), a.map { it.second }.average(), b.map { it.first }.average(), b.map { it.second }.average(), b.sumOf { it.third } / 6))
            assertEquals(name, a.map { it.second }.average(), b.map { it.second }.average(), 6.0)
        }
    }

    private fun GameState.play(months: Int, seed: Int = 1): GameState {
        var s = this
        val rnd = Random(seed)
        while (s.month < month + months) s = Workdays.nextDay(s.copy(budgetMio = 50.0, mayorTrust = 90.0), rnd).state
        return s
    }

    /** Ohne einen einzigen Handgriff: kein Strom ungeplant, niemand überarbeitet, nichts bleibt liegen. */
    @Test
    fun businessRunsByItself() {
        for (focus in CrewFocus.entries) for (crew in CrewSize.entries) {
            var s = Workdays.setCrew(Workdays.setFocus(fresh.with(PlantType.GAS to 2000, PlantType.BATTERY to 1000), focus), crew)
            val rnd = Random(3)
            var tired = 0
            var idle = 0
            repeat(240) {
                s = Workdays.nextDay(s.copy(budgetMio = 50.0, mayorTrust = 90.0), rnd).state
                tired += s.ops.teams.count { it.fatigue > Workdays.TIRED }
                if (s.lines.any { l -> l.outageMonthsLeft > 0 && s.projects.none { it.order == BuildOrder.RepairLine(l.id) } }) idle++
            }
            println("TRUPPS $focus $crew: ${s.ops.teams.size} Trupps, müde $tired, Verschleiß ${s.ops.gridWear.toInt()} und ${s.ops.plantWear.toInt()}")
            assertEquals(Workdays.crewGoal(s), s.ops.teams.size)
            assertEquals(0, idle)
            assertTrue("$focus $crew $tired", tired < 10)
            if (crew != CrewSize.SMALL) assertTrue("$focus $crew", s.ops.gridWear < 60 && s.ops.plantWear < 60)
        }
    }

    @Test
    fun crewFollowsItsFocus() {
        fun tasks(f: CrewFocus, s: GameState = fresh.with(PlantType.GAS to 2000)) = Workdays.prepare(Workdays.setFocus(s, f)).ops.teams.map { it.task }
        assertEquals(1, tasks(CrewFocus.CARE).count { it == TeamTask.STANDBY })
        assertEquals(2, tasks(CrewFocus.HELP).count { it == TeamTask.STANDBY })
        assertEquals("Ohne Baustelle wie Vorsorge", tasks(CrewFocus.CARE), tasks(CrewFocus.BUILD))
        val site = (GameEngine.place(fresh.copy(budgetMio = 50.0), BuildOrder.BuildPlant(PlantType.SOLAR, uw.id, 2000)) as PlaceResult.Placed).state
        assertEquals(2, tasks(CrewFocus.BUILD, site).count { it == TeamTask.PROJECT })
        // Reparaturen gehen immer vor und werden von allein beauftragt.
        val line = fresh.lines.first { it.voltage == Voltage.MV }.id
        val broken = fresh.copy(lines = fresh.lines.map { if (it.id == line) it.copy(outageMonthsLeft = 6) else it })
        for (f in CrewFocus.entries) assertEquals(1, tasks(f, broken).count { it == TeamTask.PROJECT })
        assertTrue(Workdays.prepare(Workdays.setRepair(broken, false)).projects.isEmpty())
        var s = broken
        repeat(4) { s = Workdays.nextDay(s, calm).state }
        assertEquals(0, s.lines.first { it.id == line }.outageMonthsLeft)
    }

    /** Absichern glättet die Kosten, der Tagesmarkt schwankt stärker. */
    @Test
    fun buyingAheadSmoothsTheBill() {
        fun bill(t: TradePlan): List<Double> = (0 until 8).flatMap { seed ->
            var s = Workdays.setTrade(Workdays.seeded(GameEngine.start(TestLevels.goldhausen()), seed + 1L).copy(month = 9), t)
            val out = mutableListOf<Double>()
            repeat(60) { s = Workdays.nextDay(s.copy(budgetMio = 50.0, mayorTrust = 90.0), calm).state; s.ops.last!!.let { out += it.tradeMio * 1e6 / Workdays.dayMwh(it.loadKw - it.renewKw) } }
            out.drop(5)
        }
        fun spread(x: List<Double>) = x.average().let { m -> kotlin.math.sqrt(x.map { (it - m) * (it - m) }.average()) }
        val b = TradePlan.entries.associateWith { bill(it) }
        b.forEach { (t, x) -> println("HANDEL $t: im Schnitt ${x.average().toInt()} €/MWh, Streuung ${spread(x).toInt()}") }
        assertTrue(spread(b.getValue(TradePlan.SAFE)) < 0.6 * spread(b.getValue(TradePlan.SPOT)))
        assertEquals(1.0, b.getValue(TradePlan.SAFE).average() / b.getValue(TradePlan.SPOT).average(), 0.1)
    }

    @Test
    fun plantsRunByThemselvesUntilYouStepIn() {
        val s0 = fresh.with(PlantType.GAS to 2000, PlantType.CARNOT to 1000)
        val gas = s0.plants.first { it.id == 9000 }
        assertTrue(!Workdays.manual(s0, gas))
        val off = Workdays.setLevel(s0, gas.id, 0.0)
        assertTrue(Workdays.manual(off, gas) && Workdays.level(off, gas) == 0.0)
        assertEquals(s0, Workdays.setLevel(off, gas.id, null))
        // Ein großer Speicher lädt an billigen und entlädt an teuren Tagen.
        val store = s0.plants.first { it.id == 9001 }
        val modes = (0 until 20).flatMap { d -> (0 until 12).map { m -> Workdays.mode(s0.copy(month = m, ops = s0.ops.copy(day = d)), store) } }.toSet()
        assertTrue("$modes", StorageMode.DISCHARGE in modes && StorageMode.HOLD in modes)
    }
}
