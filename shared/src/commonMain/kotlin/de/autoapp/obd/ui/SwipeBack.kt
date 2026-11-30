package de.autoapp.obd.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/*
 * Zurückwischen wie bei iOS: vom linken Rand nach rechts wischen = Zurück-Knopf.
 * Jede Seite mit Zurück-Knopf (ScreenHeader mit onBack) meldet sich hier automatisch an.
 */

/** Merkt sich, was „Zurück“ gerade bedeutet (null = Hauptseite, nichts zu tun). */
class BackTarget {
    var action: (() -> Unit)? by mutableStateOf(null)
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

/** Wisch vom linken Rand: Inhalt folgt dem Finger, weit genug oder schnell genug = zurück. */
@Composable
fun Modifier.swipeBack(target: BackTarget): Modifier {
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    return this
        .pointerInput(target) {
            val edge = 28.dp.toPx()
            val distance = 110.dp.toPx()
            val flick = 600.dp.toPx()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (target.action == null || down.position.x > edge) return@awaitEachGesture
                val velocity = VelocityTracker()
                var dragged = 0f
                horizontalDrag(down.id) { change ->
                    dragged = (dragged + change.positionChange().x).coerceAtLeast(0f)
                    velocity.addPosition(change.uptimeMillis, change.position)
                    change.consume()
                    scope.launch { offset.snapTo(dragged * 0.9f) }
                }
                val back = target.action
                val vx = velocity.calculateVelocity().x
                scope.launch {
                    if (back != null && (dragged > distance || (vx > flick && dragged > 24.dp.toPx()))) back()
                    offset.animateTo(0f, spring(dampingRatio = 0.85f, stiffness = 500f))
                }
            }
        }
        .graphicsLayer { translationX = offset.value }
}
