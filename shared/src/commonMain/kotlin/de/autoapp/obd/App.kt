@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package de.autoapp.obd

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.platform.LocalHapticFeedback
import de.autoapp.obd.ui.LocalBottomBarSpace
import de.autoapp.obd.ui.glow
import de.autoapp.obd.ui.looping
import de.autoapp.obd.ui.tick
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.minutes
import kotlin.math.roundToInt
import de.autoapp.obd.data.Trip
import de.autoapp.obd.ui.TripsScreen
import de.autoapp.obd.ui.CostsScreen
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.Consumption
import de.autoapp.obd.data.Parking
import de.autoapp.obd.data.today
import de.autoapp.obd.data.FuelPrices
import de.autoapp.obd.data.now
import de.autoapp.obd.ui.AdapterScreen
import de.autoapp.obd.ui.DynoScreen
import de.autoapp.obd.ui.AppIcons
import de.autoapp.obd.ui.AbeScreen
import de.autoapp.obd.ui.AppTheme
import de.autoapp.obd.ui.LoadingScreen
import de.autoapp.obd.ui.BackTarget
import de.autoapp.obd.ui.LocalBackTarget
import de.autoapp.obd.ui.SystemBack
import de.autoapp.obd.ui.SegmentedControl
import de.autoapp.obd.ui.swipeBack
import androidx.compose.runtime.CompositionLocalProvider
import de.autoapp.obd.ui.RechnungenScreen
import de.autoapp.obd.ui.ServiceScreen
import de.autoapp.obd.ui.SettingsScreen
import de.autoapp.obd.ui.StartScreen
import de.autoapp.obd.ui.TankenScreen
import de.autoapp.obd.ui.VerbrauchScreen
import de.autoapp.obd.ui.colors

enum class Tab(val label: String, val icon: ImageVector) {
    START("Start", AppIcons.Home),
    VERBRAUCH("Verbrauch", AppIcons.Chart),
    TANKEN("Tanken", AppIcons.Fuel),
    /** Service, Rechnungen und ABE zusammen – oben umschaltbar. */
    SERVICE("Service", AppIcons.Wrench),
}

/** Bereiche im Reiter „Service“. */
private enum class Section(val label: String) { SERVICE("Service"), RECHNUNGEN("Rechnungen"), ABE("ABE") }

private enum class Overlay { SETTINGS, ADAPTER, DYNO, TRIPS, COSTS }

@Composable
fun App() {
    remember { trace("App: Komposition beginnt") }
    // Daten im Hintergrund laden; solange dreht sich der Ladebildschirm
    val loaded by produceState<AppStore?>(null) {
        value = withContext(Dispatchers.Default) {
            AppStore().also { trace("AppStore ok (Sync eingerichtet: ${it.sync.state.value.configured})") }
        }
    }
    val store = loaded
    if (store == null) {
        AppTheme(dark = true) { LoadingScreen() }
        return
    }
    AppContent(store)
}

