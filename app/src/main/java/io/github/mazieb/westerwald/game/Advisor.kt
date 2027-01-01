package io.github.mazieb.westerwald.game

import java.util.Locale

enum class AdviceKind { REPAIR, BLACKOUT, OVERLOAD, AGING, FEE, ANGER, MONEY, OK, SAVING }

/** Ein Hinweis des Beraters. Beim Antippen springt die Karte zur Station oder Leitung. */
data class Advice(val kind: AdviceKind, val text: String, val stationId: String? = null, val lineId: Int? = null, /** Führt ins Menü Netz › Engpässe. */ val bottlenecks: Boolean = false, /** Führt ins Menü Kosten › Sparen. */ val savings: Boolean = false, /** Ein kurzer Satz, wie ihn die Beraterin sagt. */ val short: String = text)

/**
 * Sagt dem Spieler, was gerade am wichtigsten ist: Defekte, Stromausfälle mit Ursache,
 * volle Trafos und Leitungen, zu hohe Gebühren, knappes Geld.
 */
object Advisor {
    private fun kw(v: Int) = if (v >= 1000) String.format(Locale.GERMANY, "%.1f MW", v / 1000.0) else "$v kW"

    fun euro(mio: Double): String =
        if (mio >= 0.9995) String.format(Locale.GERMANY, "%.1f Mio. €", mio) else "${Math.round(mio * 1000)}.000 €"

    fun tons(t: Double): String = String.format(Locale.GERMANY, "%,.0f t", t)

