package io.github.mazieb.westerwald.game

import kotlin.math.max
import kotlinx.serialization.Serializable

/**
 * Wer Strom kauft. [kwPerCustomer] ist der Beitrag eines Kunden zur Lastspitze.
 * [fairFactor]: Große Abnehmer erwarten niedrigere Preise als Haushalte, weil sie dem Netz weniger Aufwand je MWh machen.
 */
enum class CustomerGroup(val label: String, val who: String, val kwPerCustomer: Double, val fairFactor: Double, /** Üblicher Anteil der Grundgebühr an der Rechnung. */ val baseShare: Double) {
    PRIVATE("Privathaushalte", "Haushalte", 0.7, 1.10, 0.20),
    COMMERCE("Gewerbe", "Betriebe", 15.0, 1.0, 0.15),
    INDUSTRY("Industrie", "Werke", 250.0, 0.80, 0.15);

    companion object {
        fun of(t: BuildingType): CustomerGroup = when (t) {
            BuildingType.COMMERCIAL -> COMMERCE
            BuildingType.INDUSTRIAL -> INDUSTRY
            else -> PRIVATE
        }

        fun of(k: SettlementKind): CustomerGroup = when (k) {
            SettlementKind.HOUSING -> PRIVATE
            SettlementKind.COMMERCE -> COMMERCE
            SettlementKind.INDUSTRY -> INDUSTRY
        }
    }
}

/** Art des Vertrags. [flex] ist der Anteil der Last, den die Kunden verschieben oder einsparen, [discount] der Nachlass, den sie dafür erwarten. */
enum class ContractKind(val label: String, val text: String, val flex: Double, val discount: Double) {
    FIXED("Festpreis", "Jede Kilowattstunde kostet immer gleich viel. Einfach, aber niemand verschiebt Verbrauch.", 0.0, 0.0),
    DAY_NIGHT("Tag und Nacht", "Nachts ist Strom billiger. Die Last sinkt um 3 %, dafür erwarten die Kunden 2 % Nachlass.", 0.03, 0.02),
    DYNAMIC("Dynamisch", "Der Strompreis folgt jeden Monat dem Markt. Die Last sinkt um 6 %, dafür erwarten die Kunden 4 % Nachlass. Teure Monate trägst du nicht mehr allein.", 0.06, 0.04),
    INTERRUPTIBLE("Abschaltbar", "Werke drosseln bei Engpässen. Die Last sinkt um 15 %, dafür erwarten sie 10 % Nachlass.", 0.15, 0.10);

    /** Diese Technik muss erforscht sein. */
    val unlockedBy: Tech?
        get() = when (this) {
            FIXED -> null
            DAY_NIGHT -> Tech.SMART_METER
            DYNAMIC -> Tech.DYNAMIC_TARIFF
            INTERRUPTIBLE -> Tech.DEMAND_RESPONSE
        }

    fun fits(g: CustomerGroup) = this != INTERRUPTIBLE || g == CustomerGroup.INDUSTRY
}

/** [baseEur]: Grundgebühr je Kunde und Monat in Euro. [energyCt]: Strompreis in Cent je kWh. */
@Serializable
data class Contract(val baseEur: Double, val energyCt: Double, val kind: ContractKind = ContractKind.FIXED)

/** Alles zu einer Kundengruppe im laufenden Monat. */
data class GroupBill(
    val group: CustomerGroup, val contract: Contract, val loadKw: Double,
    /** Strompreis dieses Monats, bei dynamischen Verträgen mit dem Marktpreis angepasst. */
    val energyCt: Double,
    /** Grundgebühr und Strompreis zusammen, in Euro je MWh. */
    val eurPerMwh: Double,
    /** Bis hier finden die Kunden den Preis fair. */
    val fairEur: Double,
) {
    val customers: Double get() = loadKw / group.kwPerCustomer
    val baseMio: Double get() = customers * contract.baseEur / 1e6
    val usageKwh: Double get() = mwh(group.kwPerCustomer) * 1000
    val billEur: Double get() = contract.baseEur + usageKwh * energyCt / 100
}

