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

/** Farben aus dem Design-Entwurf (dunkel: Startseite/Verbrauch, hell: „Cockpit“). */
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

val DarkAppColors = AppColors(
    isDark = true,
    bg = Color(0xFF090D12),
    card = Color(0xFF121922),
    border = Color(0xFF202B36),
    nav = Color(0xFF0E141B),
    text = Color(0xFFF3F6F9),
    muted = Color(0xFF9FADBC),
    subtle = Color(0xFFC3CED9),
    accent = Color(0xFF7CCBF5),
    onAccent = Color(0xFF071018),
    track = Color(0xFF26313D),
    barDim = Color(0xFF355B74),
    segmentOn = Color(0xFF26394A),
    ok = Color(0xFF6FD49B),
    warn = Color(0xFFF2B35B),
    bad = Color(0xFFF07178),
    mapBg = Color(0xFF172230),
    mapRoad = Color(0xFF314153),
    mapRoadMinor = Color(0xFF253343),
    mapBlock = Color(0xFF1D2C3B),
)

val LightAppColors = AppColors(
    isDark = false,
    bg = Color(0xFFEEF1F4),
    card = Color(0xFFFFFFFF),
    border = Color(0xFFDDE3E9),
    nav = Color(0xFFFFFFFF),
    text = Color(0xFF101418),
    muted = Color(0xFF52606D),
    subtle = Color(0xFF3B4650),
    accent = Color(0xFF0B62B0),
    onAccent = Color(0xFFFFFFFF),
    track = Color(0xFFE2E8EE),
    barDim = Color(0xFFA9C4DD),
    segmentOn = Color(0xFFDCE7F2),
    ok = Color(0xFF1E8A4A),
    warn = Color(0xFFB26A00),
    bad = Color(0xFFC62828),
    mapBg = Color(0xFFDDE5EC),
    mapRoad = Color(0xFFFFFFFF),
    mapRoadMinor = Color(0xFFF4F7FA),
    mapBlock = Color(0xFFCAD6E0),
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
