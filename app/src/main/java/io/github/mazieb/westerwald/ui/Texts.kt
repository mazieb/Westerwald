package io.github.mazieb.westerwald.ui

import java.util.Locale
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.GameEvent
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Ground
import io.github.mazieb.westerwald.game.Outcome
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.Plant
import io.github.mazieb.westerwald.game.Region
import io.github.mazieb.westerwald.game.Deal
import io.github.mazieb.westerwald.game.RejectReason
import io.github.mazieb.westerwald.game.Voltage

/** Alle deutschen Spieltexte, die aus Spielzuständen entstehen. */
object Texts {
    val monthNames = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez")

    fun date(month: Int): String = "${monthNames[month % 12]} · Jahr ${month / 12 + 1}"

    fun mio(value: Double): String = String.format(Locale.GERMANY, "%.2f Mio. €", value)

    fun rate(yearly: Double): String = String.format(Locale.GERMANY, "%.1f %%", yearly * 100)

    fun percent(fraction: Double): String = "${(fraction * 100).toInt()} %"

    /** Leistung in kW oder MW, je nach Größe. */
    fun power(kw: Number): String {
        val v = kw.toDouble()
        return if (kotlin.math.abs(v) >= 1000) String.format(Locale.GERMANY, "%.1f MW", v / 1000.0)
        else String.format(Locale.GERMANY, "%.0f kW", v)
    }

    fun distance(m: Double): String =
        if (m >= 1000) String.format(Locale.GERMANY, "%.1f km", m / 1000.0) else String.format(Locale.GERMANY, "%.0f m", m)

    /** Kleine Beträge in Euro (auf 100 gerundet), große in Mio. Euro. */
    fun money(mio: Double): String =
        if (kotlin.math.abs(mio) >= 0.9995) mio(mio) else String.format(Locale.GERMANY, "%,d €", Math.round(mio * 1e4) * 100)

    fun energy(kwh: Double): String =
        if (kwh >= 1000) String.format(Locale.GERMANY, if (kwh >= 100_000) "%,.0f MWh" else "%.1f MWh", kwh / 1000) else String.format(Locale.GERMANY, "%.0f kWh", kwh)

    /** Name der Detailstufe, die bei diesem Maßstab (Meter pro dp) angezeigt wird. */
    fun levelName(metersPerDp: Float): String = when {
        metersPerDp > MapLod.MV_VISIBLE -> "EBENE ${Voltage.HV.label} · Überlandnetz, Kraftwerke"
        metersPerDp > MapLod.BUILDINGS_VISIBLE -> "EBENE ${Voltage.MV.label} · Orte, Ortsnetzstationen"
        else -> "EBENE ${Voltage.LV.label} · Straßen, Häuser"
    }

