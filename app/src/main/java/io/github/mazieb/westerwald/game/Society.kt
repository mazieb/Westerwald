package io.github.mazieb.westerwald.game

import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.serialization.Serializable

/** Was sich ansiedelt: Wohngebiet, Gewerbe (am Ortsnetz) oder Industrie (am Umspannwerk). */
enum class SettlementKind(val label: String) {
    HOUSING("Wohngebiet"),
    COMMERCE("Gewerbe"),
    INDUSTRY("Industrie"),
}

/** Freie Fläche, auf der sich etwas ansiedeln kann. */
@Serializable
data class Site(
    val id: Int,
    val x: Double,
    val y: Double,
    val stationId: String,
    val street: String,
    val prefers: SettlementKind?,
)

@Serializable
data class Settlement(
    val id: Int,
    val kind: SettlementKind,
    val name: String,
    val stationId: String,
    val x: Double,
    val y: Double,
    val loadKw: Double,
    val jobs: Int,
    val residents: Int,
    val monthBuilt: Int,
    val siteId: Int,
    val reason: String,
)

enum class NewsTone { GOOD, INFO, WARN, BAD }

enum class NewsIcon { HOUSE, SHOP, FACTORY, SUN, WIND, LEAF, BOLT, FLAME, HEART, MEGAPHONE, ANGRY, CASH, WRENCH, CAR, HEAT, STAR }

@Serializable
data class NewsItem(
    val month: Int,
    val icon: NewsIcon,
    val tone: NewsTone,
    val title: String,
    val text: String,
    /** Große Meldung: die Oberfläche feiert sie mit Konfetti. */
    val big: Boolean = false,
)

enum class AngerCause(val label: String, val hint: String) {
    FEE("Strompreise", "Die Verträge sind teurer, als die Kunden fair finden."),
    POLLUTION("Dreck", "Kohle- und Gaskraftwerke verschmutzen die Luft in der Nachbarschaft."),
    BLACKOUT("Stromausfälle", "Ein Teil der Haushalte hat keinen Strom bekommen."),
    BUILDING("Bauwut", "Zu viele Neubauten und Kraftwerks-Baustellen auf einmal."),
}

enum class Measure(val label: String, val costMio: Double, val text: String) {
    IMAGE_CAMPAIGN(
        "Image-Kampagne", 0.15,
        "6 Monate lang 40 % weniger Wutbürger und etwas mehr Vertrauen.",
    ),
    COOPERATIVE(
        "Bürger-Energiegenossenschaft", 0.30,
        "Dauerhaft: Bürger beteiligen sich an der Erzeugung. Wutbürger bei Dreck und Bauwut halbiert, sonst −20 %. " +
            "Dafür gehen 5 % der Einnahmen als Dividende an die Bürger.",
    ),
    ROUND_TABLE(
        "Runder Tisch", 0.05,
        "Sofort: 2 Wutbürger der größten Sorge werden beruhigt. Danach 3 Monate Pause.",
    ),
}

/** Wie gut das Gebiet für Ansiedlungen dasteht, je Bewertung 0 bis 100. */
@Serializable
data class Attractiveness(
    val reliability: Double = 100.0,
    val price: Double = 50.0,
    val green: Double = 0.0,
    val capacity: Double = 50.0,
    val independence: Double = 0.0,
    val mood: Double = 60.0,
    /** Bewertung der Preise für Gewerbe und Industrie, [price] gilt für Haushalte. */
    val commercePrice: Double = 50.0,
    val industryPrice: Double = 50.0,
) {
    val housing: Double get() = 0.30 * reliability + 0.25 * price + 0.25 * green + 0.20 * mood
    val commerce: Double get() = 0.35 * reliability + 0.20 * commercePrice + 0.25 * capacity + 0.10 * green + 0.10 * independence
    val industry: Double get() = 0.30 * reliability + 0.20 * industryPrice + 0.30 * capacity + 0.10 * green + 0.10 * independence

    fun of(kind: SettlementKind): Double = when (kind) {
        SettlementKind.HOUSING -> housing
        SettlementKind.COMMERCE -> commerce
        SettlementKind.INDUSTRY -> industry
    }

    private fun weights(kind: SettlementKind): List<Pair<String, Double>> = when (kind) {
        SettlementKind.HOUSING -> listOf(
            "weil die Stromversorgung zuverlässig ist" to 0.30 * reliability,
            "weil Strom für Haushalte günstig ist" to 0.25 * price,
            "weil der Strom hier immer grüner wird" to 0.25 * green,
            "weil die Stimmung im Ort gut ist" to 0.20 * mood,
        )
        SettlementKind.COMMERCE -> listOf(
            "weil die Stromversorgung zuverlässig ist" to 0.35 * reliability,
            "weil die Verträge für Gewerbe günstig sind" to 0.20 * commercePrice,
            "weil das Netz noch Reserven für Wachstum hat" to 0.25 * capacity,
            "weil der Strom hier immer grüner wird" to 0.10 * green,
            "weil eigene Erzeugung vor Ausfällen im Überlandnetz schützt" to 0.10 * independence,
        )
        SettlementKind.INDUSTRY -> listOf(
            "weil die Stromversorgung zuverlässig ist" to 0.30 * reliability,
            "weil die Verträge für Industrie günstig sind" to 0.20 * industryPrice,
            "weil das Umspannwerk noch Reserven hat" to 0.30 * capacity,
            "weil der Strom hier immer grüner wird" to 0.10 * green,
            "weil eigene Erzeugung vor Ausfällen im Überlandnetz schützt" to 0.10 * independence,
        )
    }

    /** Zufälliger Grund, gewichtet nach den starken Seiten des Gebiets. */
    fun reason(kind: SettlementKind, random: Random): String {
        val w = weights(kind)
        var r = random.nextDouble() * w.sumOf { it.second }.coerceAtLeast(1e-6)
        for ((text, weight) in w) {
            r -= weight
            if (r <= 0) return text
        }
        return w.first().first
    }
}

