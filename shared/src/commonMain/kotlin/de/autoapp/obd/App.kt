package de.autoapp.obd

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import de.autoapp.obd.data.Parking
import de.autoapp.obd.data.now
import de.autoapp.obd.ui.AdapterScreen
import de.autoapp.obd.ui.AppIcons
import de.autoapp.obd.ui.AbeScreen
import de.autoapp.obd.ui.AppTheme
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
    SERVICE("Service", AppIcons.Wrench),
    TANKEN("Tanken", AppIcons.Fuel),
    RECHNUNGEN("Rechnungen", AppIcons.Receipt),
    ABE("ABE", AppIcons.Shield),
}

private enum class Overlay { SETTINGS, ADAPTER }

@Composable
fun App() {
    remember { trace("App: Komposition beginnt") }
    val scope = rememberCoroutineScope()
    val store = remember { AppStore().also { trace("AppStore ok (Sync eingerichtet: ${it.sync.state.value.configured})") } }
    val obd = remember { ObdController(scope, store.dataDir).also { trace("ObdController ok") } }
    val data by store.data.collectAsState()
    val obdState by obd.state.collectAsState()
    var tab by remember { mutableStateOf(Tab.START) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    /** Rechnung, die der Reiter „Rechnungen“ direkt öffnen soll (Sprung aus dem Reiter „ABE“). */
    var openInvoiceId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(data.darkMode) { applySystemBarStyle(data.darkMode) }

    // Werte vom Adapter übernehmen und beim Abstellen den Parkplatz merken – auch im Hintergrund
    val locationProvider = rememberLocationProvider().also { remember { trace("Ortung ok") } }
    LaunchedEffect(obd, store) {
        obd.events.collect { ev ->
            withBackgroundTime("Fahrzeugdaten speichern") {
                when (ev) {
                    is ObdEvent.Snapshot -> store.updateVehicle(ev.status)
                    is ObdEvent.Parked -> {
                        store.updateVehicle(ev.status)
                        val r = locationProvider.current()
                        if (r is LocationResult.Ok) store.setParking(Parking(now(), r.lat, r.lon, note = ev.note))
                    }
                }
                store.sync.syncNow()
            }
        }
    }
    // Wer den Adapter dauerhaft nutzt, braucht den Standort auch mit dem Handy in der Tasche
    val autoConnect = obdState.remembered?.auto == true
    LaunchedEffect(autoConnect) { if (autoConnect) locationProvider.requestBackgroundAccess() }

    AppTheme(dark = data.darkMode) {
        val c = colors()
        var firstFrame by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().background(c.bg).drawWithContent {
            drawContent()
            if (!firstFrame) { firstFrame = true; trace("Erstes Bild gezeichnet") }
        }) {
            Box(
                Modifier.weight(1f).fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .imePadding()
            ) {
                when (overlay) {
                    Overlay.SETTINGS -> SettingsScreen(
                        data = data, store = store,
                        onBack = { overlay = null },
                        onOpenAdapter = { overlay = Overlay.ADAPTER },
                    )
                    Overlay.ADAPTER -> AdapterScreen(obd, obdState, onBack = { overlay = null })
                    null -> when (tab) {
                        Tab.START -> StartScreen(
                            data = data, store = store, obd = obdState,
                            onOpenVerbrauch = { tab = Tab.VERBRAUCH },
                            onOpenSettings = { overlay = Overlay.SETTINGS },
                            onOpenAdapter = { overlay = Overlay.ADAPTER },
                        )
                        Tab.VERBRAUCH -> VerbrauchScreen(data = data, store = store)
                        Tab.SERVICE -> ServiceScreen(
                            data = data, store = store, obd = obdState,
                            onReadDtcs = obd::readDtcs,
                            onOpenAdapter = { overlay = Overlay.ADAPTER },
                        )
                        Tab.TANKEN -> TankenScreen(data = data, store = store, onOpenSettings = { overlay = Overlay.SETTINGS })
                        Tab.RECHNUNGEN -> RechnungenScreen(
                            data = data, store = store,
                            openInvoiceId = openInvoiceId,
                            onInvoiceOpened = { openInvoiceId = null },
                        )
                        Tab.ABE -> AbeScreen(
                            data = data, store = store,
                            onOpenInvoice = { id -> openInvoiceId = id; tab = Tab.RECHNUNGEN },
                        )
                    }
                }
            }
            BottomNav(
                selected = if (overlay == null) tab else null,
                onSelect = { overlay = null; tab = it },
            )
        }
    }
}

/** Leiste unten: Start, Verbrauch, Service, Tanken, Rechnungen, ABE. */
@Composable
private fun BottomNav(selected: Tab?, onSelect: (Tab) -> Unit) {
    val c = colors()
    Column(Modifier.fillMaxWidth().background(c.nav)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.border))
        Row(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
        ) {
            Tab.entries.forEach { t ->
                val on = t == selected
                val color = if (on) c.accent else c.muted
                Column(
                    Modifier.weight(1f).height(52.dp).clickable(role = Role.Tab) { onSelect(t) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                ) {
                    Icon(t.icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
                    // 6 Reiter: kleinere Schrift, damit „Rechnungen“ auf ein iPhone passt
                    Text(
                        t.label, color = color, fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1, softWrap = false,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}