    fun hint(type: PlantType): String = when (type) {
        PlantType.COAL -> "Zuverlässig, aber viel Dreck. Wird mit dem CO₂-Preis immer teurer"
        PlantType.GAS -> "Zuverlässig und sauberer als Kohle. Der Brennstoffpreis schwankt stark"
        PlantType.WIND -> "Sauber, im Winter stärker, schwankt. Gute Windflächen sind knapp"
        PlantType.OFFSHORE -> "Anteil an einem Windpark in der Nordsee. Fast doppelt so viel Ertrag wie an Land, aber teuer und nur über das Überlandnetz"
        PlantType.SOLAR -> "Sauber und schnell gebaut, im Sommer stärker"
        PlantType.BATTERY -> "Fängt Lastspitzen ab, speist zu Spitzenzeiten ein. Stabilisiert das Netz, ersetzt aber keine Erzeugung"
        PlantType.SEASONAL -> "Hebt Sommerstrom für den Winter auf. Lädt nur mit Überschuss aus Wind und Solar, teuer und langsam gebaut"
        PlantType.PUMPED -> "Pumpt bei Überschuss Wasser hoch und holt den Strom bei Bedarf zurück. Reicht rund 8 Stunden, teuer und langsam gebaut, hält Jahrzehnte"
        PlantType.FLOW -> "Batterie mit Flüssigkeitstanks. Reicht rund 10 Stunden und hält länger als eine Großbatterie"
        PlantType.LIQUID_AIR -> "Speichert Strom als tiefgekühlte Luft. Reicht rund 12 Stunden, verliert knapp die Hälfte"
        PlantType.CARNOT -> "Speichert Strom als Hitze in Salz. Reicht rund 24 Stunden, verliert mehr als die Hälfte"
        PlantType.HYDRO -> "Gleichmäßig und ohne CO₂, im Winter stärker. Nur wo ein Bach genug Wasser führt, hält sehr lange"
        PlantType.BIOGAS -> "Regelbar und fast klimaneutral, hilft bei Flaute. Brennstoff kostet, Geruch stört Nachbarn"
        PlantType.GEOTHERMAL -> "Liefert rund um die Uhr ohne CO₂. Sehr teuer und lange Bauzeit, dafür verlässliche Grundlast"
        PlantType.SMR -> "Rund um die Uhr und CO₂-arm. Extrem teuer, lange Bauzeit, viele sind dagegen"
        PlantType.FUSION -> "Rund um die Uhr, ohne CO₂. Kosten und Leistung sind reine Annahmen"
    }

    fun reason(reason: RejectReason): String = when (reason) {
        RejectReason.GAME_OVER -> "Das Spiel ist vorbei."
        RejectReason.UNKNOWN_STATION -> "Unbekannte Station."
        RejectReason.SAME_STATION -> "Start und Ziel müssen verschieden sein."
        RejectReason.NOT_ALLOWED -> "Das ist hier technisch nicht möglich."
        RejectReason.INVALID_CAPACITY -> "Ungültige Leistung."
        RejectReason.NO_SPACE -> "Dafür fehlt der Platz."
        RejectReason.NOT_ENOUGH_MONEY -> "Dafür fehlt das Geld."
    }

    fun outcomeTitle(outcome: Outcome): String = when (outcome) {
        Outcome.REELECTED -> "Wiedergewählt!"
        Outcome.VOTED_OUT -> "Abgewählt"
        Outcome.BANKRUPT -> "Pleite"
        Outcome.RUNNING -> ""
    }

    fun outcomeText(outcome: Outcome): String = when (outcome) {
        Outcome.REELECTED -> "Die Bürger und der Bürgermeister vertrauen dir. Das Netz hat die Amtszeit überstanden. Weiter geht's mit der nächsten Runde: dasselbe Netz, mehr Startgeld, aber ein strengeres Klimaziel und eine neue Weltlage."
        Outcome.VOTED_OUT -> "Das Vertrauen war am Ende der Amtszeit zu gering. Zu viele Ausfälle oder zu teure Verträge?"
        Outcome.BANKRUPT -> "Die Gemeinde hat zu viele Schulden und kann nichts mehr bezahlen."
        Outcome.RUNNING -> ""
    }

    private fun line(state: GameState, id: Int): String =
        state.lines.firstOrNull { it.id == id }?.let { "${state.station(it.from)?.name ?: it.from} – ${state.station(it.to)?.name ?: it.to}" } ?: "?"

    /** Wo eine Anlage steht, zum Einsetzen nach ihrem Namen. */
    fun at(state: GameState, stationId: String, type: PlantType): String = when {
        !Ground.isFar(state, stationId) -> "bei ${state.station(stationId)?.name ?: stationId}"
        type == PlantType.OFFSHORE -> "in der Nordsee"
        else -> "in der Ferne"
    }

    /** Wie oben, mit Region und Beteiligung. */
    fun at(state: GameState, p: Plant): String = far(p.region, p.deal) ?: at(state, p.stationId, p.type)

