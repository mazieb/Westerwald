package io.github.mazieb.westerwald.game

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Wie gut eine Technik zu einem Standort passt. */
enum class Grade(val label: String) {
    GOOD("passt gut"),
    FAIR("passt"),
    POOR("passt schlecht");

    val worse: Grade get() = entries[min(ordinal + 1, entries.size - 1)]
}

/** Wem ein Kraftwerk in der Ferne gehört und wer es bezahlt. */
enum class Deal(val label: String, val text: String) {
    OWN("Allein", "Du baust und bezahlst alles selbst. Dafür gehört dir die Anlage, und du steuerst sie."),
    SHARED("Verbund", "Mehrere Stadtwerke bauen zusammen groß: 12 % billiger und schon ab 1 MW. Die Absprachen dauern 6 Monate, und der Verbund steuert das Kraftwerk nach dem Börsenpreis. Die Verwaltung kostet etwas mehr Unterhalt."),
    SUPPLIER("Anbieter", "Ein überregionaler Anbieter baut, wartet und repariert. Du zahlst nichts vorab, aber 5 Jahre lang einen festen Preis für jede gelieferte MWh. Danach endet der Vertrag, oder du verlängerst ihn."),
}

/** Eignung eines Standorts für eine Technik. Alle Werte sind Annahmen in realistischer Größenordnung. */
class Fit(
    val maxKw: Int,
    val why: String,
    /** Ertrag gegenüber einem guten Standort im Westerwald. Nur bei Wind und Sonne verschieden von 1. */
    val yield: Double = 1.0,
    /** Baukosten gegenüber dem üblichen Preis. */
    val cost: Double = 1.0,
    /** Ohne diese Technik geht es hier gar nicht. */
    val needs: Tech? = null,
    grade: Grade? = null,
) {
    val grade: Grade = grade ?: (yield / cost).let { if (it >= 1.08) Grade.GOOD else if (it >= 0.9) Grade.FAIR else Grade.POOR }
}

/** Was am Umspannwerk möglich ist: Mittelgebirge ohne großen Fluss. */
object Home {
    val fits: Map<PlantType, Fit> = mapOf(
        PlantType.WIND to Fit(0, "Auf den Höhen weht viel Wind", grade = Grade.GOOD),
        PlantType.SOLAR to Fit(0, "Mittlere Sonne, Wiesen und Dächer sind da"),
        PlantType.BIOGAS to Fit(0, "Viehhöfe und Grünland liefern Gülle und Gras"),
        PlantType.BATTERY to Fit(0, "Braucht kaum Platz und stützt dein Netz vor Ort", grade = Grade.GOOD),
        PlantType.FLOW to Fit(0, "Braucht kaum Platz und stützt dein Netz vor Ort"),
        PlantType.LIQUID_AIR to Fit(0, "Geht überall, auch ohne Berg"),
        PlantType.CARNOT to Fit(0, "Geht überall, auch ohne Berg"),
        PlantType.PUMPED to Fit(0, "Gefälle ist da, aber nur für kleine Becken"),
        PlantType.GAS to Fit(0, "Eine Gasleitung ist in der Nähe"),
        PlantType.HYDRO to Fit(0, "Nur kleine Bäche", cost = 1.25),
        PlantType.SEASONAL to Fit(0, "Keine Salzstöcke, Tanks sind teuer", cost = 1.15),
        PlantType.COAL to Fit(0, "Weder Hafen noch Kohlebahn", cost = 1.15),
        PlantType.GEOTHERMAL to Fit(0, "Dichter Schiefer statt heißem Wasser", cost = 1.4),
    )

    /** Diese Typen brauchen viel Kühlwasser oder ein Meer. Neu gebaut werden sie hier nicht. */
    fun allows(type: PlantType) = type in fits

    /** Warum es hier nicht geht. */
    const val NO_RIVER = "Hier fehlt ein großer Fluss zum Kühlen"
}

