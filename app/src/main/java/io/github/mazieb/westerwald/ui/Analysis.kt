package io.github.mazieb.westerwald.ui

import androidx.compose.ui.Alignment
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mazieb.westerwald.game.Ground
import io.github.mazieb.westerwald.game.StationKind
import io.github.mazieb.westerwald.game.Adequacy
import io.github.mazieb.westerwald.game.AdequacyCheck
import io.github.mazieb.westerwald.game.GameState
import io.github.mazieb.westerwald.game.Generation
import io.github.mazieb.westerwald.game.Horizon
import io.github.mazieb.westerwald.game.LoadShift
import io.github.mazieb.westerwald.game.Profiles
import io.github.mazieb.westerwald.game.ShiftCurve
import io.github.mazieb.westerwald.game.Source
import io.github.mazieb.westerwald.game.SupplyProfile
import kotlin.math.max
import kotlin.math.roundToInt

/** Farben der Verbraucher, geprüft auf Unterscheidbarkeit bei Farbfehlsichtigkeit auf dunklem Grund. */
private val HouseholdColor = Color(0xFF3987E5)
private val BusinessColor = Color(0xFFC98500)
private val CarColor = Color(0xFF9085E9)
private val HeatPumpColor = Color(0xFFD95926)

/** Farben der Stromquellen. Auch geprüft, wenn eine Quelle fehlt und andere Flächen aneinandergrenzen. */
internal fun sourceColor(s: Source) = when (s) {
    Source.STEADY -> Color(0xFF008300)
    Source.NUCLEAR -> Color(0xFF9085E9)
    Source.FOSSIL -> Color(0xFFE66767)
    Source.WIND -> Color(0xFF3987E5)
    Source.SOLAR -> Color(0xFFC98500)
    Source.STORAGE -> Color(0xFF199E70)
    Source.GRID -> Color(0xFFD95926)
}

/** Gewählte Zeit, gemeinsam für Verbraucher und Erzeuger. */
internal data class TimePick(val year: Boolean = false, val moy: Int = 0, val at: Int? = null) {
    fun label(i: Int) = if (year) Texts.monthNames[i] else "$i Uhr"
    fun axis(i: Int) = if (year) Texts.monthNames[i] else "$i h"
    val season: String get() = seasonChips.first { it.second == moy }.first
}

private data class Layer(val label: String, val color: Color, val values: List<Double>)

/** Auswertung der Lastgänge: wer verbraucht und wer liefert wann, und wie weit lässt sich Strom verschieben? */
@Composable
fun AnalysisMenu(state: GameState) {
    var scope by remember { mutableStateOf<String?>(null) }
    var time by remember { mutableStateOf(TimePick()) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AdequacyPanel(state)
        ScopeChips(state, scope) { scope = it; time = time.copy(at = null) }
        TimeChips(time) { time = it }
        LoadPanel(state, scope, time) { time = it }
        SupplyPanel(state, scope, time) { time = it }
        ShiftPanel(state, scope)
    }
}

@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().background(Bp.SurfaceHigh, RoundedCornerShape(8.dp)).padding(10.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp), content = content,
)

private data class Share(val label: String, val color: Color, val value: Double)

