package io.github.mazieb.westerwald.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mazieb.westerwald.game.CustomerGroup
import io.github.mazieb.westerwald.game.PlantType
import io.github.mazieb.westerwald.game.TeamTask
import io.github.mazieb.westerwald.game.Trend

/** Piktogramme auf einem Raster von 24 x 24: [line] wird als Strich gezeichnet, [fill] gefüllt. */
enum class Pic(private val line: String = "", private val fill: String = "") {
    MAP("M3 6l6-2 6 2 6-2v14l-6 2-6-2-6 2z M9 4v14 M15 6v14"),
    BUILD("M7 21V3h13 M3 8h17 M7 3L3 8 M17 8v4 M3 21h8 M7 13h0", "M14 12h6v5h-6z"),
    GRID("M12 2L6.500 22 M12 2l5.500 20 M4 7h16 M4 7v2 M20 7v2 M6 13h12 M9.500 13l6.500 5 M14.500 13L8 18"),
    COIN("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M15.500 8.700a4.500 4.500 0 1 0 0 6.600 M7 10.700h5.500 M7 13.300h5.500"),
    PEOPLE("M9 4a3.500 3.500 0 1 0 0 7a3.500 3.500 0 1 0 0-7z M2.500 20c0-4 3-6 6.500-6s6.500 2 6.500 6 M16 4.500a3.300 3.300 0 0 1 0 6.300 M18 14.300c2.300.8 3.600 2.800 3.600 5.700"),
    FLASK("M8.500 3h7 M10 3v6l-5.500 9.500c-.8 1.400.1 2.500 1.500 2.500h12c1.400 0 2.300-1.100 1.500-2.500L14 9V3", "M8.500 14.500h7l3 5h-13z"),
    CONTROL("M4 6h7 M17 6h3 M4 12h1 M11 12h9 M4 18h9 M19 18h1 M14 4a2 2 0 1 0 0 4a2 2 0 1 0 0-4z M8 10a2 2 0 1 0 0 4a2 2 0 1 0 0-4z M16 16a2 2 0 1 0 0 4a2 2 0 1 0 0-4z"),
    PLAY(fill = "M7 4l13 8-13 8z"),
    FAST(fill = "M3 5l9 7-9 7z M12 5l9 7-9 7z"),
    PAUSE("M9 5v14 M15 5v14"),
    HELP("M8 8.500a4 4 0 1 1 5.700 3.500c-1.200.6-1.700 1.400-1.700 2.700 M12 19v.1"),
    MENU("M4 6h16 M4 12h16 M4 18h16"),
    HOURGLASS("M6 3h12 M6 21h12 M7 3c0 5 5 6 5 9s-5 4-5 9 M17 3c0 5-5 6-5 9s5 4 5 9"),
    TRADE("M7 20V5 M3 9l4-4 4 4 M17 4v15 M13 15l4 4 4-4"),
    PLANT("M3 21V11l5 3v-3l5 3v-3l4 2.500V3h4v18z"),
    BATTERY("M3 7h15v10H3z M21 10v4", "M5.500 9.500h6v5h-6z"),
    HELMET("M2.500 17.500h19 M5 17.500v-3a7 7 0 0 1 14 0v3 M10 8V5.500h4V8 M10 8v5 M14 8v5"),
    WARN("M12 3L2 20.500h20z M12 10v4.500 M12 17.500v.1"),
    CHECK("M4 12.500l5.500 5.500L20 6.500"),
    CROSS("M5 5l14 14 M19 5L5 19"),
    PIN("M12 21.500c-4.500-5-7-8-7-11.500a7 7 0 0 1 14 0c0 3.500-2.500 6.500-7 11.500z", "M12 7.500a2.500 2.500 0 1 0 0 5a2.500 2.500 0 1 0 0-5z"),
    NEXT("M4 12h15 M13 6l6 6-6 6"),
    LAYERS("M12 3L2 8.500l10 5.500 10-5.500z M2 13.500L12 19l10-5.500"),
    LEGEND("M10 6h11 M10 12h11 M10 18h11", "M3 4h4v4H3z M3 10h4v4H3z M3 16h4v4H3z"),
    CHART("M4 3v18h17 M7.500 16l4-5 4 3 5-7"),
    CONTRACT("M5.500 2.500H14l5 5v14H5.500z M9 11h6.500 M9 14.500h6.500 M9 18h3"),
    LEAF("M5 19C3 9 10 4 20.500 4c0 10.500-5.500 17-15.500 15z M3 21.500L13 11"),
    BOLT(fill = "M14 2L5 13.500h6L9.500 22 19 10h-6z"),
    WIND("M12 11v11 M12 10V2 M12 10l7 4.200 M12 10l-7 4.200"),
    OFFSHORE("M12 9v8 M12 8V1.500 M12 8l6 3.500 M12 8l-6 3.500 M2 20c1.700-1.800 3.300-1.800 5 0s3.300 1.800 5 0 3.300-1.800 5 0 3.300 1.800 5 0"),
    SUN("M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8z M12 2v2.500 M12 19.500V22 M2 12h2.500 M19.500 12H22 M5 5l1.700 1.700 M17.300 17.300L19 19 M5 19l1.700-1.700 M17.300 6.700L19 5"),
    COAL("M3 16l3-8 6-4 6 3 3 8-4 5H7z M6 8l5 4 7-5 M11 12l-4 8 M11 12l6 8"),
    FLAME("M12 2.500c1 5 6 7 6 12a6 6 0 0 1-12 0C6 11 8 10 8.500 7c1.500 1 2 2 2 3.500C12 8 12 5 12 2.500z"),
    DROP("M12 2.500c4 5 6.500 8.500 6.500 12a6.500 6.500 0 0 1-13 0c0-3.500 2.500-7 6.500-12z M8.500 14.500a3.500 3.500 0 0 0 3 3.500"),
    PUMPED("M2 4v5h8V4 M14 15v5h8v-5 M10 7h7v8 M14.500 12.500L17 15l2.500-2.500", "M2 6h8v3H2z M14 17h8v3h-8z"),
    BIOGAS("M3 20.500v-7a9 7.500 0 0 1 18 0v7z M3 13.500h18 M12 6V2.500"),
    GEOTHERMAL("M3 20.500h18 M7 16c-2.500-3 2.500-5 0-9 M12 16c-2.500-3 2.500-6 0-12 M17 16c-2.500-3 2.500-5 0-9"),
    ATOM("M2 12a10 4 0 0 0 20 0a10 4 0 0 0-20 0z M7 3.340A10 4 60 0 0 17 20.660A10 4 60 0 0 7 3.340z M17 3.340A10 4 120 0 0 7 20.660A10 4 120 0 0 17 3.340z", "M12 10.200a1.800 1.800 0 1 0 0 3.600a1.800 1.800 0 1 0 0-3.600z"),
    FUSION("M12 2.500a9.500 9.500 0 1 0 0 19a9.500 9.500 0 1 0 0-19z", "M12 6l1.700 4.300L18 12l-4.300 1.700L12 18l-1.700-4.300L6 12l4.300-1.700z"),
    TANK("M5 6c0-4 14-4 14 0v12c0 4-14 4-14 0z M5 6c0 4 14 4 14 0"),
    FLOW("M3 9h7v12H3z M14 9h7v12h-7z M6.500 9V4h11v5 M10 17h4"),
    FROST("M12 2v20 M3.340 7l17.320 10 M20.660 7L3.340 17 M9.500 3.500L12 6l2.500-2.500 M9.500 20.500L12 18l2.500 2.500"),
    THERMO("M10 14V5a2 2 0 0 1 4 0v9a4.200 4.200 0 1 1-4 0z", "M12 15.500a2 2 0 1 0 0 4a2 2 0 1 0 0-4z"),
    CLOCK("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z M12 7v5l3.500 2"),
    AREA("M3 8V3h5 M16 3h5v5 M21 16v5h-5 M8 21H3v-5 M8 12h8 M12 8v8"),
    WRENCH("M20.500 7.500a5 5 0 0 1-6.700 4.700L7 19.500a2 2 0 0 1-3-3l7.300-6.800a5 5 0 0 1 6-6.500L14.500 6l.5 3 3 .5z"),
    BOOK("M12 6c-3-2-6-2-9-1v14c3-1 6-1 9 1c3-2 6-2 9-1V5c-3-1-6-1-9 1z M12 6v14"),
    MEGAPHONE("M3 10v4.500h4l9 4.500V5l-9 5z M19 9.500c1.500 1.500 1.500 4 0 5.500 M7 14.500V20h3v-4"),
    HOUSE("M3 11.500l9-8 9 8 M5.500 9.500v11h13v-11 M10 20.500v-6h4v6"),
    SHOP("M4 9.500l2-6h12l2 6z M5.500 9.500v11h13v-11 M10 20.500v-6h4v6"),
    CAR("M3 16v-4l2.500-1L8 6.500h7L18 11l3 1v4z M7.500 14.500a2 2 0 1 0 0 4a2 2 0 1 0 0-4z M16.500 14.500a2 2 0 1 0 0 4a2 2 0 1 0 0-4z"),
    HEATPUMP("M2.500 5h19v14h-19z M9.500 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8z M9.500 8v8 M5.500 12h8 M17 9h1.500 M17 12h1.500 M17 15h1.500"),
    STUDY("M2 9l10-5 10 5-10 5z M6 11.500V16c3 3 9 3 12 0v-4.500 M22 9v6"),
    REST("M20.500 14A8.500 8.500 0 1 1 10 3.500a7 7 0 0 0 10.500 10.500z"),
    BELL("M6 17v-6a6 6 0 0 1 12 0v6z M3.500 17h17 M10.500 20.500h3 M12 5V3"),
    SCHEMATIC("M3 3h6v6H3z M15 15h6v6h-6z M9 6h9v9"),
    HILLS("M2 19.500l7-12 4.500 7.500L16 11l6 8.500z M17 4a2 2 0 1 0 0 4a2 2 0 1 0 0-4z"),
    SAVE("M4 4h12l4 4v12H4z M8 4v5h7V4 M7.500 20v-6h9v6"),
    LOAD("M3 19V5h6l2 3h10v11z M12 10.500v5.500 M9.500 13.500L12 16l2.500-2.500"),
    SAVING("M12 3v11 M7.500 9.500L12 14l4.500-4.500 M4 15v5.500h16V15"),
    SICK("M4 4h16v16H4z M12 8v8 M8 12h8"),
    UP("M12 20V5 M6 11l6-6 6 6"),
    ;