@Composable
private fun AppContent(store: AppStore) {
    val scope = rememberCoroutineScope()
    val obd = remember { ObdController(scope, store.dataDir).also { trace("ObdController ok") } }
    val data by store.data.collectAsState()
    val obdState by obd.state.collectAsState()
    var tab by remember { mutableStateOf(Tab.START) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    /** Vorher offene Reiter fürs Zurückwischen (neuester zuletzt). */
    val tabHistory = remember { mutableStateListOf<Tab>() }
    var section by remember { mutableStateOf(Section.SERVICE) }
    fun goTab(t: Tab) {
        if (t == tab) return
        tabHistory.remove(t)
        tabHistory.add(tab)
        if (tabHistory.size > 8) tabHistory.removeAt(0)
        tab = t
    }
    /** Rechnung, die der Reiter „Rechnungen“ direkt öffnen soll (Sprung aus dem Reiter „ABE“). */
    var openInvoiceId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(data.darkMode) { applySystemBarStyle(data.darkMode) }

    // Werte vom Adapter übernehmen und beim Abstellen den Parkplatz merken – auch im Hintergrund
    val locationProvider = rememberLocationProvider().also { remember { trace("Ortung ok") } }
    val notifier = rememberNotifier()
    LaunchedEffect(data.notifyEnabled) { if (data.notifyEnabled) notifier.requestPermission() }
    LaunchedEffect(data.profile.brand) { obd.brandProfile = BrandProfile.of(data.profile.brand) }
    LaunchedEffect(data.profile.tankCapacityL) { obd.tankCapacityL = data.profile.tankCapacityL }
    // Widget: Tank, Reichweite, Parkplatz – nur bei echten Änderungen (iOS erlaubt nur begrenzt viele Neuzeichnungen)
    LaunchedEffect(store) {
        store.data
            .map { d -> if (d.isSample) null else de.autoapp.obd.data.WidgetSnapshot.of(d) }
            .distinctUntilChangedBy { it?.changeKey }
            .debounce(1500)
            .collect { s -> s?.let { publishWidget(it.json()) } }
    }
    LaunchedEffect(obd, store) {
        obd.events.collect { ev ->
            withBackgroundTime("Fahrzeugdaten speichern") {
                val before = store.data.value
                val nowMs = kotlin.time.Clock.System.now().toEpochMilliseconds()
                fun send(n: Notices.Notice?) = n?.also { notifier.notify(it.id, it.title, it.body) }
                when (ev) {
                    is ObdEvent.Snapshot -> store.updateVehicle(ev.status)
                    is ObdEvent.Parked -> store.updateVehicle(ev.status)
                    is ObdEvent.TripStart -> store.updateVehicle(ev.status)
                    is ObdEvent.Battery -> {
                        send(Notices.battery(before, ev.volts, ev.engineRunning, nowMs))?.let { store.markBatteryNotice(nowMs) }
                        return@withBackgroundTime
                    }
                    is ObdEvent.DpfRegen -> {
                        send(Notices.dpfRegen(before, nowMs))?.let { store.markDpfNotice(nowMs) }
                        return@withBackgroundTime
                    }
                }
                // Nachtanken automatisch eintragen: Tankstand ist deutlich gestiegen
                val after = store.data.value
                val added = Consumption.detectRefuel(before.fuelLiters, after.fuelLiters.takeIf { after.fuelUpdated != before.fuelUpdated })
                val km = after.odometerKm
                if (added != null && km != null && !before.isSample) {
                    val r = locationProvider.current() as? LocationResult.Ok
                    val price = r?.let { FuelPrices.nearest(after.tankerkoenigKey, it.lat, it.lon, after.profile.fuelType) }
                    val full = (after.fuelLiters ?: 0.0) >= after.profile.tankCapacityL * 0.95
                    store.addAutoRefuel(today(), km, added, price?.price ?: 0.0, full, price?.name ?: "")
                    send(Notices.refuel(store.data.value, added, price?.price))
                }
                // Einmal bei 100 km Hinweis, einmal unter 60 km warnen
                send(Notices.planRefuel(store.data.value))?.let { store.setRange100Notified(true) }
                send(Notices.lowRange(store.data.value))?.let { store.setLowRangeNotified(true) }
                when (ev) {
                    is ObdEvent.TripStart -> {
                        // Fahrtenbuch: Start mit Ort und Stand
                        val d = store.data.value
                        val ok = locationProvider.current() as? LocationResult.Ok
                        val addr = ok?.let { locationProvider.address(it.lat, it.lon) } ?: ""
                        store.startTrip(
                            Trip(nowMs, ev.status.ecuTime ?: now(), startKm = d.odometerKm, startLat = ok?.lat, startLon = ok?.lon,
                                startAddress = addr, startFuelL = d.fuelLiters)
                        )
                    }
                    is ObdEvent.Parked -> {
                        // Parkplatz immer mit dem Stand beim Abstellen merken – auch ohne GPS
                        val d = store.data.value
                        // Kilometerstand von der letzten Abfrage + seitdem gefahrene Strecke (aus dem Tempo)
                        val endKm = d.odometerKm?.let { it + ev.trip.kmSinceOdometer.roundToInt() }
                        // Position aus der Fahrt (genau am Auto), sonst jetzt orten
                        val ok = locationProvider.lastFix?.takeIf { nowMs - it.timeMs < 20 * 60_000L }
                            ?.let { LocationResult.Ok(it.lat, it.lon, it.accuracyM) }
                            ?: locationProvider.current() as? LocationResult.Ok
                        store.setParking(
                            Parking(
                                ev.status.ecuTime ?: now(), ok?.lat, ok?.lon,
                                note = if (ok != null) ev.note else "${ev.note} (ohne GPS)",
                                odometerKm = endKm, fuelLiters = d.fuelLiters, rangeKm = Consumption.rangeKm(d),
                            )
                        )
                        send(Notices.parked(store.data.value, nowMs, ok != null))?.let { store.markParkNotice(nowMs) }
                        if (ev.trip.dpfInterrupted) send(Notices.dpfInterrupted(store.data.value, nowMs))
                        val addr = ok?.let { locationProvider.address(it.lat, it.lon) } ?: ""
                        store.endTrip { t ->
                            t.copy(
                                end = ev.status.ecuTime ?: now(), endKm = endKm, endLat = ok?.lat, endLon = ok?.lon, endAddress = addr,
                                endFuelL = d.fuelLiters, fuelUsedL = ev.trip.fuelUsedL, maxKmh = ev.trip.maxKmh,
                            )
                        }
                    }
                    else -> Unit
                }
                store.sync.syncNow()
            }
        }
    }
    // Wer den Adapter dauerhaft nutzt, braucht den Standort auch mit dem Handy in der Tasche
    val autoConnect = obdState.remembered?.auto == true
    LaunchedEffect(autoConnect) { if (autoConnect) locationProvider.requestBackgroundAccess() }
    // Orten: während der Fahrt genau; nach dem Abstellen 30 min grob (App bleibt wach und merkt einen Neustart),
    // danach nur noch grobe Ortswechsel. Läuft auch ohne sichtbare App.
    LaunchedEffect(obd, autoConnect) {
        obd.state.map { (it.conn == ConnState.CONNECTED) to it.ecuOnline }.distinctUntilChanged().collectLatest { (conn, online) ->
            val idle = if (autoConnect) Tracking.WAITING else Tracking.OFF
            when {
                conn && online -> locationProvider.setTracking(Tracking.DRIVING)
                conn -> {
                    locationProvider.setTracking(Tracking.STANDBY)
                    delay(30.minutes)
                    locationProvider.setTracking(idle)
                }
                else -> locationProvider.setTracking(idle)
            }
        }
    }
    val backgroundLocationOk = locationProvider.backgroundAllowed

    AppTheme(dark = data.darkMode) {
        val backTarget = remember { BackTarget() }
        // Auf den Reitern: zurück zum vorigen Reiter, sonst zur Startseite
        backTarget.tabs = when {
            overlay != null || tab == Tab.START -> null
            tab == Tab.SERVICE && section != Section.SERVICE -> ({ section = Section.SERVICE })
            tabHistory.isNotEmpty() -> ({ tab = tabHistory.removeAt(tabHistory.lastIndex) })
            else -> ({ tab = Tab.START })
        }
        SystemBack(backTarget)
        var firstFrame by remember { mutableStateOf(false) }
        // Unterseiten (Einstellungen, Adapter …) schieben sich wie bei iOS darüber – ohne Leiste unten
        val dockVisible = overlay == null
        val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val barSpace = if (dockVisible) DockHeight + DockGap + navInset else 0.dp
        Box(Modifier.fillMaxSize().drawWithContent {
            drawContent()
            if (!firstFrame) { firstFrame = true; trace("Erstes Bild gezeichnet") }
        }) {
            AuroraLayer()
            Box(
                Modifier.fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .imePadding()
                    .swipeBack(backTarget)
            ) {
              CompositionLocalProvider(LocalBackTarget provides backTarget, LocalBottomBarSpace provides barSpace) {
                // Seitenwechsel: Reiter schweben über, Einstellungen und Adapter schieben sich darüber
                AnimatedContent(
                    targetState = overlay to tab,
                    transitionSpec = { screenTransition(initialState, targetState) },
                    contentAlignment = Alignment.TopCenter,
                    label = "Seiten",
                ) { screen ->
                  // Unterseiten haben einen eigenen, deckenden Hintergrund, damit beim Hereinschieben nichts durchscheint
                  Box(Modifier.fillMaxSize()) {
                    if (screen.first != null) AuroraLayer()
                    when (screen.first) {
                        Overlay.SETTINGS -> SettingsScreen(
                            data = data, store = store,
                            onBack = { overlay = null },
                            onOpenAdapter = { overlay = Overlay.ADAPTER },
                        )
                        Overlay.ADAPTER -> AdapterScreen(obd, obdState, onBack = { overlay = null })
                        Overlay.DYNO -> DynoScreen(data, store, obd, obdState, onBack = { overlay = null }, onOpenAdapter = { overlay = Overlay.ADAPTER })
                        Overlay.TRIPS -> TripsScreen(data, store, onBack = { overlay = null })
                        Overlay.COSTS -> CostsScreen(data, onBack = { overlay = null })
                        null -> when (screen.second) {
                            Tab.START -> StartScreen(
                                data = data, store = store, obd = obdState,
                                onOpenVerbrauch = { goTab(Tab.VERBRAUCH) },
                                onOpenSettings = { overlay = Overlay.SETTINGS },
                                onOpenAdapter = { overlay = Overlay.ADAPTER },
                                onOpenDyno = { overlay = Overlay.DYNO },
                                onOpenTrips = { overlay = Overlay.TRIPS },
                                onOpenCosts = { overlay = Overlay.COSTS },
                                onOpenService = { section = Section.SERVICE; goTab(Tab.SERVICE) },
                                backgroundLocationOk = backgroundLocationOk,
                            )
                            Tab.VERBRAUCH -> VerbrauchScreen(data = data, store = store)
                            Tab.TANKEN -> TankenScreen(data = data, locate = { locationProvider.current() })
                            Tab.SERVICE -> Column(Modifier.fillMaxSize()) {
                                SegmentedControl(
                                    Section.entries.map { it.label }, section.ordinal, { section = Section.entries[it] },
                                    Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 2.dp),
                                )
                                // Wischen nach links/rechts wechselt den Bereich, der Umschalter oben folgt
                                val pager = rememberPagerState(initialPage = section.ordinal) { Section.entries.size }
                                LaunchedEffect(section) { if (pager.currentPage != section.ordinal) pager.animateScrollToPage(section.ordinal) }
                                LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.collect { section = Section.entries[it] } }
                                Box(Modifier.weight(1f)) {
                                    HorizontalPager(pager, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { page ->
                                        // Nachbarseiten treten beim Wischen leicht zurück
                                        Box(Modifier.graphicsLayer {
                                            val off = ((pager.currentPage - page) + pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                                            val f = kotlin.math.abs(off)
                                            alpha = 1f - f * 0.5f
                                            val s = 1f - f * 0.06f
                                            scaleX = s; scaleY = s
                                        }) {
                                            when (Section.entries[page]) {
                                                Section.SERVICE -> ServiceScreen(
                                                    data = data, store = store, obd = obdState,
                                                    onReadDtcs = obd::readDtcs,
                                                    onOpenAdapter = { overlay = Overlay.ADAPTER },
                                                )
                                                Section.RECHNUNGEN -> RechnungenScreen(
                                                    data = data, store = store,
                                                    openInvoiceId = openInvoiceId,
                                                    onInvoiceOpened = { openInvoiceId = null },
                                                )
                                                Section.ABE -> AbeScreen(
                                                    data = data, store = store,
                                                    onOpenInvoice = { id -> openInvoiceId = id; section = Section.RECHNUNGEN },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                  }
                }
              }
            }
            // Oben: Inhalt verschwindet weich unter der Statusleiste; unten hinter der Leiste ebenso
            StatusBarScrim(Modifier.align(Alignment.TopCenter))
            if (dockVisible) {
                val bg = colors().bg
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(barSpace + 24.dp)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, bg.copy(alpha = 0.75f), bg.copy(alpha = 0.92f))))
                )
            }
            AnimatedVisibility(
                visible = dockVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring(dampingRatio = 0.8f, stiffness = 380f)) { it } + fadeIn(tween(220)),
                exit = slideOutVertically(tween(260, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(180)),
            ) {
                FloatingDock(selected = tab, onSelect = { overlay = null; goTab(it) })
            }
        }
    }
}

private val DockHeight = 68.dp
private val DockGap = 12.dp

/**
 * Schwebende Glas-Leiste unten. Die Verlaufs-Pille gleitet zum gewählten Reiter und dehnt sich dabei
 * wie ein Tropfen (vordere Kante schneller als die hintere). Das Symbol hüpft kurz, das Handy klopft.
 */
@Composable
private fun FloatingDock(selected: Tab, onSelect: (Tab) -> Unit) {
    val c = colors()
    val haptics = LocalHapticFeedback.current
    val shape = RoundedCornerShape(34.dp)
    Box(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(start = 16.dp, end = 16.dp, bottom = DockGap)
            .height(DockHeight)
            .dropShadow(shape, Shadow(radius = 28.dp, color = Color.Black, alpha = if (c.isDark) 0.55f else 0.12f, offset = DpOffset(0.dp, 10.dp)))
            .clip(shape)
            .background(c.nav)
            .border(0.75.dp, Brush.verticalGradient(listOf(c.highlight, c.border)), shape)
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(6.dp)) {
            val n = Tab.entries.size
            val itemWidth = maxWidth / n
            var previous by remember { mutableStateOf(selected) }
            val movingRight = selected.ordinal >= previous.ordinal
            LaunchedEffect(selected) { previous = selected }
            // Tropfen-Effekt: die Kante in Bewegungsrichtung ist schneller
            val fast = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.78f, stiffness = 700f)
            val slow = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.85f, stiffness = 260f)
            val left by animateDpAsState(itemWidth * selected.ordinal, if (movingRight) slow else fast, label = "links")
            val right by animateDpAsState(itemWidth * (selected.ordinal + 1), if (movingRight) fast else slow, label = "rechts")
            Box(
                Modifier.offset(x = left).width(right - left).fillMaxHeight()
                    .glow(RoundedCornerShape(28.dp), c.fillEnd, radius = 16.dp, alpha = { if (c.isDark) 0.45f else 0.3f }, offsetY = 4.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(c.fillBrush)
            )
            Row(Modifier.fillMaxSize()) {
                Tab.entries.forEach { t ->
                    val on = t == selected
                    val color by animateColorAsState(if (on) c.onAccent else c.muted, tween(220), label = "farbe")
                    val bounce = remember { Animatable(1f) }
                    LaunchedEffect(on) {
                        if (on) {
                            bounce.snapTo(0.7f)
                            bounce.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = 520f))
                        }
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .clickable(interactionSource = null, indication = null, role = Role.Tab) {
                                if (!on) haptics.tick()
                                onSelect(t)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                    ) {
                        Icon(
                            t.icon, contentDescription = null, tint = color,
                            modifier = Modifier.size(22.dp).graphicsLayer { scaleX = bounce.value; scaleY = bounce.value },
                        )
                        Text(
                            t.label, color = color, fontSize = 10.5.sp, lineHeight = 12.sp, maxLines = 1, softWrap = false,
                            fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

/** Weicher Verlauf unter der Statusleiste, damit Inhalt dort nicht hart abgeschnitten wirkt. */
@Composable
private fun StatusBarScrim(modifier: Modifier) {
    val c = colors()
    val top = WindowInsets.safeDrawing.asPaddingValues().calculateTopPadding()
    Box(
        modifier.fillMaxWidth().height(top + 14.dp)
            .background(Brush.verticalGradient(listOf(c.bg, c.bg.copy(alpha = 0.85f), Color.Transparent)))
    )
}

/**
 * Hintergrund: tiefes Anthrazit, darüber drei weiche Lichtflecken (Indigo, Violett, Cyan),
 * die ganz langsam wandern – wie Polarlicht hinter Glas. Wird nur neu gezeichnet, nicht neu aufgebaut.
 */
@Composable
private fun AuroraLayer() {
    // Eigene Grafik-Ebene: pro Bild wird nur das Licht neu gezeichnet, nicht der Inhalt darüber
    Box(Modifier.fillMaxSize().graphicsLayer().auroraBackground())
}

@Composable
private fun Modifier.auroraBackground(): Modifier {
    val c = colors()
    val t by looping(40_000)
    return this.background(c.bg).drawBehind {
        val w = size.width
        val h = size.height
        val a = (t * 2 * kotlin.math.PI).toFloat()
        val strength = if (c.isDark) 1f else 0.9f
        fun blob(color: Color, cx: Float, cy: Float, r: Float, alpha: Float) = drawCircle(
            Brush.radialGradient(listOf(color.copy(alpha = alpha * strength), color.copy(alpha = alpha * strength * 0.35f), Color.Transparent), Offset(cx, cy), r),
            radius = r, center = Offset(cx, cy),
        )
        blob(c.aurora1, w * (0.15f + 0.10f * kotlin.math.sin(a)), h * (0.06f + 0.04f * kotlin.math.cos(a)), w * 0.95f, if (c.isDark) 0.30f else 0.30f)
        blob(c.aurora2, w * (0.95f + 0.08f * kotlin.math.cos(a * 2)), h * (0.20f + 0.05f * kotlin.math.sin(a)), w * 0.80f, if (c.isDark) 0.22f else 0.28f)
        blob(c.aurora3, w * (0.40f + 0.20f * kotlin.math.sin(a * 3)), h * (0.98f + 0.03f * kotlin.math.cos(a * 2)), w * 0.90f, if (c.isDark) 0.12f else 0.18f)
    }
}

/**
 * Reiter: schweben mit leichtem Zoom über. Unterseiten (Einstellungen, Adapter …): schieben sich wie bei iOS
 * ganz von rechts herein, die Seite darunter weicht ein Stück zurück und verblasst.
 */
private fun screenTransition(from: Pair<Overlay?, Tab>, to: Pair<Overlay?, Tab>): ContentTransform {
    val (fromO, fromT) = from
    val (toO, toT) = to
    val forward = when {
        fromO == null && toO != null -> true
        fromO != null && toO == null -> false
        fromO != null && toO != null -> toO.ordinal >= fromO.ordinal
        else -> toT.ordinal >= fromT.ordinal
    }
    val dir = if (forward) 1 else -1
    val slide = spring(dampingRatio = 0.92f, stiffness = 340f, visibilityThreshold = IntOffset.VisibilityThreshold)
    if (fromO != toO) {
        // Unterseite: voller Schub wie ein Navigations-Push
        val enter = slideInHorizontally(slide) { if (forward) it else -it / 3 } + fadeIn(tween(240, delayMillis = if (forward) 0 else 40))
        val exit = slideOutHorizontally(slide) { if (forward) -it / 3 else it } + fadeOut(tween(if (forward) 280 else 220))
        return ContentTransform(enter, exit, targetContentZIndex = if (forward) 1f else 0f, sizeTransform = SizeTransform(clip = false))
    }
    val enter = slideInHorizontally(slide) { (dir * it * 0.10f).toInt() } +
        scaleIn(spring(dampingRatio = 0.85f, stiffness = 300f), initialScale = 0.96f) +
        fadeIn(tween(260, delayMillis = 60))
    val exit = slideOutHorizontally(slide) { (-dir * it * 0.06f).toInt() } +
        scaleOut(tween(200), targetScale = 0.98f) +
        fadeOut(tween(150))
    return ContentTransform(enter, exit, sizeTransform = SizeTransform(clip = false))
}
