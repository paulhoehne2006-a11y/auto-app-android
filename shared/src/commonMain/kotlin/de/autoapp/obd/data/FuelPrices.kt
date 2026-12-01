package de.autoapp.obd.data

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Preis an der nächsten Tankstelle (Tankerkönig, Daten der Markttransparenzstelle). */
data class StationPrice(val name: String, val price: Double, val distKm: Double)

object FuelPrices {
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable private data class Station(val name: String = "", val brand: String = "", val dist: Double = 99.0, val price: Double? = null, val isOpen: Boolean = true)
    @Serializable private data class ListResponse(val ok: Boolean = false, val stations: List<Station> = emptyList())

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

    /** Fragt Tankerkönig nach der nächsten Tankstelle (bis 300 m) und ihrem aktuellen Preis. */
    suspend fun nearest(apiKey: String, lat: Double, lon: Double, fuelType: String): StationPrice? {
        if (apiKey.isBlank()) return null
        val client = HttpClient()
        return try {
            val body = client.get(
                "https://creativecommons.tankerkoenig.de/json/list.php?lat=$lat&lng=$lon&rad=1&sort=dist&type=${type(fuelType)}&apikey=$apiKey"
            ).bodyAsText()
            parseNearest(body)
        } catch (e: Throwable) {
            null
        } finally {
            client.close()
        }
    }
}
