package io.github.mazieb.westerwald.game

import kotlin.math.max
import kotlin.random.Random

/** Automatische Spieler für Langzeit-Simulationen. Sie handeln wie Menschen: einmal im Monat, nur mit Aktionen aus der Oberfläche. */
enum class Style {
    /** Drückt nur „Nächster Monat“. */
    IDLE,
    /** Repariert und baut aus, was schon voll ist. Keine Technik, keine Politik. */
    CASUAL,
    /** Vorausschauend und grün: Politik, Technik, Wind, Solar, Speicher, Kredite, Neubau-Regeln. */
    GREEN,
    /** Vorausschauend, setzt aber auf Gas und Kohle. */
    FOSSIL,
    /** Hohe Gebühr, spart alles, baut nur im Notfall. */
    HOARDER,
}

object SimPlayers {
    private fun GameState.tryPlace(o: BuildOrder): GameState =
        (GameEngine.place(this, o) as? PlaceResult.Placed)?.state ?: this

    private fun repair(s0: GameState): GameState {
        var s = s0
        for (p in s.plants.filter { it.outageMonthsLeft > 0 }) s = s.tryPlace(BuildOrder.RepairPlant(p.id))
        for (l in s.lines.filter { it.outageMonthsLeft > 0 }) s = s.tryPlace(BuildOrder.RepairLine(l.id))
        for (st in s.stations.filter { it.outageMonthsLeft > 0 && it.kind != StationKind.INFEED }) s = s.tryPlace(BuildOrder.RepairStation(st.id))
        return s
    }

    private fun upgrades(s0: GameState, r: MonthReport?, limit: Double, months: Int): GameState {
        var s = s0
        val soon = if (months > 0) Planner.stationOverloads(s, months).map { it.stationId }.toSet() else emptySet()
        for (st in s.stations.sortedBy { it.kind.ordinal }) {
            val u = r?.transformerUtilization?.get(st.id) ?: 0.0
            if (u < limit && st.id !in soon) continue
            if (s.projects.any { (it.order as? BuildOrder.UpgradeTransformer)?.stationId == st.id }) continue
            val range = Placement.upgradeRange(st.kind)
            val add = (st.transformerKw / 2 / range.step * range.step).coerceIn(range.min, range.max)
            s = s.tryPlace(BuildOrder.UpgradeTransformer(st.id, add))
        }
        for (l in s.lines) {
            if ((r?.lineUtilization?.get(l.id) ?: 0.0) < limit) continue
            if (s.projects.any { (it.order as? BuildOrder.UpgradeLine)?.lineId == l.id }) continue
            val range = Placement.lineRange(l.voltage)
            val add = (l.capacityKw / 2 / range.step * range.step).coerceIn(range.step, range.max)
            s = s.tryPlace(BuildOrder.UpgradeLine(l.id, add))
        }
        return s
    }

    private fun nextTech(s: GameState, reserve: Double): Tech? = Tech.entries.filter { t ->
        !s.has(t) && t !in s.research && s.month >= t.fromMonth && t.requires.all { s.has(it) } && t.costMio < s.budgetMio - reserve
    }.minByOrNull { it.costMio }

    /** Baut so groß wie gewünscht, notfalls kleiner, damit [reserve] auf dem Konto bleibt. */
    private fun build(s: GameState, type: PlantType, wishKw: Int, reserve: Double): GameState {
        // Erst vor Ort, und wenn kein Platz ist, in der Ferne.
        val uw = s.stations.filter { it.kind != StationKind.SECONDARY }.sortedByDescending { it.kind.ordinal }
            .firstOrNull { Ground.range(s, type, it.id) != null } ?: return s
        val range = Ground.range(s, type, uw.id)!!
        val debt = s.debts.sumOf { it.remainingMio }
        var kw = (wishKw / range.step * range.step).coerceIn(range.min, range.max)
        while (kw >= range.min) {
            val o = BuildOrder.BuildPlant(type, uw.id, kw)
            val cost = GameEngine.orderCost(s, o) ?: return s
            for (f in listOf(Financing.CITIZENS, Financing.LOAN, Financing.CASH)) {
                val share = GameEngine.financingShare(f, type, cost)
                if (share < 0 || s.budgetMio - cost * (1 - share) < reserve) continue
                if (f == Financing.LOAN && debt + cost * share > s.regYear.usualRevenueMio * 12) continue
                return s.tryPlace(o.copy(financing = f))
            }
            if (kw == range.min) return s
            kw = (kw * 2 / 3 / range.step * range.step).coerceAtLeast(range.min)
        }
        return s
    }

