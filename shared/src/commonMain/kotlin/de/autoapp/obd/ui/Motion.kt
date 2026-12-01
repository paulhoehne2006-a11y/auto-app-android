package de.autoapp.obd.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Indication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/*
 * Bewegung für die ganze App. Alles federt (Feder statt fester Dauer), damit es sich wie eine
 * native Top-App anfühlt: Karten schweben gestaffelt herein, Knöpfe geben nach und vibrieren kurz,
 * Zahlen laufen hoch, Status-Punkte leuchten, ein Lichtstreif läuft über die Bühne.
 */

/** Gemeinsame Federn und Kurven. */
object Motion {
    /** Weiche Ankunft mit einem Hauch Überschwingen (Karten, Seiten). */
    val Arrive = spring<Float>(dampingRatio = 0.82f, stiffness = 220f)

    /** Knackig für Druck-Feedback. */
    val Press = spring<Float>(dampingRatio = 0.55f, stiffness = 650f)

    /** Leicht verspielt für Anzeiger, die gleiten (Reiter, Umschalter). */
    val Glide = spring<Float>(dampingRatio = 0.72f, stiffness = 380f)

    /** Sehr sanftes Abbremsen (Zahlen, Balken, Ringe). */
    val ExpoOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

    /** Ausgewogene Kurve für Überblendungen. */
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

/** Zählt die Karten einer Seite, damit sie nacheinander erscheinen. */
class AppearCounter {
    var next = 0
}

val LocalAppear = compositionLocalOf<AppearCounter?> { null }

/** Scroll-Zustand der aktuellen Seite – für Parallaxe auf der Startseite. */
val LocalScreenScroll = compositionLocalOf<ScrollState?> { null }

/** Schwebt beim ersten Anzeigen von unten herein (gestaffelt, mit Feder und leichtem Zoom). */
@Composable
fun Modifier.appear(): Modifier {
    val counter = LocalAppear.current ?: return this
    val index = remember { counter.next++ }
    val progress = remember { Animatable(0f) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(minOf(index, 9) * 45L)
        launch { fade.animateTo(1f, tween(380, easing = LinearOutSlowInEasing)) }
        progress.animateTo(1f, Motion.Arrive)
    }
    return graphicsLayer {
        val p = progress.value
        alpha = fade.value
        translationY = (1f - p) * 42.dp.toPx()
        val s = 0.94f + 0.06f * p
        scaleX = s
        scaleY = s
    }
}

/** Druck-Zustand eines Knopfs: [scaleModifier] vorne in die Kette, [clickModifier] dahinter. */
class Press internal constructor(
    val source: MutableInteractionSource,
    private val indication: Indication?,
    private val scale: State<Float>,
    private val haptics: HapticFeedback,
) {
    /** 0 = losgelassen, 1 = ganz gedrückt (für Leuchten, die beim Drücken stärker werden). */
    val amount: Float get() = ((1f - scale.value) / 0.06f).coerceIn(0f, 1f)

    val scaleModifier: Modifier
        get() = Modifier.graphicsLayer { val s = scale.value; scaleX = s; scaleY = s }

    fun clickModifier(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier =
        Modifier.clickable(source, indication, enabled = enabled, role = role) {
            haptics.performHapticFeedback(HapticFeedbackType.ContextClick)
            onClick()
        }
}

/** Knopf gibt beim Drücken federnd nach und gibt ein kurzes Klopfen. */
@Composable
fun rememberPress(pressedScale: Float = 0.95f, ripple: Boolean = false): Press {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) pressedScale else 1f, Motion.Press, label = "druck")
    val indication = if (ripple) androidx.compose.foundation.LocalIndication.current else null
    val haptics = LocalHapticFeedback.current
    return remember(source, indication, haptics) { Press(source, indication, scale, haptics) }
}

/** Zahl läuft beim Anzeigen und bei Änderungen hoch und bremst weich ab. */
@Composable
fun animatedCount(target: Int?, durationMs: Int = 1500): Int? {
    if (target == null) return null
    val value = remember { Animatable(0f) }
    LaunchedEffect(target) { value.animateTo(target.toFloat(), tween(durationMs, easing = Motion.ExpoOut)) }
    return value.value.roundToInt()
}

