package io.github.mazieb.westerwald.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily

/** Farben im Stil eines technischen Schaltplans: dunkler Grund, Spannungsebenen als Leitungsfarben. */
object Bp {
    val Background = Color(0xFF0A141D)
    val Surface = Color(0xFF101E2B)
    val SurfaceHigh = Color(0xFF16293A)
    val Grid = Color(0xFF14283A)
    val GridMajor = Color(0xFF1C374F)
    val Text = Color(0xFFD5E4F0)
    val TextDim = Color(0xFF7F97AB)
    val Accent = Color(0xFF4FC3F7)

    /** Spannungsebenen: 110 kV, 20 kV, 0,4 kV. */
    val Hv = Color(0xFFFF6E6E)
    val Mv = Color(0xFF4FD6BE)
    val Lv = Color(0xFF8AA4BA)

    val Ok = Color(0xFF3DDC84)
    val Warn = Color(0xFFFFB300)
    val Bad = Color(0xFFFF4D4D)
    val Disabled = Color(0xFF5B6B78)

    val Street = Color(0xFF2A4259)
    val StreetMain = Color(0xFF3F6382)
    val Rail = Color(0xFF50657A)
}

private val Mono = FontFamily.Monospace

private fun Typography.mono() = copy(
    displayLarge = displayLarge.copy(fontFamily = Mono), displayMedium = displayMedium.copy(fontFamily = Mono),
    displaySmall = displaySmall.copy(fontFamily = Mono), headlineLarge = headlineLarge.copy(fontFamily = Mono),
    headlineMedium = headlineMedium.copy(fontFamily = Mono), headlineSmall = headlineSmall.copy(fontFamily = Mono),
    titleLarge = titleLarge.copy(fontFamily = Mono), titleMedium = titleMedium.copy(fontFamily = Mono),
    titleSmall = titleSmall.copy(fontFamily = Mono), bodyLarge = bodyLarge.copy(fontFamily = Mono),
    bodyMedium = bodyMedium.copy(fontFamily = Mono), bodySmall = bodySmall.copy(fontFamily = Mono),
    labelLarge = labelLarge.copy(fontFamily = Mono), labelMedium = labelMedium.copy(fontFamily = Mono),
    labelSmall = labelSmall.copy(fontFamily = Mono),
)

val MonoLabel = TextStyle(fontFamily = Mono)

/** Das Spiel hat nur ein Aussehen: dunkel und technisch. */
@Composable
fun WesterwaldTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Bp.Accent,
            onPrimary = Color(0xFF00212F),
            background = Bp.Background,
            onBackground = Bp.Text,
            surface = Bp.Surface,
            onSurface = Bp.Text,
            surfaceVariant = Bp.SurfaceHigh,
            onSurfaceVariant = Bp.TextDim,
            outline = Bp.TextDim,
            error = Bp.Bad,
        ),
        typography = Typography().mono(),
        content = content,
    )
}