/** Stromverträge je Kundengruppe. Alte Spielstände und unveränderte Spiele leiten sie aus der Durchschnittsgebühr ab. */
object Contracts {
    const val MAX_CT = 25.0
    /** Umland am Umspannwerk: Mischung der Kunden, in der Reihenfolge der Gruppen. */
    internal val EXTERNAL_MIX = doubleArrayOf(0.6, 0.2, 0.2)
    /** Ist die Grundgebühr ein größerer Teil der Rechnung, finden Kunden das ungerecht. */
    private const val BASE_LIMIT = 0.35

    fun unlocked(state: GameState, k: ContractKind) = k.unlockedBy?.let { state.has(it) } ?: true

    /** Anteil der Last, der trotz flexibler Verträge bleibt. */
    fun flex(state: GameState, g: CustomerGroup): Double = 1.0 - (state.contracts[g]?.kind?.flex ?: 0.0)

    /** Last je Gruppe im laufenden Monat in kW. */
    fun loads(state: GameState): Map<CustomerGroup, Double> {
        val sum = DoubleArray(CustomerGroup.entries.size)
        for (st in state.stations) when (st.kind) {
            StationKind.SECONDARY -> GameEngine.stationParts(state, st.id)
            StationKind.SUBSTATION -> GameEngine.externalParts(state, st)
            StationKind.INFEED -> null
        }?.forEachIndexed { i, v -> sum[i] += v }
        return CustomerGroup.entries.associateWith { max(0.0, sum[it.ordinal]) }
    }

    /** Verträge mit dem Durchschnittspreis [avg] in Euro je MWh, zu dem jede Gruppe ihren üblichen Abstand hat. */
    private fun standard(loads: Map<CustomerGroup, Double>, avg: Double): Map<CustomerGroup, Contract> {
        val norm = norm(loads)
        return CustomerGroup.entries.associateWith { g ->
            val eur = avg * g.fairFactor / norm
            Contract(eur * g.baseShare * mwh(g.kwPerCustomer), eur * (1 - g.baseShare) / 10)
        }
    }

    private fun norm(loads: Map<CustomerGroup, Double>): Double {
        val total = loads.values.sum()
        return if (total <= 0) 1.0 else loads.entries.sumOf { it.key.fairFactor * it.value } / total
    }

    /** Marktpreis gegenüber dem Mittel des letzten Jahres. Danach richtet sich der dynamische Strompreis. */
    fun marketIndex(state: GameState): Double {
        val past = state.market.history.takeLast(12)
        if (past.isEmpty()) return 1.0
        return (Economy.importPrice(state) / past.map { it.importEur }.average()).coerceIn(0.7, 1.6)
    }

    fun bills(state: GameState, loads: Map<CustomerGroup, Double> = loads(state)): List<GroupBill> {
        val norm = norm(loads)
        val contracts = state.contracts.ifEmpty { standard(loads, state.feePerMwh.toDouble()) }
        return CustomerGroup.entries.map { g ->
            val c = contracts.getValue(g)
            // Nur der Einkauf schwankt mit dem Markt, Netz und Vertrieb kosten gleich viel.
            val ct = c.energyCt * if (c.kind == ContractKind.DYNAMIC) 0.5 + 0.5 * marketIndex(state) else 1.0
            GroupBill(g, c, loads.getValue(g), ct, c.baseEur / mwh(g.kwPerCustomer) + ct * 10, state.fairFee * g.fairFactor / norm * (1 - c.kind.discount))
        }
    }

    /** Durchschnitt über alle Kunden in Euro je MWh. */
    fun averageEur(bills: List<GroupBill>): Double {
        val total = bills.sumOf { it.loadKw }
        return if (total <= 0) 0.0 else bills.sumOf { it.eurPerMwh * it.loadKw } / total
    }

    /** Einnahmen in Mio. Euro. Die Grundgebühr zahlen Kunden auch, wenn Strom fehlt. */
    fun revenueMio(b: GroupBill, servedShare: Double): Double = b.baseMio + mwh(b.loadKw * servedShare) * b.energyCt * 10 / 1e6

