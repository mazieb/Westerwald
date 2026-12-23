package io.github.mazieb.westerwald.game

import java.util.Locale

enum class AdviceKind { REPAIR, BLACKOUT, OVERLOAD, AGING, FEE, ANGER, MONEY, OK }

/** Ein Hinweis des Beraters. Beim Antippen springt die Karte zur Station oder Leitung. */
data class Advice(val kind: AdviceKind, val text: String, val stationId: String? = null, val lineId: Int? = null)

/**
 * Sagt dem Spieler, was gerade am wichtigsten ist: Defekte, Stromausfälle mit Ursache,
 * volle Trafos und Leitungen, zu hohe Gebühren, knappes Geld.
 */
object Advisor {
    private fun kw(v: Int) = if (v >= 1000) String.format(Locale.GERMANY, "%.1f MW", v / 1000.0) else "$v kW"

    fun advise(state: GameState, report: MonthReport?, max: Int = 3): List<Advice> {
        val out = mutableListOf<Advice>()
        fun name(id: String) = state.station(id)?.name ?: id

        // 1. Defektes reparieren
        for (st in state.stations.filter { it.outageMonthsLeft > 0 }) {
            if (st.kind == StationKind.INFEED) {
                out += Advice(AdviceKind.BLACKOUT, "Störung im Überlandnetz: Diesen Monat kommt kein Strom von außen. Das behebt sich von selbst.", stationId = st.id)
                continue
            }
            val o = BuildOrder.RepairStation(st.id)
            if (GameEngine.isBeingRepaired(state, o)) continue
            out += Advice(AdviceKind.REPAIR, "Trafo defekt: ${name(st.id)}. Reparieren!", stationId = st.id)
        }
        for (p in state.plants.filter { it.outageMonthsLeft > 0 }) {
            if (GameEngine.isBeingRepaired(state, BuildOrder.RepairPlant(p.id))) continue
            out += Advice(AdviceKind.REPAIR, "${p.type.label} (${kw(p.capacityKw)}) defekt bei ${name(p.stationId)}. Reparieren!", stationId = p.stationId)
        }
        for (l in state.lines.filter { it.outageMonthsLeft > 0 }) {
            if (GameEngine.isBeingRepaired(state, BuildOrder.RepairLine(l.id))) continue
            out += Advice(AdviceKind.REPAIR, "Leitung defekt: ${name(l.from)} – ${name(l.to)}. Reparieren!", lineId = l.id)
        }

        if (report != null) {
            val trafoUtil = report.transformerUtilization
            val fullLines = report.lineUtilization.filterValues { it >= 0.999 }.keys
            val covered = mutableSetOf<String>()
            val infeedFull = state.stations.any { it.kind == StationKind.INFEED && (trafoUtil[it.id] ?: 0.0) >= 0.999 }

            // 2. Stromausfälle mit Ursache
            for (sr in report.stations.filter { it.demandKw - it.servedKw > 0 && it.servedKw < it.demandKw * 0.98 }
                .sortedByDescending { it.demandKw - it.servedKw }) {
                val st = state.station(sr.stationId) ?: continue
                val missing = kw(sr.demandKw - sr.servedKw)
                val fullLine = state.lines.firstOrNull { (it.from == st.id || it.to == st.id) && it.id in fullLines }
                val text = when {
                    st.outageMonthsLeft > 0 -> continue
                    (trafoUtil[st.id] ?: 0.0) >= 0.999 -> { covered += st.id; "Stromausfall bei ${name(st.id)} ($missing fehlen): Trafo zu klein. Trafo ausbauen!" }
                    fullLine != null -> "Stromausfall bei ${name(st.id)} ($missing fehlen): Leitung zur Station ist voll. Leitung verstärken (Menü Netz › Engpässe)!"
                    infeedFull -> "Stromausfall bei ${name(st.id)} ($missing fehlen): Der Anschluss ans Überlandnetz ist voll. Ausbauen (Menü Netz › Engpässe) oder eigene Kraftwerke bauen!"
                    else -> "Stromausfall bei ${name(st.id)} ($missing fehlen): zu wenig Strom im Netz. Kraftwerk oder Speicher bauen, oder Dach-PV fördern (Politik)!"
                }
                out += Advice(AdviceKind.BLACKOUT, text, stationId = st.id)
            }

            // 3. Volle und fast volle Trafos
            for ((id, u) in trafoUtil.entries.sortedByDescending { it.value }) {
                val st = state.station(id) ?: continue
                if (id in covered) continue
                if (u >= 0.999) out += Advice(AdviceKind.OVERLOAD, "Trafo ${name(id)} ist voll. Ausbauen, sonst gibt es Ausfälle!", stationId = id)
                else if (u >= 0.85) out += Advice(AdviceKind.OVERLOAD, "Trafo ${name(id)} ist zu ${(u * 100).toInt()} % ausgelastet. Der Bedarf wächst: bald ausbauen.", stationId = id)
            }

            // 4. Gebühren
            if (report.stations.any { it.feePenalty >= 20.0 }) {
                out += Advice(AdviceKind.FEE, "Die Gebühr ärgert die Bewohner. Senke sie, wenn das Geld reicht.")
            }
        }

        // 4a. Alte Kraftwerke: Optionen im Menü Bauen
        state.plants.filter { it.remainingMonths <= 24 && it.rule.kind == LifeRule.ASK && !GameEngine.plantBusy(state, it.id) }.minByOrNull { it.remainingMonths }?.let { p ->
            val txt = if (p.remainingMonths < 0) "über der Lebensdauer und fällt oft aus" else "erreicht in ${p.remainingMonths} Monaten das Lebensende"
            out += Advice(AdviceKind.AGING, "${p.type.label} (${kw(p.capacityKw)}) bei ${name(p.stationId)} $txt. Menü Bauen › Kraftwerke: Revision, Neubau oder Abbruch wählen, am besten gleich als Regel.", stationId = p.stationId)
        }

        // 4b. Wutbürger
        val angry = Society.angryTotal(state)
        if (angry >= 4) {
            val worst = state.anger.maxByOrNull { it.value }?.key
            out += Advice(AdviceKind.ANGER, "$angry Wutbürger, vor allem wegen „${worst?.label}“. Im Menü Politik gibt es Gegenmittel (Image-Kampagne, Runder Tisch).")
        }

        // 5. Geld
        if (state.budgetMio < 1.0) {
            out += Advice(AdviceKind.MONEY, "Das Geld wird knapp. Erhöhe die Gebühr oder baue vorerst nichts.")
        }

        if (out.isEmpty()) out += Advice(AdviceKind.OK, "Alles in Ordnung. Der Bedarf wächst jeden Monat: plane voraus.")
        return out.sortedBy { it.kind.ordinal }.take(max)
    }
}
