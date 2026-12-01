package de.autoapp.obd.sync

import de.autoapp.obd.data.AppStore
import de.autoapp.obd.data.Attachment
import de.autoapp.obd.data.FileStorage
import de.autoapp.obd.data.now
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.json.Json
import kotlin.time.Clock

/** Was die Einstellungen zum Konto anzeigen. */
data class SyncUiState(
    /** false = supabase.properties fehlte beim Bauen. */
    val configured: Boolean,
    /** null = abgemeldet. */
    val email: String? = null,
    /** Benutzername, leer = keiner. */
    val name: String = "",
    /** Passwort-vergessen: Code wurde an diese Adresse geschickt. */
    val resetSentTo: String? = null,
    val busy: Boolean = false,
    val lastSync: LocalDateTime? = null,
    /** Hinweis, z. B. „E-Mail bestätigen“. */
    val info: String? = null,
    val error: String? = null,
)

/**
 * Konto (E-Mail + Passwort) und Abgleich aller Daten zwischen den Geräten.
 * Ablauf: Server-Stand holen → mit diesem Gerät zusammenführen → Dateien hoch/runter → Stand hochladen.
 * Läuft beim Start, nach Änderungen (8 s Ruhe) und auf Knopfdruck.
 * Die Anmeldung liegt in konto.json im Datenordner (nicht im Abgleich).
 */
