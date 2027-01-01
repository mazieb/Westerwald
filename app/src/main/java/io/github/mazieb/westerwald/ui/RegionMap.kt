package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.BuildOrder
import io.github.mazieb.westerwald.game.Deal
import io.github.mazieb.westerwald.game.FullCost
import io.github.mazieb.westerwald.game.GameEngine
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Grade
import io.github.mazieb.westerwald.game.Ground
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.Region
import io.github.mazieb.westerwald.game.Station
import io.github.mazieb.westerwald.game.StationKind
import kotlin.math.roundToInt

internal fun gradeColor(g: Grade) = when (g) {
    Grade.GOOD -> Bp.Ok
    Grade.FAIR -> Bp.Warn
    Grade.POOR -> Pop.Pink
}

/** Eignung als Punkte und Wort, damit sie nicht nur an der Farbe hängt. */
@Composable
internal fun GradeTag(g: Grade) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(3) { i -> Box(Modifier.size(7.dp).background(if (i < 3 - g.ordinal) gradeColor(g) else Bp.GridMajor, CircleShape)) }
        Text(g.label, Modifier.padding(start = 3.dp), style = MaterialTheme.typography.labelSmall, color = gradeColor(g), maxLines = 1)
    }
}

internal fun dealPic(d: Deal) = when (d) {
    Deal.OWN -> Pic.PIN
    Deal.SHARED -> Pic.PEOPLE
    Deal.SUPPLIER -> Pic.CONTRACT
}

private object Shapes {
    private fun p(s: String) = PathParser().parsePathString(s).toPath()
    val land by lazy { p(GermanyShape.LAND) }
    val germany by lazy { p(GermanyShape.GERMANY) }
    val states by lazy { p(GermanyShape.STATES) }
    val abroad by lazy { p(GermanyShape.ABROAD) }
    val rivers by lazy { p(GermanyShape.RIVERS) }
}

private const val HOME_LON = 7.85
private const val HOME_LAT = 50.45
private val MAP_W = 320.dp
private val MAP_H = MAP_W * (GermanyShape.HEIGHT / GermanyShape.WIDTH)
private val MARK = 40.dp

private fun fx(lon: Double) = ((lon - GermanyShape.WEST) * GermanyShape.X_PER_DEGREE / GermanyShape.WIDTH).toFloat()
private fun fy(lat: Double) = ((GermanyShape.NORTH - lat) * GermanyShape.Y_PER_DEGREE / GermanyShape.HEIGHT).toFloat()

/** Was eine MWh dort bei der kleinsten eigenen Anlage insgesamt kostet. */
private fun perMwh(state: GameState, infeed: Station, r: Region, t: PlantType): Double? {
    val kw = Ground.range(state, t, infeed.id, region = r, deal = Deal.SHARED)?.min ?: return null
    val cost = GameEngine.orderCost(state, BuildOrder.BuildPlant(t, infeed.id, kw, region = r)) ?: return null
    return FullCost.perMwh(state, t, kw, cost, Ground.newYield(state, t, infeed.id, kw, region = r))
}

private fun open(state: GameState, r: Region, t: PlantType) = GameEngine.unlocked(state, t) && r.limitKw(state, t) > 0

