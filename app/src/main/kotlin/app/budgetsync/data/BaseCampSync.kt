package app.budgetsync.data

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Base64
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.toArgb
import app.budgetsync.ui.AccountImages
import java.io.ByteArrayOutputStream
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Sends BaseCamp (the optional Windows companion app) a read-only copy of the budget (sync contract v2). One way only: the phone
 * stays the only source of truth and nothing comes back except a receipt. A copy goes out about 10 seconds after any change
 * (more changes in that time wait for the last one), when the app opens, and every hour. It never blocks the app; a
 * failure only shows in Settings' status line and the next try fixes it.
 */
object BaseCampSync {
    /** One job at a time; a new change replaces the waiting one, so a burst of edits sends one copy. */
    private const val WORK_SOON = "basecamp-sync"
    private const val WORK_HOURLY = "basecamp-sync-hourly"
    const val DEBOUNCE_SECONDS = 10L

    private fun network() = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** After a change to entries, categories, plans, month-end decisions or accounts. */
    fun changed(context: Context) = queue(context, DEBOUNCE_SECONDS)

    /** Now, for example when the app opens. */
    fun soon(context: Context) = queue(context, 0)

    private fun queue(context: Context, delaySeconds: Long) {
        val prefs = Prefs(context)
        if (!prefs.syncEnabled || prefs.token.isBlank()) return
        val req = OneTimeWorkRequestBuilder<BaseCampSyncWorker>()
            .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
            .setConstraints(network())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_SOON, ExistingWorkPolicy.REPLACE, req)
    }

    /** The hourly copy, started when the app opens and after an update. */
    fun ensurePeriodic(context: Context) {
        val req = PeriodicWorkRequestBuilder<BaseCampSyncWorker>(1, TimeUnit.HOURS).setConstraints(network()).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_HOURLY, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** Builds the snapshot from what is stored and posts it. Returns true when BaseCamp stored it. */
    suspend fun send(context: Context): Boolean = withContext(Dispatchers.IO) {
        val prefs = Prefs(context)
        if (!prefs.syncEnabled || prefs.token.isBlank()) return@withContext false
        val now = System.currentTimeMillis()
        val ok = runCatching {
            val client = BaseCampLink.connectedClient(context) ?: error("BaseCamp not reachable")
            val db = AppDatabase.get(context)
            val (code, name) = Updater.installedVersion(context)
            val accounts = db.accountDao().allNow()
            val snapshot = BudgetSnapshot.build(
                db.expenseDao().allNow(), db.customCategoryDao().allNow(), db.planDao().allNow(), db.monthClosingDao().allNow(),
                accounts, prefs.monthBounds, LocalDate.now(), now, name, code,
                looks = accounts.map { it.name }.associateWith { lookFor(context, prefs, it) },
                categoryOrder = prefs.categoryOrder,
                theme = BudgetSnapshot.themeOf(prefs.themeChoice, dynamicPrimary(context)),
            )
            client.sendBudget(snapshot.toString())
        }.isSuccess
        if (ok) prefs.lastSyncOkMs = now
        prefs.lastSyncTryMs = now
        ok
    }

    /** The wallpaper's primary colour, as ui/Theme.kt uses it for dynamic colour; null before Android 12. */
    private fun dynamicPrimary(context: Context): Int? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            runCatching { dynamicLightColorScheme(context).primary.toArgb() }.getOrNull() else null

    private const val LOOK_PX = 96
    private const val MAX_IMAGE_BYTES = 20_000

    /** What the app draws for [account] (its icon kind if the app is gone or the photo missing), plus the image for app/photo. */
    private fun lookFor(context: Context, prefs: Prefs, account: String): BudgetSnapshot.LookOut {
        val stored = prefs.accountLook(account)
        val pm = context.packageManager
        val installed = { pkg: String -> runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess }
        val look = AccountLooks.effective(stored, installed, AccountPhotos.exists(context, account))
        val bmp: Bitmap? = when (look.kind) {
            AccountLooks.KIND_APP -> runCatching { AccountImages.drawableToBitmap(pm.getApplicationIcon(look.app), LOOK_PX) }.getOrNull()
            AccountLooks.KIND_PHOTO -> AccountPhotos.load(context, account)?.let { Bitmap.createScaledBitmap(it, LOOK_PX, LOOK_PX, true) }
            else -> null
        }
        val needsImage = look.kind == AccountLooks.KIND_APP || look.kind == AccountLooks.KIND_PHOTO
        // no picture could be made: send the icon fallback, never an app/photo kind without an image
        if (needsImage && bmp == null) return BudgetSnapshot.LookOut(look.copy(kind = AccountLooks.KIND_ICON))
        return BudgetSnapshot.LookOut(look, bmp?.let { Base64.encodeToString(smallPng(it), Base64.NO_WRAP) })
    }

    /** A 96x96 PNG under about 20 KB: if the plain one is bigger, colours are rounded to fewer bits so it compresses better. */
    private fun smallPng(src: Bitmap): ByteArray {
        fun encode(b: Bitmap) = ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val first = encode(src)
        if (first.size <= MAX_IMAGE_BYTES) return first
        val px = IntArray(LOOK_PX * LOOK_PX)
        src.getPixels(px, 0, LOOK_PX, 0, 0, LOOK_PX, LOOK_PX)
        for (shift in intArrayOf(3, 4, 5)) {
            val mask = (0xFF shl shift) and 0xFF
            val q = IntArray(px.size) { i ->
                val c = px[i]
                (c and (0xFF shl 24)) or ((((c shr 16) and mask)) shl 16) or (((c shr 8) and mask) shl 8) or (c and mask)
            }
            val out = encode(Bitmap.createBitmap(q, LOOK_PX, LOOK_PX, Bitmap.Config.ARGB_8888))
            if (out.size <= MAX_IMAGE_BYTES) return out
        }
        return first
    }

    /** "Last sent: today 14:32", "Not sent yet" or "Couldn't reach BaseCamp (last tried 14:32)". */
    fun statusLine(lastOkMs: Long, lastTryMs: Long, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): String {
        fun time(ms: Long): String {
            val at = Instant.ofEpochMilli(ms).atZone(zone)
            val clock = at.format(DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH))
            return when (at.toLocalDate()) {
                today -> "today $clock"
                today.minusDays(1) -> "yesterday $clock"
                else -> at.format(DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)) + " $clock"
            }
        }
        return when {
            lastTryMs > lastOkMs -> "Couldn't reach BaseCamp (last tried ${time(lastTryMs).removePrefix("today ")})"
            lastOkMs > 0 -> "Last sent: ${time(lastOkMs)}"
            else -> "Not sent yet"
        }
    }
}

class BaseCampSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { BaseCampSync.send(applicationContext) }
        return Result.success()   // silent: the hourly job and the next change try again
    }
}
