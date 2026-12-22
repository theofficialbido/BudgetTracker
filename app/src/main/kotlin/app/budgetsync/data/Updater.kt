package app.budgetsync.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import app.budgetsync.BuildConfig
import app.budgetsync.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Where updates come from: the project's GitHub releases (the default) or BaseCamp on the local network. */
enum class UpdateSource { GITHUB, BASECAMP }

/**
 * A newer build. [versionCode] is only known for BaseCamp builds (0 for GitHub releases, which are compared by version name).
 * [apkUrl] and [size] are empty for BaseCamp, which serves its one APK from a fixed route.
 */
data class UpdateInfo(
    val versionCode: Long,
    val versionName: String,
    val source: UpdateSource = UpdateSource.BASECAMP,
    val notes: String = "",
    val apkUrl: String = "",
    val size: Long = 0L,
    val pageUrl: String = "",
) {
    fun toJson(): String = JSONObject()
        .put("code", versionCode).put("name", versionName).put("source", source.name).put("notes", notes)
        .put("apk", apkUrl).put("size", size).put("page", pageUrl).toString()

    companion object {
        fun fromJson(json: String): UpdateInfo? = runCatching {
            val o = JSONObject(json)
            UpdateInfo(
                o.optLong("code"), o.getString("name"),
                runCatching { UpdateSource.valueOf(o.optString("source")) }.getOrDefault(UpdateSource.GITHUB),
                o.optString("notes"), o.optString("apk"), o.optLong("size"), o.optString("page"),
            )
        }.getOrNull()
    }
}

sealed interface UpdateCheck {
    data class Available(val info: UpdateInfo) : UpdateCheck
    data class UpToDate(val installed: String) : UpdateCheck
    data class Failed(val message: String) : UpdateCheck
}

/**
 * Updates the app, from GitHub releases by default or from BaseCamp. The new APK must have the same package name and signing
 * key as the installed app (checked after the download, before Android is asked to install it) and a higher version, so
 * Android installs it over the current app and keeps everything: settings, pairing token, queued entries, categories.
 * What GitHub sends and receives: a GET of the latest release of [BuildConfig.UPDATE_REPO], with no personal data.
 */
object Updater {
    private const val FILE = "updates/app.apk"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val MAX_REDIRECTS = 5

    fun installedVersion(context: Context): Pair<Long, String> = SelfUpdater.installed(context)

    /** Checks the source chosen in Settings and remembers the answer (and when it was asked). [force] as in [checkBaseCamp]. */
    suspend fun check(context: Context, force: Boolean = false): UpdateCheck {
        val prefs = Prefs(context)
        val result = when (prefs.updateSource) {
            UpdateSource.GITHUB -> checkGitHub(context)
            UpdateSource.BASECAMP -> checkBaseCamp(context, force)
        }
        when (result) {
            is UpdateCheck.Available -> { prefs.updateCheckedMs = System.currentTimeMillis(); prefs.updateFound = result.info.toJson() }
            is UpdateCheck.UpToDate -> { prefs.updateCheckedMs = System.currentTimeMillis(); prefs.updateFound = "" }
            is UpdateCheck.Failed -> Unit
        }
        return result
    }

    /** The newer build found earlier, if the installed app is still older than it. */
    fun remembered(context: Context): UpdateCheck.Available? {
        val info = UpdateInfo.fromJson(Prefs(context).updateFound) ?: return null
        val (code, name) = installedVersion(context)
        val newer = if (info.source == UpdateSource.GITHUB) GitHubReleases.isNewer(info.versionName, name) else info.versionCode > code
        return if (newer) UpdateCheck.Available(info) else null
    }

    /** Whether an automatic check is due: switched on and none made in the last 24 hours. */
    fun due(prefs: Prefs, now: Long = System.currentTimeMillis()) = prefs.updateAuto && now - prefs.updateCheckedMs >= DAY_MS

    /**
     * The background check: does nothing unless due (or [force]), fails silently, and tells the user once per version when
     * a newer one is found (unless that version was skipped).
     */
    suspend fun autoCheck(context: Context, force: Boolean = false): UpdateCheck? {
        val prefs = Prefs(context)
        if (!force && !due(prefs)) return null
        val result = runCatching { check(context) }.getOrNull()
        if (result is UpdateCheck.Available) announce(context, prefs, result.info)
        return result
    }