/** Deutschlandkarte: Jede Region hat eigene Bedingungen. Oben wählt man eine Technik, auf der Karte eine Region. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RegionMenu(state: GameState, infeed: Station, onRequest: (BuildRequest) -> Unit) {
    var filter by remember { mutableStateOf<PlantType?>(null) }
    var picked by remember { mutableStateOf<Region?>(null) }
    val types = PlantType.entries.filter { t -> Region.entries.any { open(state, it, t) } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 10.dp).padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Why(
            "Was im Westerwald nicht gut geht, baust du dort, wo es passt. Tippe oben auf eine Technik und dann auf eine Region. " +
                "Der Strom kommt über deinen Anschluss ans Überlandnetz (${Texts.power(infeed.transformerKw)}), den er sich mit dem Zukauf teilt. Bei einer Störung dort kommt nichts an.",
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            types.forEach { t ->
                val on = t == filter
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Bp.SurfaceHigh else Color.Transparent)
                        .border(1.dp, if (on) plantColor(t) else Bp.GridMajor, RoundedCornerShape(8.dp))
                        .selectable(on, role = Role.RadioButton) { filter = if (on) null else t; if (!on && picked?.fits?.containsKey(t) == false) picked = null }
                        .semantics { contentDescription = "Nur ${t.label}" },
                    contentAlignment = Alignment.Center,
                ) { PicIcon(Pic.of(t), plantColor(t), size = 26.dp) }
            }
        }
        filter?.let { Text(it.label, style = MaterialTheme.typography.titleSmall, color = plantColor(it)) }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Country(state, filter, picked) { picked = if (picked == it) null else it } }
        val r = picked
        val f = filter
        when {
            r != null -> RegionCard(state, infeed, r, f, onRequest)
            f != null -> Ranking(state, infeed, f) { picked = it }
            else -> Text("Tippe auf eine Region.", style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        }
    }
}

@Composable
private fun Country(state: GameState, filter: PlantType?, picked: Region?, onPick: (Region) -> Unit) {
    val mine = state.plants.filter { it.region != null }.groupBy { it.region!! }
    val coming = state.projects.mapNotNull { (it.order as? BuildOrder.BuildPlant)?.region }.toSet()
    Box(Modifier.size(MAP_W, MAP_H).clip(RoundedCornerShape(10.dp)).background(Color(0xFF0B2536))) {
        Canvas(Modifier.matchParentSize()) {
            val k = size.width / GermanyShape.WIDTH
            scale(k, k, Offset.Zero) {
                drawPath(Shapes.land, Color(0xFF15242E))
                drawPath(Shapes.germany, Color(0xFF21483F))
                drawPath(Shapes.abroad, Color(0xFF2C3F4B), style = Stroke(1.5f))
                drawPath(Shapes.states, Color(0xFF35685C), style = Stroke(1.5f))
                drawPath(Shapes.rivers, Color(0xFF3B8FC2), style = Stroke(2.5f, cap = StrokeCap.Round))
                drawPath(Shapes.germany, Color(0xFF6FA997), style = Stroke(2.5f))
            }
            val home = Offset(fx(HOME_LON) * size.width, fy(HOME_LAT) * size.height)
            // Strom auf dem Weg nach Hause. Gestrichelt heißt: noch im Bau.
            for (r in Region.entries) if (r in mine || r in coming) drawLine(
                if (r in mine) Bp.Accent else Bp.TextDim, Offset(fx(r.lon) * size.width, fy(r.lat) * size.height), home, 2.dp.toPx(),
                pathEffect = if (r in mine) null else PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())),
            )
            drawCircle(Bp.Background, 11.dp.toPx(), home)
            drawCircle(Bp.Accent, 11.dp.toPx(), home, style = Stroke(1.5.dp.toPx()))
            Pic.HOUSE.draw(this, home, 14.dp.toPx(), Bp.Accent)
        }
        Region.entries.forEach { r ->
            val fit = filter?.let { r.fits[it] }
            val active = if (filter == null) r.fits.keys.any { open(state, r, it) } else open(state, r, filter)
            val main = filter ?: r.fits.keys.firstOrNull { open(state, r, it) } ?: r.fits.keys.first()
            val color = if (!active) Bp.Disabled else if (fit != null) gradeColor(fit.grade) else plantColor(main)
            val n = mine[r]?.size ?: 0
            Box(
                Modifier.offset(MAP_W * fx(r.lon) - MARK / 2, MAP_H * fy(r.lat) - MARK / 2).size(MARK).clip(RoundedCornerShape(10.dp)).clickable { onPick(r) }
                    .semantics { contentDescription = "Region ${r.label}" + if (filter != null) ", ${if (active && fit != null) fit.grade.label else "geht hier nicht"}" else "" },
                contentAlignment = Alignment.Center,
            ) {
                if (!active) Box(Modifier.size(10.dp).background(Bp.Disabled, CircleShape))
                else Box(Modifier.size(32.dp).background(if (picked == r) Bp.SurfaceHigh else Bp.Background, CircleShape).border(if (picked == r) 3.dp else 2.dp, if (picked == r) Color.White else color, CircleShape), contentAlignment = Alignment.Center) {
                    PicIcon(Pic.of(main), color, size = 20.dp)
                }
                if (n > 0) Box(Modifier.align(Alignment.TopEnd).size(16.dp).background(Bp.Accent, CircleShape), contentAlignment = Alignment.Center) {
                    Text("$n", style = MaterialTheme.typography.labelSmall, color = Bp.Background, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Die drei günstigsten Regionen für eine Technik. */
