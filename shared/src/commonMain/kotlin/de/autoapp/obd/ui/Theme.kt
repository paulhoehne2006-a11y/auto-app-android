package de.autoapp.obd.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import de.autoapp.obd.resources.Res
import de.autoapp.obd.resources.manrope
import org.jetbrains.compose.resources.Font

/*
 * Farben wie DocFlow: ruhiges Anthrazit, matte Flächen mit feiner Haarlinie, ein einziger Akzent (Indigo).
 * Keine Verläufe, kein Leuchten – Tiefe entsteht nur über Flächenstufen.
 * Hell: DocFlows „Crisp Light“ – kühles Weißgrau, weiße Karten mit ganz leichtem Schatten.
 */
@Immutable
data class AppColors(
    val isDark: Boolean,
    val bg: Color,
    /** Karte (DocFlow: surfaceContainerLow). */
    val card: Color,
    /** Fläche in Karten: Knöpfe, Eingabefelder, Umschalter (DocFlow: surfaceContainer). */
    val cardHigh: Color,
    /** Noch eine Stufe heller (DocFlow: surfaceContainerHigh) – gewählte Elemente auf [cardHigh]. */
    val cardHighest: Color,
    /** Haarlinie um Karten und zwischen Zeilen. */
    val border: Color,
    val nav: Color,
    val text: Color,
    val muted: Color,
    /** Etwas hellerer Nebentext (Trend, Balkenwerte). */
    val subtle: Color,
    /** Der eine Akzent (Indigo). */
    val accent: Color,
    /** Schrift auf gefülltem Akzent. */
    val onAccent: Color,
    /** Zarte Akzentfläche: gewählter Reiter, Plakette (DocFlow: primaryContainer). */
    val accentSoft: Color,
    val onAccentSoft: Color,
    /** „Live“-Farbe – Adapter verbunden. */
    val live: Color,
    /** Hintergrund von Fortschrittsbalken und Ringen. */
    val track: Color,
    /** Gedämpfte Balken im Diagramm. */
    val barDim: Color,
    /** Gewählte Option im Umschalter. */
    val segmentOn: Color,
    val ok: Color,
    val warn: Color,
    val bad: Color,
    /** Kartenhintergrund und Straßen der Beispielkarte. */
    val mapBg: Color,
    val mapRoad: Color,
    val mapRoadMinor: Color,
    val mapBlock: Color,
)

// DocFlow „Deep Anthracite + Indigo“
val DarkAppColors = AppColors(
    isDark = true,
    bg = Color(0xFF0E1117),
    card = Color(0xFF151922),
    cardHigh = Color(0xFF1B202C),
    cardHighest = Color(0xFF232938),
    border = Color(0x0FFFFFFF),
    nav = Color(0xFF151922),
    text = Color(0xFFF1F5F9),
    muted = Color(0xFF94A3B8),
    subtle = Color(0xFFCBD5E1),
    accent = Color(0xFF818CF8),
    onAccent = Color(0xFF0F1228),
    accentSoft = Color(0xFF262B5A),
    onAccentSoft = Color(0xFFE0E7FF),
    live = Color(0xFF38BDF8),
    track = Color(0xFF232938),
    barDim = Color(0xFF2D3548),
    segmentOn = Color(0xFF262B5A),
    ok = Color(0xFF6EE7B7),
    warn = Color(0xFFFBBF24),
    bad = Color(0xFFF87171),
    mapBg = Color(0xFF151922),
    mapRoad = Color(0xFF2D3548),
    mapRoadMinor = Color(0xFF1B202C),
    mapBlock = Color(0xFF1A1F2B),
)

// DocFlow „Crisp Light + Indigo“
val LightAppColors = AppColors(
    isDark = false,
    bg = Color(0xFFF5F6FA),
    card = Color(0xFFFFFFFF),
    cardHigh = Color(0xFFEEF1F7),
    cardHighest = Color(0xFFE5E9F2),
    border = Color(0xFFE2E6F0),
    nav = Color(0xFFFFFFFF),
    text = Color(0xFF0F172A),
    muted = Color(0xFF64748B),
    subtle = Color(0xFF334155),
    accent = Color(0xFF4F46E5),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFE0E7FF),
    onAccentSoft = Color(0xFF1E1B4B),
    live = Color(0xFF0284C7),
    track = Color(0xFFE5E9F2),
    barDim = Color(0xFFDCE1EE),
    segmentOn = Color(0xFFE0E7FF),
    ok = Color(0xFF15803D),
    warn = Color(0xFFB45309),
    bad = Color(0xFFDC2626),
    mapBg = Color(0xFFE5E9F2),
    mapRoad = Color(0xFFFFFFFF),
    mapRoadMinor = Color(0xFFF5F6FA),
    mapBlock = Color(0xFFD7DCE8),
)