/** Kommazahl läuft hoch (z. B. 5,6 l/100 km). */
@Composable
fun animatedDouble(target: Double?, durationMs: Int = 1300): Double? {
    if (target == null) return null
    val value = remember { Animatable(0f) }
    LaunchedEffect(target) { value.animateTo(target.toFloat(), tween(durationMs, easing = Motion.ExpoOut)) }
    return value.value.toDouble()
}

/** Wert von 0 auf 1 beim ersten Anzeigen (Balken wachsen, Linien zeichnen sich). */
@Composable
fun revealProgress(delayMs: Long = 0, durationMs: Int = 1100, key: Any? = Unit): State<Float> {
    val p = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        delay(delayMs)
        p.animateTo(1f, tween(durationMs, easing = Motion.ExpoOut))
    }
    return p.asState()
}

/** Status-Punkt mit Leuchten, optional mit pulsierendem Ring (z. B. Adapter live verbunden). */
@Composable
fun PulseDot(color: Color, pulse: Boolean, size: Dp = 8.dp) {
    val halo = if (pulse) pulseProgress() else null
    Box(
        Modifier.size(size)
            .drawBehind {
                val r = this.size.minDimension / 2
                // ruhiges Leuchten
                drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.45f), Color.Transparent), center, r * 2.6f), r * 2.6f)
                val p = halo?.value ?: return@drawBehind
                drawCircle(color.copy(alpha = (1f - p) * 0.55f), radius = r * (1f + p * 2.2f))
            }
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun pulseProgress(): State<Float> =
    rememberInfiniteTransition(label = "puls").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1600, easing = LinearOutSlowInEasing), RepeatMode.Restart), label = "puls",
    )

/** Wert pendelt endlos zwischen [from] und [to] (für Leuchten und Atmen). */
@Composable
fun breathing(from: Float, to: Float, periodMs: Int = 1600): State<Float> =
    rememberInfiniteTransition(label = "atmen").animateFloat(
        from, to, infiniteRepeatable(tween(periodMs, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "atmen",
    )

/** Endlos von 0 bis 1 (für Drehungen und wandernde Lichter). */
@Composable
fun looping(periodMs: Int): State<Float> =
    rememberInfiniteTransition(label = "schleife").animateFloat(
        0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "schleife",
    )

/** Farbiges Leuchten hinter einem Element (echter, weicher Schatten). */
fun Modifier.glow(shape: Shape, color: Color, radius: Dp = 18.dp, alpha: () -> Float = { 1f }, offsetY: Dp = 6.dp): Modifier =
    dropShadow(shape) {
        this.radius = radius.toPx()
        this.color = color
        this.alpha = alpha().coerceIn(0f, 1f)
        this.offset = Offset(0f, offsetY.toPx())
    }

/**
 * Lichtstreif, der alle [periodMs] schräg über das Element läuft – wie Licht über Lack.
 * Wirkt nur auf den Inhalt darunter (wird über den Inhalt gezeichnet).
 */
@Composable
fun Modifier.lightSweep(color: Color = Color.White, strength: Float = 0.10f, periodMs: Int = 5200): Modifier {
    val t by looping(periodMs)
    return graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            // nur im ersten Drittel der Periode sichtbar, danach Pause
            val p = (t * 3f).coerceAtMost(1f)
            if (p >= 1f) return@drawWithContent
            val w = size.width
            val band = w * 0.45f
            val x = -band + (w + band * 2) * p
            drawRect(
                Brush.linearGradient(
                    listOf(Color.Transparent, color.copy(alpha = strength), Color.Transparent),
                    start = Offset(x - band / 2, 0f), end = Offset(x + band / 2, size.height * 0.35f),
                ),
                blendMode = BlendMode.SrcAtop,
            )
        }
}

/** Kurzes Klopfen für Auswahl-Änderungen (Reiter, Umschalter). */
fun HapticFeedback.tick() = performHapticFeedback(HapticFeedbackType.SegmentTick)