/** Gegenden für Kraftwerke in der Ferne, mit ihrer ungefähren Lage. */
enum class Region(val label: String, /** Ort nach dem Namen einer Anlage. */ val place: String, val lon: Double, val lat: Double, val nature: String, val fits: Map<PlantType, Fit>) {
    NORTH_SEA("Nordsee", "in der Nordsee", 6.6, 54.35, "Starker, gleichmäßiger Wind auf See", mapOf(
        PlantType.OFFSHORE to Fit(150_000, "Auf See weht es stark und fast immer", grade = Grade.GOOD),
    )),
    BALTIC_SEA("Ostsee", "in der Ostsee", 13.9, 54.85, "Etwas weniger Wind, aber flacher und ruhiger", mapOf(
        PlantType.OFFSHORE to Fit(80_000, "Weniger Wind als in der Nordsee, aber näher an Land", yield = 0.93, cost = 0.95),
    )),
    COAST("Nordseeküste", "an der Nordseeküste", 9.2, 54.3, "Flaches Land mit viel Wind", mapOf(
        PlantType.WIND to Fit(60_000, "Nirgends an Land weht es stärker", yield = 1.35, cost = 1.05),
        PlantType.SOLAR to Fit(40_000, "Weniger Sonne als im Süden", yield = 0.92),
        PlantType.BIOGAS to Fit(6_000, "Milchvieh und Mais"),
    )),
    LOWER_SAXONY("Weser-Ems", "in Weser-Ems", 8.0, 52.85, "Große Höfe, darunter Salzstöcke", mapOf(
        PlantType.BIOGAS to Fit(10_000, "Nirgends stehen mehr Ställe", cost = 0.85),
        PlantType.SEASONAL to Fit(60_000, "Wasserstoff lagert billig in Salzkavernen", cost = 0.7),
        PlantType.WIND to Fit(40_000, "Flaches, windiges Land", yield = 1.15),
    )),
    RUHR("Ruhrgebiet", "im Ruhrgebiet", 7.5, 51.6, "Alte Zechen, starke Leitungen", mapOf(
        PlantType.PUMPED to Fit(40_000, "Alte Schächte werden zu Becken", cost = 0.9, needs = Tech.MINE_PUMPED),
        PlantType.GAS to Fit(150_000, "Gasnetz und Kraftwerksflächen sind da", cost = 0.92),
    )),
    RHINELAND("Rheinisches Revier", "im Rheinischen Revier", 6.4, 51.0, "Tagebaue werden frei, der Anschluss bleibt", mapOf(
        PlantType.SOLAR to Fit(50_000, "Viel Fläche am Tagebau", cost = 0.9),
        PlantType.WIND to Fit(30_000, "Windparks auf aufgefülltem Land", yield = 1.05),
        PlantType.GAS to Fit(150_000, "Ersetzt Kohleblöcke am alten Anschluss", cost = 0.9),
        PlantType.COAL to Fit(100_000, "Braunkohle vor Ort, aber der Ausstieg kommt", cost = 0.92),
    )),
    HUNSRUECK("Hunsrück", "im Hunsrück", 7.1, 49.85, "Hohe, windige Rücken in der Nachbarschaft", mapOf(
        PlantType.WIND to Fit(60_000, "Viele Gemeinden verdienen hier schon am Wind", yield = 1.12),
        PlantType.SOLAR to Fit(30_000, "Etwas mehr Sonne als bei dir", yield = 1.05),
    )),
    THURINGIA("Thüringer Wald", "im Thüringer Wald", 10.9, 50.55, "Steile Hänge für Stauseen", mapOf(
        PlantType.PUMPED to Fit(40_000, "Viel Gefälle zwischen zwei Becken", cost = 0.88),
        PlantType.WIND to Fit(20_000, "Windig, aber viel Wald", yield = 1.02),
    )),
    LUSATIA("Lausitz", "in der Lausitz", 14.1, 51.6, "Riesige Flächen und starke Leitungen", mapOf(
        PlantType.SOLAR to Fit(100_000, "Sonne, Platz und geflutete Tagebaue", yield = 1.08, cost = 0.9),
        PlantType.WIND to Fit(60_000, "Viel Platz, mäßiger Wind", yield = 1.05),
        PlantType.COAL to Fit(150_000, "Braunkohle vor Ort, aber der Ausstieg kommt", cost = 0.9),
        PlantType.SMR to Fit(200_000, "Alter Kraftwerksstandort mit Kühlwasser", cost = 0.95),
    )),
    UPPER_RHINE("Oberrhein", "am Oberrhein", 8.3, 48.85, "Heißes Wasser in der Tiefe, viel Sonne", mapOf(
        PlantType.GEOTHERMAL to Fit(30_000, "Rund 160 Grad in gut 3 km Tiefe", cost = 0.8),
        PlantType.SOLAR to Fit(60_000, "Eine der wärmsten Gegenden", yield = 1.14),
        PlantType.HYDRO to Fit(10_000, "Der Rhein führt viel Wasser", cost = 0.85),
        PlantType.SMR to Fit(200_000, "Alter Kraftwerksstandort am Rhein"),
    )),
    ALPS("Alpenvorland", "im Alpenvorland", 11.7, 47.95, "Viel Sonne, Flüsse und heißes Wasser", mapOf(
        PlantType.SOLAR to Fit(100_000, "Die meiste Sonne in Deutschland", yield = 1.2),
        PlantType.GEOTHERMAL to Fit(30_000, "Heißes Wasser im Kalkstein, viele Anlagen laufen schon", cost = 0.72),
        PlantType.HYDRO to Fit(10_000, "Schmelzwasser aus den Alpen", cost = 0.8),
        PlantType.BIOGAS to Fit(8_000, "Viele Milchhöfe", cost = 0.95),
        PlantType.FUSION to Fit(400_000, "Forschung und Firmen sitzen hier", cost = 0.95),
    ));

