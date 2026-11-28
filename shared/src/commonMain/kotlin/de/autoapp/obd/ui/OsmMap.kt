package de.autoapp.obd.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.readRawBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.tan

private data class TileKey(val z: Int, val x: Int, val y: Int)

private object TileCache {
    private const val MAX = 60
    private val map = LinkedHashMap<TileKey, ImageBitmap>()
    val http by lazy { HttpClient() }
    val limit = Semaphore(4)

    fun get(k: TileKey): ImageBitmap? = map.remove(k)?.also { map[k] = it }

    fun put(k: TileKey, b: ImageBitmap) {
        map.remove(k)
        map[k] = b
        while (map.size > MAX) map.remove(map.keys.first())
    }
}

private suspend fun loadTile(k: TileKey): ImageBitmap? = withContext(Dispatchers.Default) {
    TileCache.get(k) ?: runCatching {
        TileCache.limit.withPermit {
            val r = TileCache.http.get("https://tile.openstreetmap.org/${k.z}/${k.x}/${k.y}.png") {
                header("User-Agent", "AutoApp/1.0 (+https://github.com/tn082k6/auto-app)")
            }
            if (r.status.value !in 200..299) error("HTTP ${r.status.value}")
            r.readRawBytes().decodeToImageBitmap()
        }
    }.onFailure { de.autoapp.obd.trace("Kachel ${k.z}/${k.x}/${k.y} fehlgeschlagen: $it") }
        .getOrNull()?.also { TileCache.put(k, it); de.autoapp.obd.trace("Kachel ${k.z}/${k.x}/${k.y} geladen") }
}

private fun worldX(lon: Double) = (lon + 180.0) / 360.0

private fun worldY(lat: Double): Double {
    val l = lat.coerceIn(-85.0511, 85.0511) * PI / 180.0
    return (1.0 - ln(tan(l) + 1.0 / cos(l)) / PI) / 2.0
}

private fun coord(d: Double) = ((d * 100000).toLong() / 100000.0).toString()

/**
 * OpenStreetMap-Karte um einen Punkt. Ohne [interactive] ist sie nur eine Vorschau,
 * mit [interactive] kann man verschieben, zoomen und wieder zum Punkt springen.
 */
@Composable
fun OsmMap(lat: Double, lon: Double, modifier: Modifier = Modifier, zoom: Int = 16, interactive: Boolean = false) {
    val c = colors()
    val density = LocalDensity.current.density
    val uriHandler = LocalUriHandler.current
    val carX = worldX(lon)
    val carY = worldY(lat)
    var z by remember(lat, lon, zoom) { mutableIntStateOf(zoom) }
    var cx by remember(lat, lon) { mutableDoubleStateOf(carX) }
    var cy by remember(lat, lon) { mutableDoubleStateOf(carY) }
    val tiles = remember { mutableStateMapOf<TileKey, ImageBitmap>() }
    var failed by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier.background(c.mapBg).clipToBounds()) {
        val wPx = constraints.maxWidth.toFloat()
        val hPx = constraints.maxHeight.toFloat()
        val tilePx = 256f * density
        val n = 1 shl z
        val worldPx = tilePx.toDouble() * n
        // Sichtbarer Bereich in Kachel-Einheiten
        val left = cx * n - wPx / 2.0 / tilePx
        val top = cy * n - hPx / 2.0 / tilePx
        val x0 = floor(left).toInt()
        val x1 = floor(left + wPx / tilePx).toInt()
        val y0 = maxOf(0, floor(top).toInt())
        val y1 = minOf(n - 1, floor(top + hPx / tilePx).toInt())
        val needed = buildList {
            for (ty in y0..y1) for (tx in x0..x1) add(TileKey(z, ((tx % n) + n) % n, ty))
        }
        LaunchedEffect(needed) {
            var anyFail = false
            for (k in needed) {
                if (tiles.containsKey(k)) continue
                val cached = TileCache.get(k)
                if (cached != null) { tiles[k] = cached; continue }
                launch {
                    val b = loadTile(k)
                    if (b != null) tiles[k] = b else anyFail = true
                    failed = anyFail && tiles.keys.none { it.z == k.z }
                }
            }
        }

        val gestures = if (interactive) {
            Modifier.pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    cx -= drag.x / worldPx
                    cy -= drag.y / worldPx
                    cy = cy.coerceIn(0.0, 1.0)
                }
            }
        } else Modifier
        Canvas(Modifier.fillMaxSize().then(gestures)) {
            for (ty in y0..y1) for (tx in x0..x1) {
                val bmp = tiles[TileKey(z, ((tx % n) + n) % n, ty)] ?: continue
                val px = floor((tx - left) * tilePx).toInt()
                val py = floor((ty - top) * tilePx).toInt()
                val pw = ceil(((tx + 1 - left) * tilePx)).toInt() - px
                val ph = ceil(((ty + 1 - top) * tilePx)).toInt() - py
                drawImage(bmp, dstOffset = IntOffset(px, py), dstSize = IntSize(pw, ph))
            }
            // Auto-Markierung
            val mx = ((carX * n - left) * tilePx).toFloat()
            val my = ((carY * n - top) * tilePx).toFloat()
            val r = 9.dp.toPx()
            drawCircle(c.accent.copy(alpha = 0.25f), r * 2.2f, Offset(mx, my))
            drawCircle(Color.White, r + 2.dp.toPx(), Offset(mx, my))
            drawCircle(c.accent, r, Offset(mx, my))
            drawCircle(c.onAccent, r * 0.35f, Offset(mx, my))
        }

        if (failed) {
            Column(
                Modifier.align(Alignment.Center).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Karte nicht verfügbar", color = c.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("${coord(lat)}, ${coord(lon)}", color = c.text, fontSize = 12.sp)
            }
        }

        if (interactive) {
            Column(Modifier.align(Alignment.TopEnd).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MapButton("+", enabled = z < 19) { z += 1 }
                MapButton("−", enabled = z > 3) { z -= 1 }
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape)
                        .clickable(role = Role.Button) { cx = carX; cy = carY },
                    contentAlignment = Alignment.Center,
                ) { Icon(AppIcons.Pin, contentDescription = "Zum Auto", tint = c.accent, modifier = Modifier.size(20.dp)) }
            }
        }

        Text(
            "© OpenStreetMap-Mitwirkende",
            color = Color(0xFF333333),
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.75f))
                .clickable { uriHandler.openUri("https://www.openstreetmap.org/copyright") }
                .padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MapButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = colors()
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(c.card).border(1.dp, c.border, CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (enabled) c.text else c.muted, fontSize = 20.sp, fontWeight = FontWeight.Bold) }
}