@OptIn(FlowPreview::class)
class SyncManager(
    private val store: AppStore,
    private val api: SupabaseApi?,
    accountDir: String?,
    private val scope: CoroutineScope,
) {
    private val sessionFile = accountDir?.let { Path(it, "konto.json") }
    private val json = Json { ignoreUnknownKeys = true }
    private var session: Session? = loadSession()
    private val mutex = Mutex()
    private var lastSynced: String? = null

    private val _state = MutableStateFlow(SyncUiState(configured = api != null, email = session?.email, name = session?.name ?: ""))
    val state: StateFlow<SyncUiState> = _state.asStateFlow()

    init {
        if (api != null) {
            scope.launch { if (session != null) syncNow() }
            scope.launch {
                store.data.drop(1).debounce(8_000).collect {
                    if (session != null && FileStorage.encode(it) != lastSynced) syncNow()
                }
            }
        }
    }

    suspend fun signIn(email: String, password: String) = authenticate { it.signIn(email, password) }

    suspend fun signUp(email: String, password: String) = authenticate { a ->
        a.signUp(email, password) ?: run {
            _state.update { it.copy(info = "Fast geschafft: Bestätige den Link in der E-Mail von Supabase und melde dich dann hier an.") }
            null
        }
    }

    private suspend fun authenticate(action: suspend (SupabaseApi) -> Session?) {
        val a = api ?: return
        _state.update { it.copy(busy = true, error = null, info = null) }
        try {
            val s = action(a)
            if (s != null) {
                setSession(s)
                // Alte, fortlaufende IDs einmalig ersetzen, damit sie nicht mit anderen Geräten kollidieren
                store.rekeyLegacyIds()
                _state.update { it.copy(email = s.email, name = s.name, busy = false, resetSentTo = null) }
                syncNow()
            } else {
                _state.update { it.copy(busy = false) }
            }
        } catch (e: SyncException) {
            _state.update { it.copy(busy = false, error = e.message) }
        } catch (e: Exception) {
            _state.update { it.copy(busy = false, error = "Keine Verbindung zum Server.") }
        }
    }

    /** Kontoaktion mit „bitte warten“, Fehlermeldung und Erfolgsmeldung. true = geklappt. */
    private suspend fun account(done: String?, action: suspend (SupabaseApi) -> Unit): Boolean {
        val a = api ?: return false
        _state.update { it.copy(busy = true, error = null, info = null) }
        return try {
            action(a)
            _state.update { it.copy(busy = false, info = done) }
            true
        } catch (e: SyncException) {
            _state.update { it.copy(busy = false, error = e.message) }
            false
        } catch (e: Exception) {
            _state.update { it.copy(busy = false, error = "Keine Verbindung zum Server.") }
            false
        }
    }

    /** Gültige Anmeldung (bei Bedarf erneuert). */
    private suspend fun fresh(a: SupabaseApi): Session {
        var s = session ?: throw SyncException("Bitte neu anmelden.")
        if (s.expiresAt - 60 < Clock.System.now().epochSeconds) s = a.refresh(s).also { setSession(it) }
        return s
    }

    /** Benutzernamen ändern. */
    suspend fun setName(name: String) = account("Name gespeichert.") { a ->
        val s = fresh(a)
        val saved = a.setName(s, name)
        setSession(s.copy(name = saved))
        _state.update { it.copy(name = saved) }
    }

    /** Passwort ändern (angemeldet). */
    suspend fun changePassword(password: String) = account("Passwort geändert.") { a -> a.setPassword(fresh(a), password) }

    /** Passwort vergessen, Schritt 1: Code per E-Mail anfordern. */
    suspend fun sendPasswordReset(email: String) = account(null) { a ->
        a.sendPasswordReset(email)
        _state.update { it.copy(resetSentTo = email.trim()) }
    }

    /** Passwort vergessen, Schritt 2: Code + neues Passwort → angemeldet. */
    suspend fun resetPassword(code: String, password: String) {
        val email = _state.value.resetSentTo ?: return
        authenticate { a ->
            val s = a.verifyPasswordReset(email, code)
            a.setPassword(s, password)
            s
        }
        if (_state.value.email != null) _state.update { it.copy(info = "Neues Passwort gespeichert – du bist angemeldet.") }
    }

    fun cancelPasswordReset() = _state.update { it.copy(resetSentTo = null, error = null, info = null) }

    /** Konto mit allen Daten auf dem Server dauerhaft löschen. Die Daten auf diesem Gerät bleiben. */
    suspend fun deleteAccount(): Boolean = mutex.withLock {
        account(null) { a -> a.deleteAccount(fresh(a)) }.also { ok ->
            if (ok) {
                setSession(null)
                lastSynced = null
                _state.update { SyncUiState(configured = true, info = "Konto gelöscht. Die Daten auf diesem Gerät sind noch da.") }
            }
        }
    }

    /** Abmelden. Die Daten bleiben auf diesem Gerät. */
    fun signOut() {
        val s = session
        setSession(null)
        lastSynced = null
        _state.update { SyncUiState(configured = api != null) }
        if (s != null && api != null) scope.launch { api.signOut(s) }
    }

    /** Gleicht jetzt ab. true = erfolgreich. */
    suspend fun syncNow(): Boolean = mutex.withLock {
        val a = api ?: return false
        var s = session ?: return false
        _state.update { it.copy(busy = true, error = null) }
        try {
            if (s.expiresAt - 60 < Clock.System.now().epochSeconds) {
                s = a.refresh(s)
                setSession(s)
            }
            // Beispieldaten nie hochladen
            if (store.data.value.isSample) store.clearSampleData()

            // 1) Server-Stand holen und zusammenführen
            val remote = a.loadState(s)?.let { FileStorage.decode(it) }
            if (remote != null) store.applySync { SyncMerge.merge(it, remote) }
            val merged = store.data.value

            // 2) Dateien abgleichen
            val remoteFiles = a.listFiles(s)
            val wanted = SyncMerge.referencedFiles(merged)
            for (name in wanted) {
                val att = Attachment(name)
                val here = withContext(Dispatchers.IO) { store.attachments.exists(att) }
                when {
                    here && name !in remoteFiles ->
                        withContext(Dispatchers.IO) { store.attachments.read(att) }?.let { a.upload(s, name, it) }
                    !here && name in remoteFiles -> {
                        val bytes = a.download(s, name)
                        withContext(Dispatchers.IO) { store.attachments.saveAs(name, bytes) }
                    }
                }
            }
            a.deleteFiles(s, SyncMerge.deletedFiles(merged).filter { it in remoteFiles && it !in wanted })

            // 3) Zusammengeführten Stand hochladen
            val out = FileStorage.encode(store.data.value)
            a.saveState(s, out)
            lastSynced = out
            _state.update { it.copy(busy = false, lastSync = now(), error = null) }
            return true
        } catch (e: SyncException) {
            if (e.message?.contains("neu anmelden") == true) setSession(null).also { _state.update { it.copy(email = null) } }
            _state.update { it.copy(busy = false, error = e.message) }
        } catch (e: Exception) {
            _state.update { it.copy(busy = false, error = "Abgleich fehlgeschlagen: keine Verbindung zum Server.") }
        }
        return false
    }

    // ---------- Anmeldung auf dem Gerät merken ----------

    private fun loadSession(): Session? = runCatching {
        val f = sessionFile ?: return null
        if (!SystemFileSystem.exists(f)) return null
        json.decodeFromString(Session.serializer(), SystemFileSystem.source(f).buffered().use { it.readString() })
    }.getOrNull()

    private fun setSession(s: Session?) {
        session = s
        val f = sessionFile ?: return
        runCatching {
            if (s == null) {
                SystemFileSystem.delete(f, mustExist = false)
            } else {
                f.parent?.let { SystemFileSystem.createDirectories(it) }
                SystemFileSystem.sink(f).buffered().use { it.writeString(json.encodeToString(Session.serializer(), s)) }
            }
        }
    }
}
