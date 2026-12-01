package de.autoapp.obd.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.datetime.LocalDate
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StorageTest {
    private val fixedDate = LocalDate(2026, 11, 28)

    /** Eigenes Unterverzeichnis pro Test im System-Temp-Ordner. */
    private fun tempDir(): String {
        val dir = Path(SystemTemporaryDirectory, "autoapp-test-" + Random.nextLong().toString().removePrefix("-"))
        SystemFileSystem.createDirectories(dir)
        return dir.toString()
    }

    /** Löscht zuerst die erzeugten Dateien, dann das Verzeichnis. */
    private fun cleanup(dir: String, vararg names: String) {
        names.forEach { SystemFileSystem.delete(Path(dir, it), mustExist = false) }
        SystemFileSystem.delete(Path(dir), mustExist = false)
    }

    private fun writeText(dir: String, name: String, text: String) {
        SystemFileSystem.sink(Path(dir, name)).buffered().use { it.writeString(text) }
    }

    private fun exists(dir: String, name: String) = SystemFileSystem.exists(Path(dir, name))

    @Test
    fun jsonRoundtripBleibtGleich() {
        val original = SampleData.create(fixedDate)
        assertEquals(original, FileStorage.decode(FileStorage.encode(original)))
    }

    @Test
    fun speichernUndLadenLiefertGleicheDatenUndKeineTmpDatei() {
        val dir = tempDir()
        try {
            val storage = FileStorage(dir)
            val original = SampleData.create(fixedDate)
            storage.save(original)

            val result = storage.load()
            assertIs<LoadResult.Ok>(result)
            assertEquals(original, (result as LoadResult.Ok).data)
            assertFalse(exists(dir, "autoapp.json.tmp"), "Die .tmp-Datei darf nach dem Speichern nicht übrig bleiben")
        } finally {
            cleanup(dir, "autoapp.json", "autoapp.json.tmp")
        }
    }

    @Test
    fun ladenInLeeremVerzeichnisLiefertMissing() {
        val dir = tempDir()
        try {
            assertEquals(LoadResult.Missing, FileStorage(dir).load())
        } finally {
            cleanup(dir)
        }
    }

    @Test
    fun defekteDateiWirdBeiseitegelegtUndNummeriertGezaehlt() {
        val dir = tempDir()
        try {
            writeText(dir, "autoapp.json", "{kaputt")
            val first = FileStorage(dir).load()
            assertIs<LoadResult.Broken>(first)
            assertEquals("autoapp-defekt-1.json", (first as LoadResult.Broken).backupName)
            assertFalse(exists(dir, "autoapp.json"), "Die defekte Originaldatei muss verschwunden sein")
            assertTrue(exists(dir, "autoapp-defekt-1.json"), "Die Sicherung muss existieren")

            // Zweite defekte Datei bekommt eine neue Nummer und überschreibt die erste Sicherung nicht
            writeText(dir, "autoapp.json", "{kaputt")
            val second = FileStorage(dir).load()
            assertIs<LoadResult.Broken>(second)
            assertEquals("autoapp-defekt-2.json", (second as LoadResult.Broken).backupName)
            assertTrue(exists(dir, "autoapp-defekt-2.json"))
        } finally {
            cleanup(dir, "autoapp.json", "autoapp-defekt-1.json", "autoapp-defekt-2.json")
        }
    }

    @Test
    fun unbekannteJsonSchluesselWerdenIgnoriert() {
        val original = SampleData.create(fixedDate)
        val text = FileStorage.encode(original).replaceFirst("{", "{\n  \"neuesFeld\": 42,")
        assertTrue(text.contains("neuesFeld"), "Test-Vorbereitung: das Zusatzfeld muss im Text stehen")
        assertEquals(original, FileStorage.decode(text))
    }

    @Test
    fun neuereVersionWirdAbgelehnt() {
        val text = FileStorage.encode(SampleData.create(fixedDate)).replace("\"version\": 1", "\"version\": 99")
        assertTrue(text.contains("\"version\": 99"), "Test-Vorbereitung: die Version muss ersetzt worden sein")
        assertFailsWith<IllegalArgumentException> { FileStorage.decode(text) }

        val dir = tempDir()
        try {
            writeText(dir, "autoapp.json", text)
            assertIs<LoadResult.Broken>(FileStorage(dir).load())
        } finally {
            cleanup(dir, "autoapp.json", "autoapp-defekt-1.json")
        }
    }

    @Test
    fun appStoreLaedtGespeicherteDatenSynchronImKonstruktor() {
        val dir = tempDir()
        val scope = CoroutineScope(Job())
        try {
            val storage = FileStorage(dir)
            val saved = AppData(
                isSample = false,
                odometerKm = 1234,
                refuels = listOf(Refuel(1L, fixedDate, 1234, 40.0, 1.6, true)),
            )
            storage.save(saved)

            val store = AppStore(storage = storage, scope = scope)
            assertEquals(saved.copy(fuelScale = 1), store.data.value)
        } finally {
            scope.cancel()
            cleanup(dir, "autoapp.json", "autoapp.json.tmp")
        }
    }

    @Test
    fun appStoreOhneSpeicherNimmtInitialDaten() {
        val scope = CoroutineScope(Job())
        try {
            val initial = AppData(isSample = false, odometerKm = 555)
            val store = AppStore(storage = null, scope = scope, initial = initial)
            assertEquals(initial, store.data.value)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun verbrauchVollZuVoll() {
        val refuels = listOf(
            Refuel(1L, fixedDate, 1000, 40.0, 1.6, fullTank = true),
            Refuel(2L, fixedDate, 1300, 20.0, 1.6, fullTank = false),
            Refuel(3L, fixedDate, 1800, 25.0, 1.6, fullTank = true),
        )
        val segments = Consumption.segments(refuels)
        assertEquals(1, segments.size, "Es gibt genau eine Strecke zwischen zwei Volltankungen")
        assertEquals(800, segments[0].km)
        assertEquals(45.0, segments[0].liters)

        val average = Consumption.average(refuels)
        assertNotNull(average)
        assertTrue(abs(average - 5.625) < 1e-9, "Erwartet 5,625 l/100 km, war $average")
    }

    @Test
    fun deutscheZahlenformate() {
        assertEquals("1.234,5", 1234.5.de(1))
        assertEquals("1", 0.5.de(0)) // roundToLong rundet .5 bei positiven Zahlen aufwärts
        assertEquals("128.450", 128450.de())
        assertEquals("-3,25", (-3.25).de(2))
    }

    @Test
    fun deutscheDatumsformate() {
        assertEquals("05.01.2026", LocalDate(2026, 1, 5).de())
        assertEquals(LocalDate(2026, 11, 28), parseGermanDate("28.11.26"))
        assertNull(parseGermanDate("31.02.2026"), "Der 31. Februar existiert nicht")
    }

    @Test
    fun deutscheZahlenParsen() {
        assertEquals(1234.5, parseGermanNumber("1.234,5"))
        assertEquals(5.5, parseGermanNumber("5.5"))
        assertNull(parseGermanNumber("abc"))
    }
}