    private fun at(state: GameState, o: BuildOrder.BuildPlant): String = far(o.region, o.deal) ?: at(state, o.stationId, o.type)

    private fun far(r: Region?, d: Deal): String? = r?.let { it.place + if (d == Deal.OWN) "" else " (${d.label})" }

    fun projectName(o: BuildOrder, state: GameState): String {
        fun st(id: String) = state.station(id)?.name ?: id
        return when (o) {
            is BuildOrder.BuildPlant -> "${o.type.label} (${power(o.capacityKw)}) ${at(state, o)}"
            is BuildOrder.BuildLine -> "Leitung ${st(o.from)} – ${st(o.to)} (${power(o.capacityKw)})"
            is BuildOrder.UpgradeTransformer -> "Trafo ${st(o.stationId)} +${power(o.addKw)}"
            is BuildOrder.UpgradeLine -> "Leitung ${line(state, o.lineId)} verstärken +${power(o.addKw)}"
            is BuildOrder.Repower -> "Neubau statt ${state.plants.firstOrNull { it.id == o.plantId }?.type?.label ?: "Kraftwerk"}: ${o.type.label} (${power(o.capacityKw)})"
            is BuildOrder.Extend -> "Revision ${state.plants.firstOrNull { it.id == o.plantId }?.type?.label ?: "Kraftwerk"} (+3 Jahre)"
            is BuildOrder.Decommission -> "Rückbau ${state.plants.firstOrNull { it.id == o.plantId }?.type?.label ?: "Kraftwerk"}"
            is BuildOrder.RepairPlant -> "Reparatur ${state.plants.firstOrNull { it.id == o.plantId }?.type?.label ?: "Kraftwerk"}"
            is BuildOrder.RepairLine -> "Reparatur Leitung"
            is BuildOrder.RepairStation -> "Reparatur Trafo ${st(o.stationId)}"
        }
    }

    const val INTRO_TITLE = "Willkommen in Goldhausen"

    fun intro(termMonths: Int, reelectionTrust: Int) = """
ZIEL: Sorge $termMonths Monate lang dafür, dass der Strom immer reicht. Hat der Bürgermeister am Ende mindestens $reelectionTrust % Vertrauen in dich, wirst du wiedergewählt.

SO GEHT'S
• Tippe auf Stationen und Leitungen. Mit zwei Fingern zoomst du.
• Oben findest du die Menüs: Bauen, Netz (Engpässe, Analyse und Zustand), Kosten, Politik und Technik.
• Kraftwerke und Speicher baust du zentral am Umspannwerk. Große Anlagen kannst du über einen Kredit finanzieren, grüne Technik auch mit Bürgerbeteiligung. In den Ortsnetzen wächst Dach-PV über die Politik.
• Platz, Wind und Wasser sind hier knapp. Unter Bauen › Deutschland findest du Regionen, in denen es besser passt: allein, im Verbund mit anderen Stadtwerken oder über einen Anbieter.
• Typische Probleme der Energiewende (Dunkelflaute, Mittagsspitze, Engpässe, Akzeptanz) werden erklärt, sobald sie im Spiel auftreten. Nachlesen: Technik › Energiewende verstehen.
• Kraftwerke altern. Lege unter Bauen › Kraftwerke für jedes eine Regel fest: Revision, Neubau oder Abbruch. Sie gilt, bis du sie änderst.
• Mit der Zeit siedeln sich Wohngebiete, Gewerbe und Industrie an (bunte Symbole auf der Karte). Das bringt Arbeitsplätze, aber auch Last.
• Sicherer, günstiger und grüner Strom lockt mehr an. Wutbürger beruhigst du im Menü Politik. Die Legende öffnest du unten links auf der Karte.
• Wer gut wirtschaftet (hohes Vertrauen, stabile Versorgung, Investitionen), bekommt Verantwortung: Nachbarorte schließen sich an und die Zone wächst.
• Roter Ring = Stromausfall. Der Berater unten sagt dir, was zu tun ist.
• Der Bedarf wächst: baue Trafos, Leitungen und Solaranlagen aus, bevor sie voll sind.
• Geht etwas kaputt, tippe es an und repariere es.
• Das Geld kommt aus den Stromverträgen (Kosten › Verträge). Sind sie zu teuer, ärgern sich die Kunden.
• Strom, Gas, CO₂ und Löhne werden teurer oder billiger, und Krisen kommen überraschend. Im Menü Kosten siehst du die Preise und die Weltlage.
• Unter Technik erforschst du Neues, vom Smart Meter bis zur Kernfusion.
• Unten spielst du Tag für Tag. Strom kaufen, Trupps einteilen und reparieren läuft von allein. Unter „Betrieb“ gibst du die Linie vor.
• „Vorspulen“ läuft weiter, bis etwas Wichtiges passiert. Am Monatsende wird abgerechnet.
""".trimIndent()

