package de.autoapp.obd.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/*
 * Kleine Bewegungen für die ganze App: Karten gleiten nacheinander herein, Knöpfe geben beim
 * Drücken nach, Zahlen zählen hoch, Status-Punkte pulsieren, solange der Adapter live ist.
 */

/** Zählt die Karten einer Seite, damit sie nacheinander erscheinen. */
class AppearCounter {
    var next = 0
}

val LocalAppear = compositionLocalOf<AppearCounter?> { null }

/** Gleitet beim ersten Anzeigen von unten herein, je Karte etwas später. */
@Composable
fun Modifier.appear(): Modifier {
    val counter = LocalAppear.current ?: return this
    val index = remember { counter.next++ }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        delay(minOf(index, 8) * 55L)
        progress.animateTo(1f, tween(480, easing = FastOutSlowInEasing))
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 28.dp.toPx()
    }
}

/** Druck-Zustand eines Knopfs: [scaleModifier] vorne in die Kette, [clickModifier] dahinter. */
class Press internal constructor(
    val source: MutableInteractionSource,
    private val indication: Indication?,
    private val scale: State<Float>,
) {
    val scaleModifier: Modifier
        get() = Modifier.graphicsLayer { val s = scale.value; scaleX = s; scaleY = s }

    fun clickModifier(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier =
        Modifier.clickable(source, indication, enabled = enabled, role = role, onClick = onClick)
}

/** Knopf gibt beim Drücken federnd nach. */
@Composable
fun rememberPress(pressedScale: Float = 0.95f): Press {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(
        if (pressed) pressedScale else 1f,
        spring(dampingRatio = 0.5f, stiffness = 700f),
        label = "druck",
    )
    val indication = LocalIndication.current
    return remember(source, indication) { Press(source, indication, scale) }
}

/** Zahl zählt beim Anzeigen und bei Änderungen sanft hoch. */
@Composable
fun animatedCount(target: Int?, durationMs: Int = 1100): Int? {
    if (target == null) return null
    val value = remember { Animatable(0f) }
    LaunchedEffect(target) { value.animateTo(target.toFloat(), tween(durationMs, easing = FastOutSlowInEasing)) }
    return value.value.roundToInt()
}

/** Status-Punkt, optional mit pulsierendem Ring (z. B. Adapter live verbunden). */
@Composable
fun PulseDot(color: Color, pulse: Boolean, size: Dp = 8.dp) {
    val halo = if (pulse) pulseProgress() else null
    Box(
        Modifier.size(size)
            .drawBehind {
                val p = halo?.value ?: return@drawBehind
                drawCircle(color.copy(alpha = (1f - p) * 0.55f), radius = this.size.minDimension / 2 * (1f + p * 1.8f))
            }
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun pulseProgress(): State<Float> =
    rememberInfiniteTransition(label = "puls").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1500, easing = LinearOutSlowInEasing), RepeatMode.Restart), label = "puls",
    )

/** Wert pendelt endlos zwischen [from] und [to] (für Leuchten und Atmen). */
@Composable
fun breathing(from: Float, to: Float, periodMs: Int = 1600): State<Float> =
    rememberInfiniteTransition(label = "atmen").animateFloat(
        from, to, infiniteRepeatable(tween(periodMs, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "atmen",
    )