    private val linePath: Path? by lazy { line.ifEmpty { null }?.let { PathParser().parsePathString(it).toPath() } }
    private val fillPath: Path? by lazy { fill.ifEmpty { null }?.let { PathParser().parsePathString(it).toPath() } }

    /** Zeichnet das Symbol um [c] mit der Kantenlänge [s] in Pixeln. */
    fun draw(scope: DrawScope, c: Offset, s: Float, color: Color) = scope.withTransform({
        translate(c.x - s / 2, c.y - s / 2)
        scale(s / 24f, s / 24f, Offset.Zero)
    }) {
        fillPath?.let { drawPath(it, color) }
        linePath?.let { drawPath(it, color, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }

    companion object {
        fun of(t: PlantType) = when (t) {
            PlantType.COAL -> COAL
            PlantType.GAS -> FLAME
            PlantType.WIND -> WIND
            PlantType.OFFSHORE -> OFFSHORE
            PlantType.SOLAR -> SUN
            PlantType.BATTERY -> BATTERY
            PlantType.SEASONAL -> TANK
            PlantType.PUMPED -> PUMPED
            PlantType.FLOW -> FLOW
            PlantType.LIQUID_AIR -> FROST
            PlantType.CARNOT -> THERMO
            PlantType.HYDRO -> DROP
            PlantType.BIOGAS -> BIOGAS
            PlantType.GEOTHERMAL -> GEOTHERMAL
            PlantType.SMR -> ATOM
            PlantType.FUSION -> FUSION
        }

        fun of(t: Trend) = when (t) {
            Trend.PV -> SUN
            Trend.WALLBOX -> CAR
            Trend.HEAT_PUMP -> HEATPUMP
            Trend.HOUSING -> HOUSE
            Trend.COMMERCE -> SHOP
            Trend.HOME_STORAGE -> BATTERY
            Trend.SAVING -> SAVING
        }

        fun of(g: CustomerGroup) = when (g) {
            CustomerGroup.PRIVATE -> HOUSE
            CustomerGroup.COMMERCE -> SHOP
            CustomerGroup.INDUSTRY -> PLANT
        }

        fun of(t: TeamTask) = when (t) {
            TeamTask.STANDBY -> BELL
            TeamTask.GRID -> GRID
            TeamTask.PLANTS -> PLANT
            TeamTask.PROJECT -> BUILD
            TeamTask.TRAINING -> STUDY
            TeamTask.REST -> REST
        }
    }
}

/** Ein Piktogramm. [label] liest der Bildschirmleser vor, ohne steht daneben schon ein Text. */
@Composable
fun PicIcon(pic: Pic, tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp, label: String? = null) {
    Canvas(modifier.size(size).let { m -> if (label != null) m.semantics { contentDescription = label } else m }) {
        pic.draw(this, Offset(this.size.width / 2, this.size.height / 2), this.size.minDimension, tint)
    }
}