@Serializable
data class Metrics(
    val co2Tons: Double = 0.0,
    /** Gegenüber dem Start in Prozent. Negativ, wenn es schmutziger geworden ist. */
    val co2ReductionPct: Double = 0.0,
    val intensityG: Double = 0.0,
    /** Anteil des Verbrauchs, der aus eigener Erzeugung im Gebiet kommt (0..1). */
    val autarky: Double = 0.0,
    val renewableShare: Double = 0.0,
    val jobs: Int = 0,
    val residents: Int = 0,
    val reliability: Double = 1.0,
    val attractiveness: Attractiveness = Attractiveness(),
    val taxMio: Double = 0.0,
    val premiumMio: Double = 0.0,
    val dividendMio: Double = 0.0,
    val satisfaction: Satisfaction = Satisfaction(),
)

/** Zufriedenheit der Bürger (je 0 bis 100) aus Gebühr, Netzsicherheit, CO₂-Neutralität und Image. */
@Serializable
data class Satisfaction(
    val fee: Double = 100.0,
    val security: Double = 100.0,
    val climate: Double = 40.0,
    val image: Double = 100.0,
) {
    val total: Double
        get() = (Society.W_FEE * fee + Society.W_SECURITY * security + Society.W_CLIMATE * climate + Society.W_IMAGE * image)
            .coerceIn(0.0, 100.0)
}

data class Climate(
    val co2Tons: Double,
    val intensityG: Double,
    val autarky: Double,
    val renewableShare: Double,
    val reductionPct: Double,
    /** So viel CO₂ spart der eigene Strommix gegenüber reinem Fernstrom. */
    val savedPowerTons: Double = 0.0,
)

/** Alles, was die Gesellschaft ausmacht: Ansiedlungen, Anreize, Klima, Wutbürger. */
object Society {
    const val IMPORT_G = 380.0

    // Gewichte der Zufriedenheit: Wichtig ist vor allem, dass der Strom da ist und nicht zu viel kostet.
    const val W_FEE = 0.30
    const val W_SECURITY = 0.35
    const val W_CLIMATE = 0.20
    const val W_IMAGE = 0.15
    const val MAX_SETTLEMENTS = 14
    const val FIRST_SETTLEMENT_MONTH = 3
    const val CAMPAIGN_MONTHS = 6
    const val ROUND_TABLE_COOLDOWN = 3
    const val ANGER_MAX = 6
    const val TRUST_PER_ANGRY = 0.8
    const val TAX_MIO_PER_JOB = 0.0001
    const val TAX_MIO_PER_RESIDENT = 0.00002
    const val DIVIDEND_FRACTION = 0.05
    const val GRID_FAULT_CHANCE = 0.02
    const val GRID_FAULT_FROM_MONTH = 6

    fun gramsPerKwh(state: GameState, type: PlantType): Double = gramsPerKwh(type) *
        (if (type == PlantType.GAS && state.has(Tech.H2_NET)) 0.3 else 1.0) *
        (if ((type == PlantType.GAS || type == PlantType.COAL) && state.has(Tech.CARBON_CAPTURE)) 0.4 else 1.0)

    private fun gramsPerKwh(type: PlantType): Double = when (type) {
        PlantType.COAL -> 1000.0
        PlantType.GAS -> 450.0
        PlantType.WIND, PlantType.OFFSHORE -> 10.0
        PlantType.SOLAR -> 0.0
        PlantType.BATTERY -> 60.0
        PlantType.SEASONAL -> 30.0
        PlantType.PUMPED -> 25.0
        PlantType.FLOW -> 50.0
        PlantType.LIQUID_AIR, PlantType.CARNOT -> 40.0
        PlantType.HYDRO -> 5.0
        PlantType.BIOGAS -> 100.0
        PlantType.GEOTHERMAL -> 40.0
        PlantType.SMR -> 12.0
        PlantType.FUSION -> 15.0
    }

    private fun mwh(kw: Double) = kw / 1000.0 * Rules.HOURS_PER_MONTH * Rules.LOAD_FACTOR

    // ---- Klima ---------------------------------------------------------------------------

    private fun residentialBaseKw(state: GameState): Double = state.baseLoadKw.values.sumOf {
        (it[BuildingType.HOUSE] ?: 0.0) + (it[BuildingType.APARTMENTS] ?: 0.0)
    }

    private fun trendSum(state: GameState, t: Trend) = state.trendKw[t].orEmpty().values.sum()

    /** CO2 aus Heizung und Verkehr in Tonnen pro Monat. Wärmepumpen und Wallboxen drücken sie. */
    fun heatTrafficTons(state: GameState): Double {
        val base = 0.5 * residentialBaseKw(state)
        val saved = trendSum(state, Trend.HEAT_PUMP) * 0.25 + trendSum(state, Trend.WALLBOX) * 0.15
        return max(0.15 * base, base - saved)
    }

    /** CO2 pro Monat zu Spielbeginn: alles Strom aus dem Überlandnetz, Heizung und Verkehr fossil. */
    fun baseline(state: GameState): Double {
        val town = state.stations.filter { it.kind == StationKind.SECONDARY }.sumOf { GameEngine.stationLoadKw(state, it.id) }
        val ext = state.stations.filter { it.kind == StationKind.SUBSTATION }.sumOf { GameEngine.externalLoadKw(state, it) }
        return heatTrafficTons(state) + mwh(town + ext) * IMPORT_G / 1000.0
    }

    fun climate(state: GameState, plantProdKw: Map<Int, Int>, importKw: Int, pvKw: Int, servedKw: Int, demandKw: Int): Climate {
        var elec = mwh(importKw.toDouble()) * IMPORT_G * state.market.greyness / 1000.0
        var local = pvKw.toDouble()
        var renewable = pvKw.toDouble()
        for (p in state.plants) {
            val kw = (plantProdKw[p.id] ?: 0).toDouble()
            elec += mwh(kw) * gramsPerKwh(state, p.type) / 1000.0
            // Fernkraftwerke helfen nicht, wenn das Überlandnetz gestört ist.
            if (!Ground.isFar(state, p.stationId)) local += kw
            if (p.type.isRenewable) renewable += kw
        }
        val total = elec + heatTrafficTons(state)
        val servedMwh = mwh(servedKw.toDouble())
        // Vergleich: derselbe Verbrauch mit dem Strommix und den Heizungen vom Spielbeginn.
        val base = max(state.co2BaselineTons, 0.5 * residentialBaseKw(state) + servedMwh * IMPORT_G / 1000.0)
        return Climate(
            co2Tons = total,
            intensityG = if (servedMwh > 0) elec * 1000.0 / servedMwh else 0.0,
            // Gemessen am Bedarf: Ein Stromausfall darf nicht wie Unabhängigkeit aussehen.
            autarky = if (demandKw > 0) min(1.0, local / demandKw) else 0.0,
            renewableShare = if (servedKw > 0) min(1.0, renewable / servedKw) else 0.0,
            savedPowerTons = servedMwh * IMPORT_G * state.market.greyness / 1000.0 - elec,
            reductionPct = if (base > 0) (1.0 - total / base) * 100.0 else 0.0,
        )
    }

