package de.autoapp.obd.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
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
 * Design „Nachtfahrt“ – angelehnt an DocFlow: tiefes Anthrazit, Indigo und Violett als Akzent,
 * matte Glas-Karten mit feiner Lichtkante, dahinter ein langsam wanderndes Polarlicht.
 * Hell: DocFlows „Crisp Light“ – kühles Weißgrau, weiße Karten, kräftiges Indigo.
 */
@Immutable
data class AppColors(
    val isDark: Boolean,
    val bg: Color,
    /** Fläche von Karten (deckend). */
    val card: Color,
    /** Etwas hellere Fläche in Karten (Eingabefelder, kleine Knöpfe, Umschalter). */
    val cardHigh: Color,
    val border: Color,
    /** Lichtkante oben an Glas-Karten. */
    val highlight: Color,
    val nav: Color,
    val text: Color,
    val muted: Color,
    /** Etwas hellerer Nebentext (Trend, Balkenwerte). */
    val subtle: Color,
    /** Akzent für Text und Symbole (Indigo). */
    val accent: Color,
    /** Zweiter Akzent (Violett) – Verläufe, Leuchten. */
    val accent2: Color,
    /** Verlauf für gefüllte Knöpfe: dunkleres Indigo → Violett, damit weiße Schrift gut lesbar ist. */
    val fillStart: Color,
    val fillEnd: Color,
    val onAccent: Color,
    /** Zarte Akzentfläche (gewählter Reiter, Icon-Plakette). */
    val accentSoft: Color,
    /** Leuchten unter dem Auto und hinter gewählten Elementen. */
    val glow: Color,
    /** „Live“-Farbe (Cyan) – Adapter verbunden. */
    val live: Color,
    /** Hintergrund von Fortschrittsbalken, Ringen, Rahmen kleiner Knöpfe. */
    val track: Color,
    /** Gedämpfte Balken im Diagramm. */
    val barDim: Color,
    /** Gewählte Option im Umschalter (Zeitraum). */
    val segmentOn: Color,
    val ok: Color,
    val warn: Color,
    val bad: Color,
    /** Polarlicht im Hintergrund. */
    val aurora1: Color,
    val aurora2: Color,
    val aurora3: Color,
    /** Kartenhintergrund und Straßen der Beispielkarte. */
    val mapBg: Color,
    val mapRoad: Color,
    val mapRoadMinor: Color,
    val mapBlock: Color,
) {
    /** Verlauf für gefüllte Knöpfe und Hervorhebungen. */
    val fillBrush: Brush get() = Brush.linearGradient(listOf(fillStart, fillEnd), Offset.Zero, Offset(600f, 120f))

    /** Verlauf für große Werte: Indigo → Violett. */
    val accentBrush: Brush get() = Brush.linearGradient(listOf(accent, accent2), Offset.Zero, Offset(420f, 60f))

    /** Verlauf für große Zahlen in Textfarbe mit leichtem Akzentschimmer. */
    val heroTextBrush: Brush
        get() = Brush.verticalGradient(listOf(text, if (isDark) Color(0xFFC7CCF5) else Color(0xFF312E81)))
}

// Dunkel: DocFlows Anthrazit, etwas tiefer, damit das Polarlicht Raum hat
val DarkAppColors = AppColors(
    isDark = true,
    bg = Color(0xFF090C12),
    card = Color(0xFF141924),
    cardHigh = Color(0xFF1D2331),
    border = Color(0x12FFFFFF),
    highlight = Color(0x26FFFFFF),
    nav = Color(0xF2131824),
    text = Color(0xFFF1F5F9),
    muted = Color(0xFF8E9BB0),
    subtle = Color(0xFFCBD5E1),
    accent = Color(0xFF8B93FA),
    accent2 = Color(0xFFB197FC),
    fillStart = Color(0xFF5B5FEF),
    fillEnd = Color(0xFF8B5CF6),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFF242A5C),
    glow = Color(0xFF7C6CF7),
    live = Color(0xFF38BDF8),
    track = Color(0xFF222838),
    barDim = Color(0xFF2B3158),
    segmentOn = Color(0xFF2D3548),
    ok = Color(0xFF6EE7B7),
    warn = Color(0xFFFBBF24),
    bad = Color(0xFFF87171),
    aurora1 = Color(0xFF4F46E5),
    aurora2 = Color(0xFF7C3AED),
    aurora3 = Color(0xFF0EA5E9),
    mapBg = Color(0xFF141924),
    mapRoad = Color(0xFF2D3548),
    mapRoadMinor = Color(0xFF1D2331),
    mapBlock = Color(0xFF1A1F2B),
)

