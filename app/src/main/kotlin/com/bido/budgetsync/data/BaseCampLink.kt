package com.bido.budgetsync.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class LinkException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { UNREACHABLE, AUTH, NOT_FOUND, OTHER }
}

/**
 * Plain HTTP to BaseCamp on the home network. The app keeps all its data on the phone; this connection is only used to
 * fetch new builds of the app itself.
 */
class BaseCampClient(host: String, token: String, private val connectMs: Int = 4000) {
    /** Every route lives under /api/budget on the single BaseCamp server, which also serves the ToDo app. */
    private val base = "http://" + host.trim().removePrefix("http://").trimEnd('/') + "/api/budget"
    private val token = RequestSigner.normalize(token)

    /** Proves BaseCamp answers at this address (signed, with the right proof). Uses a route that always exists. */
    fun ping() { request("/state") }

    /** What build BaseCamp has published for the phone, as (versionCode, versionName). */
    fun fetchVersion(): Pair<Long, String> {
        val o = JSONObject(request("/app/version"))
        return o.getLong("versionCode") to o.optString("versionName", "")
    }

    /** Streams the published APK to [dest]. */
    fun downloadApk(dest: java.io.File) {
        val url = URL(base + "/app/apk")
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = connectMs
            conn.readTimeout = 30000
            val nonce = sign(conn, "GET", url)
            when (val code = conn.responseCode) {
                200 -> {
                    requireLaptop(conn, nonce)
                    dest.parentFile?.mkdirs(); conn.inputStream.use { input -> dest.outputStream().use { input.copyTo(it) } }
                }
                401 -> throw authError(conn.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
                404 -> throw LinkException(LinkException.Kind.OTHER, "No update published on BaseCamp yet")
                else -> throw LinkException(LinkException.Kind.OTHER, "BaseCamp answered $code")
            }
        } catch (e: IOException) {
            throw LinkException(LinkException.Kind.UNREACHABLE, "BaseCamp not reachable")
        } finally {
            conn.disconnect()
        }
    }

    /** Signs the request (the code itself is never sent) and returns the nonce the reply's proof must match. */
    private fun sign(conn: HttpURLConnection, method: String, url: URL): String {
        val nonce = RequestSigner.newNonce()
        RequestSigner.headers(token, method, url.file, null, nonce).forEach { (k, v) -> conn.setRequestProperty(k, v) }
        return nonce
    }

    /** A reply without the right proof came from some other device on that address, not from BaseCamp. */
    private fun requireLaptop(conn: HttpURLConnection, nonce: String) {
        if (!RequestSigner.provesCode(conn.getHeaderField(RequestSigner.PROOF), token, nonce)) {
            throw LinkException(LinkException.Kind.OTHER, "That address is not BaseCamp with this code")
        }
    }

    private fun authError(text: String) =
        if (text.contains("\"clock\"")) LinkException(LinkException.Kind.AUTH, "The phone's clock is off. Set it to automatic time, then try again.")
        else LinkException(LinkException.Kind.AUTH, "Wrong pairing token")

    private fun request(path: String): String {
        val url = URL(base + path)
        val conn = try {
            (url.openConnection() as HttpURLConnection)
        } catch (e: IOException) {
            throw LinkException(LinkException.Kind.UNREACHABLE, "Bad address")
        }
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = connectMs
            conn.readTimeout = 15000
            val nonce = sign(conn, "GET", url)
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code in 200..299) requireLaptop(conn, nonce)
            return when (code) {
                in 200..299 -> text
                401 -> throw authError(text)
                404 -> throw LinkException(LinkException.Kind.NOT_FOUND, "BaseCamp answered 404")
                else -> throw LinkException(LinkException.Kind.OTHER, "BaseCamp answered $code")
            }
        } catch (e: IOException) {
            throw LinkException(LinkException.Kind.UNREACHABLE, "BaseCamp not reachable")
        } finally {
            conn.disconnect()
        }
    }
}

/** Finds BaseCamp on the current network, for the update check. */
object BaseCampLink {
    private val mutex = Mutex()

    /** When BaseCamp last failed to answer. Background checks skip trying again for a while. */
    @Volatile private var unreachableAt = 0L
    private const val RETRY_AFTER_MS = 20_000L

    /**
     * Finds an address that answers: the one that worked last time, then whatever BaseCamp announces on this network, then a
     * sweep of the phone's own network, then the manual address from Settings. Only "no answer" moves on to the next
     * candidate; a real reply (wrong token) is reported as is.
     */
    private suspend fun connect(context: Context, prefs: Prefs): Pair<BaseCampClient, String>? {
        val tried = HashSet<String>()
        suspend fun attempt(address: String?): Pair<BaseCampClient, String>? {
            val a = address?.trim().orEmpty()
            if (a.isEmpty() || !tried.add(a)) return null
            return try {
                val client = BaseCampClient(a, prefs.token, connectMs = 2500)
                client.ping()
                client to a
            } catch (e: LinkException) {
                // 404 and odd errors mean some other device holds that address (a stale last host, say): try the next one.
                if (e.kind == LinkException.Kind.UNREACHABLE || e.kind == LinkException.Kind.NOT_FOUND || e.kind == LinkException.Kind.OTHER) null else throw e
            }
        }
        var found: Pair<BaseCampClient, String>? = null
        if (prefs.autoDiscover) {
            found = attempt(prefs.lastHost) ?: attempt(Discovery.find(context))
            if (found == null) {
                val port = prefs.host.substringAfterLast(':', "8765").toIntOrNull() ?: 8765
                for (candidate in Discovery.sweep(port)) {
                    found = attempt(candidate)
                    if (found != null) break
                }
            }
        }
        found = found ?: attempt(prefs.host)
        unreachableAt = if (found == null) System.currentTimeMillis() else 0L
        found?.let { prefs.lastHost = it.second }
        return found
    }

    /** A client for whichever BaseCamp address answers right now, or null. If a try just failed it returns null at once. */
    suspend fun connectedClient(context: Context, force: Boolean = false): BaseCampClient? {
        if (!force && System.currentTimeMillis() - unreachableAt < RETRY_AFTER_MS) return null
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val prefs = Prefs(context)
                if (prefs.token.isBlank()) null else try { connect(context, prefs)?.first } catch (_: LinkException) { null }
            }
        }
    }
}
