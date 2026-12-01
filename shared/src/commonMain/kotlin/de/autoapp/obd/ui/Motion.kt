package de.autoapp.obd.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Indication
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * Bewegung wie in einer nativen iOS-App: kurz, gefedert, nie verspielt.
 * Inhalte gleiten beim ersten Anzeigen ein paar Punkte hoch, Knöpfe geben spürbar nach,
 * geänderte Zahlen rollen Ziffer für Ziffer um (wie Apples „numericText“).
 */

object Motion {
    /** Abbremsen wie iOS (für Einblenden, Balken, Ringe). */
    val Decelerate = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** DocFlows Druck-Feder. */
    val PressSpring = spring<Float>(dampingRatio = 0.76f, stiffness = 520f)
}

/** Zählt die Karten einer Seite, damit sie nacheinander erscheinen. */
class AppearCounter {
    var next = 0
}

val LocalAppear = compositionLocalOf<AppearCounter?> { null }

/** Scroll-Zustand der aktuellen Seite – für Parallaxe und den kleinen Titel oben. */
val LocalScreenScroll = compositionLocalOf<ScrollState?> { null }

/** Gleitet beim ersten Anzeigen 14 dp hoch und blendet ein, leicht gestaffelt. */
@Composable
fun Modifier.appear(): Modifier {
    val counter = LocalAppear.current ?: return this
    val index = remember { counter.next++ }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(minOf(index, 6) * 35L)
        progress.animateTo(1f, tween(380, easing = Motion.Decelerate))
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 14.dp.toPx()
    }
}

/** Druck-Zustand eines Knopfs: [scaleModifier] vorne in die Kette, [clickModifier] dahinter. */
class Press internal constructor(
    val source: MutableInteractionSource,
    private val indication: Indication?,
    private val scale: State<Float>,
    private val haptics: HapticFeedback,
) {
    val scaleModifier: Modifier
        get() = Modifier.graphicsLayer { val s = scale.value; scaleX = s; scaleY = s }

    fun clickModifier(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier =
        Modifier.clickable(source, indication, enabled = enabled, role = role) {
            haptics.tick()
            onClick()
        }
}

/** Knopf gibt beim Drücken federnd nach und gibt ein leichtes Klopfen (wie DocFlow). */
@Composable
fun rememberPress(pressedScale: Float = 0.96f): Press {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) pressedScale else 1f, Motion.PressSpring, label = "druck")
    val haptics = LocalHapticFeedback.current
    return remember(source, haptics) { Press(source, null, scale, haptics) }
}

/** Früher: Zahl zählt hoch. Jetzt steht der Wert sofort da; Änderungen rollen in [RollingText] um. */
@Composable
fun animatedCount(target: Int?): Int? = target

/**
 * Text, dessen geänderte Zeichen einzeln herein- und herausrollen (nach oben, wenn der Wert steigt).
 * Unveränderte Ziffern bleiben stehen – wie ein Kilometerzähler.
 */
@Composable
fun RollingText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    Row(modifier) {
        // von rechts zählen, damit Stellen gleich bleiben, wenn die Zahl länger wird
        text.forEachIndexed { i, ch ->
            androidx.compose.runtime.key(text.length - i) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        val up = (targetState.digitToIntOrNull() ?: 0) >= (initialState.digitToIntOrNull() ?: 0)
                        val dir = if (up) 1 else -1
                        (slideInVertically(tween(260, easing = Motion.Decelerate)) { it * dir } + fadeIn(tween(200))) togetherWith
                            (slideOutVertically(tween(260, easing = Motion.Decelerate)) { -it * dir } + fadeOut(tween(160))) using
                            SizeTransform(clip = true)
                    },
                    contentAlignment = Alignment.BottomCenter,
                    label = "ziffer",
                ) { c -> Text(c.toString(), style = style, color = color, maxLines = 1) }
            }
        }
    }
}

/** Wert von 0 auf 1 beim ersten Anzeigen (Balken wachsen, Linien zeichnen sich, Ringe füllen sich). */
@Composable
fun revealProgress(delayMs: Long = 0, durationMs: Int = 700, key: Any? = Unit): State<Float> {
    val p = remember(key) { Animatable(0f) }
    LaunchedEffect(key) {
        delay(delayMs)
        p.animateTo(1f, tween(durationMs, easing = Motion.Decelerate))
    }
    return p.asState()
}

/** Status-Punkt, optional mit ruhig pulsierendem Ring (nur wenn der Adapter live ist). */
@Composable
fun PulseDot(color: Color, pulse: Boolean, size: Dp = 8.dp) {
    val halo = if (pulse) pulseProgress() else null
    Box(
        Modifier.size(size)
            .drawBehind {
                val p = halo?.value ?: return@drawBehind
                drawCircle(color.copy(alpha = (1f - p) * 0.4f), radius = this.size.minDimension / 2 * (1f + p * 1.6f))
            }
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun pulseProgress(): State<Float> =
    rememberInfiniteTransition(label = "puls").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1800, easing = LinearOutSlowInEasing), RepeatMode.Restart), label = "puls",
    )

/** Wert pendelt endlos zwischen [from] und [to]. */
@Composable
fun breathing(from: Float, to: Float, periodMs: Int = 1600): State<Float> =
    rememberInfiniteTransition(label = "atmen").animateFloat(
        from, to, infiniteRepeatable(tween(periodMs, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "atmen",
    )

/** Endlos von 0 bis 1 (Ladekreis). */
@Composable
fun looping(periodMs: Int): State<Float> =
    rememberInfiniteTransition(label = "schleife").animateFloat(
        0f, 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart), label = "schleife",
    )

/** Leichtes Klopfen (iOS: Auswahl-Feedback) – wie DocFlow bei jedem Antippen. */
fun HapticFeedback.tick() = performHapticFeedback(HapticFeedbackType.TextHandleMove)
