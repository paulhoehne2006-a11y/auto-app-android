package de.autoapp.obd.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** Eine Tankung. Verbrauch wird nach der Voll-zu-Voll-Methode berechnet. */
@Serializable
data class Refuel(
    val id: Long,
    val date: LocalDate,
    val odometerKm: Int,
    val liters: Double,
    val pricePerLiter: Double,
    val fullTank: Boolean = true,
    /** Zeitpunkt der letzten Änderung (ms) – entscheidet beim Abgleich zwischen Geräten. */
    val updatedAt: Long = 0,
    /** Vom Adapter erkannt (Tankstand gestiegen); Liter aus dem Füllstand, Preis von Tankerkönig oder nachgetragen. */
    val auto: Boolean = false,
    val station: String = "",
) {
    val total: Double get() = liters * pricePerLiter
}

/** Eintrag im eigenen Serviceheft. */
@Serializable
data class ServiceEntry(
    val id: Long,
    val title: String,
    val date: LocalDate,
    val odometerKm: Int? = null,
    val cost: Double? = null,
    val note: String = "",
    val updatedAt: Long = 0,
)

/** Erinnerung (HU, Reifen, Versicherung …). */
@Serializable
data class Reminder(
    val id: Long,
    val title: String,
    val due: LocalDate,
    val note: String = "",
    val updatedAt: Long = 0,
)

@Serializable
data class Parking(
    val time: LocalDateTime,
    val lat: Double? = null,
    val lon: Double? = null,
    val note: String = "",
    /** Stand beim Abstellen (vom Adapter), zum Abgleich. */
    val odometerKm: Int? = null,
    val fuelLiters: Double? = null,
    val rangeKm: Int? = null,
)

/** Eine Fahrt fürs Fahrtenbuch: automatisch vom Losfahren (Zündung an) bis zum Abstellen. */
@Serializable
data class Trip(
    val id: Long,
    val start: LocalDateTime,
    val end: LocalDateTime? = null,
    val startKm: Int? = null,
    val endKm: Int? = null,
    val startLat: Double? = null,
    val startLon: Double? = null,
    val startAddress: String = "",
    val endLat: Double? = null,
    val endLon: Double? = null,
    val endAddress: String = "",
    val startFuelL: Double? = null,
    val endFuelL: Double? = null,
    /** Aus Einspritzmenge × Drehzahl aufsummiert (VW-Diesel), genauer als der Tankstand. */
    val fuelUsedL: Double? = null,
    val maxKmh: Int? = null,
    /** Dienstfahrt (für das Finanzamt), sonst privat. */
    val business: Boolean = false,
    val note: String = "",
) {
    val km: Int? get() = if (startKm != null && endKm != null && endKm >= startKm) endKm - startKm else null

    /** Verbrauch der Fahrt: Einspritzmenge, sonst Tankstand-Differenz (grob, ab 1 l). */
    val liters: Double? get() = fuelUsedL?.takeIf { it > 0 }
        ?: if (startFuelL != null && endFuelL != null && startFuelL - endFuelL >= 1) startFuelL - endFuelL else null

    val litersPer100: Double? get() {
        val k = km ?: return null
        val l = liters ?: return null
        return if (k >= 3) l / k * 100 else null
    }
}

/** Ergebnis einer Leistungsmessung (Beschleunigung in einem Gang). */
@Serializable
data class DynoRun(
    val time: LocalDateTime,
    val peakPs: Double,
    val peakPsRpm: Int,
    val peakNm: Double,
    val peakNmRpm: Int,
    /** Kurve: Drehzahl → PS und Nm (Motor, geschätzt). */
    val rpm: List<Int> = emptyList(),
    val ps: List<Double> = emptyList(),
    val nm: List<Double> = emptyList(),
    val massKg: Int = 0,
)

@Serializable
data class CarProfile(
    val name: String = "Mein Golf",
    val model: String = "Golf 7 · 2.0 TDI",
    val fuelType: String = "Diesel",
    val tankCapacityL: Double = 50.0,
    /** Fahrzeugprofil für den Adapter: "auto" (über die Fahrgestellnummer), "generic" (nur OBD-Standard), "vw" (VW-Konzern). */
    val brand: String = "auto",
    /** Gewicht mit Fahrer in kg – für die Leistungsmessung. */
    val massKg: Int = 1480,
)

