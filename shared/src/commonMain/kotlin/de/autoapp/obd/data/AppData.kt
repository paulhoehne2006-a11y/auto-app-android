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
)

/** Erinnerung (HU, Reifen, Versicherung …). */
@Serializable
data class Reminder(
    val id: Long,
    val title: String,
    val due: LocalDate,
    val note: String = "",
)

@Serializable
data class Parking(
    val time: LocalDateTime,
    val lat: Double? = null,
    val lon: Double? = null,
    val note: String = "",
)

@Serializable
data class CarProfile(
    val name: String = "Mein Golf",
    val model: String = "Golf 7 · 2.0 TDI",
    val fuelType: String = "Diesel",
    val tankCapacityL: Double = 50.0,
)

@Serializable
data class AppData(
    val profile: CarProfile = CarProfile(),
    /** Von Hand eingetragen oder aus der letzten Tankung. */
    val odometerKm: Int? = null,
    /** Geschätzter Tankinhalt in Litern (von Hand oder nach Volltankung). */
    val fuelLiters: Double? = null,
    val fuelUpdated: LocalDateTime? = null,
    val refuels: List<Refuel> = emptyList(),
    val services: List<ServiceEntry> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val parking: Parking? = null,
    val darkMode: Boolean = true,
    /** true, solange die Beispieldaten nicht entfernt wurden. */
    val isSample: Boolean = false,
    val tankerkoenigKey: String = "",
    /** Eingescannte Rechnungen (Reiter „Rechnungen“). */
    val invoices: List<Invoice> = emptyList(),
    /** Anbauteile mit ABE / Gutachten (Reiter „ABE“). */
    val parts: List<Part> = emptyList(),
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

    private fun loadOrSample(): AppData = when (val r = storage?.load()) {
        null, LoadResult.Missing -> SampleData.create()
        is LoadResult.Ok -> r.data
        is LoadResult.Broken -> {
            _storageProblem.value = "Gespeicherte Daten waren nicht lesbar (${r.reason})." +
                (r.backupName?.let { " Die Datei wurde als $it aufgehoben." } ?: "") + " Es wurden Beispieldaten geladen."
            SampleData.create()
        }
    }

    private suspend fun save(d: AppData) {
        val s = storage ?: return
        try {
            withContext(Dispatchers.IO) { s.save(d) }
            if (_storageProblem.value?.startsWith("Speichern") == true) _storageProblem.value = null
        } catch (e: Exception) {
            _storageProblem.value = "Speichern fehlgeschlagen: ${e.message}"
        }
    }

    private var nextId = _data.value.let { d ->
        d.refuels.map { it.id } + d.services.map { it.id } + d.reminders.map { it.id } + d.invoices.map { it.id } + d.parts.map { it.id }
    }.maxOrNull()?.plus(1) ?: 1L

    private fun id() = nextId++

    fun setDarkMode(dark: Boolean) = _data.update { it.copy(darkMode = dark) }

    fun setOdometer(km: Int) = _data.update { it.copy(odometerKm = km) }

    fun setFuelLiters(liters: Double) =
        _data.update { it.copy(fuelLiters = liters.coerceIn(0.0, it.profile.tankCapacityL), fuelUpdated = now()) }

    fun setProfile(profile: CarProfile) = _data.update { it.copy(profile = profile) }

    fun addRefuel(date: LocalDate, odometerKm: Int, liters: Double, pricePerLiter: Double, fullTank: Boolean) =
        _data.update { d ->
            val r = Refuel(id(), date, odometerKm, liters, pricePerLiter, fullTank)
            d.copy(
                refuels = (d.refuels + r).sortedBy { it.odometerKm },
                odometerKm = maxOf(d.odometerKm ?: 0, odometerKm),
                fuelLiters = if (fullTank) d.profile.tankCapacityL else d.fuelLiters,
                fuelUpdated = if (fullTank) now() else d.fuelUpdated,
            )
        }

    fun removeRefuel(id: Long) = _data.update { d -> d.copy(refuels = d.refuels.filterNot { it.id == id }) }

    fun addService(title: String, date: LocalDate, odometerKm: Int?, cost: Double?, note: String) =
        _data.update { d -> d.copy(services = (d.services + ServiceEntry(id(), title, date, odometerKm, cost, note)).sortedByDescending { it.date }) }

    fun removeService(id: Long) = _data.update { d -> d.copy(services = d.services.filterNot { it.id == id }) }

    fun addReminder(title: String, due: LocalDate, note: String) =
        _data.update { d -> d.copy(reminders = (d.reminders + Reminder(id(), title, due, note)).sortedBy { it.due }) }

    fun removeReminder(id: Long) = _data.update { d -> d.copy(reminders = d.reminders.filterNot { it.id == id }) }

    fun setParking(parking: Parking?) = _data.update { it.copy(parking = parking) }

    fun setTankerkoenigKey(key: String) = _data.update { it.copy(tankerkoenigKey = key.trim()) }

    /**
     * Speichert eine neue (id = 0) oder geänderte Rechnung.
     * [newFiles] werden abgelegt und hinten angehängt. Seiten, die in [invoice].files fehlen, werden gelöscht.
     */
    fun saveInvoice(invoice: Invoice, newFiles: List<PickedFile> = emptyList()): Invoice {
        val old = _data.value.invoices.find { it.id == invoice.id && invoice.id != 0L }
        val saved = invoice.copy(
            id = old?.id ?: id(),
            files = invoice.files + newFiles.map { attachments.save(it) },
        )
        old?.files?.filterNot { f -> saved.files.any { it.file == f.file } }?.forEach { attachments.delete(it) }
        _data.update { d -> d.copy(invoices = (d.invoices.filterNot { it.id == saved.id } + saved).sortedWith(Invoices.order)) }
        return saved
    }

    /** Löscht die Rechnung samt Dateien und löst Verknüpfungen bei Anbauteilen. */
    fun removeInvoice(id: Long) {
        _data.value.invoices.find { it.id == id }?.files?.forEach { attachments.delete(it) }
        _data.update { d ->
            d.copy(
                invoices = d.invoices.filterNot { it.id == id },
                parts = d.parts.map { if (it.invoiceId == id) it.copy(invoiceId = null) else it },
            )
        }
    }

    /** Wie [saveInvoice], für Anbauteile. */
    fun savePart(part: Part, newFiles: List<PickedFile> = emptyList()): Part {
        val old = _data.value.parts.find { it.id == part.id && part.id != 0L }
        val saved = part.copy(
            id = old?.id ?: id(),
            files = part.files + newFiles.map { attachments.save(it) },
        )
        old?.files?.filterNot { f -> saved.files.any { it.file == f.file } }?.forEach { attachments.delete(it) }
        _data.update { d -> d.copy(parts = (d.parts.filterNot { it.id == saved.id } + saved).sortedWith(Parts.order)) }
        return saved
    }

    /** Löscht das Anbauteil samt Dateien (die verknüpfte Rechnung bleibt). */
    fun removePart(id: Long) {
        _data.value.parts.find { it.id == id }?.files?.forEach { attachments.delete(it) }
        _data.update { d -> d.copy(parts = d.parts.filterNot { it.id == id }) }
    }

    /** Entfernt alle Beispielwerte, behält Einstellungen sowie eigene Rechnungen und Anbauteile. */
    fun clearSampleData() = _data.update {
        AppData(
            profile = it.profile, darkMode = it.darkMode, tankerkoenigKey = it.tankerkoenigKey, isSample = false,
            invoices = it.invoices, parts = it.parts,
        )
    }
}
