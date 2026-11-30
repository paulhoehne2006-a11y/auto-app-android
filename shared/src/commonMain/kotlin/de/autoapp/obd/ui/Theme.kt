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
import de.autoapp.obd.resources.Res
import de.autoapp.obd.resources.manrope
import org.jetbrains.compose.resources.Font

/** Farben: Apple-Systemfarben, dunkel in echtem Schwarz wie die BMW-App, dazu ein cyanfarbenes Leuchten. */
@Immutable
data class AppColors(
    val isDark: Boolean,
    val bg: Color,
    val card: Color,
    val border: Color,
    val nav: Color,
    val text: Color,
    val muted: Color,
    /** Etwas hellerer Nebentext (Trend, Balkenwerte). */
    val subtle: Color,
    val accent: Color,
    val onAccent: Color,
    /** Eigenes Leuchten (Cyan wie im Logo) – unter dem Auto und in der Leiste unten. */
    val glow: Color,
    /** Hintergrund von Fortschrittsbalken, Ringen, Rahmen kleiner Knöpfe. */
    val track: Color,
    /** Gedämpfte Balken im Diagramm. */
    val barDim: Color,
    /** Gewählte Option im Umschalter (Zeitraum). */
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

// Dunkel: echtes Schwarz wie bei Apple und BMW, Karten in Apples Graustufen, Systemfarben für Status
val DarkAppColors = AppColors(
    isDark = true,
    bg = Color(0xFF000000),
    card = Color(0xFF1C1C1E),
    border = Color(0x1AFFFFFF),
    nav = Color(0xFF0B0B0C),
    text = Color(0xFFFFFFFF),
    muted = Color(0xFF8E8E93),
    subtle = Color(0xFFC7C7CC),
    accent = Color(0xFF0A84FF),
    onAccent = Color(0xFFFFFFFF),
    glow = Color(0xFF64D2FF),
    track = Color(0xFF2C2C2E),
    barDim = Color(0xFF1F3A5C),
    segmentOn = Color(0xFF636366),
    ok = Color(0xFF30D158),
    warn = Color(0xFFFF9F0A),
    bad = Color(0xFFFF453A),
    mapBg = Color(0xFF1C1C1E),
    mapRoad = Color(0xFF3A3A3C),
    mapRoadMinor = Color(0xFF2C2C2E),
    mapBlock = Color(0xFF242426),
)

// Hell: Apples gruppierte Listen – hellgrauer Grund, weiße Karten
val LightAppColors = AppColors(
    isDark = false,
    bg = Color(0xFFF2F2F7),
    card = Color(0xFFFFFFFF),
    border = Color(0x14000000),
    nav = Color(0xFFF9F9FB),
    text = Color(0xFF000000),
    muted = Color(0xFF6C6C70),
    subtle = Color(0xFF3C3C43),
    accent = Color(0xFF007AFF),
    onAccent = Color(0xFFFFFFFF),
    glow = Color(0xFF32ADE6),
    track = Color(0xFFE5E5EA),
    barDim = Color(0xFFB3D4FF),
    segmentOn = Color(0xFFFFFFFF),
    ok = Color(0xFF248A3D),
    warn = Color(0xFFC93400),
    bad = Color(0xFFD70015),
    mapBg = Color(0xFFE5E5EA),
    mapRoad = Color(0xFFFFFFFF),
    mapRoadMinor = Color(0xFFF2F2F7),
    mapBlock = Color(0xFFD1D1D6),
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

@Composable
fun AppTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkAppColors else LightAppColors
    val family = manropeFamily()
    val base = Typography()
    fun TextStyle.m() = copy(fontFamily = family)
    val typography = Typography(
        displayLarge = base.displayLarge.m(), displayMedium = base.displayMedium.m(), displaySmall = base.displaySmall.m(),
        headlineLarge = base.headlineLarge.m(), headlineMedium = base.headlineMedium.m(), headlineSmall = base.headlineSmall.m(),
        titleLarge = base.titleLarge.m(), titleMedium = base.titleMedium.m(), titleSmall = base.titleSmall.m(),
        bodyLarge = base.bodyLarge.m(), bodyMedium = base.bodyMedium.m(), bodySmall = base.bodySmall.m(),
        labelLarge = base.labelLarge.m(), labelMedium = base.labelMedium.m(), labelSmall = base.labelSmall.m(),
    )
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.onAccent, background = c.bg, onBackground = c.text,
            surface = c.card, onSurface = c.text, surfaceVariant = c.card, onSurfaceVariant = c.muted,
            outline = c.border, surfaceContainerHigh = c.card, error = c.bad,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.onAccent, background = c.bg, onBackground = c.text,
            surface = c.card, onSurface = c.text, surfaceVariant = c.card, onSurfaceVariant = c.muted,
            outline = c.border, surfaceContainerHigh = c.card, error = c.bad,
        )
    }
    CompositionLocalProvider(LocalAppColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