val LocalAppColors = staticCompositionLocalOf { DarkAppColors }

/** Kurzform in Composables: `val c = colors()` */
@Composable
fun colors(): AppColors = LocalAppColors.current

@Composable
fun manropeFamily(): FontFamily {
    fun w(weight: Int) = FontVariation.Settings(FontVariation.weight(weight))
    return FontFamily(
        Font(Res.font.manrope, FontWeight.Normal, variationSettings = w(400)),
        Font(Res.font.manrope, FontWeight.Medium, variationSettings = w(500)),
        Font(Res.font.manrope, FontWeight.SemiBold, variationSettings = w(600)),
        Font(Res.font.manrope, FontWeight.Bold, variationSettings = w(700)),
        Font(Res.font.manrope, FontWeight.ExtraBold, variationSettings = w(800)),
    )
}

/** Ziffern gleich breit, damit sich ändernde Werte nicht wackeln. */
const val TABULAR = "tnum"

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkAppColors else LightAppColors
    val family = manropeFamily()
    fun s(size: Int, line: Int, weight: FontWeight, spacing: Double) = TextStyle(
        fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp,
    )
    // Schriftgrößen von DocFlow
    val typography = Typography(
        displayLarge = s(34, 40, FontWeight.Bold, -0.6),
        displayMedium = s(32, 38, FontWeight.Bold, -0.5),
        displaySmall = s(30, 36, FontWeight.Bold, -0.5),
        headlineLarge = s(26, 32, FontWeight.Bold, -0.4),
        headlineMedium = s(20, 26, FontWeight.SemiBold, -0.25),
        headlineSmall = s(17, 23, FontWeight.SemiBold, -0.15),
        titleLarge = s(18, 24, FontWeight.SemiBold, -0.15),
        titleMedium = s(15, 21, FontWeight.SemiBold, -0.05),
        titleSmall = s(13, 18, FontWeight.SemiBold, 0.0),
        bodyLarge = s(15, 22, FontWeight.Normal, 0.05),
        bodyMedium = s(14, 20, FontWeight.Normal, 0.1),
        bodySmall = s(12, 17, FontWeight.Normal, 0.15),
        labelLarge = s(14, 20, FontWeight.SemiBold, 0.05),
        labelMedium = s(12, 16, FontWeight.Medium, 0.15),
        labelSmall = s(11, 15, FontWeight.Medium, 0.2),
    )
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.onAccent, primaryContainer = c.accentSoft, onPrimaryContainer = c.onAccentSoft,
            secondary = c.accent, background = c.bg, onBackground = c.text,
            surface = c.bg, onSurface = c.text, surfaceVariant = c.cardHigh, onSurfaceVariant = c.muted,
            surfaceContainerLowest = c.bg, surfaceContainerLow = c.card, surfaceContainer = c.cardHigh,
            surfaceContainerHigh = c.cardHighest, surfaceContainerHighest = Color(0xFF2D3548),
            outline = Color(0xFF3A445C), outlineVariant = Color(0xFF252C3D), error = c.bad,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.onAccent, primaryContainer = c.accentSoft, onPrimaryContainer = c.onAccentSoft,
            secondary = c.accent, background = c.bg, onBackground = c.text,
            surface = c.bg, onSurface = c.text, surfaceVariant = c.cardHigh, onSurfaceVariant = c.muted,
            surfaceContainerLowest = c.card, surfaceContainerLow = c.card, surfaceContainer = c.cardHigh,
            surfaceContainerHigh = c.cardHighest, surfaceContainerHighest = Color(0xFFDCE1EE),
            outline = Color(0xFF94A3B8), outlineVariant = c.border, error = c.bad,
        )
    }
    CompositionLocalProvider(LocalAppColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