    private fun fee(s: GameState, r: MonthReport?, style: Style): GameState {
        val ref = s.fairFee
        val target = when {
            style == Style.IDLE -> return s
            style == Style.HOARDER -> ref + 40
            s.budgetMio < 0.5 -> ref + 40
            s.budgetMio < 2.0 && (r?.netMio ?: 0.0) < 0.0 -> ref + 20
            else -> ref
        }
        return GameEngine.setFee(s, target)
    }

    fun act(s0: GameState, r: MonthReport?, style: Style): GameState {
        if (style == Style.IDLE) return s0
        var s = repair(fee(s0, r, style))
        if (s.zoneOffer) s = GameEngine.answerZone(s, style != Style.HOARDER)
        when (style) {
            Style.CASUAL, Style.HOARDER -> {
                s = upgrades(s, r, 0.95, 0)
                for (p in s.plants) if (p.rule.kind == LifeRule.ASK) s = GameEngine.setRule(s, p.id, PlantRule(LifeRule.EXTEND))
            }
            else -> {
                val reserve = max(2.0, 2.0 * (r?.revenueMio ?: 0.0))
                s = upgrades(s, r, 0.85, 12)
                // Reicht das Geld für volle Trafos oder Leitungen nicht, hilft die Bank.
                val full = (r?.transformerUtilization?.values.orEmpty() + r?.lineUtilization?.values.orEmpty()).any { it >= 0.999 }
                if (full && s.budgetMio < reserve / 2 && Economy.bankLoanAllowed(s)) s = upgrades(Economy.takeBankLoan(s), r, 0.95, 0)
                for (p in s.plants) if (p.rule.kind == LifeRule.ASK) s = GameEngine.setRule(s, p.id, PlantRule(LifeRule.REBUILD, financing = Financing.LOAN))
                for (t in listOf(Trend.PV, Trend.WALLBOX, Trend.HEAT_PUMP, Trend.SAVING, Trend.HOME_STORAGE))
                    s = GameEngine.setPolicy(s, t, if (style == Style.GREEN && s.budgetMio > 1.0) 2 else 1)
                if (Society.angryTotal(s) >= 4) for (m in listOf(Measure.ROUND_TABLE, Measure.COOPERATIVE, Measure.IMAGE_CAMPAIGN))
                    (Society.applyMeasure(s, m) as? PlaceResult.Placed)?.let { if (s.budgetMio > 1.0) s = it.state }
                if (s.budgetMio > reserve + 1.0 && s.research.isEmpty()) nextTech(s, reserve)?.let { t ->
                    (GameEngine.research(s, t) as? PlaceResult.Placed)?.let { s = it.state }
                }
                if (s.has(Tech.SMART_METER) && !s.autoRepair) s = GameEngine.setAutomation(s, true, 1.0)
                val building = s.projects.count { it.order is BuildOrder.BuildPlant }
                val demand = r?.demandKw ?: 8000
                if (building == 0 && s.month >= 3) {
                    val kwOf = { t: PlantType -> s.plants.filter { it.type == t }.sumOf { it.capacityKw } }
                    val size = max(1500, demand / 5)
                    if (style == Style.GREEN) {
                        val want = when {
                            kwOf(PlantType.WIND) + 2 * kwOf(PlantType.OFFSHORE) < demand * 1.2 ->
                                if (Ground.freeKw(s, PlantType.WIND, "uw") >= 6000) PlantType.WIND else PlantType.OFFSHORE
                            kwOf(PlantType.BATTERY) < demand * 0.4 -> PlantType.BATTERY
                            kwOf(PlantType.SOLAR) < demand * 1.0 -> PlantType.SOLAR
                            kwOf(PlantType.BIOGAS) < demand * 0.15 -> PlantType.BIOGAS
                            kwOf(PlantType.GEOTHERMAL) < demand * 0.25 -> PlantType.GEOTHERMAL
                            else -> null
                        }
                        if (want != null) s = build(s, want, size, reserve / 2)
                    } else if (kwOf(PlantType.GAS) + kwOf(PlantType.COAL) < demand * 0.8) {
                        s = build(s, if (kwOf(PlantType.GAS) <= kwOf(PlantType.COAL)) PlantType.GAS else PlantType.COAL, max(size, 5000), reserve / 2)
                    }
                }
            }
        }
        return s
    }