    fun premiumMio(state: GameState, c: Climate): Double =
        max(0.0, c.savedPowerTons) * Economy.co2Eur(state) / 1e6

    fun taxMio(state: GameState): Double =
        state.settlements.sumOf { it.jobs * TAX_MIO_PER_JOB + it.residents * TAX_MIO_PER_RESIDENT }

    fun dividendMio(state: GameState, revenueMio: Double): Double =
        if (state.cooperative) revenueMio * DIVIDEND_FRACTION else 0.0

    /** Zusatzlast aller Ansiedlungen an dieser Ortsnetz- bzw. Umspannstation in kW. */
    fun settlementKw(state: GameState, stationId: String): Double =
        state.settlements.filter { it.stationId == stationId }.sumOf { it.loadKw }

    fun settlementJobs(state: GameState) = state.settlements.sumOf { it.jobs }
    fun settlementResidents(state: GameState) = state.settlements.sumOf { it.residents }

    /**
     * Zufriedenheit eines Ortsnetzgebiets. Gebühr: Abzug ab der Referenzgebühr. Sicherheit: Ausfälle vor Ort und
     * die langfristige Zuverlässigkeit. CO₂: Fortschritt beim Klima, saubere Luft vor Ort, Wärmepumpen und Wallboxen.
     * Image: Wutbürger, Image-Kampagne und Genossenschaft.
     */
    fun satisfaction(
        state: GameState, stationId: String, feePenalty: Double, blackoutPenalty: Double,
        pollutionPenalty: Double, climate: Climate,
    ): Satisfaction {
        val fee = 100.0 - feePenalty * 100.0 / Rules.FEE_PENALTY_MAX
        val security = 0.65 * (100.0 - blackoutPenalty * 100.0 / Rules.BLACKOUT_PENALTY_MAX) + 0.35 * state.reliability * 100.0
        val progress = (climate.reductionPct / state.climateTargetPct * 100.0).coerceIn(0.0, 100.0)
        val air = 100.0 - pollutionPenalty * 100.0 / Rules.POLLUTION_PENALTY_MAX
        val co2 = 0.4 * progress + 0.4 * air + 0.2 * greenMoodBonus(state, stationId) / 8.0 * 100.0
        var image = 100.0 - angryTotal(state) * 100.0 / 12.0
        if (state.campaignMonthsLeft > 0) image += 15.0
        if (state.cooperative) image += 10.0
        return Satisfaction(fee.coerceIn(0.0, 100.0), security.coerceIn(0.0, 100.0), co2.coerceIn(0.0, 100.0), image.coerceIn(0.0, 100.0))
    }

    /** Stimmungsbonus durch Wärmepumpen und Wallboxen (saubere Luft, günstiges Fahren) für eine Station, 0 bis 8. */
    fun greenMoodBonus(state: GameState, stationId: String): Double {
        val peak0 = state.baseLoadKw[stationId].orEmpty().values.sum()
        if (peak0 <= 0) return 0.0
        val hp = state.trendKw[Trend.HEAT_PUMP]?.get(stationId) ?: 0.0
        val wb = state.trendKw[Trend.WALLBOX]?.get(stationId) ?: 0.0
        return 8.0 * min(1.0, (hp + wb) / (peak0 * 0.8))
    }

    // ---- Anreize ---------------------------------------------------------------------------

    fun attractiveness(state: GameState, reliability: Double, c: Climate, substationUtil: Double, avgMood: Double): Attractiveness {
        val bills = Contracts.bills(state).associateBy { it.group }
        // Jede Gruppe misst ihren Preis an dem, was für sie üblich ist.
        fun price(g: CustomerGroup): Double {
            val b = bills.getValue(g)
            val alike = b.eurPerMwh / b.fairEur * state.fairFee
            return (100.0 - (alike - 60) * 100.0 / 240.0).coerceIn(0.0, 100.0)
        }
        return Attractiveness(
            reliability = (reliability * 100.0).coerceIn(0.0, 100.0),
            price = price(CustomerGroup.PRIVATE), commercePrice = price(CustomerGroup.COMMERCE), industryPrice = price(CustomerGroup.INDUSTRY),
            green = (100.0 * (1.0 - c.intensityG / IMPORT_G)).coerceIn(0.0, 100.0),
            capacity = (100.0 * (1.0 - substationUtil)).coerceIn(0.0, 100.0),
            independence = (c.autarky * 100.0).coerceIn(0.0, 100.0),
            mood = avgMood.coerceIn(0.0, 100.0),
        )
    }

    // ---- Wutbürger -------------------------------------------------------------------------

    private fun angerFactor(state: GameState, cause: AngerCause): Double {
        var f = if (state.campaignMonthsLeft > 0) 0.6 else 1.0
        if (cause == AngerCause.BUILDING && state.debts.any { it.citizens }) f *= 0.7
        if (state.cooperative) f *= if (cause == AngerCause.POLLUTION || cause == AngerCause.BUILDING) 0.5 else 0.8
        return f
    }

    /** Ziel der Wutbürger-Zahl je Anlass (0 bis 6) aus der aktuellen Lage. */
    fun angerTargets(state: GameState, feePenalty: Double, maxPollutionPenalty: Double, unservedFraction: Double): Map<AngerCause, Int> {
        val recent = state.settlements.count { state.month - it.monthBuilt <= 6 }
        val heavy = state.projects.count {
            val o = it.order
            o is BuildOrder.BuildPlant && !Ground.isFar(state, o.stationId) && (o.type == PlantType.COAL || o.type == PlantType.GAS || o.type == PlantType.WIND || o.type == PlantType.SMR)
        }
        val raw = mapOf(
            AngerCause.FEE to feePenalty / Rules.FEE_PENALTY_MAX * ANGER_MAX,
            AngerCause.POLLUTION to maxPollutionPenalty / Rules.POLLUTION_PENALTY_MAX * ANGER_MAX,
            AngerCause.BLACKOUT to unservedFraction * 60.0,
            AngerCause.BUILDING to (recent + heavy).toDouble(),
        )
        return raw.mapValues { (cause, v) -> (v.coerceIn(0.0, ANGER_MAX.toDouble()) * angerFactor(state, cause)).roundToInt() }
    }