@Composable
private fun Ranking(state: GameState, infeed: Station, type: PlantType, onPick: (Region) -> Unit) {
    val best = Region.entries.filter { open(state, it, type) }.mapNotNull { r -> perMwh(state, infeed, r, type)?.let { r to it } }.sortedBy { it.second }.take(3)
    if (best.isEmpty()) Text("Überall ausgebaut.", style = MaterialTheme.typography.bodySmall, color = Bp.Warn)
    best.forEachIndexed { i, (r, eur) ->
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable { onPick(r) }.background(Bp.SurfaceHigh).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("${i + 1}", style = MaterialTheme.typography.titleMedium, color = Bp.Accent)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(r.label, style = MaterialTheme.typography.bodyMedium)
                Text(r.fits.getValue(type).why, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
            }
            Fact(Pic.BOLT, "${eur.roundToInt()} €/MWh", "Stromkosten")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RegionCard(state: GameState, infeed: Station, r: Region, filter: PlantType?, onRequest: (BuildRequest) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(r.label, style = MaterialTheme.typography.titleMedium, color = Bp.Accent)
        Text(r.nature, style = MaterialTheme.typography.bodySmall, color = Bp.TextDim)
        state.plants.filter { it.region == r }.forEach { PlantName(it, " · ${it.deal.label}") }
        r.fits.entries.sortedWith(compareBy({ it.key != filter }, { it.value.grade })).forEach { (t, fit) ->
            val tech = t.unlockedBy?.takeIf { !state.has(it) } ?: fit.needs?.takeIf { !state.has(it) }
            val eur = if (tech == null) perMwh(state, infeed, r, t) else null
            val can = eur != null
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).clickable(enabled = can) { onRequest(BuildRequest(DialogKind.PLANT, infeed.id, t, region = r)) }.background(Bp.SurfaceHigh).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PicIcon(Pic.of(t), if (can) plantColor(t) else Bp.Disabled, size = 32.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(t.label, style = MaterialTheme.typography.bodyMedium, color = if (can) Bp.Text else Bp.TextDim)
                    if (tech != null) Fact(Pic.FLASK, tech.label, "Braucht erst", color = Bp.TextDim)
                    else {
                        GradeTag(fit.grade)
                        Text(fit.why, style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
                        if (eur == null) Text("Alles vergeben", style = MaterialTheme.typography.labelSmall, color = Bp.Warn)
                        else FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Fact(Pic.BOLT, "${eur.roundToInt()} €/MWh", "Stromkosten")
                            Fact(Pic.AREA, Texts.power(Ground.freeKw(state, t, infeed.id, region = r)), "Platz")
                        }
                    }
                }
                if (can) Text("+", color = Bp.Accent, style = MaterialTheme.typography.titleLarge)
            }
        }
    }
}

/** Der Anschluss, über den alle Kraftwerke in der Ferne liefern. */
internal fun infeedOf(state: GameState) = state.stations.firstOrNull { it.kind == StationKind.INFEED }