    /** Höchstens so viel lässt sich hier anbinden. 0 heißt: gibt es hier nicht oder noch nicht. */
    fun limitKw(state: GameState, type: PlantType): Int {
        val f = fits[type] ?: return 0
        if (f.needs?.let { !state.has(it) } == true) return 0
        return if (type == PlantType.GEOTHERMAL && state.has(Tech.DEEP_GEO)) f.maxKw * 2 else f.maxKw
    }

    companion object {
        /** Regionen mit dieser Technik, die beste zuerst. */
        fun bestFor(type: PlantType): List<Region> = entries.filter { type in it.fits }.sortedByDescending { it.fits.getValue(type).let { f -> f.yield / f.cost } }
    }
}

/** Rechnet die Beteiligungsformen [Deal]. */
object Deals {
    const val SHARED_COST = 0.88
    const val SHARED_UPKEEP = 1.15
    const val SHARED_EXTRA_MONTHS = 6
    /** Aufschlag des Anbieters auf die vollen Kosten. */
    const val SUPPLIER_MARGIN = 1.15
    const val CONTRACT_MONTHS = 60
    const val MIN_SHARE_KW = 1000

    /** Anbieter liefern nur Strom zum festen Preis. Bei Kohle und Gas wäre der Preis nicht kalkulierbar. */
    fun offers(deal: Deal, type: PlantType): Boolean =
        deal != Deal.SUPPLIER || !type.isStorage && type != PlantType.COAL && type != PlantType.GAS && type != PlantType.FUSION

    /** Anteile gibt es in kleinen Schritten, eine eigene Anlage braucht ihre Mindestgröße. */
    fun range(base: KwRange, deal: Deal): KwRange =
        if (deal == Deal.OWN) base else KwRange(MIN_SHARE_KW, base.max, MIN_SHARE_KW)

    fun costFactor(deal: Deal) = when (deal) {
        Deal.OWN -> 1.0
        Deal.SHARED -> SHARED_COST
        Deal.SUPPLIER -> 0.0
    }

    fun months(base: Int, deal: Deal) = when (deal) {
        Deal.OWN -> base
        Deal.SHARED -> base + SHARED_EXTRA_MONTHS
        // Anbieter haben Flächen und Genehmigungen oft schon.
        Deal.SUPPLIER -> max(3, ceil(base * 0.7).toInt())
    }

    /** Fester Preis je MWh, den ein Anbieter heute verlangt. */
    fun priceEur(state: GameState, type: PlantType, region: Region?, kw: Int): Int {
        val own = BuildOrder.BuildPlant(type, state.stations.first { it.kind == StationKind.INFEED }.id, kw, region = region)
        val full = FullCost.perMwh(state, type, kw, GameEngine.orderCost(state, own) ?: 0.0, region?.fits?.get(type)?.yield ?: 1.0) ?: 0.0
        return (full * SUPPLIER_MARGIN).roundToInt()
    }

    fun upkeepMio(p: Plant): Double = p.capacityKw / 1000.0 * p.type.upkeepPerMwMonth * when (p.deal) {
        Deal.OWN -> 1.0
        Deal.SHARED -> SHARED_UPKEEP
        Deal.SUPPLIER -> 0.0
    }

    /** Wer vorzeitig kündigt, zahlt ein Vierteljahr weiter. */
    fun cancelMio(p: Plant): Double = mwh(p.meanKw ?: (p.capacityKw * 0.3)) * (p.priceEur ?: 0) * 3 / 1e6
}