    data class Term(
        val round: Int, val outcome: Outcome, val trust: Double, val budget: Double, val netPerMonth: Double, val served: Double,
        val demandMw: Double, val co2: Double, val autarky: Double, val techs: Int, val zone: Int, val spent: Double, val fee: Int,
        val revenue: Double, val report: MonthReport,
    )

    /** Spielt bis zur Abwahl, Pleite oder [maxTerms] Amtszeiten. */
    fun play(start: GameState, style: Style, seed: Int, maxTerms: Int, fixed: Scenario? = null): Pair<List<Term>, GameState> {
        var s = start
        val rnd = Random(seed)
        var last: MonthReport? = null
        val out = mutableListOf<Term>()
        while (out.size < maxTerms) {
            var net = 0.0; var dem = 0.0; var srv = 0.0; var rev = 0.0; var n = 0
            val spent0 = s.spentOnBuildingMio
            val round = s.round
            while (s.outcome == Outcome.RUNNING) {
                s = act(s, last, style)
                val r = GameEngine.endMonth(s, rnd)
                s = r.state; last = r.report
                net += r.report.netMio; dem += r.report.demandKw; srv += r.report.servedKw; rev += r.report.revenueMio; n++
            }
            out += Term(round, s.outcome, s.mayorTrust, s.budgetMio, net / n, srv / dem, dem / n / 1000, s.metrics.co2ReductionPct,
                s.metrics.autarky, s.techs.size, s.zone, s.spentOnBuildingMio - spent0, s.feePerMwh, rev / n, last!!)
            if (s.outcome != Outcome.REELECTED) break
            s = GameEngine.nextTerm(s, fixed ?: Scenario.entries[rnd.nextInt(Scenario.entries.size)])
        }
        return out to s
    }

    fun table(name: String, runs: List<List<Term>>, terms: Int): String = buildString {
        appendLine("== $name (${runs.size} Spiele)")
        appendLine("Amt  dabei wieder pleite Vertr  Konto  Netto  Umsatz versorgt  Last  CO2  Autark Tech Zone  Bau Gebühr")
        for (t in 0 until terms) {
            val x = runs.mapNotNull { it.getOrNull(t) }
            if (x.isEmpty()) break
            fun med(f: (Term) -> Double) = x.map(f).sorted()[x.size / 2]
            appendLine("%3d  %4d  %4d  %4d   %5.1f %6.1f %6.2f %6.2f  %6.3f %6.1f %4.0f %5.2f %4.0f %4.0f %6.1f %4.0f".format(
                t + 1, x.size, x.count { it.outcome == Outcome.REELECTED }, x.count { it.outcome == Outcome.BANKRUPT }, med { it.trust }, med { it.budget },
                med { it.netPerMonth }, med { it.revenue }, med { it.served }, med { it.demandMw }, med { it.co2 }, med { it.autarky },
                med { it.techs.toDouble() }, med { it.zone.toDouble() }, med { it.spent }, med { it.fee.toDouble() }))
        }
    }
}
