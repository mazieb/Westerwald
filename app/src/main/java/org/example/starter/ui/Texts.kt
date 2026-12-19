package org.example.starter.ui

import java.util.Locale
import org.example.starter.game.BuildOrder
import org.example.starter.game.GameEvent
import org.example.starter.game.GameState
import org.example.starter.game.Outcome
import org.example.starter.game.PlantType
import org.example.starter.game.RejectReason

/** Alle deutschen Spieltexte, die aus Spielzuständen entstehen. */
object Texts {
    private val monthNames = listOf("Jan", "Feb", "Mär", "Apr", "Mai", "Jun", "Jul", "Aug", "Sep", "Okt", "Nov", "Dez")

    fun date(month: Int): String = "${monthNames[month % 12]} · Jahr ${month / 12 + 1}"

    fun mio(value: Double): String = String.format(Locale.GERMANY, "%.1f Mio. €", value)

    fun percent(fraction: Double): String = "${(fraction * 100).toInt()} %"

    fun hint(type: PlantType): String = when (type) {
        PlantType.COAL -> "Billig und zuverlässig, aber viel Dreck"
        PlantType.GAS -> "Zuverlässig, sauberer, teurer Brennstoff"
        PlantType.WIND -> "Sauber, im Winter stärker, schwankt"
        PlantType.SOLAR -> "Sauber und schnell gebaut, im Sommer stärker"
    }

    fun reason(reason: RejectReason): String = when (reason) {
        RejectReason.GAME_OVER -> "Das Spiel ist vorbei."
        RejectReason.UNKNOWN_TOWN -> "Unbekannter Ort."
        RejectReason.SAME_TOWN -> "Start und Ziel müssen verschieden sein."
        RejectReason.INVALID_CAPACITY -> "Ungültige Leistung."
        RejectReason.NOT_ENOUGH_MONEY -> "Dafür fehlt das Geld."
    }

    fun outcomeTitle(outcome: Outcome): String = when (outcome) {
        Outcome.REELECTED -> "Wiedergewählt!"
        Outcome.VOTED_OUT -> "Abgewählt"
        Outcome.BANKRUPT -> "Pleite"
        Outcome.RUNNING -> ""
    }

    fun outcomeText(outcome: Outcome): String = when (outcome) {
        Outcome.REELECTED -> "Die Bürger und der Bürgermeister vertrauen dir. Das Netz hat die Amtszeit überstanden."
        Outcome.VOTED_OUT -> "Das Vertrauen war am Ende der Amtszeit zu gering. Zu viele Ausfälle oder zu hohe Gebühren?"
        Outcome.BANKRUPT -> "Die Gemeinde hat zu viele Schulden und kann nichts mehr bezahlen."
        Outcome.RUNNING -> ""
    }

    fun describe(event: GameEvent, state: GameState): String {
        fun town(id: String) = state.town(id)?.name ?: id
        return when (event) {
            is GameEvent.Blackout -> "Stromausfall in ${town(event.townId)}: ${event.unservedMw} MW fehlen"
            is GameEvent.CongestedLine -> {
                val l = state.lines.firstOrNull { it.id == event.lineId }
                if (l == null) "Eine Leitung ist überlastet" else "Leitung ${town(l.from)} – ${town(l.to)} ist überlastet"
            }
            is GameEvent.PlantFailed -> {
                val p = state.plants.firstOrNull { it.id == event.plantId }
                if (p == null) "Ein Kraftwerk ist ausgefallen" else
                    "${p.type.label} in ${town(p.townId)} ist ausgefallen (${event.months} Mon.)"
            }
            is GameEvent.LineFailed -> {
                val l = state.lines.firstOrNull { it.id == event.lineId }
                if (l == null) "Eine Leitung ist ausgefallen" else
                    "Leitung ${town(l.from)} – ${town(l.to)} ist ausgefallen (${event.months} Mon.)"
            }
            is GameEvent.ProjectFinished -> when (val o = event.order) {
                is BuildOrder.BuildPlant -> "Fertig: ${o.type.label} (${o.capacityMw} MW) in ${town(o.townId)}"
                is BuildOrder.BuildLine -> "Fertig: Leitung ${town(o.from)} – ${town(o.to)} (${o.capacityMw} MW)"
            }
            is GameEvent.FeeProtest -> "Protest in ${town(event.townId)}: Die Gebühren sind zu hoch"
            is GameEvent.PollutionProtest -> "Protest in ${town(event.townId)}: Zu viel Dreck von den Kraftwerken"
            GameEvent.MayorWarning -> "Der Bürgermeister ist sauer und will mit dir reden!"
        }
    }
}