// Hell: DocFlows „Crisp Light“
val LightAppColors = AppColors(
    isDark = false,
    bg = Color(0xFFF3F4F9),
    card = Color(0xFFFFFFFF),
    cardHigh = Color(0xFFEEF1F7),
    border = Color(0xFFE2E6F0),
    highlight = Color(0xFFFFFFFF),
    nav = Color(0xEBFFFFFF),
    text = Color(0xFF0F172A),
    muted = Color(0xFF64748B),
    subtle = Color(0xFF334155),
    accent = Color(0xFF4F46E5),
    accent2 = Color(0xFF7C3AED),
    fillStart = Color(0xFF4F46E5),
    fillEnd = Color(0xFF7C3AED),
    onAccent = Color(0xFFFFFFFF),
    accentSoft = Color(0xFFE0E7FF),
    glow = Color(0xFF6366F1),
    live = Color(0xFF0284C7),
    track = Color(0xFFE5E9F2),
    barDim = Color(0xFFC7D2FE),
    segmentOn = Color(0xFFFFFFFF),
    ok = Color(0xFF15803D),
    warn = Color(0xFFB45309),
    bad = Color(0xFFDC2626),
    aurora1 = Color(0xFF818CF8),
    aurora2 = Color(0xFFC4B5FD),
    aurora3 = Color(0xFF7DD3FC),
    mapBg = Color(0xFFE5E9F2),
    mapRoad = Color(0xFFFFFFFF),
    mapRoadMinor = Color(0xFFF3F4F9),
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

/** Ziffern gleich breit, damit hochzählende Werte nicht wackeln. */
const val TABULAR = "tnum"

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkAppColors else LightAppColors
    val family = manropeFamily()
    fun s(size: Int, line: Int, weight: FontWeight, spacing: Double) = TextStyle(
        fontFamily = family, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp,
    )
    // Schriftgrößen wie bei DocFlow: Überschriften fett und eng, Fließtext ruhig
    val typography = Typography(
        displayLarge = s(34, 40, FontWeight.ExtraBold, -0.8),
        displayMedium = s(32, 38, FontWeight.Bold, -0.6),
        displaySmall = s(30, 36, FontWeight.Bold, -0.5),
        headlineLarge = s(26, 32, FontWeight.Bold, -0.4),
        headlineMedium = s(20, 26, FontWeight.SemiBold, -0.25),
        headlineSmall = s(17, 23, FontWeight.SemiBold, -0.15),
        titleLarge = s(18, 24, FontWeight.Bold, -0.15),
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
            primary = c.accent, onPrimary = c.onAccent, primaryContainer = c.accentSoft, onPrimaryContainer = c.text,
            secondary = c.accent2, background = c.bg, onBackground = c.text,
            surface = c.card, onSurface = c.text, surfaceVariant = c.cardHigh, onSurfaceVariant = c.muted,
            surfaceContainer = c.card, surfaceContainerHigh = c.card, surfaceContainerHighest = c.cardHigh,
            surfaceContainerLow = c.card, surfaceContainerLowest = c.bg,
            outline = c.border, outlineVariant = c.border, error = c.bad,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.onAccent, primaryContainer = c.accentSoft, onPrimaryContainer = c.text,
            secondary = c.accent2, background = c.bg, onBackground = c.text,
            surface = c.card, onSurface = c.text, surfaceVariant = c.cardHigh, onSurfaceVariant = c.muted,
            surfaceContainer = c.card, surfaceContainerHigh = c.card, surfaceContainerHighest = c.cardHigh,
            surfaceContainerLow = c.card, surfaceContainerLowest = c.bg,
            outline = c.border, outlineVariant = c.border, error = c.bad,
        )
    }
    CompositionLocalProvider(LocalAppColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