    fun describe(event: GameEvent, state: GameState): String {
        fun st(id: String) = state.station(id)?.name ?: id
        fun line(id: Int) = state.lines.firstOrNull { it.id == id }?.let { "${st(it.from)} – ${st(it.to)}" }
        return when (event) {
            is GameEvent.Blackout -> "Stromausfall bei ${st(event.stationId)}: ${power(event.unservedKw)} fehlen"
            is GameEvent.CongestedLine -> "Leitung ${line(event.lineId) ?: ""} ist überlastet"
            is GameEvent.CongestedTransformer -> "Trafo ${st(event.stationId)} ist überlastet"
            is GameEvent.PlantFailed -> {
                val p = state.plants.firstOrNull { it.id == event.plantId }
                if (p == null) "Ein Kraftwerk ist ausgefallen" else "${p.type.label} ${at(state, p)} ist kaputt. Bitte reparieren!"
            }
            is GameEvent.LineFailed -> "Leitung ${line(event.lineId) ?: ""} ist kaputt. Bitte reparieren!"
            is GameEvent.TransformerFailed -> "Trafo ${st(event.stationId)} ist kaputt. Bitte reparieren!"
            is GameEvent.ProjectFinished -> when (val o = event.order) {
                is BuildOrder.BuildPlant -> "Fertig: ${o.type.label} (${power(o.capacityKw)}) ${at(state, o)}"
                is BuildOrder.BuildLine -> "Fertig: Leitung ${st(o.from)} – ${st(o.to)} (${power(o.capacityKw)})"
                is BuildOrder.UpgradeTransformer -> "Fertig: Trafo ${st(o.stationId)} +${power(o.addKw)}"
                is BuildOrder.UpgradeLine -> "Fertig: Leitung ${line(state, o.lineId) } verstärkt +${power(o.addKw)}"
                is BuildOrder.Repower -> "Fertig: ${o.type.label} erneuert (${power(o.capacityKw)})"
                is BuildOrder.Extend -> "Fertig: Revision, +3 Jahre Laufzeit"
                is BuildOrder.Decommission -> "Fertig: Anlage zurückgebaut"
                is BuildOrder.RepairPlant -> "Repariert: ${state.plants.firstOrNull { it.id == o.plantId }?.type?.label ?: "Kraftwerk"}"
                is BuildOrder.RepairLine -> "Repariert: Leitung ${line(o.lineId) ?: ""}"
                is BuildOrder.RepairStation -> "Repariert: Trafo ${st(o.stationId)}"
            }
            is GameEvent.FeeProtest -> "Protest bei ${st(event.stationId)}: Strom ist zu teuer"
            is GameEvent.PollutionProtest -> "Protest bei ${st(event.stationId)}: Zu viel Dreck von den Kraftwerken"
            GameEvent.MayorWarning -> "Der Bürgermeister ist sauer und will mit dir reden!"
        }
    }
}
