package io.github.mazieb.westerwald.game

import kotlin.math.roundToInt

/** Wie viel eine Technik dir in der jetzigen Lage bringt. */
enum class Match(val label: String) {
    NOW("Hilft dir jetzt"),
    LATER("Kann später helfen"),
    LOW("Bringt dir gerade wenig"),
}

data class TechMatch(val match: Match, val why: String)

/** Prüft jede Technik an dem, was im Spielstand wirklich steht: Netz, Anlagen, Last und Standort. */
object TechFit {
    private fun mw(kw: Number) = Outages.kw(kw.toInt())

    fun of(s: GameState, t: Tech): TechMatch {
        fun now(why: String) = TechMatch(Match.NOW, why)
        fun later(why: String) = TechMatch(Match.LATER, why)
        fun low(why: String) = TechMatch(Match.LOW, why)
        fun kw(vararg types: PlantType) = s.plants.filter { it.type in types && it.deal != Deal.SUPPLIER }.sumOf { it.capacityKw } +
            s.projects.sumOf { p -> (p.order as? BuildOrder.BuildPlant)?.takeIf { it.type in types && it.deal != Deal.SUPPLIER }?.capacityKw ?: 0 }
        fun trend(t: Trend) = s.trendKw[t].orEmpty().values.sum()
        fun pct(x: Double) = "${(x * 100).roundToInt()} %"
        fun secondary(id: String) = s.station(id)?.kind == StationKind.SECONDARY
        val line = s.lastLineUtil.values.maxOrNull() ?: 0.0
        val small = s.lastTrafoUtil.filterKeys { secondary(it) }.values.maxOrNull() ?: 0.0
        val any = s.lastTrafoUtil.values.maxOrNull() ?: 0.0
        val load = s.stations.sumOf { if (it.kind == StationKind.SECONDARY) GameEngine.stationLoadKw(s, it.id) else GameEngine.externalLoadKw(s, it) }
        val roof = trend(Trend.PV)
        val wind = kw(PlantType.WIND, PlantType.OFFSHORE)
        val solar = kw(PlantType.SOLAR)
        val fossil = kw(PlantType.COAL, PlantType.GAS)
        val battery = kw(PlantType.BATTERY)
        val green = wind + solar + roof
        fun full(x: Double, part: String, limit: Double = 0.75) =
            if (x >= limit) now("$part: bis ${pct(x)} ausgelastet") else low("$part: höchstens ${pct(x)} ausgelastet")
        return when (t) {
            Tech.LINE_MONITORING, Tech.HT_CONDUCTORS -> full(line, "Leitungen")
            Tech.SUPERCONDUCTOR, Tech.GRID_BOOSTER -> full(maxOf(line, any), "Leitungen und Trafos", 0.85)
            Tech.REGULATED_TRAFO -> full(small, "Ortsnetztrafos")
            Tech.SELF_HEALING, Tech.FORECAST_AI -> {
                val broken = s.stations.count { it.outageMonthsLeft > 0 } + s.lines.count { it.outageMonthsLeft > 0 } + s.plants.count { it.outageMonthsLeft > 0 }
                if (broken > 0) now("Gerade defekt: $broken Teile") else later("${s.lines.size + s.stations.size} Leitungen und Stationen können ausfallen")
            }
            Tech.SMART_METER -> now("Grundlage für Tarife und Automatik")
            Tech.ROBOTICS -> if (s.projects.size >= 2) now("${s.projects.size} Baustellen laufen") else later("Lohnt, wenn du viel baust")
            Tech.DYNAMIC_TARIFF -> if (small >= 0.7) now("Ortsnetztrafos: bis ${pct(small)} ausgelastet") else later("Senkt auch das Netzentgelt")
            Tech.DEMAND_RESPONSE -> s.settlements.count { it.kind == SettlementKind.INDUSTRY }.let { if (it > 0) now("$it Industriebetriebe im Gebiet") else later("Wirkt auch im Umland, mehr mit Industrie") }
            Tech.ENERGY_SHARING -> if (roof > 0.15 * load) now("Schon ${mw(roof)} auf den Dächern") else later("Erst wenig Dach-PV: ${mw(roof)}")
            Tech.VPP -> if (battery + trend(Trend.HOME_STORAGE) > 0.1 * load) now("Bündelt ${mw(battery + trend(Trend.HOME_STORAGE))} Batterien") else later("Erst wenige Batterien im Gebiet")
            Tech.V2G -> if (trend(Trend.WALLBOX) > 0.1 * load) now("${mw(trend(Trend.WALLBOX))} Wallboxen belasten dein Netz") else later("Erst wenige Wallboxen im Gebiet")
            Tech.SODIUM_BATTERY -> if (green > 0.4 * load) now("Zu ${mw(green)} Wind und Solar passen Batterien") else later("Lohnt, sobald du Batterien baust")
            Tech.GRID_FORMING -> if (battery > 0) now("Deine ${mw(battery)} Batterien verdienen mit") else later("Hilft auch bei Störungen von außen")
            Tech.IRON_AIR -> if (green > 0.6 * load) now("${mw(green)} hängen am Wetter") else low("Erst ${mw(green)} hängen am Wetter")
            Tech.REDOX_FLOW, Tech.LIQUID_AIR, Tech.CARNOT -> if (green > 0.6 * load) now("${mw(green)} hängen am Wetter, langer Vorrat hilft") else later("Nützt erst mit mehr Wind und Solar")
            Tech.MINE_PUMPED -> if (green > 0.6 * load) later("Kleine Gruben hier, große im Ruhrgebiet") else low("Nützt erst mit mehr Wind und Solar")
            Tech.AGRI_PV -> if (Ground.use(s).first { it.resource == Resource.LAND }.let { it.free < 0.5 * it.total }) now("Deine freien Flächen werden knapp") else later("Macht Solarparks billiger")
            Tech.TANDEM_PV -> if (solar + roof > 0.3 * load) now("Mehr Ertrag für ${mw(solar + roof)} Solar") else low("Erst ${mw(solar + roof)} Solar im Gebiet")
            Tech.BIG_WIND -> if (wind > 0) now("Mehr Ertrag für ${mw(wind)} Wind") else later("Passt zu deinen windigen Höhen")
            Tech.HIGH_WIND -> if (wind > 0) now("Mehr Ertrag für ${mw(wind)} Wind") else low("Du hast noch kein Windrad")
            Tech.SMR -> low("Hier fehlt Kühlwasser. Nur an Oberrhein oder Lausitz")
            Tech.FUSION -> low("Nur im Alpenvorland und sehr teuer")
            Tech.DISTRICT_HEAT -> if (trend(Trend.HEAT_PUMP) > 0.1 * load) now("${mw(trend(Trend.HEAT_PUMP))} Wärmepumpen belasten dein Netz") else later("Erst wenige Wärmepumpen im Gebiet")
            Tech.DEEP_GEO -> if (kw(PlantType.GEOTHERMAL) > 0) now("Du baust schon auf Erdwärme") else low("Hier liegt kalter Schiefer. Gut am Oberrhein und im Alpenvorland")
            Tech.HYDROGEN -> if (green > 0.8 * load) now("Viel Überschuss zum Speichern") else low("Noch fehlt Überschuss zum Speichern")
            Tech.H2_NET, Tech.CARBON_CAPTURE -> if (fossil > 0) now("Du hast ${mw(fossil)} Kohle und Gas") else low("Du hast weder Kohle noch Gas")
        }
    }

    /** Was sich jetzt erforschen lässt und wirklich hilft, das Günstigste zuerst. */
    fun best(s: GameState, max: Int = 3): List<Pair<Tech, TechMatch>> = Tech.entries
        .filter { t -> !s.has(t) && t !in s.research && s.month >= t.fromMonth && t.requires.all { s.has(it) } }
        .map { it to of(s, it) }.filter { it.second.match == Match.NOW }.sortedBy { it.first.costMio }.take(max)
}
