package de.autoapp.obd.data

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLParameter
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Preis an der nächsten Tankstelle (zum automatischen Tankeintrag). */
data class StationPrice(val name: String, val price: Double, val distKm: Double)

/** Eine Tankstelle in der Nähe. [price] null = Preis nicht bekannt. */
data class FuelStation(
    val name: String,
    val address: String,
    val lat: Double,
    val lon: Double,
    val distKm: Double,
    val price: Double? = null,
    val open: Boolean? = null,
)

/**
 * Tankstellen und Preise – ohne dass Nutzer etwas einrichten müssen:
 * - Preise von Tankerkönig (Markttransparenzstelle) mit einem Schlüssel, der beim Bauen in die App kommt
 *   (siehe supabase.properties.example); ein früher selbst eingetragener Schlüssel geht weiterhin.
 * - Klappt das nicht, die Tankstellen aus OpenStreetMap (ohne Schlüssel), dann eben ohne Preise.
 */
object FuelPrices {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable private data class Station(
        val name: String = "", val brand: String = "", val street: String = "", val houseNumber: String? = null,
        val place: String = "", val lat: Double = 0.0, val lng: Double = 0.0, val dist: Double = 99.0,
        val price: Double? = null, val isOpen: Boolean = true,
    )
    @Serializable private data class ListResponse(val ok: Boolean = false, val stations: List<Station> = emptyList())
    @Serializable private data class OsmResponse(val elements: List<OsmElement> = emptyList())
    @Serializable private data class OsmElement(
        val lat: Double? = null, val lon: Double? = null, val center: OsmCenter? = null, val tags: JsonObject? = null,
    )
    @Serializable private data class OsmCenter(val lat: Double, val lon: Double)

    /** Schlüssel: der eingebaute, sonst ein früher selbst eingetragener. */
    fun key(userKey: String = ""): String = de.autoapp.obd.sync.SyncConfig.TANKERKOENIG.ifBlank { userKey.trim() }

    /** Tankerkönig-Sorte zur Kraftstoffart im Profil. */
    fun type(fuelType: String): String = when {
        fuelType.contains("Diesel", true) -> "diesel"
        fuelType.contains("E10", true) -> "e10"
        else -> "e5"
    }

    /** Nächste Tankstelle mit Preis im Umkreis von [maxKm]; null, wenn keine passt. */
    fun parseNearest(body: String, maxKm: Double = 0.3): StationPrice? {
        val r = runCatching { json.decodeFromString(ListResponse.serializer(), body) }.getOrNull() ?: return null
        if (!r.ok) return null
        val s = r.stations.filter { it.price != null && it.price > 0 && it.dist <= maxKm }.minByOrNull { it.dist } ?: return null
        return StationPrice(s.brand.ifBlank { s.name }, s.price!!, s.dist)
    }

    /** Fragt nach der nächsten Tankstelle (bis 300 m) und ihrem aktuellen Preis. */
    suspend fun nearest(userKey: String, lat: Double, lon: Double, fuelType: String): StationPrice? {
        val apiKey = key(userKey)
        if (apiKey.isBlank()) return null
        return fetch(tankerkoenigUrl(apiKey, lat, lon, 1.0, fuelType))?.let { parseNearest(it) }
    }

    /** Tankstellen im Umkreis von [radiusKm], mit Preisen wenn möglich. Leere Liste = nichts gefunden. */
    suspend fun around(lat: Double, lon: Double, fuelType: String, userKey: String = "", radiusKm: Double = 5.0): List<FuelStation> {
        val apiKey = key(userKey)
        if (apiKey.isNotBlank()) {
            fetch(tankerkoenigUrl(apiKey, lat, lon, radiusKm, fuelType))?.let { parseList(it) }?.takeIf { it.isNotEmpty() }?.let { return it }
        }
        val q = "[out:json][timeout:15];nwr[\"amenity\"=\"fuel\"](around:${(radiusKm * 1000).toInt()},$lat,$lon);out center 60;"
        return fetch("https://overpass-api.de/api/interpreter?data=" + q.encodeURLParameter())?.let { parseOsm(it, lat, lon) } ?: emptyList()
    }

    fun parseList(body: String): List<FuelStation>? {
        val r = runCatching { json.decodeFromString(ListResponse.serializer(), body) }.getOrNull() ?: return null
        if (!r.ok) return null
        return r.stations.map { s ->
            FuelStation(
                name = s.brand.ifBlank { s.name }.trim().ifBlank { "Tankstelle" },
                address = listOf(listOfNotNull(s.street.trim().takeIf { it.isNotEmpty() }, s.houseNumber?.trim()).joinToString(" "), s.place.trim())
                    .filter { it.isNotEmpty() }.joinToString(", "),
                lat = s.lat, lon = s.lng, distKm = s.dist, price = s.price?.takeIf { it > 0 }, open = s.isOpen,
            )
        }
    }

    fun parseOsm(body: String, lat: Double, lon: Double): List<FuelStation>? {
        val r = runCatching { json.decodeFromString(OsmResponse.serializer(), body) }.getOrNull() ?: return null
        return r.elements.mapNotNull { e ->
            val la = e.lat ?: e.center?.lat ?: return@mapNotNull null
            val lo = e.lon ?: e.center?.lon ?: return@mapNotNull null
            fun tag(k: String) = e.tags?.get(k)?.jsonPrimitive?.content?.trim().orEmpty()
            val name = tag("brand").ifEmpty { tag("name") }.ifEmpty { tag("operator") }.ifEmpty { "Tankstelle" }
            val street = listOf(tag("addr:street"), tag("addr:housenumber")).filter { it.isNotEmpty() }.joinToString(" ")
            val address = listOf(street, tag("addr:city")).filter { it.isNotEmpty() }.joinToString(", ")
            FuelStation(name, address, la, lo, distanceKm(lat, lon, la, lo))
        }.sortedBy { it.distKm }
    }

    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        fun rad(d: Double) = d * kotlin.math.PI / 180
        val a = sin(rad(lat2 - lat1) / 2).pow(2) + cos(rad(lat1)) * cos(rad(lat2)) * sin(rad(lon2 - lon1) / 2).pow(2)
        return 2 * 6371.0 * asin(sqrt(a))
    }

    private fun tankerkoenigUrl(key: String, lat: Double, lon: Double, radiusKm: Double, fuelType: String) =
        "https://creativecommons.tankerkoenig.de/json/list.php?lat=$lat&lng=$lon&rad=$radiusKm&sort=dist&type=${type(fuelType)}&apikey=$key"

    private suspend fun fetch(url: String): String? {
        val client = HttpClient()
        return try {
            client.get(url) { header("User-Agent", "AutoApp/1.0 (OBD2-App)") }.bodyAsText()
        } catch (e: Throwable) {
            null
        } finally {
            client.close()
        }
    }
}
