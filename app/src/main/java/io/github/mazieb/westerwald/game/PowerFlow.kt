package io.github.mazieb.westerwald.game

/**
 * Verteilt den Strom im Netz: Kraftwerke speisen in ihren Ort ein, Leitungen transportieren
 * bis zu ihrer Kapazität, Orte verbrauchen bis zu ihrem Bedarf. Gelöst wird das als
 * Min-Cost-Max-Flow. Dadurch wird möglichst viel Bedarf gedeckt, und dabei werden die
 * Kraftwerke mit den niedrigsten Grenzkosten bevorzugt (Merit-Order).
 *
 * Alle Leistungen sind ganze kW, damit das Ergebnis exakt und reproduzierbar ist.
 */
object PowerFlow {

    data class Supply(val id: Int, val nodeId: String, val kw: Int, val costPerMwh: Int)

    data class LineCap(val lineId: Int, val a: String, val b: String, val capKw: Int)

    data class Result(
        /** Gelieferte Leistung je Knoten. */
        val servedKw: Map<String, Int>,
        /** Nicht gedeckter Bedarf je Knoten. */
        val unservedKw: Map<String, Int>,
        /** Eingespeiste Leistung je Einspeiser (Kraftwerk oder Netzeinspeisung). */
        val producedKw: Map<Int, Int>,
        /** Betrag der Leistung, die über die Leitung fließt. */
        val lineLoadKw: Map<Int, Int>,
    )

    fun solve(
        demandKw: Map<String, Int>,
        supplies: List<Supply>,
        lines: List<LineCap>,
    ): Result {
        val nodeIds = demandKw.keys.toList()
        val index = nodeIds.withIndex().associate { it.value to it.index + 2 }
        val source = 0
        val sink = 1
        val graph = MinCostFlow(nodeIds.size + 2)

        fun nodeOf(id: String): Int = requireNotNull(index[id]) { "Unbekannter Ort: $id" }

        val supplyEdges = supplies.map { s ->
            s to graph.addEdge(source, nodeOf(s.nodeId), s.kw.coerceAtLeast(0), s.costPerMwh)
        }
        val demandEdges = nodeIds.map { id ->
            id to graph.addEdge(nodeOf(id), sink, demandKw.getValue(id).coerceAtLeast(0), 0)
        }
        // Jede Leitung kann in beide Richtungen transportieren. Kosten 1 verhindert sinnlose Umwege.
        val lineEdges = lines.map { l ->
            val cap = l.capKw.coerceAtLeast(0)
            Triple(l, graph.addEdge(nodeOf(l.a), nodeOf(l.b), cap, 1), graph.addEdge(nodeOf(l.b), nodeOf(l.a), cap, 1))
        }

        graph.run(source, sink)

        val served = demandEdges.associate { (id, e) -> id to graph.flowOn(e) }
        val unserved = nodeIds.associateWith { id -> (demandKw.getValue(id).coerceAtLeast(0) - served.getValue(id)) }
        val produced = supplyEdges.groupingBy { it.first.id }
            .fold(0) { acc, (_, e) -> acc + graph.flowOn(e) }
        val load = lineEdges.associate { (l, ab, ba) ->
            l.lineId to kotlin.math.abs(graph.flowOn(ab) - graph.flowOn(ba))
        }
        return Result(served, unserved, produced, load)
    }

    /** Min-Cost-Max-Flow mit Successive Shortest Paths (SPFA). Reicht für kleine Netze. */
    private class MinCostFlow(private val n: Int) {
        private val to = ArrayList<Int>()
        private val cap = ArrayList<Int>()
        private val cost = ArrayList<Int>()
        private val original = ArrayList<Int>()
        private val adj = Array(n) { ArrayList<Int>() }

        /** Liefert die Kanten-ID. Die Rückkante hat die ID `id xor 1`. */
        fun addEdge(u: Int, v: Int, capacity: Int, unitCost: Int): Int {
            val id = to.size
            to.add(v); cap.add(capacity); cost.add(unitCost); original.add(capacity)
            adj[u].add(id)
            to.add(u); cap.add(0); cost.add(-unitCost); original.add(0)
            adj[v].add(id + 1)
            return id
        }

        fun flowOn(edgeId: Int): Int = original[edgeId] - cap[edgeId]

        fun run(s: Int, t: Int) {
            val inf = Long.MAX_VALUE / 4
            while (true) {
                val dist = LongArray(n) { inf }
                val inQueue = BooleanArray(n)
                val prevEdge = IntArray(n) { -1 }
                dist[s] = 0
                val queue = ArrayDeque<Int>()
                queue.addLast(s)
                inQueue[s] = true
                while (queue.isNotEmpty()) {
                    val u = queue.removeFirst()
                    inQueue[u] = false
                    for (e in adj[u]) {
                        val v = to[e]
                        if (cap[e] > 0 && dist[u] + cost[e] < dist[v]) {
                            dist[v] = dist[u] + cost[e]
                            prevEdge[v] = e
                            if (!inQueue[v]) {
                                inQueue[v] = true
                                queue.addLast(v)
                            }
                        }
                    }
                }
                if (dist[t] >= inf) return

                var push = Int.MAX_VALUE
                var v = t
                while (v != s) {
                    val e = prevEdge[v]
                    push = minOf(push, cap[e])
                    v = to[e xor 1]
                }
                v = t
                while (v != s) {
                    val e = prevEdge[v]
                    cap[e] = cap[e] - push
                    cap[e xor 1] = cap[e xor 1] + push
                    v = to[e xor 1]
                }
            }
        }
    }
}