    fun moveAnger(old: Map<AngerCause, Int>, targets: Map<AngerCause, Int>): Map<AngerCause, Int> =
        AngerCause.entries.associateWith { c ->
            val o = old[c] ?: 0
            val t = targets[c] ?: 0
            (o + (t - o).coerceIn(-1, 1)).coerceIn(0, ANGER_MAX)
        }

    fun angryTotal(state: GameState) = state.anger.values.sum()

    /** Vertrauen (Punkte aufs Ziel) durch Wutbürger, Gegenmaßnahmen und neue Arbeitsplätze. */
    fun trustEffect(state: GameState, anger: Map<AngerCause, Int>): Double {
        var t = -TRUST_PER_ANGRY * anger.values.sum()
        if (state.campaignMonthsLeft > 0) t += 1.5
        if (state.cooperative) t += 1.0
        t += min(4.0, settlementJobs(state) / 60.0)
        // Abwanderung aus unterversorgten Gebieten kostet Vertrauen: Schrumpfen ist kein Ausweg.
        t -= min(12.0, state.starved.values.count { it >= 3 } * 3.0)
        t -= neglect(state)
        if (state.has(Tech.ENERGY_SHARING)) t += 2.0
        t += min(3.0, state.debts.count { it.citizens } * 1.0)
        return t
    }

    /**
     * Versäumnisse, die man sieht: Trafos, die in 12 Monaten voraussichtlich überlastet sind, ohne dass ein Ausbau läuft,
     * und Kraftwerke jenseits der Lebensdauer ohne Umbau. Bürgermeister und Bürger merken, wenn nicht vorgesorgt wird.
     */
    fun neglect(state: GameState): Double {
        val upgrading = state.projects.mapNotNull { (it.order as? BuildOrder.UpgradeTransformer)?.stationId }.toSet()
        val overdue = Planner.stationOverloads(state, 12).count { it.stationId !in upgrading }
        val oldPlants = state.plants.count { it.remainingMonths < 0 && !GameEngine.plantBusy(state, it.id) }
        return min(6.0, overdue * 1.5) + min(3.0, oldPlants * 1.0)
    }

    fun angerNews(month: Int, old: Map<AngerCause, Int>, now: Map<AngerCause, Int>): List<NewsItem> {
        val out = mutableListOf<NewsItem>()
        for (c in AngerCause.entries) {
            val o = old[c] ?: 0
            val n = now[c] ?: 0
            if (n > o && (n == 1 || n == 3 || n == 5)) {
                val (title, text) = when (c) {
                    AngerCause.FEE -> "Wutbürger: „Strom ist zu teuer!“" to
                        (if (n == 1) "Die ersten Bürger schimpfen über die Strompreise." else "$n Wutbürger demonstrieren vor dem Rathaus gegen die Strompreise.")
                    AngerCause.POLLUTION -> "Wutbürger: „Dreckschleuder!“" to
                        (if (n == 1) "Anwohner beschweren sich über Abgase aus dem Kraftwerk." else "$n Wutbürger blockieren die Zufahrt zum Kraftwerk.")
                    AngerCause.BLACKOUT -> "Wutbürger: „Schon wieder dunkel!“" to
                        (if (n == 1) "Nach Stromausfällen schreiben Bürger wütende Briefe." else "$n Wutbürger fordern lautstark eine stabile Versorgung.")
                    AngerCause.BUILDING -> "Wutbürger: „Alles wird zugebaut!“" to
                        (if (n == 1) "Eine Bürgerinitiative sammelt Unterschriften gegen die Bauvorhaben." else "$n Wutbürger gründen eine Bürgerinitiative gegen die Baustellen.")
                }
                out += NewsItem(month, NewsIcon.ANGRY, NewsTone.BAD, title, "$text Gegenmittel im Menü Politik (Image-Kampagne, Runder Tisch, Genossenschaft).")
            }
        }
        return out
    }

    fun applyMeasure(state: GameState, m: Measure): PlaceResult {
        if (state.outcome != Outcome.RUNNING) return PlaceResult.Rejected(RejectReason.GAME_OVER)
        if (m.costMio > state.budgetMio) return PlaceResult.Rejected(RejectReason.NOT_ENOUGH_MONEY)
        var s = state
        val news: NewsItem
        when (m) {
            Measure.IMAGE_CAMPAIGN -> {
                if (state.campaignMonthsLeft > 0) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                s = s.copy(campaignMonthsLeft = CAMPAIGN_MONTHS)
                news = NewsItem(state.month, NewsIcon.MEGAPHONE, NewsTone.GOOD, "Image-Kampagne gestartet",
                    "Plakate, Social Media und ein Tag der offenen Tür: Die Gemeinde erklärt, wofür das Netz ausgebaut wird. 6 Monate lang weniger Wutbürger.")
            }
            Measure.COOPERATIVE -> {
                if (state.cooperative) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                s = s.copy(cooperative = true)
                news = NewsItem(state.month, NewsIcon.HEART, NewsTone.GOOD, "Bürger-Energiegenossenschaft gegründet",
                    "Wer mitbezahlt, schimpft weniger: Bürger beteiligen sich an Solar und Wind und bekommen Dividende. Dreck und Bauwut ärgern deutlich weniger.", big = true)
            }
            Measure.ROUND_TABLE -> {
                if (state.roundTableCooldown > 0) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                val worst = state.anger.maxByOrNull { it.value }
                if (worst == null || worst.value == 0) return PlaceResult.Rejected(RejectReason.NOT_ALLOWED)
                s = s.copy(anger = state.anger + (worst.key to max(0, worst.value - 2)), roundTableCooldown = ROUND_TABLE_COOLDOWN)
                news = NewsItem(state.month, NewsIcon.HEART, NewsTone.GOOD, "Runder Tisch: ${worst.key.label}",
                    "Bürger, Gemeinde und Netzplaner reden miteinander. Zwei Wutbürger gehen versöhnt nach Hause.")
            }
        }
        return PlaceResult.Placed(
            s.copy(
                budgetMio = s.budgetMio - m.costMio,
                spentOnMeasuresMio = s.spentOnMeasuresMio + m.costMio,
                news = (s.news + news).takeLast(NEWS_LIMIT),
            ),
        )
    }