    private fun announce(context: Context, prefs: Prefs, info: UpdateInfo) {
        if (info.versionName == prefs.updateSkipped || info.versionName == prefs.updateNotified) return
        prefs.updateNotified = info.versionName
        SelfUpdater.announce(
            context, "BudgetSync ${info.versionName} is available", "Tap to see what is new and update. Your data is kept.",
            PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            ),
        )
    }

    // ---- GitHub -------------------------------------------------------------------------------------------------

    private suspend fun checkGitHub(context: Context): UpdateCheck = withContext(Dispatchers.IO) {
        val installedName = installedVersion(context).second
        try {
            val conn = URL(GitHubReleases.latestUrl(BuildConfig.UPDATE_REPO)).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("User-Agent", "BudgetSync/${BuildConfig.VERSION_NAME}")
                when (val code = conn.responseCode) {
                    200 -> {
                        val release = GitHubReleases.parse(conn.inputStream.bufferedReader().use { it.readText() })
                            ?: return@withContext UpdateCheck.Failed("No release published yet")
                        if (!GitHubReleases.isNewer(release.version, installedName)) {
                            UpdateCheck.UpToDate(installedName.substringBefore('-'))
                        } else if (release.apkUrl == null) {
                            UpdateCheck.Failed("Version ${release.version} has no APK attached yet")
                        } else {
                            UpdateCheck.Available(
                                UpdateInfo(0L, release.version, UpdateSource.GITHUB, release.notes, release.apkUrl, release.apkSize, release.pageUrl),
                            )
                        }
                    }
                    404 -> UpdateCheck.Failed("No release published yet")
                    403, 429 -> UpdateCheck.Failed("GitHub is limiting requests right now. Try again later.")
                    else -> UpdateCheck.Failed("GitHub answered $code")
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: IOException) {
            UpdateCheck.Failed("Can't reach GitHub. Check your connection.")
        } catch (e: Exception) {
            UpdateCheck.Failed("Update check failed")
        }
    }

    // ---- BaseCamp (optional, on the local network) ----------------------------------------------------------------

    /** [force] (the user asked) tries BaseCamp even if it failed to answer a moment ago. */
    suspend fun checkBaseCamp(context: Context, force: Boolean = false): UpdateCheck {
        val (installedCode, installedName) = installedVersion(context)
        return try {
            val client = BaseCampLink.connectedClient(context, force) ?: return UpdateCheck.Failed("BaseCamp not reachable on this network")
            val (code, name) = withContext(Dispatchers.IO) { client.fetchVersion() }
            if (code > installedCode) UpdateCheck.Available(UpdateInfo(code, name, UpdateSource.BASECAMP))
            else UpdateCheck.UpToDate("$installedName (build $installedCode)")
        } catch (e: LinkException) {
            UpdateCheck.Failed(if (e.message?.contains("404") == true) "No update published on BaseCamp yet" else e.message ?: "Update check failed")
        } catch (e: Exception) {
            UpdateCheck.Failed("Update check failed")
        }
    }

    // ---- installing ---------------------------------------------------------------------------------------------

    /** Whether Android lets this app start an install. If not, the user must allow it once in system settings. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /**
     * Downloads [info]'s APK, checks its size, package name and signing certificate against the installed app, and hands it
     * to Android's installer. [onProgress] gets 0..1 while downloading (or null when the size is unknown). Returns an error
     * message, or null on success.
     */
    suspend fun downloadAndInstall(context: Context, info: UpdateInfo, onProgress: (Float?) -> Unit = {}): String? {
        val file = File(context.cacheDir, FILE)
        try {
            withContext(Dispatchers.IO) {
                file.delete()
                if (info.source == UpdateSource.GITHUB) download(info.apkUrl, file, info.size, onProgress)
                else {
                    onProgress(null)
                    val client = BaseCampLink.connectedClient(context) ?: throw IOException("BaseCamp not reachable on this network")
                    client.downloadApk(file)
                }
            }
        } catch (e: LinkException) {
            return e.message ?: "Download failed"
        } catch (e: Exception) {
            file.delete()
            return "Download failed" + (e.message?.let { ": $it" } ?: "")
        }
        verify(context, file)?.let { file.delete(); return it }
        return try {
            withContext(Dispatchers.IO) { SelfUpdater.install(context, file) }
            null
        } catch (e: Exception) {
            "Install failed: " + (e.message ?: e.javaClass.simpleName)
        }
    }

    /** Streams [url] to [dest], following redirects (GitHub serves release files from another host). Throws on any problem. */
    private fun download(url: String, dest: File, expectedSize: Long, onProgress: (Float?) -> Unit) {
        var target = url
        var redirects = 0
        while (true) {
            val conn = URL(target).openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", "BudgetSync/${BuildConfig.VERSION_NAME}")
            conn.setRequestProperty("Accept", "application/octet-stream")
            try {
                when (val code = conn.responseCode) {
                    in 300..399 -> {
                        val next = conn.getHeaderField("Location") ?: throw IOException("Bad redirect")
                        if (++redirects > MAX_REDIRECTS) throw IOException("Too many redirects")
                        target = URL(URL(target), next).toString()
                        if (!target.startsWith("https://")) throw IOException("Refusing a download that is not secure")
                    }
                    200 -> {
                        val total = conn.contentLengthLong.takeIf { it > 0 } ?: expectedSize
                        dest.parentFile?.mkdirs()
                        var done = 0L
                        onProgress(if (total > 0) 0f else null)
                        conn.inputStream.use { input ->
                            dest.outputStream().use { out ->
                                val buf = ByteArray(64 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    done += n
                                    if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                                }
                            }
                        }
                        if (expectedSize > 0 && dest.length() != expectedSize) throw IOException("The download is incomplete")
                        return
                    }
                    else -> throw IOException("The server answered $code")
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    /** Null when [apk] is this app (same package) signed with the same certificate as the installed one; else why not. */
    @Suppress("DEPRECATION")
    internal fun verify(context: Context, apk: File): String? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val downloaded = pm.getPackageArchiveInfo(apk.path, flags) ?: return "The downloaded file is not a valid app"
        if (downloaded.packageName != context.packageName) return "The downloaded app is not BudgetSync, so it was not installed"
        val installed = try { pm.getPackageInfo(context.packageName, flags) } catch (e: Exception) { return "Can't read the installed app" }
        val a = signers(downloaded)
        val b = signers(installed)
        if (a.isEmpty()) return "The downloaded app is not signed, so it was not installed"
        if (a.intersect(b).isEmpty()) return "The downloaded app is signed with a different key, so it was not installed"
        return null
    }

    @Suppress("DEPRECATION")
    private fun signers(info: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val s = info.signingInfo ?: return emptySet()
            if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        } else info.signatures
        return sigs?.map { sig -> MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) } }?.toSet() ?: emptySet()
    }
}