/** Ampel für Stunden, Tage und Monate: Passen Erzeugung und Speicher zum Bedarf? */
@Composable
private fun AdequacyPanel(state: GameState) = Panel {
    val rows = remember(state) { AdequacyCheck.all(state) }
    Text("Passt alles zusammen?", style = MaterialTheme.typography.titleSmall)
    Why("Der volle Balken ist dein Bedarf. Die Farben zeigen, womit du ihn im Winter decken kannst.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    rows.forEach { AdequacyRow(state, it) }
    Why("Gesamtnetz mit intakten Anlagen und Beispielwetter.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdequacyRow(state: GameState, a: Adequacy) = Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    fun amount(v: Double) = if (a.horizon == Horizon.SHORT) Texts.power(v.roundToInt()) else Texts.energy(v)
    val (verdict, color) = when {
        a.gap > 0.02 * a.need -> "reicht nicht" to Bp.Bad
        !a.covered -> "nur mit Überlandnetz" to Bp.Warn
        else -> "passt" to Bp.Ok
    }
    Text(
        when (a.horizon) {
            Horizon.SHORT -> "Stunden: Spitze am Wintertag"
            Horizon.MEDIUM -> "Tage: vier Tage Dunkelflaute"
            Horizon.LONG -> "Monate: das Winterhalbjahr"
        },
        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp),
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PicIcon(if (color == Bp.Ok) Pic.CHECK else if (color == Bp.Warn) Pic.GRID else Pic.WARN, color, size = 16.dp)
        Text("${amount(a.need)}: $verdict", style = MaterialTheme.typography.bodySmall, color = color)
    }
    val shares = listOf(
        Share("Kraftwerke", sourceColor(Source.FOSSIL), a.plants), Share("Wind und Sonne", sourceColor(Source.WIND), a.renewable),
        Share("Speicher", sourceColor(Source.STORAGE), a.storage), Share("Überlandnetz", sourceColor(Source.GRID), a.grid), Share("fehlt", Bp.Disabled, a.gap),
    ).filter { it.value >= 0.005 * a.need }
    Row(Modifier.fillMaxWidth().height(14.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        shares.forEach { Box(Modifier.weight((it.value / a.need).toFloat()).fillMaxHeight().background(it.color, RoundedCornerShape(2.dp))) }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        shares.forEach { LegendDot(it.color, "${it.label} ${amount(it.value)}") }
    }
    adequacyAdvice(state, a).forEach { Why(it, style = MaterialTheme.typography.labelSmall, color = Bp.Text) }
}

private fun adequacyAdvice(state: GameState, a: Adequacy): List<String> = buildList {
    a.addKw?.let { kw ->
        val size = Texts.power(kw)
        add(when (a.horizon) {
            Horizon.SHORT -> "Ohne Überlandnetz fehlt Leistung: etwa $size ${a.addType.label} oder ein regelbares Kraftwerk."
            Horizon.MEDIUM -> "Ohne Überlandnetz fehlt Vorrat: etwa $size ${a.addType.label} (oder Gas, Erdwärme). Batterien sind nach wenigen Stunden leer."
            Horizon.LONG -> "Ohne Überlandnetz fehlt Energie: etwa $size ${a.addType.label} mehr."
        })
        val room = state.stations.firstOrNull { it.kind == StationKind.SUBSTATION }?.let { Ground.freeKw(state, a.addType, it.id) } ?: 0
        if (room < kw) add("Vor Ort ist dafür nur noch Platz für ${Texts.power(room)}. Fernkraftwerke liefern den Rest, helfen aber nicht, wenn das Überlandnetz ausfällt.")
    }
    val use = a.storageUse?.let { (it * 100).roundToInt() }
    val many = a.surplusKwh > (if (a.horizon == Horizon.SHORT) a.need else 0.05 * a.need)
    when (a.horizon) {
        Horizon.SHORT -> {
            if (use != null) add("Deine Speicher werden am besten Tag zu $use % genutzt." + when {
                use >= 40 -> ""
                many -> " Für den Tagesausgleich sind sie groß genug."
                else -> " Mehr Wind und Sonne würde sie besser füllen."
            })
            if (many) add("An sonnigen oder windigen Tagen bleiben ${Texts.energy(a.surplusKwh)} übrig." + if (use == null || use >= 40) " Mehr Speicher könnten sie aufnehmen." else "")
        }
        Horizon.MEDIUM -> Unit
        Horizon.LONG -> when {
            use != null -> add("Der Überschuss füllt den Saisonspeicher zu $use %." + if (use < 60) " Dafür fehlen noch Wind und Sonne." else "")
            many -> add("Im Jahr bleiben ${Texts.energy(a.surplusKwh)} übrig. Ein Saisonspeicher rettet davon rund ein Drittel in den Winter.")
        }
    }
}

private fun scopeName(state: GameState, scope: String?) = scope?.let { state.station(it)?.name } ?: "Gesamtnetz"

/** Jahreszeit oder ganzes Jahr, gilt für Verbraucher und Erzeuger. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TimeChips(time: TimePick, onTime: (TimePick) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    seasonChips.forEach { (label, m) ->
        FilterChip(selected = !time.year && time.moy == m, onClick = { onTime(TimePick(moy = m)) }, label = { Text(label) })
    }
    FilterChip(selected = time.year, onClick = { onTime(TimePick(year = true)) }, label = { Text("Jahr") })
}

/** Gestapelter Lastgang nach Verbrauchern, als Tag oder als Spitzen über das Jahr. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoadPanel(state: GameState, scope: String?, time: TimePick, onTime: (TimePick) -> Unit) = Panel {
    val yearMode = time.year
    val moy = time.moy
    Text("Wer verbraucht wann?", style = MaterialTheme.typography.titleSmall)
    val layers = remember(state, scope, yearMode, moy) {
        val d = if (yearMode) null else Profiles.day(state, scope, moy)
        // Im Jahr zählt je Monat die Stunde mit der höchsten Last.
        val months = if (yearMode) (0 until 12).map { m -> Profiles.day(state, scope, m).let { it to it.load.indices.maxBy { h -> it.load[h] } } } else emptyList()
        fun of(label: String, color: Color, f: (io.github.mazieb.westerwald.game.DayProfile) -> List<Double>) =
            Layer(label, color, d?.let(f) ?: months.map { (p, h) -> f(p)[h] })
        listOf(
            of("Haushalte", HouseholdColor) { it.households }, of(if (scope == null) "Gewerbe und Umland" else "Gewerbe", BusinessColor) { it.business },
            of("E-Autos", CarColor) { it.cars }, of("Wärmepumpen", HeatPumpColor) { it.heatPumps },
        )
    }
    val totals = layers.first().values.indices.map { i -> layers.sumOf { it.values[i] } }
    val at = (time.at ?: totals.indices.maxBy { totals[it] }).coerceIn(totals.indices)
    Text(
        scopeName(state, scope) + if (yearMode) " · höchste Last je Monat" else " · typischer Tag im ${time.season}",
        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
    )
    StackChart(layers, totals, at, time::axis, if (yearMode) 2 else 4) { onTime(time.copy(at = it)) }
    Text(
        "${time.label(at)}: ${Texts.power(totals[at].roundToInt())}" + if (time.at == null) " (Spitze)" else "",
        style = MaterialTheme.typography.bodySmall,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        layers.forEach { LegendDot(it.color, "${it.label} ${Texts.power(it.values[at].roundToInt())}") }
    }
    Why("Tippe in das Diagramm, um andere Zeiten abzulesen.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
}

/** Gestapelte Stromquellen mit Verbrauchslinie, Werten zur gewählten Zeit und Aufteilung nach Anlagen. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SupplyChart(
    s: SupplyProfile, scope: String?, time: TimePick, at: Int,
    lines: List<Pair<String, Series>> = emptyList(), onTime: (TimePick) -> Unit,
) {
    fun name(src: Source) = if (src == Source.GRID && scope != null) "aus dem Netz" else src.label
    val used = s.sources.filterValues { v -> v.any { it >= 0.5 } }
    val layers = used.map { (src, v) -> Layer(name(src), sourceColor(src), v) }
    val totals = s.load.indices.map { i -> layers.sumOf { it.values[i] } }
    val all = listOf("Verbrauch" to Series(s.load, Bp.Text)) + lines
    StackChart(layers, totals, at, time::axis, if (time.year) 2 else 4, all.map { it.second }) { onTime(time.copy(at = it)) }
    Text(
        "${time.label(at)}: ${Texts.power(totals[at].roundToInt())} geliefert, ${Texts.power(s.load[at].roundToInt())} verbraucht",
        style = MaterialTheme.typography.bodySmall,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        layers.forEach { LegendDot(it.color, "${it.label} ${Texts.power(it.values[at].roundToInt())}") }
        all.forEach { (label, l) -> LegendDot(l.color, "$label (Linie)") }
    }
    for (src in used.keys) {
        val parts = s.details[src].orEmpty().mapValues { it.value[at].roundToInt() }.filterValues { it > 0 }
        if (src == Source.GRID || src == Source.WIND || parts.isEmpty()) continue
        Text(
            "${name(src)}: " + parts.entries.sortedByDescending { it.value }.joinToString(", ") { "${it.key} ${Texts.power(it.value)}" },
            style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
        )
    }
}

/** Gestapelter Lastgang nach Stromquellen. Die Linie zeigt den Verbrauch. */
@Composable
private fun SupplyPanel(state: GameState, scope: String?, time: TimePick, onTime: (TimePick) -> Unit) = Panel {
    Text("Wer liefert wann?", style = MaterialTheme.typography.titleSmall)
    val s = remember(state, scope, time.year, time.moy) { if (time.year) Generation.year(state, scope) else Generation.day(state, scope, time.moy) }
    val at = (time.at ?: s.load.indices.maxBy { s.load[it] }).coerceIn(s.load.indices)
    Text(
        scopeName(state, scope) + if (time.year) " · Durchschnitt je Monat" else " · typischer Tag im ${time.season}",
        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
    )
    SupplyChart(s, scope, time, at, onTime = onTime)
    val gap = s.gap[at].roundToInt()
    val charging = s.charging[at].roundToInt()
    val surplus = s.surplus[at].roundToInt()
    if (gap > 0) Text("${Texts.power(gap)} fehlen!", style = MaterialTheme.typography.bodySmall, color = Bp.Bad)
    if (charging > 0) Text("${Texts.power(charging)} laden Speicher.", style = MaterialTheme.typography.bodySmall, color = Bp.Ok)
    if (surplus > 0) Text(
        "${Texts.power(surplus)} übrig",
        style = MaterialTheme.typography.bodySmall, color = Bp.Warn,
    )
    Why(
        "Flächen über der Linie laden Speicher oder sind Überschuss. Wind und Sonne liefern zuerst, danach die jeweils günstigste Quelle. Beispielwetter zur Veranschaulichung.",
        style = MaterialTheme.typography.labelSmall, color = Bp.TextDim,
    )
}

@Composable
private fun StackChart(layers: List<Layer>, totals: List<Double>, at: Int, xLabel: (Int) -> String, labelEvery: Int, lines: List<Series> = emptyList(), onPick: (Int) -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 9.sp, color = Bp.TextDim, fontFamily = FontFamily.Monospace)
    val n = totals.size
    Canvas(
        Modifier.fillMaxWidth().height(180.dp).pointerInput(n) {
            detectTapGestures { p ->
                val left = 46.dp.toPx()
                onPick(((p.x - left) / (size.width - left) * (n - 1)).roundToInt().coerceIn(0, n - 1))
            }
        },
    ) {
        val left = 46.dp.toPx()
        val h = size.height - 16.dp.toPx()
        val top = max(max(totals.max(), lines.maxOfOrNull { it.values.max() } ?: 0.0), 1.0) * 1.1
        fun x(i: Int) = left + (size.width - left) * i / (n - 1)
        fun y(v: Double) = (h - h * v / top).toFloat()
        for (v in listOf(0.0, top / 2, top)) {
            drawLine(Bp.GridMajor, Offset(left, y(v)), Offset(size.width, y(v)), 1f)
            val t = measurer.measure(Texts.power(v.roundToInt()), style)
            drawText(t, topLeft = Offset(left - 4.dp.toPx() - t.size.width, (y(v) - t.size.height / 2f).coerceAtLeast(0f)))
        }
        var base = List(n) { 0.0 }
        for (l in layers) {
            val upper = base.zip(l.values) { a, b -> a + b }
            if (l.values.max() > 0) {
                val p = Path()
                upper.forEachIndexed { i, v -> if (i == 0) p.moveTo(x(i), y(v)) else p.lineTo(x(i), y(v)) }
                for (i in n - 1 downTo 0) p.lineTo(x(i), y(base[i]))
                p.close()
                drawPath(p, l.color)
                // Schmale Lücke in der Grundfarbe trennt die Flächen.
                val edge = Path()
                upper.forEachIndexed { i, v -> if (i == 0) edge.moveTo(x(i), y(v)) else edge.lineTo(x(i), y(v)) }
                drawPath(edge, Bp.SurfaceHigh, style = Stroke(1.5.dp.toPx()))
            }
            base = upper
        }
        for (l in lines) {
            val p = Path()
            l.values.forEachIndexed { i, v -> y(v.coerceAtLeast(0.0)).let { if (i == 0) p.moveTo(x(i), it) else p.lineTo(x(i), it) } }
            // Dunkler Rand, damit die Linie auf jeder Fläche lesbar ist.
            drawPath(p, Bp.Background, style = Stroke((l.width + 3).dp.toPx()))
            drawPath(p, l.color, style = Stroke(l.width.dp.toPx(), pathEffect = if (l.dashed) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
        }
        drawLine(Bp.Text, Offset(x(at), 0f), Offset(x(at), h), 1.dp.toPx())
        for (i in 0 until n step labelEvery) {
            val t = measurer.measure(xLabel(i), style)
            drawText(t, topLeft = Offset((x(i) - t.size.width / 2f).coerceIn(left - 10f, size.width - t.size.width), h + 2.dp.toPx()))
        }
    }
}

/** Lastverschiebung auf drei Zeitskalen: Restbedarf vorher und nachher. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShiftPanel(state: GameState, scope: String?) = Panel {
    var horizon by remember { mutableStateOf(Horizon.SHORT) }
    Text("Was lässt sich verschieben?", style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Horizon.entries.forEach { h -> FilterChip(selected = horizon == h, onClick = { horizon = h }, label = { Text(h.label) }) }
    }
    val c = remember(state, scope, horizon) { LoadShift.curve(state, scope, horizon) }
    Text("${scopeName(state, scope)} · ${horizon.span}", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    ProfileChart(
        listOf(Series(c.before, Bp.TextDim, dashed = true), Series(c.after, Bp.Accent, width = 3f)),
        xLabel = {
            when (horizon) {
                Horizon.SHORT -> "$it h"
                Horizon.MEDIUM -> "Tag ${it + 1}"
                Horizon.LONG -> Texts.monthNames[it]
            }
        },
        labelEvery = when (horizon) { Horizon.SHORT -> 4; Horizon.MEDIUM -> 3; Horizon.LONG -> 2 },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LegendDot(Bp.TextDim, "ohne Verschiebung")
        LegendDot(Bp.Accent, "mit Verschiebung")
    }
    val cut = c.peakBefore - c.peakAfter
    Text(
        if (c.movedKwh < 1) "Hier verschiebst du noch nichts."
        else "${Texts.energy(c.movedKwh)} verschoben, die Spitze sinkt um ${Texts.power(cut.roundToInt())}.",
        style = MaterialTheme.typography.bodySmall, color = if (c.movedKwh < 1) Bp.Warn else Bp.Ok,
    )
    c.parts.forEach { p ->
        Text("${p.label}: ${Texts.energy(p.movedKwh)}, bis ${Texts.power(p.powerKw.roundToInt())}", style = MaterialTheme.typography.labelSmall, color = Bp.Text)
    }
    Why(shiftAdvice(scope, c), style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
    Why("Restbedarf ist der Verbrauch minus Wind und Sonne. Unter null gibt es Überschuss. Beispielwetter zur Veranschaulichung.", style = MaterialTheme.typography.labelSmall, color = Bp.TextDim)
}

private fun shiftAdvice(scope: String?, c: ShiftCurve): String = when {
    c.peakBefore <= 0 -> "Wind und Sonne decken hier schon alles, es gibt nur Überschuss. Verschieben bringt nichts mehr."
    scope != null && c.horizon != Horizon.SHORT -> "In einer einzelnen Zone stehen nur Heimspeicher. Speicher für Tage und Monate stehen am Umspannwerk, sieh dir dafür das Gesamtnetz an."
    c.horizon == Horizon.SHORT -> "Über Stunden helfen dynamische Tarife, Heimspeicher, Auto-Akkus und Batterien."
    c.horizon == Horizon.MEDIUM -> "Über Tage zählt der Vorrat, nicht die Leistung: Pumpspeicher, Redox-Flow, Flüssigluft, Carnot-Batterie oder Eisen-Luft-Akkus."
    c.surplusSteps == 0 -> "Für den Winter speichern geht nur mit Überschuss. Dafür fehlen noch Wind und Sonne."
    else -> "In ${c.surplusSteps} Monaten gibt es Überschuss. Ein Saisonspeicher macht daraus Wasserstoff für den Winter, rund zwei Drittel gehen dabei verloren."
}
