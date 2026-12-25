package io.github.mazieb.westerwald.game

import kotlin.math.hypot
import org.json.JSONArray
import org.json.JSONObject

/** Liest ein Level aus dem JSON-Format, das tools/import_overture.py erzeugt. */
object LevelLoader {
    private val buildingTypes = listOf(
        BuildingType.HOUSE, BuildingType.APARTMENTS, BuildingType.COMMERCIAL,
        BuildingType.INDUSTRIAL, BuildingType.FARM, BuildingType.OTHER,
    )

    fun parse(text: String, terrain: String? = null): LevelConfig {
        val root = JSONObject(text)
        require(root.getInt("version") == 1) { "Unbekannte Level-Version" }

        val stationsJson = root.getJSONArray("stations")
        val stations = (0 until stationsJson.length()).map { i ->
            val s = stationsJson.getJSONObject(i)
            val id = s.getString("id")
            val kind = when (s.getString("k")) {
                "infeed" -> StationKind.INFEED
                "substation" -> StationKind.SUBSTATION
                "secondary" -> StationKind.SECONDARY
                else -> error("Unbekannte Stationsart: ${s.getString("k")}")
            }
            // Straßennamen kommen mehrfach vor: die Nummer macht jede Ortsnetzstation eindeutig.
            val name = if (kind == StationKind.SECONDARY) {
                "ONS ${id.removePrefix("ons")} ${s.getString("n").removePrefix("Trafostation ")}"
            } else s.getString("n")
            Station(
                id = id,
                kind = kind,
                name = name,
                x = s.getDouble("x"),
                y = s.getDouble("y"),
                transformerKw = s.getInt("kw"),
                externalLoadKw = s.optInt("ext", 0),
                estimated = s.optInt("est", 0) == 1,
            )
        }
        val ids = stations.map { it.id }.toSet()
        require(ids.size == stations.size) { "Doppelte Station-IDs" }

        val buildingsJson = root.getJSONArray("buildings")
        val buildings = (0 until buildingsJson.length()).map { i ->
            val b = buildingsJson.getJSONArray(i)
            val stIdx = b.getInt(7)
            Building(
                type = buildingTypes[b.getInt(0)],
                x = b.getDouble(1), y = b.getDouble(2),
                width = b.getDouble(3).toFloat(), height = b.getDouble(4).toFloat(),
                angleDeg = b.getDouble(5).toFloat(),
                peakKw = b.getDouble(6) / 10.0,
                stationId = if (stIdx >= 0) stations[stIdx].id else null,
                residents = if (b.length() > 8) b.getDouble(8) / 10.0 else 0.0,
            )
        }

        val lines = jsonList(root.getJSONArray("lines")).map { l ->
            val path = doubles(l.getJSONArray("p"))
            Line(
                id = l.getInt("id"),
                voltage = if (l.getString("v") == "hv") Voltage.HV else Voltage.MV,
                from = l.getString("a").also { require(it in ids) { "Unbekannte Station $it" } },
                to = l.getString("b").also { require(it in ids) { "Unbekannte Station $it" } },
                capacityKw = l.getInt("kw"),
                lengthM = pathLength(path),
                path = path,
            )
        }

        val plants = jsonList(root.getJSONArray("plants")).map { p ->
            Plant(
                id = p.getInt("id"),
                type = PlantType.valueOf(p.getString("t").uppercase()),
                stationId = p.getString("s").also { require(it in ids) { "Unbekannte Station $it" } },
                capacityKw = p.getInt("kw"),
                x = p.getDouble("x"), y = p.getDouble("y"),
                name = p.optString("n").ifEmpty { null },
                estimated = p.optInt("est", 0) == 1,
            )
        }

        val map = MapData(
            overview = bounds(root.getJSONObject("overview")),
            core = bounds(root.getJSONObject("core")),
            landuse = jsonList(root.getJSONArray("landuse")).map {
                LanduseArea(
                    when (it.getString("k")) {
                        "res" -> LanduseKind.RESIDENTIAL
                        "com" -> LanduseKind.COMMERCIAL
                        "ind" -> LanduseKind.INDUSTRIAL
                        "farm" -> LanduseKind.FARM
                        "green" -> LanduseKind.GREEN
                        else -> LanduseKind.OTHER
                    },
                    doubles(it.getJSONArray("p")),
                )
            },
            streets = jsonList(root.getJSONArray("streets")).map {
                Street(it.getInt("c"), it.optString("n").ifEmpty { null }, doubles(it.getJSONArray("p")))
            },
            hvBackdrop = (0 until root.getJSONArray("hvBackdrop").length()).map {
                doubles(root.getJSONArray("hvBackdrop").getJSONArray(it))
            },
            buildings = buildings,
            attribution = root.getString("attribution"),
            terrain = terrain?.let { io.github.mazieb.westerwald.world.Terrain.parse(it, bounds(root.getJSONObject("overview"))) },
        )
        val rules = root.getJSONObject("rules")
        return LevelConfig(
            name = root.getString("name"),
            map = map,
            stations = stations,
            lines = lines,
            plants = plants,
            startBudgetMio = rules.getDouble("budgetMio"),
            startFeePerMwh = rules.getInt("fee"),
            termMonths = rules.getInt("termMonths"),
            sites = Sites.generate(stations, buildings, map.streets, map.landuse, map.core),
        )
    }

    private fun bounds(o: JSONObject) = Bounds(o.getDouble("w"), o.getDouble("e"), o.getDouble("s"), o.getDouble("n"))

    private fun jsonList(a: JSONArray): List<JSONObject> = (0 until a.length()).map { a.getJSONObject(it) }

    private fun doubles(a: JSONArray) = DoubleArray(a.length()) { a.getDouble(it) }

    private fun pathLength(p: DoubleArray): Double {
        var sum = 0.0
        var i = 2
        while (i + 1 < p.size) {
            sum += hypot(p[i] - p[i - 2], p[i + 1] - p[i - 1])
            i += 2
        }
        return sum
    }
}