    const val NEWS_LIMIT = 60

    // ---- Ansiedlungen ----------------------------------------------------------------------

    private data class Tpl(val name: String, val kw: Int, val jobs: Int, val blurb: String)

    private val commerceTemplates = listOf(
        Tpl("Supermarkt", 90, 35, "Nahversorgung direkt im Ort"),
        Tpl("Autohaus mit Ladepark", 70, 25, "mit Schnellladesäulen"),
        Tpl("Logistikzentrum", 150, 60, "Lkw laden über Nacht"),
        Tpl("Pflegeheim", 60, 40, "braucht jederzeit sicheren Strom"),
        Tpl("Berghotel", 80, 30, "bringt Touristen in die Region"),
        Tpl("Gartencenter mit Solardach", 50, 20, "erzeugt einen Teil des Stroms selbst"),
        Tpl("Rechenzentrum", 140, 12, "braucht rund um die Uhr Strom"),
    )

    private val industryTemplates = listOf(
        Tpl("Möbelfabrik", 350, 90, "Holzverarbeitung hat im Westerwald Tradition"),
        Tpl("Kunststofftechnik GmbH", 600, 120, "die Spritzgussmaschinen laufen im Dreischichtbetrieb"),
        Tpl("Batteriemodul-Montage", 800, 150, "Zukunftsbranche Elektromobilität"),
        Tpl("Metallbau Westerwald", 450, 70, "Schweißen und Pressen sorgen für hohe Lastspitzen"),
        Tpl("Großbäckerei", 400, 80, "die Öfen heizen schon ab 3 Uhr morgens"),
        Tpl("Elektrolyseur-Werk", 900, 25, "stellt Wasserstoff her und will grünen Strom"),
    )

    private fun baseChance(kind: SettlementKind) = when (kind) {
        SettlementKind.HOUSING -> 0.08
        SettlementKind.COMMERCE -> 0.05
        SettlementKind.INDUSTRY -> 0.025
    }

    private fun trendOf(kind: SettlementKind) = if (kind == SettlementKind.HOUSING) Trend.HOUSING else Trend.COMMERCE

    /** Wahrscheinlichkeit pro Monat für eine neue Ansiedlung dieser Art. */
    fun chance(state: GameState, kind: SettlementKind, attr: Attractiveness): Double {
        val level = state.policy[trendOf(kind)] ?: Policy.DEFAULT_LEVEL
        val mult = Policy.multiplier(level)
        return (baseChance(kind) * mult * (0.4 + attr.of(kind) / 100.0 * 1.2)).coerceIn(0.0, 0.6)
    }

    private fun pickSite(state: GameState, kind: SettlementKind, random: Random): Site? {
        val used = state.settlements.map { it.siteId }.toSet()
        val wantKind = if (kind == SettlementKind.INDUSTRY) StationKind.SUBSTATION else StationKind.SECONDARY
        val free = state.sites.filter { it.id !in used && state.station(it.stationId)?.kind == wantKind }
        if (free.isEmpty()) return null
        val weights = free.map { if (it.prefers == kind) 3.0 else 1.0 }
        var r = random.nextDouble() * weights.sum()
        for (i in free.indices) {
            r -= weights[i]
            if (r <= 0) return free[i]
        }
        return free.last()
    }

    /** Auslastung des Umspannwerks (Last abzüglich Dach-PV im Verhältnis zum Trafo). */
    fun substationUtil(state: GameState): Double {
        val secondary = state.stations.filter { it.kind == StationKind.SECONDARY }
        val town = secondary.sumOf { GameEngine.stationLoadKw(state, it.id) - GameEngine.stationPvKw(state, it.id) }
        val subs = state.stations.filter { it.kind == StationKind.SUBSTATION }
        val ext = subs.sumOf { GameEngine.externalLoadKw(state, it) }
        val cap = subs.sumOf { GameEngine.effTrafoKw(state, it) }
        return if (cap <= 0) 1.0 else (town + ext) / cap
    }

    private fun pct(x: Double) = (x * 100).roundToInt()