    fun advise(state: GameState, report: MonthReport?, max: Int = 3, plan: SavingsPlan? = null): List<Advice> {
        val out = mutableListOf<Advice>()
        fun name(id: String) = state.station(id)?.name ?: id

        // 1. Defektes reparieren
        for (st in state.stations.filter { it.outageMonthsLeft > 0 }) {
            if (st.kind == StationKind.INFEED) {
                out += Advice(AdviceKind.BLACKOUT, "Störung im Überlandnetz: Diesen Monat kommt kein Strom von außen. Das behebt sich von selbst.", stationId = st.id, short = "Von außen kommt kein Strom! Das gibt sich von selbst.")
                continue
            }
            val o = BuildOrder.RepairStation(st.id)
            if (GameEngine.isBeingRepaired(state, o)) continue
            out += Advice(AdviceKind.REPAIR, "Trafo defekt: ${name(st.id)}. Reparieren!", stationId = st.id, short = "Trafo kaputt: ${name(st.id)}!")
        }
        for (p in state.plants.filter { it.needsRepair }) {
            if (GameEngine.isBeingRepaired(state, BuildOrder.RepairPlant(p.id))) continue
            out += Advice(AdviceKind.REPAIR, "${p.type.label} (${kw(p.capacityKw)}) defekt${if (Ground.isFar(state, p.stationId)) " ${p.region?.place ?: "in der Ferne"}" else " bei ${name(p.stationId)}"}. Reparieren!", stationId = p.stationId, short = "${p.type.label} kaputt!")
        }
        for (l in state.lines.filter { it.outageMonthsLeft > 0 }) {
            if (GameEngine.isBeingRepaired(state, BuildOrder.RepairLine(l.id))) continue
            out += Advice(AdviceKind.REPAIR, "Leitung defekt: ${name(l.from)} – ${name(l.to)}. Reparieren!", lineId = l.id, short = "Leitung kaputt: ${name(l.to)}!")
        }

        if (report != null) {

            // 2. Stromausfälle mit Ursache. Derselbe Text steht unter Netz › Engpässe.
            for (o in Outages.analyze(state, report)) {
                val broken = o.cause == OutageCause.BROKEN
                val stillDown = state.lines.any { it.id == o.lineId && it.outageMonthsLeft > 0 } || state.stations.any { it.id == o.causeStationId && it.outageMonthsLeft > 0 }
                // Ist das defekte Teil noch defekt, steht es schon bei den Reparaturen.
                if (broken && stillDown && out.any { it.kind == AdviceKind.REPAIR && (it.lineId ?: it.stationId) == (o.lineId ?: o.causeStationId) }) continue
                val where = when (o.stationIds.size) {
                    0 -> "im Umland"
                    1 -> "bei ${name(o.stationIds.first())}"
                    else -> "in ${o.stationIds.size} Ortsnetzen"
                }
                out += Advice(AdviceKind.BLACKOUT, "Stromausfall $where (${Outages.kw(o.missingKw)} fehlten): ${o.reason} ${o.advice}",
                    stationId = if (o.lineId != null) null else o.stationIds.firstOrNull() ?: o.causeStationId, lineId = o.lineId,
                    short = "Stromausfall $where! ${Outages.kw(o.missingKw)} fehlten.")
            }

            // 3. Flaschenhälse, an denen noch nicht gebaut wird
            val open = Bottlenecks.analyze(state, report, withTimes = false).filter { !it.broken && !Bottlenecks.inProgress(state, it) }
            open.firstOrNull()?.let { worst ->
                val how = when {
                    worst.forecastMonth != null && (worst.util ?: 0.0) < 0.85 -> "wird bald zu klein"
                    else -> "${((worst.util ?: 0.0) * 100).toInt()} % ausgelastet"
                }
                val count = if (open.size == 1) "1 Flaschenhals" else "${open.size} Flaschenhälse"
                out += Advice(AdviceKind.OVERLOAD, "$count gefunden, am engsten: ${worst.title}, $how. Hier tippen zum Ausbauen (Netz › Engpässe).", bottlenecks = true,
                    short = (if (open.size == 1) "Hier wird es eng: " else "$count! Zuerst: ") + "${worst.title}.")
            }

            // 4. Gebühren
            if (report.stations.any { it.feePenalty >= 20.0 }) {
                out += Advice(AdviceKind.FEE, "Zu teuer finden ihren Vertrag: ${Contracts.bills(state).filter { Contracts.excess(it) >= 0.1 }.joinToString(" und ") { it.group.label }.ifEmpty { "die Kunden" }}. Preise senken unter Kosten › Verträge.", short = "Den Kunden ist der Strom zu teuer.")
            }
        }

        // 4a. Alte Kraftwerke: Optionen im Menü Bauen
        state.plants.filter { it.remainingMonths <= 24 && it.rule.kind == LifeRule.ASK && !GameEngine.plantBusy(state, it.id) }.minByOrNull { it.remainingMonths }?.let { p ->
            val txt = if (p.remainingMonths < 0) "über der Lebensdauer und fällt oft aus" else "erreicht in ${p.remainingMonths} Monaten das Lebensende"
            out += Advice(AdviceKind.AGING, "${p.type.label} (${kw(p.capacityKw)}) $txt. Menü Bauen › Kraftwerke: Revision, Neubau oder Abbruch wählen, am besten gleich als Regel.", stationId = p.stationId,
                short = "${p.type.label} ist alt. Was machen wir damit?")
        }

        // 4b. Wutbürger
        val angry = Society.angryTotal(state)
        if (angry >= 4) {
            val worst = state.anger.maxByOrNull { it.value }?.key
            out += Advice(AdviceKind.ANGER, "$angry Wutbürger, vor allem wegen „${worst?.label}“. Im Menü Politik gibt es Gegenmittel (Image-Kampagne, Runder Tisch).", short = "$angry Wutbürger! Grund: ${worst?.label}.")
        }

        // 5. Geld
        if (state.budgetMio < 1.0) {
            out += Advice(AdviceKind.MONEY, "Das Geld wird knapp. Erhöhe die Preise (Kosten › Verträge) oder baue vorerst nichts.", short = "Die Kasse ist fast leer!")
        }

        if (out.isEmpty()) out += Advice(AdviceKind.OK, "Alles in Ordnung. Der Bedarf wächst jeden Monat: plane voraus.")
        // 6. Kosten und CO₂ zusammen senken
        plan?.takeIf { it.steps.isNotEmpty() }?.let { p ->
            val n = if (p.steps.size == 1) "Eine Maßnahme senkt" else "${p.steps.size} Maßnahmen senken"
            val wait = if (p.missingMio > 0) String.format(Locale.GERMANY, " Dafür fehlen noch %.1f Mio. €.", p.missingMio) else ""
            out += Advice(AdviceKind.SAVING, "Sparplan: $n deine Kosten um ${euro(p.savedMio)}" +
                (if (p.co2Tons >= 1) " und das CO₂ um ${tons(p.co2Tons)}" else "") + " im Monat.$wait Hier tippen (Kosten › Sparen).", savings = true,
                short = "Ich kann dir ${euro(p.savedMio)} im Monat sparen.")
        }
        val sorted = out.sortedBy { it.kind.ordinal }
        // Hinweise auf Flaschenhälse und Sparplan bleiben auch dann sichtbar, wenn Reparaturen die ersten Plätze füllen.
        return sorted.take(max) + sorted.drop(max).filter { it.bottlenecks || it.savings }
    }
}
