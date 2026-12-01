package de.autoapp.obd.sync

import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.put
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
    /** Benutzername (user_metadata.display_name), leer = keiner. */
    val name: String = "",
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
    private data class AuthUser(
        val id: String,
        val email: String? = null,
        @SerialName("user_metadata") val meta: JsonObject? = null,
    ) {
        val name: String get() = meta?.get("display_name")?.jsonPrimitive?.content ?: ""
    }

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

    /** Benutzernamen ändern (wird im Konto gespeichert, auf allen Geräten gleich). Liefert den gespeicherten Namen. */
    suspend fun setName(s: Session, name: String): String =
        updateUser(s, buildJsonObject { put("data", buildJsonObject { put("display_name", name.trim()) }) }).name

    /** Neues Passwort für das angemeldete Konto. */
    suspend fun setPassword(s: Session, password: String) {
        updateUser(s, buildJsonObject { put("password", password) })
    }

    private suspend fun updateUser(s: Session, body: JsonObject): AuthUser {
        val r = http.put("$base/auth/v1/user") {
            authHeaders(s); contentType(ContentType.Application.Json); setBody(body.toString())
        }
        val text = r.bodyAsText()
        if (r.status.value !in 200..299) throw SyncException(authError(text, r.status.value))
        return json.decodeFromString(AuthUser.serializer(), text)
    }

    /** Passwort vergessen: Supabase schickt eine E-Mail mit Code (Vorlage siehe README). */
    suspend fun sendPasswordReset(email: String) {
        val r = http.post("$base/auth/v1/recover") {
            header("apikey", apiKey)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("email", email.trim()) }.toString())
        }
        if (r.status.value !in 200..299) throw SyncException(authError(r.bodyAsText(), r.status.value))
    }

    /** Code aus der E-Mail prüfen – meldet an, danach [setPassword]. */
    suspend fun verifyPasswordReset(email: String, code: String): Session {
        val r = http.post("$base/auth/v1/verify") {
            header("apikey", apiKey)
            contentType(ContentType.Application.Json)
            setBody(buildJsonObject { put("type", "recovery"); put("email", email.trim()); put("token", code.trim()) }.toString())
        }
        val text = r.bodyAsText()
        if (r.status.value !in 200..299) throw SyncException(authError(text, r.status.value))
        return toSession(json.decodeFromString(AuthResponse.serializer(), text), email)
    }

    /**
     * Konto dauerhaft löschen: erst alle Belege im Speicher, dann per Datenbankfunktion Stand und Konto
     * (docs/supabase-setup.sql, Abschnitt 3).
     */
    suspend fun deleteAccount(s: Session) {
        deleteFiles(s, listFiles(s))
        val r = http.post("$base/rest/v1/rpc/delete_own_account") {
            authHeaders(s); contentType(ContentType.Application.Json); setBody("{}")
        }
        if (r.status.value == 404 || r.bodyAsText().contains("PGRST202")) {
            throw SyncException("Löschen ist auf dem Server noch nicht eingerichtet. Bitte docs/supabase-setup.sql (neueste Fassung) in Supabase ausführen.")
        }
        check(r, "Konto löschen")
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
        name = a.user.name,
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
            code == "otp_expired" || code == "otp_disabled" || msg?.contains("expired", true) == true && msg.contains("token", true) ->
                "Der Code ist falsch oder abgelaufen. Bitte einen neuen anfordern."
            code == "same_password" -> "Das neue Passwort muss sich vom alten unterscheiden."
            code == "reauthentication_needed" -> "Bitte ab- und wieder anmelden, dann das Passwort ändern."
            code == "weak_password" -> "Das Passwort ist zu schwach (mindestens 6 Zeichen)."
            code == "validation_failed" || code == "email_address_invalid" -> "Bitte eine gültige E-Mail-Adresse eingeben."
            code?.contains("rate_limit") == true || status == 429 -> "Zu viele Versuche. Bitte in ein paar Minuten nochmal."
            code == "refresh_token_not_found" || code == "session_not_found" -> "Bitte neu anmelden."
            else -> "Das hat nicht geklappt" + (msg?.let { ": $it" } ?: " ($status)")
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