@Serializable
data class AppData(
    val profile: CarProfile = CarProfile(),
    /** Von Hand eingetragen oder aus der letzten Tankung. */
    val odometerKm: Int? = null,
    /** Geschätzter Tankinhalt in Litern (von Hand oder nach Volltankung). */
    val fuelLiters: Double? = null,
    val fuelUpdated: LocalDateTime? = null,
    /** Vom Auto gelernter Verbrauch (l/100 km): Tankabnahme über gefahrene Kilometer. */
    val learnedAvg: Double? = null,
    /** Mitteilungen auf dem Handy (Abstellen, Tanken, wenig Reichweite). */
    val notifyEnabled: Boolean = true,
    val lastParkNoticeMs: Long = 0,
    val lowRangeNotified: Boolean = false,
    /** Hinweis bei 100 km Reichweite schon gezeigt (bis zum nächsten Tanken). */
    val range100Notified: Boolean = false,
    /** Gespeicherte Leistungsmessungen, neueste zuerst. */
    val dynoRuns: List<DynoRun> = emptyList(),
    /** Fahrtenbuch, neueste zuerst. */
    val trips: List<Trip> = emptyList(),
    /** Fahrt, die gerade läuft (Zündung an). */
    val currentTrip: Trip? = null,
    /** 1 = Tank aus dem Kombi wird als Liter gelesen (vorher fälschlich als Prozent). */
    val fuelScale: Int = 0,
    val lastBatteryNoticeMs: Long = 0,
    val lastDpfNoticeMs: Long = 0,
    /** Startpunkt der laufenden Messung für [learnedAvg]: Kilometerstand und Liter. */
    val fuelTrackKm: Int? = null,
    val fuelTrackL: Double? = null,
    val refuels: List<Refuel> = emptyList(),
    val services: List<ServiceEntry> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val parking: Parking? = null,
    val darkMode: Boolean = true,
    /** Bild oben auf der Startseite: "logo" (Standard), "golf" (Beispielbild) oder "own" (eigenes Bild). Nur auf diesem Gerät. */
    val heroImage: String = "logo",
    /** Eigenes Autobild für [heroImage] = "own". */
    val heroPhoto: Attachment? = null,
    /** true, solange die Beispieldaten nicht entfernt wurden. */
    val isSample: Boolean = false,
    val tankerkoenigKey: String = "",
    /** Eingescannte Rechnungen (Reiter „Rechnungen“). */
    val invoices: List<Invoice> = emptyList(),
    /** Anbauteile mit ABE / Gutachten (Reiter „ABE“). */
    val parts: List<Part> = emptyList(),
    /** Gelöschte Einträge für den Abgleich, z. B. "invoice:123" oder "file:1764-a3f9c1.jpg". */
    val deleted: List<String> = emptyList(),
    /** Letzte Änderung an Profil, Kilometerstand und Tankerkönig-Schlüssel (ms). */
    val settingsUpdatedAt: Long = 0,
    /** Letzter vom Adapter gelesener Zustand (Tank, Batterie, Fehler …). */
    val vehicle: VehicleStatus? = null,
)

fun today(): LocalDate = Clock.System.todayIn(TimeZone.currentSystemDefault())
fun now(): LocalDateTime = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

/**
 * Hält alle App-Daten und speichert jede Änderung als JSON-Datei auf dem Gerät.
 * Beim ersten Start (noch keine Datei) gibt es Beispieldaten.
 *
 * @param storage null = nur im Speicher (z. B. in Tests)
 * @param initial feste Startdaten statt Laden (z. B. in Tests)
 * @param attachments Ablage für Scans und PDFs; Standard: Ordner „belege“ neben der JSON-Datei
 */
