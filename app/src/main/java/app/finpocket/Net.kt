package app.finpocket

import android.os.Build
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

object Net {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val pingClient = client.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).build()

    fun authHeader(token: String?): String {
        val dev = Build.MODEL.replace("\"", "")
        val base = "MediaBrowser Client=\"JellyDrax Mobile\", Device=\"$dev\", DeviceId=\"${Prefs.deviceId}\", Version=\"${BuildConfig.VERSION_NAME}\""
        return if (token.isNullOrBlank()) base else "$base, Token=\"$token\""
    }

    /** Returns the server name if a Jellyfin server answers at [baseUrl], otherwise null. */
    fun ping(baseUrl: String): String? = probe(baseUrl).first

    /** Returns (serverName, null) on success or (null, human readable reason) on failure. */
    fun probe(baseUrl: String): Pair<String?, String?> = try {
        pingClient.newCall(Request.Builder().url("$baseUrl/System/Info/Public").build()).execute().use { r ->
            if (!r.isSuccessful) {
                null to when (r.code) {
                    401, 403 -> "HTTP ${r.code}: Zugriff verweigert (Jellyfin-Netzwerkeinstellungen oder Reverse-Proxy blockieren das Handy)"
                    404 -> "HTTP 404: Unter dieser Adresse läuft kein Jellyfin (Pfad/Port prüfen)"
                    else -> "HTTP ${r.code}"
                }
            } else {
                val body = r.body!!.string()
                val o = runCatching { pascal(JSONObject(body)) }.getOrNull()
                if (o != null && (o.has("Id") || o.has("ServerName"))) o.optString("ServerName", "Jellyfin") to null
                else null to "Antwort kommt nicht von einem Jellyfin-Server"
            }
        }
    } catch (e: Exception) {
        null to describe(e)
    }

    fun describe(e: Throwable): String {
        val chain = generateSequence(e) { it.cause }.take(6).toList()
        val m = chain.joinToString(" | ") { it.message.orEmpty() }
        val root = chain.last()
        return when {
            chain.any { it is java.net.SocketTimeoutException } -> "Zeitüberschreitung – keine Antwort (falsches Netz, Firewall, Port – oder Android blockiert der App den Zugriff aufs Heimnetz)"
            m.contains("ECONNREFUSED") || m.contains("Connection refused", true) -> "Verbindung abgelehnt – Port falsch oder Jellyfin läuft nicht"
            m.contains("ENETUNREACH") || m.contains("Network is unreachable", true) -> "Netz nicht erreichbar (WLAN aus / mobile Daten / VPN?)"
            m.contains("EHOSTUNREACH") || m.contains("No route to host", true) -> "Gerät nicht erreichbar (anderes Netzwerk / VPN / Gast-WLAN?)"
            m.contains("EPERM") || m.contains("Operation not permitted", true) -> "Vom System blockiert (Datenschutz-/Netzwerkeinstellung für die App, z. B. Samsung Auto Blocker oder Firewall-App)"
            e is java.net.SocketTimeoutException -> "Zeitüberschreitung – keine Antwort (falsches Netz, Firewall oder Port)"
            e is java.net.NoRouteToHostException -> "Gerät nicht erreichbar (anderes Netzwerk / VPN / Gast-WLAN?)"
            e is java.net.ConnectException && m.contains("ECONNREFUSED") -> "Verbindung abgelehnt – Port falsch oder Jellyfin läuft nicht"
            e is java.net.ConnectException && (m.contains("ENETUNREACH") || m.contains("EHOSTUNREACH")) -> "Netz nicht erreichbar (WLAN aus / mobile Daten / VPN?)"
            e is java.net.ConnectException -> "Verbindung fehlgeschlagen: ${root.javaClass.simpleName} ${root.message.orEmpty().take(120)}"
            e is java.net.UnknownHostException -> "Adresse unbekannt (Tippfehler oder DNS)"
            e is java.net.UnknownServiceException && m.contains("CLEARTEXT", true) -> "Unverschlüsseltes HTTP wird blockiert"
            e is javax.net.ssl.SSLException || e is java.security.cert.CertificateException -> "HTTPS-/Zertifikatsfehler: ${m.take(120)}"
            e is SecurityException -> "Keine Netzwerk-Berechtigung: $m"
            else -> "${e.javaClass.simpleName}: ${m.take(120)}"
        }
    }

    /**
     * Jellyfin 10.x answers in PascalCase, some newer endpoints in camelCase.
     * Normalise every key to PascalCase so the rest of the app can rely on one spelling.
     */
    fun pascal(o: JSONObject): JSONObject {
        val out = JSONObject()
        for (k in o.keys()) out.put(k.replaceFirstChar { it.uppercaseChar() }, norm(o.get(k)))
        return out
    }

    private fun norm(v: Any?): Any? = when (v) {
        is JSONObject -> pascal(v)
        is JSONArray -> JSONArray().also { a -> for (i in 0 until v.length()) a.put(norm(v.get(i))) }
        else -> v
    }

    private fun req(s: Session, path: String) = Request.Builder()
        .url(s.serverUrl + path)
        .header("Authorization", authHeader(s.token))
        .header("X-Emby-Token", s.token)

    fun getJson(s: Session, path: String): JSONObject? = try {
        client.newCall(req(s, path).build()).execute().use { r ->
            if (r.isSuccessful) pascal(JSONObject(r.body!!.string())) else null
        }
    } catch (e: Exception) {
        null
    }

    /** Returns the HTTP status code, or -1 on network failure. */
    fun postJson(s: Session, path: String, body: JSONObject?): Int = try {
        val b = (body?.toString() ?: "").toRequestBody("application/json".toMediaType())
        client.newCall(req(s, path).post(b).build()).execute().use { it.code }
    } catch (e: Exception) {
        -1
    }

    fun downloadTo(s: Session, path: String, target: File): Boolean = try {
        client.newCall(req(s, path).build()).execute().use { r ->
            if (!r.isSuccessful) return false
            target.parentFile?.mkdirs()
            val tmp = File(target.path + ".part")
            tmp.outputStream().use { out -> r.body!!.byteStream().copyTo(out) }
            tmp.renameTo(target)
        }
    } catch (e: Exception) {
        false
    }
}
