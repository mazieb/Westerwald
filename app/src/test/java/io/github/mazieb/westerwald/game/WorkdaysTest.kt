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
        while (report == null) Workdays.nextDay(Workdays.closeGap(s), calm).let { s = it.state; report = it.month }
        assertEquals(start + report!!.netMio, s.budgetMio, 1e-9)
        assertTrue(report!!.staffMio > 0)
    }

    @Test
    fun planningBeatsLettingItSlide() {
        fun month(plan: (GameState) -> GameState): Double {
            var s = fresh
            var r: MonthReport? = null
            while (r == null) Workdays.nextDay(plan(s), calm).let { s = it.state; r = it.month }
            return r!!.netMio
        }
        val careful = month(Workdays::closeGap)
        val lazy = month { it }
        assertTrue("$careful $lazy", careful > lazy + 0.01)
        var s = fresh
        while (s.month == 0) s = Workdays.skip(s, calm).state
        assertTrue("Vorspulen kostet etwas, ist aber besser als nichts tun", s.budgetMio - fresh.budgetMio in lazy..careful)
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
        val s1 = Workdays.nextDay(s0, calm).state
        assertTrue(drawn > 0)
        assertEquals(before + drawn * p.type.storageEfficiency, Workdays.storedMwh(s1, p), 1e-6)
        var s = Workdays.setMode(s1, 9000, StorageMode.DISCHARGE)
        repeat(5) { s = Workdays.nextDay(s, calm).state }
        assertEquals(0.0, Workdays.storedMwh(s, p), 1e-6)
        assertEquals("Leerer Speicher liefert nichts", 0.0, Workdays.storageKw(s, p), 1e-9)
    }

    @Test
    fun blocksDeliverNextWeek() {
        val s0 = Workdays.buyBlock(fresh, 2000.0)
        assertEquals(0.0, Workdays.plan(s0).blockKw, 0.0)
        var s = s0
        repeat(5) { s = Workdays.nextDay(s, calm).state }
        assertEquals(2000.0, Workdays.plan(s).blockKw, 1e-6)
        repeat(5) { s = Workdays.nextDay(s, calm).state }
        assertEquals(0.0, Workdays.plan(s).blockKw, 0.0)
    }

    @Test
    fun withoutLinkNobodyTrades() {
        val dark = fresh.copy(stations = fresh.stations.map { if (it.kind == StationKind.INFEED) it.copy(outageMonthsLeft = 1) else it })
        assertEquals(0.0, Workdays.setDayAhead(dark, 5000.0).ops.dayAheadKw, 0.0)
        assertEquals(0.0, Workdays.plan(dark).importRoomKw, 0.0)
        assertEquals(dark, Workdays.buyBlock(dark, 1000.0))
    }

    @Test
    fun teamRepairsInThreeDays() {
        val line = fresh.lines.first { it.voltage == Voltage.MV }
        val broken = fresh.copy(lines = fresh.lines.map { if (it.id == line.id) it.copy(outageMonthsLeft = 6) else it })
        var s = (GameEngine.place(broken, BuildOrder.RepairLine(line.id)) as PlaceResult.Placed).state
        s = Workdays.assign(s, 1, TeamTask.PROJECT, s.projects.single().id)
        repeat(3) { s = Workdays.nextDay(s, calm).state }
        assertEquals(0, s.lines.first { it.id == line.id }.outageMonthsLeft)
        assertTrue(s.projects.isEmpty())
        assertEquals(TeamTask.STANDBY, s.ops.teams.first { it.id == 1 }.task)
    }

    @Test
    fun workTiresAndMaintenanceHelps() {
        fun play(task: TeamTask): GameState {
            var s = fresh.copy(ops = fresh.ops.copy(teams = listOf(Team(1, "A", task = task))))
            repeat(15) { s = Workdays.nextDay(s, calm).state }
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
                // Ein sorgsamer Betrieb: müde Trupps bekommen frei, Defektes wird repariert.
                if (daily) for (t in s.ops.teams) s = when {
                    t.fatigue > 65 -> Workdays.assign(s, t.id, TeamTask.REST)
                    t.task == TeamTask.REST && t.fatigue < 25 -> Workdays.assign(s, t.id, listOf(TeamTask.GRID, TeamTask.PLANTS, TeamTask.STANDBY)[(t.id - 1) % 3])
                    else -> s
                }
                s = GameEngine.repairAll(s)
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
}