    /** Wie weit der Preis über dem liegt, was die Gruppe fair findet (0 bis 1). Schwankungen dynamischer Verträge nimmt sie hin. */
    fun excess(b: GroupBill): Double {
        val usual = b.contract.baseEur / mwh(b.group.kwPerCustomer) + b.contract.energyCt * 10
        if (usual <= 0) return 0.0
        val base = 1 - b.contract.energyCt * 10 / usual
        return (max(0.0, (usual - b.fairEur) / b.fairEur) + max(0.0, base - BASE_LIMIT)).coerceIn(0.0, 1.0)
    }

    /** Ärger über Preise, gewichtet nach Verbrauch. */
    fun penalty(bills: List<GroupBill>): Double {
        val total = bills.sumOf { it.loadKw }
        return if (total <= 0) 0.0 else bills.sumOf { excess(it) * it.loadKw } / total * Rules.FEE_PENALTY_MAX
    }

    /** Hohe Preise je kWh belohnen Sparen, hohe Grundgebühren nicht. 1 beim üblichen Vertrag. */
    fun savingIncentive(state: GameState): Double {
        val c = state.contracts[CustomerGroup.PRIVATE] ?: return 1.0
        val energy = c.energyCt * 10
        val usual = energy + c.baseEur / mwh(CustomerGroup.PRIVATE.kwPerCustomer)
        return if (usual <= 0) 0.0 else (energy / usual / (1 - CustomerGroup.PRIVATE.baseShare)).coerceIn(0.3, 1.25)
    }

    fun set(state: GameState, g: CustomerGroup, c: Contract): GameState {
        if (!unlocked(state, c.kind) || !c.kind.fits(g)) return state
        val bills = bills(state)
        val safe = c.copy(baseEur = c.baseEur.coerceIn(0.0, maxBaseEur(g)), energyCt = c.energyCt.coerceIn(0.0, MAX_CT))
        val next = state.copy(contracts = bills.associate { it.group to it.contract } + (g to safe))
        return refresh(next)
    }

    fun maxBaseEur(g: CustomerGroup): Double = when (g) {
        CustomerGroup.PRIVATE -> 30.0
        CustomerGroup.COMMERCE -> 400.0
        CustomerGroup.INDUSTRY -> 6000.0
    }

    /** Alle Preise so verschieben, dass der Durchschnitt [fee] ergibt. Die Abstände der Gruppen bleiben. */
    fun scale(state: GameState, fee: Int): GameState {
        val target = fee.coerceIn(Rules.MIN_FEE, Rules.MAX_FEE)
        if (state.contracts.isEmpty()) return state.copy(feePerMwh = target)
        val loads = loads(state)
        val old = averageEur(bills(state, loads))
        val fresh = standard(loads, target.toDouble())
        val scaled = state.contracts.mapValues { (g, c) ->
            if (old < 1.0) fresh.getValue(g).copy(kind = c.kind) else c.copy(baseEur = c.baseEur * target / old, energyCt = c.energyCt * target / old)
        }
        return state.copy(contracts = scaled, feePerMwh = target)
    }

    /** Setzt alle Gruppen auf den Preis, den sie gerade noch fair finden. */
    fun fair(state: GameState): GameState {
        val next = bills(state).associate { b ->
            val g = b.group
            // Etwas darunter, damit Rundung niemanden verärgert.
            val eur = b.fairEur * 0.995
            g to Contract(eur * g.baseShare * mwh(g.kwPerCustomer), eur * (1 - g.baseShare) / 10, b.contract.kind)
        }
        return refresh(state.copy(contracts = next))
    }

    /** Der Durchschnitt verschiebt sich mit dem Kundenmix und dem Markt. */
    fun refresh(state: GameState): GameState =
        if (state.contracts.isEmpty()) state else state.copy(feePerMwh = Math.round(averageEur(bills(state))).toInt())
}