@OptIn(FlowPreview::class)
class AppStore(
    private val storage: FileStorage? = FileStorage.default(),
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    initial: AppData? = null,
    attachments: AttachmentStore? = null,
) {
    /** Dateien von Rechnungen und Anbauteilen. */
    val attachments: AttachmentStore = attachments
        ?: storage?.let { FileAttachmentStore(kotlinx.io.files.Path(it.directory, "belege").toString()) }
        ?: MemoryAttachmentStore()

    /** Hinweis für die Einstellungen, falls Laden oder Speichern schiefging. */
    private val _storageProblem = MutableStateFlow<String?>(null)
    val storageProblem: StateFlow<String?> = _storageProblem.asStateFlow()

    /** Wo die Daten liegen (für die Einstellungen). */
    val storageLocation: String? get() = storage?.path?.toString()

    /** Datenordner auf dem Gerät (für gerätebezogene Dateien wie den gemerkten Adapter). */
    val dataDir: String? get() = storage?.directory

    private val _data = MutableStateFlow(initial ?: loadOrSample())
    val data: StateFlow<AppData> = _data.asStateFlow()

    init {
        if (storage != null) {
            // Jede Änderung kurz danach im Hintergrund speichern (mehrere schnelle Änderungen = ein Schreibvorgang).
            scope.launch {
                _data.drop(1).debounce(200).collect { save(it) }
            }
        }
    }

    /** Konto und Abgleich zwischen Geräten (nur mit Datenordner und eingerichtetem Supabase). */
    val sync: de.autoapp.obd.sync.SyncManager = de.autoapp.obd.sync.SyncManager(
        store = this,
        api = if (storage != null) de.autoapp.obd.sync.SupabaseApi.fromConfig() else null,
        accountDir = storage?.directory,
        scope = scope,
    )

    private fun loadOrSample(): AppData = when (val r = storage?.load()) {
        null, LoadResult.Missing -> SampleData.create()
        is LoadResult.Ok -> migrate(r.data)
        is LoadResult.Broken -> {
            _storageProblem.value = "Gespeicherte Daten waren nicht lesbar (${r.reason})." +
                (r.backupName?.let { " Die Datei wurde als $it aufgehoben." } ?: "") + " Es wurden Beispieldaten geladen."
            SampleData.create()
        }
    }

    /**
     * Golf 7: Der Tankwert aus dem Kombi (22D4) ist in Litern, nicht in Prozent (20 bei 180 km Reichweite und
     * 10 l/100 km im Tacho). Bisher wurde er halbiert: Tank, gelernter Verbrauch und erkannte Tankungen waren falsch.
     */
    private fun migrate(d: AppData): AppData {
        if (d.fuelScale >= 1 || d.isSample) return d.copy(fuelScale = 1)
        return d.copy(
            fuelScale = 1,
            fuelLiters = d.fuelLiters?.let { (it * 2).coerceAtMost(d.profile.tankCapacityL) },
            learnedAvg = null, fuelTrackKm = null, fuelTrackL = null,
            refuels = d.refuels.map { if (it.auto) it.copy(liters = it.liters * 2) else it },
            vehicle = d.vehicle?.copy(fuelLevelPct = d.vehicle.fuelLevelPct?.let { (it * 2).coerceAtMost(100.0) }),
        )
    }

    fun startTrip(t: Trip) = _data.update { it.copy(currentTrip = t) }

    /** Schließt die laufende Fahrt ab (unter 0,3 km und ohne km-Stand: verworfen). */
    fun endTrip(update: (Trip) -> Trip) = _data.update { d ->
        val cur = d.currentTrip ?: return@update d
        val t = update(cur)
        val keep = (t.km ?: 0) >= 1 || (t.fuelUsedL ?: 0.0) > 0.05
        d.copy(currentTrip = null, trips = if (keep) (listOf(t) + d.trips).take(2000) else d.trips)
    }

    fun updateCurrentTrip(update: (Trip) -> Trip) = _data.update { d -> d.currentTrip?.let { d.copy(currentTrip = update(it)) } ?: d }
    fun setTripBusiness(id: Long, business: Boolean) = _data.update { d -> d.copy(trips = d.trips.map { if (it.id == id) it.copy(business = business) else it }) }
    fun removeTrip(id: Long) = _data.update { d -> d.copy(trips = d.trips.filterNot { it.id == id }) }
    fun markBatteryNotice(ms: Long) = _data.update { it.copy(lastBatteryNoticeMs = ms) }
    fun markDpfNotice(ms: Long) = _data.update { it.copy(lastDpfNoticeMs = ms) }

    private suspend fun save(d: AppData) {
        val s = storage ?: return
        try {
            withContext(Dispatchers.IO) { s.save(d) }
            if (_storageProblem.value?.startsWith("Speichern") == true) _storageProblem.value = null
        } catch (e: Exception) {
            _storageProblem.value = "Speichern fehlgeschlagen: ${e.message}"
        }
    }

    /** Zufällige IDs, damit zwei Geräte beim Abgleich nie dieselbe ID vergeben. */
    private fun id(): Long = newId()

    private fun stamp(): Long = Clock.System.now().toEpochMilliseconds()

    private fun AppData.tomb(keys: List<String>): AppData = if (keys.isEmpty()) this else copy(deleted = (deleted + keys).distinct())

    /** Für den Abgleich: Daten ändern, ohne Zeitstempel zu setzen. */
    fun applySync(transform: (AppData) -> AppData) = _data.update(transform)

    fun setDarkMode(dark: Boolean) = _data.update { it.copy(darkMode = dark) }

    fun setNotifyEnabled(on: Boolean) = _data.update { it.copy(notifyEnabled = on) }
    fun markParkNotice(ms: Long) = _data.update { it.copy(lastParkNoticeMs = ms) }
    fun setLowRangeNotified(v: Boolean) = _data.update { it.copy(lowRangeNotified = v) }
    fun setRange100Notified(v: Boolean) = _data.update { it.copy(range100Notified = v) }

    fun setBrand(brand: String) = _data.update { it.copy(profile = it.profile.copy(brand = brand), settingsUpdatedAt = stamp()) }
    fun setMassKg(kg: Int) = _data.update { it.copy(profile = it.profile.copy(massKg = kg.coerceIn(500, 4000)), settingsUpdatedAt = stamp()) }

    fun addDynoRun(run: DynoRun) = _data.update { it.copy(dynoRuns = (listOf(run) + it.dynoRuns).take(20)) }
    fun removeDynoRun(time: LocalDateTime) = _data.update { d -> d.copy(dynoRuns = d.dynoRuns.filterNot { it.time == time }) }

    fun setHeroImage(kind: String) = _data.update { it.copy(heroImage = kind) }

    /** Eigenes Autobild ablegen (ersetzt das bisherige) und gleich anzeigen. */
    fun setHeroPhoto(file: PickedFile) {
        val saved = attachments.save(file)
        _data.value.heroPhoto?.let { attachments.delete(it) }
        _data.update { it.copy(heroImage = "own", heroPhoto = saved) }
    }

    fun setOdometer(km: Int) = _data.update { it.copy(odometerKm = km, settingsUpdatedAt = stamp()) }

    fun setFuelLiters(liters: Double) =
        _data.update { it.copy(fuelLiters = liters.coerceIn(0.0, it.profile.tankCapacityL), fuelUpdated = now()) }

    fun setProfile(profile: CarProfile) = _data.update { it.copy(profile = profile, settingsUpdatedAt = stamp()) }

    fun addRefuel(date: LocalDate, odometerKm: Int, liters: Double, pricePerLiter: Double, fullTank: Boolean) =
        _data.update { d ->
            val r = Refuel(id(), date, odometerKm, liters, pricePerLiter, fullTank, updatedAt = stamp())
            d.copy(
                refuels = (d.refuels + r).sortedBy { it.odometerKm },
                odometerKm = maxOf(d.odometerKm ?: 0, odometerKm),
                settingsUpdatedAt = if (odometerKm > (d.odometerKm ?: 0)) stamp() else d.settingsUpdatedAt,
                fuelLiters = if (fullTank) d.profile.tankCapacityL else d.fuelLiters,
                fuelUpdated = if (fullTank) now() else d.fuelUpdated,
                lowRangeNotified = false,
                range100Notified = false,
            )
        }

    /** Vom Adapter erkanntes Nachtanken eintragen (Tankinhalt setzt danach der Adapter selbst). */
    fun addAutoRefuel(date: LocalDate, odometerKm: Int, liters: Double, pricePerLiter: Double, fullTank: Boolean, station: String) =
        _data.update { d ->
            val r = Refuel(id(), date, odometerKm, liters, pricePerLiter, fullTank, updatedAt = stamp(), auto = true, station = station)
            d.copy(refuels = (d.refuels + r).sortedBy { it.odometerKm }, lowRangeNotified = false, range100Notified = false)
        }

    fun setRefuelPrice(id: Long, pricePerLiter: Double) = _data.update { d ->
        d.copy(refuels = d.refuels.map { if (it.id == id) it.copy(pricePerLiter = pricePerLiter, updatedAt = stamp()) else it })
    }

    fun removeRefuel(id: Long) = _data.update { d -> d.copy(refuels = d.refuels.filterNot { it.id == id }).tomb(listOf("refuel:$id")) }

    fun addService(title: String, date: LocalDate, odometerKm: Int?, cost: Double?, note: String) =
        _data.update { d -> d.copy(services = (d.services + ServiceEntry(id(), title, date, odometerKm, cost, note, updatedAt = stamp())).sortedByDescending { it.date }) }

    fun removeService(id: Long) = _data.update { d -> d.copy(services = d.services.filterNot { it.id == id }).tomb(listOf("service:$id")) }

    fun addReminder(title: String, due: LocalDate, note: String) =
        _data.update { d -> d.copy(reminders = (d.reminders + Reminder(id(), title, due, note, updatedAt = stamp())).sortedBy { it.due }) }

    fun removeReminder(id: Long) = _data.update { d -> d.copy(reminders = d.reminders.filterNot { it.id == id }).tomb(listOf("reminder:$id")) }

    fun setParking(parking: Parking?) = _data.update { it.copy(parking = parking) }

    /**
     * Neue Werte vom Adapter übernehmen. Kilometerstand nur, wenn er größer ist als der bisherige,
     * Tankinhalt aus dem Füllstand und der Tankgröße im Profil. Echte Werte ersetzen die Beispieldaten.
     */
    fun updateVehicle(status: VehicleStatus) {
        if (_data.value.isSample) clearSampleData()
        _data.update { d ->
            val km = status.odometerKm?.takeIf { it > (d.odometerKm ?: 0) }
            val pct = status.fuelLevelPct
            val liters = pct?.let { it * d.profile.tankCapacityL / 100 }
            val learn = Consumption.learn(d, status.odometerKm, liters)
            d.copy(
                vehicle = d.vehicle?.updatedWith(status) ?: status,
                odometerKm = km ?: d.odometerKm,
                settingsUpdatedAt = if (km != null) stamp() else d.settingsUpdatedAt,
                fuelLiters = liters ?: d.fuelLiters,
                fuelUpdated = if (pct != null) status.time else d.fuelUpdated,
                learnedAvg = learn.avg,
                fuelTrackKm = learn.trackKm,
                fuelTrackL = learn.trackL,
            )
        }
    }

    fun setTankerkoenigKey(key: String) = _data.update { it.copy(tankerkoenigKey = key.trim(), settingsUpdatedAt = stamp()) }

    /**
     * Speichert eine neue (id = 0) oder geänderte Rechnung.
     * [newFiles] werden abgelegt und hinten angehängt. Seiten, die in [invoice].files fehlen, werden gelöscht.
     */
    fun saveInvoice(invoice: Invoice, newFiles: List<PickedFile> = emptyList()): Invoice {
        val old = _data.value.invoices.find { it.id == invoice.id && invoice.id != 0L }
        val saved = invoice.copy(
            id = old?.id ?: id(),
            files = invoice.files + newFiles.map { attachments.save(it) },
            updatedAt = stamp(),
        )
        val gone = old?.files?.filterNot { f -> saved.files.any { it.file == f.file } }.orEmpty()
        gone.forEach { attachments.delete(it) }
        _data.update { d ->
            d.copy(invoices = (d.invoices.filterNot { it.id == saved.id } + saved).sortedWith(Invoices.order))
                .tomb(gone.map { "file:${it.file}" })
        }
        return saved
    }

    /** Löscht die Rechnung samt Dateien und löst Verknüpfungen bei Anbauteilen. */
    fun removeInvoice(id: Long) {
        val files = _data.value.invoices.find { it.id == id }?.files.orEmpty()
        files.forEach { attachments.delete(it) }
        val t = stamp()
        _data.update { d ->
            d.copy(
                invoices = d.invoices.filterNot { it.id == id },
                parts = d.parts.map { if (it.invoiceId == id) it.copy(invoiceId = null, updatedAt = t) else it },
            ).tomb(listOf("invoice:$id") + files.map { "file:${it.file}" })
        }
    }

    /** Wie [saveInvoice], für Anbauteile. */
    fun savePart(part: Part, newFiles: List<PickedFile> = emptyList()): Part {
        val old = _data.value.parts.find { it.id == part.id && part.id != 0L }
        val saved = part.copy(
            id = old?.id ?: id(),
            files = part.files + newFiles.map { attachments.save(it) },
            updatedAt = stamp(),
        )
        val gone = old?.files?.filterNot { f -> saved.files.any { it.file == f.file } }.orEmpty()
        gone.forEach { attachments.delete(it) }
        _data.update { d ->
            d.copy(parts = (d.parts.filterNot { it.id == saved.id } + saved).sortedWith(Parts.order))
                .tomb(gone.map { "file:${it.file}" })
        }
        return saved
    }

    /** Löscht das Anbauteil samt Dateien (die verknüpfte Rechnung bleibt). */
    fun removePart(id: Long) {
        val files = _data.value.parts.find { it.id == id }?.files.orEmpty()
        files.forEach { attachments.delete(it) }
        _data.update { d ->
            d.copy(parts = d.parts.filterNot { it.id == id }).tomb(listOf("part:$id") + files.map { "file:${it.file}" })
        }
    }

    /** Entfernt alle Beispielwerte, behält Einstellungen sowie eigene Rechnungen und Anbauteile. */
    fun clearSampleData() = _data.update {
        AppData(
            profile = it.profile, darkMode = it.darkMode, heroImage = it.heroImage, heroPhoto = it.heroPhoto, tankerkoenigKey = it.tankerkoenigKey, isSample = false,
            invoices = it.invoices, parts = it.parts, deleted = it.deleted, settingsUpdatedAt = it.settingsUpdatedAt,
            vehicle = it.vehicle,
        )
    }

    /**
     * Vor dem ersten Abgleich: alte, fortlaufende IDs (1, 2, 3 …) durch zufällige ersetzen,
     * damit sie nicht mit Einträgen eines anderen Geräts zusammenfallen.
     */
    fun rekeyLegacyIds() = _data.update { d ->
        fun fresh(old: Long) = if (old in 1 until LEGACY_ID_LIMIT) newId() else old
        val invoiceMap = d.invoices.associate { it.id to fresh(it.id) }
        d.copy(
            refuels = d.refuels.map { it.copy(id = fresh(it.id)) },
            services = d.services.map { it.copy(id = fresh(it.id)) },
            reminders = d.reminders.map { it.copy(id = fresh(it.id)) },
            invoices = d.invoices.map { it.copy(id = invoiceMap.getValue(it.id)) },
            parts = d.parts.map { p -> p.copy(id = fresh(p.id), invoiceId = p.invoiceId?.let { invoiceMap[it] ?: it }) },
        )
    }
}

/** IDs darunter stammen aus der Zeit vor dem Abgleich (fortlaufend vergeben). */
const val LEGACY_ID_LIMIT = 1_000_000_000L

/** Zufällige ID zwischen 10^9 und 2^53 (bleibt in JSON und JavaScript exakt). */
fun newId(): Long = kotlin.random.Random.nextLong(LEGACY_ID_LIMIT, 1L shl 53)