    /**
     * Würfelt die Ansiedlungen des Monats. Gibt den neuen Zustand und die Meldungen zurück.
     * [state] ist bereits der Zustand des nächsten Monats.
     */
    fun settle(state: GameState, attr: Attractiveness, random: Random): Pair<GameState, List<NewsItem>> {
        if (state.month < FIRST_SETTLEMENT_MONTH) return state to emptyList()
        var s = state
        val news = mutableListOf<NewsItem>()
        for (kind in SettlementKind.entries) {
            if (s.settlements.size >= MAX_SETTLEMENTS) break
            if (random.nextDouble() >= chance(s, kind, attr)) continue
            val site = pickSite(s, kind, random) ?: continue
            val reason = attr.reason(kind, random)
            val jitter = 0.85 + 0.3 * random.nextDouble()
            val id = s.nextId
            val settlement: Settlement
            val headline: String
            val body: String
            when (kind) {
                SettlementKind.HOUSING -> {
                    val houses = 20 + random.nextInt(31)
                    val res = (houses * 2.6).roundToInt()
                    settlement = Settlement(id, kind, "Neubaugebiet ${site.street}", site.stationId, site.x, site.y,
                        houses * 2.5, 0, res, s.month, site.id, reason)
                    headline = "Neues Wohngebiet ${Places.at(site.street)}"
                    body = "$houses neue Häuser mit etwa $res Einwohnern entstehen, $reason. " +
                        "Rund ${(res * 0.45).roundToInt()} Berufstätige suchen Arbeit – gut für Gewerbe und Industrie."
                }
                SettlementKind.COMMERCE -> {
                    val tpl = commerceTemplates[random.nextInt(commerceTemplates.size)]
                    val kw = (tpl.kw * jitter).roundToInt()
                    val jobs = (tpl.jobs * jitter).roundToInt()
                    settlement = Settlement(id, kind, tpl.name, site.stationId, site.x, site.y, kw.toDouble(), jobs, 0, s.month, site.id, reason)
                    headline = "${tpl.name} eröffnet ${Places.at(site.street)}"
                    body = "${tpl.name} (${tpl.blurb}) siedelt sich an, $reason. $jobs neue Arbeitsplätze."
                }
                SettlementKind.INDUSTRY -> {
                    val tpl = industryTemplates[random.nextInt(industryTemplates.size)]
                    val kw = (tpl.kw * jitter).roundToInt()
                    val jobs = (tpl.jobs * jitter).roundToInt()
                    settlement = Settlement(id, kind, tpl.name, site.stationId, site.x, site.y, kw.toDouble(), jobs, 0, s.month, site.id, reason)
                    headline = "Industrie: ${tpl.name} baut ein Werk"
                    body = "${tpl.name} (${tpl.blurb}) siedelt sich nahe dem Umspannwerk an, $reason. $jobs neue Arbeitsplätze."
                }
            }
            s = s.copy(settlements = s.settlements + settlement, nextId = id + 1)
            val st = s.station(site.stationId)
            val util = if (st == null) 0.0 else if (st.kind == StationKind.SECONDARY) {
                (GameEngine.stationLoadKw(s, st.id) - GameEngine.stationPvKw(s, st.id)) / GameEngine.effTrafoKw(s, st).coerceAtLeast(1)
            } else substationUtil(s)
            val supply = when {
                kind == SettlementKind.HOUSING -> "Zusätzliche Last: ${settlement.loadKw.roundToInt()} kW"
                else -> "Zusätzliche Last: ${settlement.loadKw.roundToInt()} kW"
            } + " am ${st?.name ?: "Netz"} – dort jetzt ${pct(util)} % Auslastung" +
                when {
                    util > 1.0 -> ": Überlastung! Trafo ausbauen."
                    util > 0.85 -> ": wird eng, bald ausbauen."
                    else -> "."
                }
            val jobsInfo = if (settlement.jobs > 0) " Arbeitsplätze im Gebiet jetzt: ${s.jobsBase + settlementJobs(s)}." else ""
            news += NewsItem(
                s.month, when (kind) {
                    SettlementKind.HOUSING -> NewsIcon.HOUSE
                    SettlementKind.COMMERCE -> NewsIcon.SHOP
                    SettlementKind.INDUSTRY -> NewsIcon.FACTORY
                },
                if (util > 1.0) NewsTone.WARN else NewsTone.GOOD, headline, "$body$jobsInfo $supply",
                big = kind == SettlementKind.INDUSTRY,
            )
        }
        if (news.isNotEmpty()) s = s.copy(news = (s.news + news).takeLast(NEWS_LIMIT))
        return s to news
    }

    /** Meilensteine beim Klima und bei der Unabhängigkeit. */
    fun milestones(state: GameState, c: Climate): Pair<Set<String>, List<NewsItem>> {
        val got = state.milestones.toMutableSet()
        val news = mutableListOf<NewsItem>()
        for (lvl in listOf(25, 50, 75)) {
            val key = "co2-$lvl"
            if (c.reductionPct >= lvl && got.add(key)) {
                news += NewsItem(state.month, NewsIcon.LEAF, NewsTone.GOOD, "CO₂ um $lvl % gesenkt!",
                    "Heizung, Verkehr und Strom zusammen verursachen ${lvl} % weniger Klimagas als zu Beginn. " +
                        if (lvl >= 75) "Klimaneutral ist fast erreicht." else "Weiter so!", big = true)
            }
        }
        for (lvl in listOf(25, 50, 75)) {
            val key = "autarky-$lvl"
            if (c.autarky * 100 >= lvl && got.add(key)) {
                news += NewsItem(state.month, NewsIcon.BOLT, NewsTone.GOOD, "$lvl % Eigenversorgung",
                    "$lvl % des Stroms kommt aus eigenen Anlagen. Bei einer Störung im Überlandnetz bleibt das Licht eher an.", big = true)
            }
        }
        return got to news
    }

    private fun regionNews(month: Int, o: BuildOrder.BuildPlant, region: Region): NewsItem {
        val icon = when {
            o.type.isWind -> NewsIcon.WIND
            o.type == PlantType.SOLAR -> NewsIcon.SUN
            o.type == PlantType.GAS || o.type == PlantType.COAL || o.type == PlantType.GEOTHERMAL -> NewsIcon.FLAME
            o.type.isStorage -> NewsIcon.BOLT
            else -> NewsIcon.LEAF
        }
        val who = when (o.deal) {
            Deal.OWN -> "Die Anlage gehört dir."
            Deal.SHARED -> "Dein Anteil am Kraftwerk der Stadtwerke."
            Deal.SUPPLIER -> "Der Anbieter liefert ${Deals.CONTRACT_MONTHS / 12} Jahre lang für ${o.priceEur} € je MWh."
        }
        return NewsItem(month, icon, if (o.type == PlantType.COAL) NewsTone.WARN else NewsTone.GOOD, "Strom aus der Ferne: ${region.label}",
            "${o.type.label} ${region.place}, ${o.capacityKw / 1000.0} MW. $who Der Strom kommt über das Überlandnetz zu dir.", big = true)
    }

