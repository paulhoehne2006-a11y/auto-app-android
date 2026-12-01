package de.autoapp.obd.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.autoapp.obd.data.AppData
import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.de
import de.autoapp.obd.data.parseGermanNumber

@Composable
fun SettingsScreen(data: AppData, store: AppStore, onBack: () -> Unit, onOpenAdapter: () -> Unit) {
    val c = colors()
    var editOdo by remember { mutableStateOf(false) }
    var editFuel by remember { mutableStateOf(false) }
    var editCar by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val storageProblem by store.storageProblem.collectAsState()

    ScreenColumn {
        ScreenHeader("Einstellungen", onBack = onBack)

        AppCard(spacing = 6.dp) {
            CardTitle("Mein Auto")
            ListRow(
                data.profile.name, data.profile.model.ifBlank { "Modell eintragen" },
                trailingText = "ändern", onClick = { editCar = true },
            )
            CardDivider()
            Text("Kraftstoff", color = c.muted, fontSize = 12.sp)
            val fuels = listOf("Diesel", "Super E5", "Super E10")
            SegmentedControl(
                fuels, fuels.indexOfFirst { data.profile.fuelType.contains(it.removePrefix("Super "), true) }.coerceAtLeast(0),
                { store.setProfile(data.profile.copy(fuelType = fuels[it])) },
            )
            CardDivider()
            ListRow(
                "Kilometerstand", "Nur nötig, wenn das Auto ihn nicht selbst meldet",
                trailingText = data.odometerKm?.let { "${it.de()} km" } ?: "eintragen",
                onClick = { editOdo = true },
            )
            CardDivider()
            ListRow(
                "Tankinhalt", "Wird mit Adapter automatisch gelesen",
                trailingText = data.fuelLiters?.let { "${it.de(0)} von ${data.profile.tankCapacityL.de(0)} l" } ?: "eintragen",
                onClick = { editFuel = true },
            )
        }

        AppCard(spacing = 4.dp) {
            CardTitle("Darstellung")
            SegmentedControl(listOf("Dunkel", "Hell"), if (data.darkMode) 0 else 1, { store.setDarkMode(it == 0) })
        }

        HeroImageSettings(data, store)

        AppCard(spacing = 6.dp) {
            CardTitle("Mitteilungen")
            SwitchRow(
                "Mitteilungen aufs Handy",
                "Selten: nach dem Abstellen (Ort, km, Tank), beim Tanken, bei knapper Reichweite",
                data.notifyEnabled, { store.setNotifyEnabled(it) },
            )
        }

        AppCard(spacing = 6.dp) {
            CardTitle("OBD2-Adapter")
            ListRow("Adapter verbinden", "Bluetooth- oder WLAN-Adapter, Live-Werte, Fehlercodes", onClick = onOpenAdapter) {
                androidx.compose.material3.Icon(AppIcons.ChevronRight, null, tint = c.muted)
            }
            CardDivider()
            Text("Hersteller (für Zusatzwerte wie Tank in Litern)", color = c.muted, fontSize = 12.sp)
            val profile = de.autoapp.obd.BrandProfile.of(data.profile.brand)
            SegmentedControl(
                de.autoapp.obd.BrandProfile.entries.map { it.label },
                de.autoapp.obd.BrandProfile.entries.indexOf(profile),
                { store.setBrand(de.autoapp.obd.BrandProfile.entries[it].key) },
            )
            Text(
                de.autoapp.obd.VehicleProfiles.describe(profile, data.vehicle?.vin),
                color = c.muted, fontSize = 12.sp, lineHeight = 17.sp,
            )
        }

        if (data.isSample) {
            AppCard {
                CardTitle("Beispieldaten")
                Text("Tankungen, Serviceheft, Erinnerungen und Parkplatz sind Beispielwerte.", color = c.muted, fontSize = 13.sp)
                PillButton("Beispieldaten entfernen", onClick = { confirmClear = true }, primary = false)
            }
        }

        AccountCard(store.sync)

        UpdateCard()

        storageProblem?.let { Text(it, color = c.bad, fontSize = 13.sp, lineHeight = 18.sp) }

        Text(
            "Die App liest nur. Sie sendet keine Schreib-, Codier- oder Löschbefehle ans Auto. " +
                "Deine Daten bleiben auf diesem Gerät – und mit Konto zusätzlich in deinem Konto.",
            color = c.muted, fontSize = 12.sp, lineHeight = 17.sp,
        )
    }

    if (editOdo) {
        var text by remember { mutableStateOf(data.odometerKm?.toString() ?: "") }
        var err by remember { mutableStateOf<String?>(null) }
        FormDialog("Kilometerstand", onDismiss = { editOdo = false }, error = err, onConfirm = {
            val km = text.filter(Char::isDigit).toIntOrNull()
            if (km == null) { err = "Bitte eine Zahl eingeben"; false } else { store.setOdometer(km); true }
        }) {
            AppTextField(text, { text = it }, "Kilometer", keyboardType = KeyboardType.Number)
        }
    }
    if (editFuel) {
        var text by remember { mutableStateOf(data.fuelLiters?.de(0) ?: "") }
        var err by remember { mutableStateOf<String?>(null) }
        FormDialog("Tankinhalt", onDismiss = { editFuel = false }, error = err, onConfirm = {
            val l = parseGermanNumber(text)
            if (l == null || l < 0) { err = "Bitte Liter eingeben"; false } else { store.setFuelLiters(l); true }
        }) {
            AppTextField(text, { text = it }, "Liter (Tank ${data.profile.tankCapacityL.de(0)} l)", keyboardType = KeyboardType.Decimal)
        }
    }
    if (editCar) {
        var name by remember { mutableStateOf(data.profile.name) }
        var model by remember { mutableStateOf(data.profile.model) }
        var tank by remember { mutableStateOf(data.profile.tankCapacityL.de(0)) }
        var err by remember { mutableStateOf<String?>(null) }
        FormDialog("Mein Auto", onDismiss = { editCar = false }, error = err, onConfirm = {
            val l = parseGermanNumber(tank)
            when {
                name.isBlank() -> { err = "Bitte einen Namen eingeben"; false }
                l == null || l < 20 || l > 200 -> { err = "Tankgröße bitte in Litern (20–200)"; false }
                else -> { store.setProfile(data.profile.copy(name = name.trim(), model = model.trim(), tankCapacityL = l)); true }
            }
        }) {
            AppTextField(name, { name = it.take(30) }, "Name, z. B. Mein Golf")
            AppTextField(model, { model = it.take(40) }, "Modell, z. B. Golf 7 2.0 TDI")
            AppTextField(tank, { tank = it }, "Tankgröße in Litern", keyboardType = KeyboardType.Decimal)
        }
    }
    if (confirmClear) {
        FormDialog("Beispieldaten entfernen?", confirmText = "Entfernen", onDismiss = { confirmClear = false }, onConfirm = { store.clearSampleData(); true }) {
            Text("Alle Beispielwerte werden gelöscht. Danach trägst du eigene Werte ein.", color = c.muted, fontSize = 14.sp)
        }
    }
}

