package de.autoapp.obd.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.resources.Res
import de.autoapp.obd.resources.logo
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.painterResource

/*
 * Ladeanzeigen. Sie bewegen sich ständig – bleibt die Bewegung stehen, hängt die App.
 */

/** Drehender Ring, dessen Bogen wächst und schrumpft. */
@Composable
fun LoadingSpinner(size: Dp = 18.dp, color: Color = colors().accent, track: Color = colors().track, strokeWidth: Dp = 2.dp) {
    val t = rememberInfiniteTransition(label = "laden")
    val turn by t.animateFloat(0f, 360f, infiniteRepeatable(tween(1100, easing = LinearEasing)), label = "drehen")
    val sweep by t.animateFloat(30f, 270f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bogen")
    Canvas(Modifier.size(size)) {
        val w = strokeWidth.toPx()
        val inset = w / 2
        val arcSize = Size(this.size.width - w, this.size.height - w)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
        rotate(turn) {
            drawArc(color, -90f, sweep, false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
        }
    }
}

/** Kleiner Ladekreis mit Text daneben, z. B. „Standort wird ermittelt …“. */
@Composable
fun LoadingRow(text: String, color: Color = colors().accent, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        LoadingSpinner(14.dp, color)
        Text(text, color = color, fontSize = 12.sp)
    }
}

/** Ganzer Bildschirm beim Start: Logo schwebt und leuchtet, ein Verlaufs-Ring kreist darum. */
@Composable
fun LoadingScreen(message: String = "Daten werden geladen") {
    val c = colors()
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(8_000); slow = true }
    val scale by breathing(0.95f, 1.04f, 1500)
    val spin by looping(1400)
    Box(
        Modifier.fillMaxSize().background(c.bg).drawBehind {
            drawCircle(
                Brush.radialGradient(listOf(c.glow.copy(alpha = 0.35f), c.aurora2.copy(alpha = 0.10f), Color.Transparent), center, size.minDimension * 0.7f),
                size.minDimension * 0.7f, center,
            )
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(150.dp)) {
                    val w = 3.dp.toPx()
                    drawCircle(c.track, radius = size.minDimension / 2 - w, style = Stroke(w))
                    rotate(spin * 360f) {
                        drawArc(
                            Brush.sweepGradient(listOf(Color.Transparent, c.fillStart, c.accent2, Color.White)),
                            0f, 300f, false, Offset(w, w), Size(size.width - 2 * w, size.height - 2 * w), style = Stroke(w, cap = StrokeCap.Round),
                        )
                    }
                }
                Image(
                    painterResource(Res.drawable.logo), contentDescription = "Logo",
                    modifier = Modifier.size(104.dp).graphicsLayer { scaleX = scale; scaleY = scale }
                        .glow(RoundedCornerShape(28.dp), c.glow, radius = 30.dp, alpha = { 0.7f })
                        .clip(RoundedCornerShape(28.dp)),
                )
            }
            Spacer(Modifier.height(30.dp))
            Text(message, color = c.text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp)
            Spacer(Modifier.height(12.dp))
            LoadingDots(c.accent)
            if (slow) {
                Spacer(Modifier.height(18.dp))
                Text("Dauert länger als sonst …", color = c.warn, fontSize = 12.sp)
            }
        }
    }
}

/** Platzhalter mit wanderndem Schimmer, solange Inhalte laden. */
@Composable
fun ShimmerBox(modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(8.dp)) {
    val c = colors()
    val t by looping(1400)
    Box(
        modifier.clip(shape).drawBehind {
            val x = -size.width + 3 * size.width * t
            drawRect(
                Brush.linearGradient(
                    listOf(c.cardHigh, if (c.isDark) Color(0xFF2E3650) else Color(0xFFF7F8FC), c.cardHigh),
                    start = Offset(x, 0f), end = Offset(x + size.width, size.height),
                ),
            )
        }
    )
}

/** Drei Punkte, die nacheinander hüpfen. */
@Composable
fun LoadingDots(color: Color = colors().accent) {
    val t = rememberInfiniteTransition(label = "punkte")
    val phase by t.animateFloat(0f, 3f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "phase")
    Row(Modifier.height(16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { i ->
            val d = ((phase - i + 3f) % 3f)
            val lift = if (d < 1f) kotlin.math.sin(d * kotlin.math.PI).toFloat() else 0f
            Box(
                Modifier.offset(y = (-6 * lift).dp).size(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(color.copy(alpha = 0.35f + 0.65f * lift))
            )
        }
    }
}