    fun projectNews(month: Int, order: BuildOrder): NewsItem? = when (order) {
        is BuildOrder.BuildPlant -> if (order.region != null) regionNews(month, order, order.region) else when (order.type) {
            PlantType.SOLAR -> NewsItem(month, NewsIcon.SUN, NewsTone.GOOD, "Solaranlage ans Netz",
                "${order.capacityKw} kW Solarstrom, ohne CO₂. Sie hilft im Sommer, im Winter kaum.")
            PlantType.WIND -> NewsItem(month, NewsIcon.WIND, NewsTone.GOOD, "Windrad dreht sich",
                "${order.capacityKw} kW Windstrom, vor allem im Winter. Kaum CO₂, aber Anwohner sehen es.")
            PlantType.OFFSHORE -> NewsItem(month, NewsIcon.WIND, NewsTone.GOOD, "Strom von der Nordsee",
                "${order.capacityKw} kW Anteil am Windpark auf See. Er liefert fast doppelt so viel wie an Land, kommt aber nur über das Überlandnetz zu dir.", big = true)
            PlantType.GAS -> NewsItem(month, NewsIcon.FLAME, NewsTone.INFO, "Gaskraftwerk läuft",
                "${order.capacityKw} kW regelbare Leistung. Sie springt ein, wenn Sonne und Wind fehlen, stößt aber CO₂ aus.")
            PlantType.BATTERY -> NewsItem(month, NewsIcon.BOLT, NewsTone.GOOD, "Großbatterie am Netz",
                "${order.capacityKw} kW Speicher: fängt Lastspitzen ab und füllt sich, wenn Sonne und Wind Überschuss liefern.")
            PlantType.SEASONAL -> NewsItem(month, NewsIcon.LEAF, NewsTone.GOOD, "Saisonspeicher in Betrieb",
                "${order.capacityKw} kW Wasserstoffspeicher: Sommerstrom wird für den Winter aufgehoben. Er braucht Überschuss aus Wind und Solar.", big = true)
            PlantType.PUMPED -> NewsItem(month, NewsIcon.LEAF, NewsTone.GOOD, "Pumpspeicherwerk in Betrieb",
                "${order.capacityKw} kW: Bei Überschuss wird Wasser hochgepumpt, bei Bedarf treibt es Turbinen an. Das hält Jahrzehnte.", big = true)
            PlantType.FLOW -> NewsItem(month, NewsIcon.BOLT, NewsTone.GOOD, "Redox-Flow-Speicher am Netz",
                "${order.capacityKw} kW aus großen Tanks. Der Vorrat reicht für rund zehn Stunden.")
            PlantType.LIQUID_AIR -> NewsItem(month, NewsIcon.WIND, NewsTone.GOOD, "Flüssigluftspeicher am Netz",
                "${order.capacityKw} kW aus tiefgekühlter Luft. Der Vorrat reicht für rund zwölf Stunden.")
            PlantType.CARNOT -> NewsItem(month, NewsIcon.FLAME, NewsTone.GOOD, "Carnot-Batterie am Netz",
                "${order.capacityKw} kW aus heißem Salz. Sie hält einen ganzen Tag durch, verliert aber viel Energie.", big = true)
            PlantType.COAL -> NewsItem(month, NewsIcon.FLAME, NewsTone.WARN, "Kohlekraftwerk in Betrieb",
                "${order.capacityKw} kW billiger Strom, aber viel CO₂ und Dreck für die Nachbarn.")
            PlantType.HYDRO -> NewsItem(month, NewsIcon.LEAF, NewsTone.GOOD, "Wasserkraftwerk am Netz",
                "${order.capacityKw} kW gleichmäßiger Strom ohne CO₂, im Winter und Frühjahr am stärksten.")
            PlantType.BIOGAS -> NewsItem(month, NewsIcon.LEAF, NewsTone.INFO, "Biogasanlage läuft",
                "${order.capacityKw} kW regelbarer Strom aus Gülle und Pflanzen. Fast klimaneutral, aber nicht überall beliebt.")
            PlantType.GEOTHERMAL -> NewsItem(month, NewsIcon.FLAME, NewsTone.GOOD, "Geothermie liefert Grundlast",
                "${order.capacityKw} kW rund um die Uhr, ohne Wind und Sonne. Teuer gebaut, aber verlässlich.", big = true)
            PlantType.SMR -> NewsItem(month, NewsIcon.BOLT, NewsTone.WARN, "Kernreaktor am Netz",
                "${order.capacityKw} kW rund um die Uhr und CO₂-arm. Teuer, und viele Nachbarn haben Angst.", big = true)
            PlantType.FUSION -> NewsItem(month, NewsIcon.SUN, NewsTone.GOOD, "Erste Fusionsenergie",
                "${order.capacityKw} kW aus verschmelzenden Atomkernen. Was heute noch Forschung ist, läuft hier im Alltag.", big = true)
        }
        is BuildOrder.UpgradeTransformer -> NewsItem(month, NewsIcon.BOLT, NewsTone.GOOD, "Trafo ausgebaut",
            "+${order.addKw} kW Durchleitung. Neue Ansiedlungen finden hier Reserven.")
        is BuildOrder.UpgradeLine -> NewsItem(month, NewsIcon.BOLT, NewsTone.GOOD, "Leitung verstärkt",
            "+${order.addKw} kW Kapazität auf der Leitung: der Engpass sollte sich entspannen.")
        is BuildOrder.BuildLine -> NewsItem(month, NewsIcon.BOLT, NewsTone.GOOD, "Neue Leitung in Betrieb",
            "${order.capacityKw} kW mehr Übertragung: Engpässe sollten sich entspannen.")
        is BuildOrder.RepairPlant, is BuildOrder.RepairLine, is BuildOrder.RepairStation ->
            NewsItem(month, NewsIcon.WRENCH, NewsTone.GOOD, "Reparatur abgeschlossen", "Das Teil ist wieder am Netz.")
        is BuildOrder.Repower -> NewsItem(month, NewsIcon.WRENCH, NewsTone.GOOD, "${order.type.label} erneuert",
            "${order.capacityKw / 1000.0} MW, neue Lebensdauer ${order.type.lifetimeMonths / 12} Jahre.")
        is BuildOrder.Extend -> NewsItem(month, NewsIcon.WRENCH, NewsTone.GOOD, "Revision abgeschlossen",
            "Die Anlage läuft 3 Jahre länger. Ein Neubau wird dadurch nur verschoben.")
        is BuildOrder.Decommission -> NewsItem(month, NewsIcon.LEAF, NewsTone.INFO, "Anlage zurückgebaut",
            "Die Fläche ist frei. Der Rückbau ist abgeschlossen.")
    }

