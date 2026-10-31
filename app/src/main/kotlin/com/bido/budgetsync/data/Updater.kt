package com.bido.budgetsync.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** The build published on BaseCamp. */
data class UpdateInfo(val versionCode: Long, val versionName: String)

sealed interface UpdateCheck {
    data class Available(val info: UpdateInfo) : UpdateCheck
    data class UpToDate(val installed: String) : UpdateCheck
    data class Failed(val message: String) : UpdateCheck
}

/**
 * Updates the app from BaseCamp. The published APK has the same package name and signing key and a higher versionCode,
 * so Android installs it over the current app and keeps everything: settings, pairing token, queued entries, categories.
 */
object Updater {
    private const val FILE = "updates/app.apk"

    fun installedVersion(context: Context): Pair<Long, String> = SelfUpdater.installed(context)

    suspend fun check(context: Context): UpdateCheck {
        val client = BaseCampLink.connectedClient(context) ?: return UpdateCheck.Failed("BaseCamp not reachable on this network")
        val (installedCode, installedName) = installedVersion(context)
        return try {
            val (code, name) = withContext(Dispatchers.IO) { client.fetchVersion() }
            if (code > installedCode) UpdateCheck.Available(UpdateInfo(code, name)) else UpdateCheck.UpToDate("$installedName (build $installedCode)")
        } catch (e: LinkException) {
            UpdateCheck.Failed(if (e.message?.contains("404") == true) "No update published on BaseCamp yet" else e.message ?: "Update check failed")
        } catch (e: Exception) {
            UpdateCheck.Failed("Update check failed")
        }
    }

    /** Whether Android lets this app start an install. If not, the user must allow it once in system settings. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Downloads the published APK and hands it to Android's installer. Returns an error message, or null on success. */
    suspend fun downloadAndInstall(context: Context): String? {
        val client = BaseCampLink.connectedClient(context) ?: return "BaseCamp not reachable on this network"
        val file = File(context.cacheDir, FILE)
        try {
            withContext(Dispatchers.IO) { client.downloadApk(file) }
        } catch (e: LinkException) {
            return e.message ?: "Download failed"
        } catch (e: Exception) {
            return "Download failed"
        }
        return try {
            withContext(Dispatchers.IO) { SelfUpdater.install(context, file) }
            null
        } catch (e: Exception) {
            "Install failed: " + (e.message ?: e.javaClass.simpleName)
        }
    }
}
