package de.autoapp.obd.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs

/*
 * Zurückwischen wie bei iOS: vom linken Rand nach rechts wischen = Zurück-Knopf.
 * Jede Seite mit Zurück-Knopf (ScreenHeader mit onBack) meldet sich hier automatisch an;
 * auf den Reitern geht es zum vorher offenen Reiter (bis zur Startseite). Android: auch die System-Zurück-Geste.
 */

/** Merkt sich, was „Zurück“ gerade bedeutet (null = Startseite, nichts zu tun). */
class BackTarget {
    /** Unterseite mit Zurück-Knopf – hat Vorrang. */
    var action: (() -> Unit)? by mutableStateOf(null)
    /** Zurück zum vorigen Reiter. */
    var tabs: (() -> Unit)? by mutableStateOf(null)
    val current: (() -> Unit)? get() = action ?: tabs
}

val LocalBackTarget = staticCompositionLocalOf<BackTarget?> { null }

/** Meldet [onBack] als aktuelles Ziel fürs Zurückwischen an, solange die Seite angezeigt wird. */
@Composable
fun RegisterBack(onBack: () -> Unit) {
    val target = LocalBackTarget.current ?: return
    val latest by rememberUpdatedState(onBack)
    DisposableEffect(target) {
        val action = { latest() }
        target.action = action
        onDispose { if (target.action === action) target.action = null }
    }
}

/**
 * Wisch vom linken Rand: Inhalt folgt dem Finger, weit genug oder schnell genug = zurück.
 * Die Geste wird vor den Inhalten ausgewertet (PointerEventPass.Initial), damit Listen sie nicht als Scrollen schlucken;
 * ein einfaches Tippen am Rand bleibt ein Tippen.
 */
@Composable
fun Modifier.swipeBack(target: BackTarget): Modifier {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    return this
        .pointerInput(target) {
            val edge = 36.dp.toPx()
            val distance = 100.dp.toPx()
            val flick = 500.dp.toPx()
            val slop = viewConfiguration.touchSlop
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (target.current == null || down.position.x > edge) return@awaitEachGesture
                val velocity = VelocityTracker()
                velocity.addPosition(down.uptimeMillis, down.position)
                var horizontal = false
                var dragged = 0f
                while (true) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    val dx = change.position.x - down.position.x
                    val dy = change.position.y - down.position.y
                    if (!horizontal) {
                        if (abs(dx) < slop && abs(dy) < slop) continue
                        // Erst nach rechts ziehen zählt, sonst gehört der Finger dem Inhalt (z. B. Scrollen)
                        if (dx <= 0f || abs(dy) > abs(dx)) return@awaitEachGesture
                        horizontal = true
                    }
                    dragged = dx.coerceAtLeast(0f)
                    velocity.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    scope.launch { offset.snapTo(dragged * 0.9f) }
                }
                if (!horizontal) return@awaitEachGesture
                val back = target.current
                val vx = velocity.calculateVelocity().x
                scope.launch {
                    if (back != null && (dragged > distance || (vx > flick && dragged > 24.dp.toPx()))) back()
                    offset.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 500f))
                }
            }
        }
        .graphicsLayer { translationX = offset.value }
}

/** System-Zurück (Android-Geste/Taste) führt dasselbe aus wie das Wischen. */
@Composable
fun SystemBack(target: BackTarget) {
    PlatformBackHandler(enabled = target.current != null) { target.current?.invoke() }
}

/** Android: System-Zurück abfangen. iPhone/Computer: nichts (dort gibt es keine System-Zurück-Geste). */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