    /**
     * Unterversorgte Gebiete schrumpfen: wer länger im Dunkeln sitzt, zieht weg. Ab 3 Monaten sinken Last und Einwohner,
     * ab 6 Monaten gibt auch eine Ansiedlung vor Ort auf.
     */
    fun shrink(state: GameState, starved: Map<String, Int>): Pair<GameState, List<NewsItem>> {
        val bad = starved.filterValues { it >= 3 }.keys
        if (bad.isEmpty()) return state.copy(starved = starved) to emptyList()
        val news = mutableListOf<NewsItem>()
        val base = state.baseLoadKw.mapValues { (id, m) -> if (id in bad) m.mapValues { it.value * 0.96 } else m }
        val res = state.residents.mapValues { (id, r) -> if (id in bad) r * 0.97 else r }
        var settlements = state.settlements
        for (id in bad) {
            val n = starved.getValue(id)
            val name = state.station(id)?.name ?: id
            if (n == 3 || n % 6 == 0) {
                news += NewsItem(state.month, NewsIcon.ANGRY, NewsTone.BAD, "Abwanderung bei $name",
                    "Seit $n Monaten reicht der Strom nicht. Familien und Betriebe ziehen weg, die Last sinkt. Versorgung verbessern (Netz › Engpässe)!")
            }
            if (n >= 6 && n % 3 == 0) {
                val leaving = settlements.filter { it.stationId == id }.maxByOrNull { it.loadKw }
                if (leaving != null) {
                    settlements = settlements.filter { it.id != leaving.id }
                    news += NewsItem(state.month, NewsIcon.ANGRY, NewsTone.BAD, "${leaving.name} zieht weg",
                        "Wegen der schlechten Versorgung gibt ${leaving.name} den Standort auf. Arbeitsplätze gehen verloren.")
                }
            }
        }
        val s = state.copy(starved = starved, baseLoadKw = base, residents = res, settlements = settlements,
            news = (state.news + news).takeLast(NEWS_LIMIT))
        return s to news
    }
}

/** Erzeugt freie Flächen für Ansiedlungen aus den Kartendaten. */
object Sites {
    fun generate(
        stations: List<Station>,
        buildings: List<Building>,
        streets: List<Street>,
        landuse: List<LanduseArea>,
        core: Bounds,
        seed: Int = 42,
    ): List<Site> {
        val random = Random(seed)
        val cell = 40.0
        fun key(cx: Int, cy: Int) = (cx.toLong() shl 32) xor (cy.toLong() and 0xffffffffL)
        val grid = HashMap<Long, MutableList<Int>>()
        buildings.forEachIndexed { i, b ->
            grid.getOrPut(key(floor(b.x / cell).toInt(), floor(b.y / cell).toInt())) { mutableListOf() }.add(i)
        }
        fun nearBuilding(x: Double, y: Double, r: Double): Boolean {
            val cx = floor(x / cell).toInt()
            val cy = floor(y / cell).toInt()
            for (dx in -1..1) for (dy in -1..1) {
                val list = grid[key(cx + dx, cy + dy)] ?: continue
                for (i in list) if (hypot(buildings[i].x - x, buildings[i].y - y) < r) return true
            }
            return false
        }

        // Straßensegmente (ohne Bahn) einmal flach ablegen
        val segs = ArrayList<DoubleArray>()
        val segName = ArrayList<String?>()
        val segCat = ArrayList<Int>()
        for (st in streets) {
            if (st.category > 2) continue
            var i = 2
            while (i + 1 < st.xy.size) {
                segs += doubleArrayOf(st.xy[i - 2], st.xy[i - 1], st.xy[i], st.xy[i + 1])
                segName += st.name
                segCat += st.category
                i += 2
            }
        }
        fun distToSeg(px: Double, py: Double, s: DoubleArray): Double {
            val dx = s[2] - s[0]
            val dy = s[3] - s[1]
            val len2 = dx * dx + dy * dy
            val t = if (len2 == 0.0) 0.0 else (((px - s[0]) * dx + (py - s[1]) * dy) / len2).coerceIn(0.0, 1.0)
            return hypot(px - (s[0] + t * dx), py - (s[1] + t * dy))
        }

        fun inPolygon(x: Double, y: Double, p: DoubleArray): Boolean {
            var inside = false
            var j = p.size - 2
            var i = 0
            while (i < p.size) {
                val xi = p[i]; val yi = p[i + 1]; val xj = p[j]; val yj = p[j + 1]
                if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) inside = !inside
                j = i
                i += 2
            }
            return inside
        }

        val out = ArrayList<Site>()
        var nextId = 0
        for (st in stations) {
            val (count, rMin, rMax, attempts) = when (st.kind) {
                StationKind.SECONDARY -> listOf(4.0, 70.0, 380.0, 80.0)
                StationKind.SUBSTATION -> listOf(8.0, 120.0, 520.0, 400.0)
                StationKind.INFEED -> continue
            }
            var got = 0
            var tries = 0
            while (got < count.toInt() && tries < attempts.toInt()) {
                tries++
                val ang = random.nextDouble() * 2 * Math.PI
                val r = rMin + random.nextDouble() * (rMax - rMin)
                val x = st.x + r * Math.cos(ang)
                val y = st.y + r * Math.sin(ang)
                if (x < core.west || x > core.east || y < core.south || y > core.north) continue
                if (nearBuilding(x, y, 26.0)) continue
                if (stations.any { hypot(it.x - x, it.y - y) < 35.0 }) continue
                if (out.any { hypot(it.x - x, it.y - y) < 48.0 }) continue
                var best = Double.MAX_VALUE
                var bestName: String? = null
                var onMajor = false
                for (k in segs.indices) {
                    val d = distToSeg(x, y, segs[k])
                    if (d < 10.0 && segCat[k] <= 1) { onMajor = true; break }
                    if (segName[k] != null && d < best) { best = d; bestName = segName[k] }
                }
                if (onMajor) continue
                var prefers: SettlementKind? = null
                var green = false
                for (a in landuse) {
                    if (!inPolygon(x, y, a.xy)) continue
                    when (a.kind) {
                        LanduseKind.GREEN -> green = true
                        LanduseKind.RESIDENTIAL -> prefers = SettlementKind.HOUSING
                        LanduseKind.COMMERCIAL -> prefers = SettlementKind.COMMERCE
                        LanduseKind.INDUSTRIAL -> prefers = SettlementKind.INDUSTRY
                        else -> {}
                    }
                }
                if (green) continue
                out += Site(nextId++, x, y, st.id, bestName ?: Places.EDGE, prefers)
                got++
            }
        }
        return out
    }

}
