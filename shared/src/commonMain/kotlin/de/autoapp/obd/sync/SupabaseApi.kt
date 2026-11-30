package de.autoapp.obd.sync

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.content.ByteArrayContent
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.time.Clock

/** Angemeldetes Konto. [expiresAt] in Sekunden seit 1970. */
@Serializable
data class Session(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
    val email: String,
    val expiresAt: Long,
)

/** Fehler mit deutscher Meldung für die Oberfläche. */
class SyncException(message: String) : Exception(message)

/**
 * Schmale Anbindung an Supabase über die REST-Schnittstellen (Auth, Datenbank, Speicher).
 * Tabelle „app_state“: eine Zeile pro Konto mit dem ganzen Stand als JSON.
 * Bucket „belege“: Scans und PDFs unter <user-id>/<dateiname>.
 * Einrichtung: docs/supabase-setup.sql
 */
class SupabaseApi(baseUrl: String, private val apiKey: String) {
    private val base = baseUrl.trimEnd('/')
    private val http = HttpClient { expectSuccess = false }
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        const val BUCKET = "belege"

        /** Aus supabase.properties beim Bauen erzeugt (siehe README). null = Sync nicht eingerichtet. */
        fun fromConfig(): SupabaseApi? =
            if (SyncConfig.URL.isBlank() || SyncConfig.KEY.isBlank()) null else SupabaseApi(SyncConfig.URL, SyncConfig.KEY)

