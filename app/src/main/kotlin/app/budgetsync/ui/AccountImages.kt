package app.budgetsync.ui

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import app.budgetsync.data.AccountPhotos
import app.budgetsync.data.InstalledApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Bitmaps for account looks that come from outside the app: another app's launcher icon, or a picked photo. */
object AccountImages {
    private const val ICON_PX = 128
    private val cache = LruCache<String, ImageBitmap>(24)

    fun cached(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }
    private fun put(key: String, bmp: ImageBitmap) = synchronized(cache) { cache.put(key, bmp) }

    fun appKey(pkg: String) = "app:$pkg"
    fun photoKey(account: String, version: Long) = "photo:$account:$version"

    /** The app's launcher icon, or null if the app is not installed (or has no icon we can draw). */
    fun loadApp(context: Context, pkg: String): ImageBitmap? {
        cached(appKey(pkg))?.let { return it }
        val drawable = try {
            context.packageManager.getApplicationIcon(pkg)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        } catch (_: Exception) {
            return null
        }
        return runCatching { drawableToBitmap(drawable, ICON_PX).asImageBitmap() }.getOrNull()?.also { put(appKey(pkg), it) }
    }

    fun loadPhoto(context: Context, account: String, version: Long): ImageBitmap? {
        val key = photoKey(account, version)
        cached(key)?.let { return it }
        return AccountPhotos.load(context, account)?.asImageBitmap()?.also { put(key, it) }
    }

    /** Draws any drawable, including an adaptive icon (both layers, as the launcher would before masking), into a square bitmap. */
    fun drawableToBitmap(d: Drawable, px: Int): Bitmap {
        val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        d.setBounds(0, 0, px, px)
        d.draw(canvas)
        return bmp
    }

    /** Every launchable app, labelled. Run off the main thread. Needs the MAIN/LAUNCHER <queries> entry in the manifest. */
    fun launchableApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching { pm.queryIntentActivities(intent, 0) }.getOrDefault(emptyList())
            .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
    }
}

/** The launcher icon of [pkg], null while loading and null for good if it is not installed. */
@SuppressLint("ProduceStateDoesNotAssignValue")   // value is assigned; lint misses it
@Composable
fun rememberAppIcon(pkg: String): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    return produceState(AccountImages.cached(AccountImages.appKey(pkg)), pkg) {
        value = value ?: withContext(Dispatchers.IO) { AccountImages.loadApp(context, pkg) }
    }.value
}

/** The saved photo of [account] at [version], null while loading or if the file is gone. */
@SuppressLint("ProduceStateDoesNotAssignValue")   // value is assigned; lint misses it
@Composable
fun rememberAccountPhoto(account: String, version: Long): ImageBitmap? {
    val context = LocalContext.current.applicationContext
    return produceState(AccountImages.cached(AccountImages.photoKey(account, version)), account, version) {
        value = withContext(Dispatchers.IO) { AccountImages.loadPhoto(context, account, version) }
    }.value
}

/** The apps to offer in the picker, loaded once off the main thread (null until ready). */
@Composable
fun rememberLaunchableApps(): List<InstalledApp>? {
    val context = LocalContext.current.applicationContext
    return produceState<List<InstalledApp>?>(null) {
        value = withContext(Dispatchers.IO) { AccountImages.launchableApps(context) }
    }.value
}