        private fun nowSeconds() = Clock.System.now().epochSeconds
    }

    @Serializable
    private data class AuthUser(val id: String, val email: String? = null)

    @Serializable
    private data class AuthResponse(
        @SerialName("access_token") val accessToken: String? = null,
        @SerialName("refresh_token") val refreshToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long? = null,
        val user: AuthUser? = null,
    )

    // ---------- Konto ----------

    /** Neues Konto. null = Supabase hat eine Bestätigungs-E-Mail geschickt, danach [signIn]. */
    suspend fun signUp(email: String, password: String): Session? {
        val r = http.post("$base/auth/v1/signup") {
            header("apikey", apiKey)
            contentType(ContentType.Application.Json)
            setBody(credentials(email, password))
        }
        val body = r.bodyAsText()
        if (r.status.value !in 200..299) throw SyncException(authError(body, r.status.value))
        val a = json.decodeFromString(AuthResponse.serializer(), body)
        return if (a.accessToken != null) toSession(a, email) else null
    }

    suspend fun signIn(email: String, password: String): Session = token("password", credentials(email, password), email)

    suspend fun refresh(s: Session): Session =
        token("refresh_token", buildJsonObject { put("refresh_token", s.refreshToken) }.toString(), s.email)

    suspend fun signOut(s: Session) {
        runCatching { http.post("$base/auth/v1/logout") { authHeaders(s) } }
    }

    private suspend fun token(grant: String, body: String, email: String): Session {
        val r = http.post("$base/auth/v1/token?grant_type=$grant") {
            header("apikey", apiKey)
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        val text = r.bodyAsText()
        if (r.status.value !in 200..299) throw SyncException(authError(text, r.status.value))
        return toSession(json.decodeFromString(AuthResponse.serializer(), text), email)
    }

    private fun toSession(a: AuthResponse, email: String): Session = Session(
        accessToken = a.accessToken ?: throw SyncException("Anmeldung unvollständig."),
        refreshToken = a.refreshToken ?: throw SyncException("Anmeldung unvollständig."),
        userId = a.user?.id ?: throw SyncException("Anmeldung unvollständig."),
        email = a.user.email ?: email,
        expiresAt = nowSeconds() + (a.expiresIn ?: 3600),
    )

    private fun credentials(email: String, password: String) =
        buildJsonObject { put("email", email.trim()); put("password", password) }.toString()

    /** Supabase-Fehler in verständliche Sätze übersetzen. */
    private fun authError(body: String, status: Int): String {
        val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val code = o?.get("error_code")?.jsonPrimitive?.content ?: o?.get("error")?.jsonPrimitive?.content
        val msg = listOf("msg", "error_description", "message").firstNotNullOfOrNull { o?.get(it)?.jsonPrimitive?.content }
        return when {
            code == "invalid_credentials" || code == "invalid_grant" && msg?.contains("credentials", true) == true ->
                "E-Mail oder Passwort stimmt nicht."
            code == "email_not_confirmed" -> "Bitte bestätige zuerst den Link in der E-Mail von Supabase."
            code == "user_already_exists" || code == "email_exists" -> "Für diese E-Mail gibt es schon ein Konto – bitte anmelden."
            code == "weak_password" -> "Das Passwort ist zu schwach (mindestens 6 Zeichen)."
            code == "validation_failed" || code == "email_address_invalid" -> "Bitte eine gültige E-Mail-Adresse eingeben."
            code?.contains("rate_limit") == true || status == 429 -> "Zu viele Versuche. Bitte in ein paar Minuten nochmal."
            code == "refresh_token_not_found" || code == "session_not_found" -> "Bitte neu anmelden."
            else -> "Anmeldung fehlgeschlagen" + (msg?.let { ": $it" } ?: " ($status)")
        }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.authHeaders(s: Session) {
        header("apikey", apiKey)
        header("Authorization", "Bearer ${s.accessToken}")
    }

    private suspend fun check(r: HttpResponse, what: String): HttpResponse {
        if (r.status.value in 200..299) return r
        val body = r.bodyAsText()
        if (body.contains("42501") || body.contains("permission denied", ignoreCase = true)) {
            throw SyncException("$what: keine Berechtigung auf dem Server. Bitte docs/supabase-setup.sql (neueste Fassung) in Supabase ausführen.")
        }
        if (r.status.value == 401 || body.contains("JWT", ignoreCase = true)) throw SyncException("Anmeldung abgelaufen. Bitte neu anmelden.")
        val hint = if (r.status.value == 404 && what == "Stand") " Ist docs/supabase-setup.sql ausgeführt?" else ""
        throw SyncException("$what: Server antwortet mit ${r.status.value}.$hint")
    }

    // ---------- KI-Auslesen ----------

    /**
     * Schickt Seiten an die Supabase-Funktion „read-document“ (Claude) und gibt die gelesenen Felder als JSON zurück.
     * @param kind "part" (ABE, Gutachten …) oder "invoice"
     */
    @OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
    suspend fun readDocument(s: Session, kind: String, files: List<de.autoapp.obd.data.PickedFile>): String {
        val body = buildJsonObject {
            put("kind", kind)
            put("files", buildJsonArray {
                files.forEach { f ->
                    add(buildJsonObject {
                        put("mediaType", de.autoapp.obd.data.DocumentAi.mediaType(f))
                        put("data", kotlin.io.encoding.Base64.encode(f.bytes))
                    })
                }
            })
        }
        val r = http.post("$base/functions/v1/read-document") {
            authHeaders(s); contentType(ContentType.Application.Json); setBody(body.toString())
        }
        val text = r.bodyAsText()
        if (r.status.value in 200..299) return text
        val msg = runCatching { json.parseToJsonElement(text).jsonObject["error"]?.jsonPrimitive?.content }.getOrNull()
        throw SyncException(
            msg ?: when (r.status.value) {
                401 -> "Anmeldung abgelaufen. Bitte neu anmelden."
                404 -> "Die KI-Funktion ist auf dem Server noch nicht eingerichtet (docs/ki-auslesen.md)."
                else -> "KI-Auslesen fehlgeschlagen (${r.status.value})."
            },
        )
    }

    // ---------- Daten ----------

    /** Gespeicherter Stand des Kontos als JSON (Format wie autoapp.json) oder null. */
    suspend fun loadState(s: Session): String? {
        val r = check(http.get("$base/rest/v1/app_state?select=data&user_id=eq.${s.userId}") { authHeaders(s) }, "Stand")
        val rows = json.parseToJsonElement(r.bodyAsText()) as? JsonArray ?: return null
        return rows.firstOrNull()?.jsonObject?.get("data")?.toString()
    }

    suspend fun saveState(s: Session, savedFileJson: String) {
        val row = buildJsonObject {
            put("user_id", s.userId)
            put("data", json.parseToJsonElement(savedFileJson))
            put("updated_at", Clock.System.now().toString())
        }
        check(
            http.post("$base/rest/v1/app_state") {
                authHeaders(s)
                header("Prefer", "resolution=merge-duplicates,return=minimal")
                contentType(ContentType.Application.Json)
                setBody(row.toString())
            },
            "Stand",
        )
    }

    // ---------- Dateien ----------

    suspend fun listFiles(s: Session): Set<String> {
        val names = mutableSetOf<String>()
        var offset = 0
        while (true) {
            val body = buildJsonObject {
                put("prefix", s.userId); put("limit", 1000); put("offset", offset)
                put("sortBy", buildJsonObject { put("column", "name"); put("order", "asc") })
            }
            val r = check(
                http.post("$base/storage/v1/object/list/$BUCKET") {
                    authHeaders(s); contentType(ContentType.Application.Json); setBody(body.toString())
                },
                "Belege",
            )
            val items = json.parseToJsonElement(r.bodyAsText()) as? JsonArray ?: break
            items.mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.content }
                .filterNot { it.startsWith(".") }
                .forEach { names += it }
            if (items.size < 1000) break
            offset += 1000
        }
        return names
    }

    suspend fun upload(s: Session, fileName: String, bytes: ByteArray) {
        val type = if (fileName.endsWith(".pdf", true)) ContentType.Application.Pdf else ContentType.Image.JPEG
        check(
            http.post("$base/storage/v1/object/$BUCKET/${s.userId}/$fileName") {
                authHeaders(s); header("x-upsert", "true"); setBody(ByteArrayContent(bytes, type))
            },
            "Hochladen",
        )
    }

    suspend fun download(s: Session, fileName: String): ByteArray =
        check(http.get("$base/storage/v1/object/authenticated/$BUCKET/${s.userId}/$fileName") { authHeaders(s) }, "Herunterladen")
            .bodyAsBytes()

    suspend fun deleteFiles(s: Session, fileNames: Collection<String>) {
        if (fileNames.isEmpty()) return
        val body = buildJsonObject { put("prefixes", buildJsonArray { fileNames.forEach { add(kotlinx.serialization.json.JsonPrimitive("${s.userId}/$it")) } }) }
        check(
            http.delete("$base/storage/v1/object/$BUCKET") {
                authHeaders(s); contentType(ContentType.Application.Json); setBody(body.toString())
            },
            "Löschen",
        )
    }
}
