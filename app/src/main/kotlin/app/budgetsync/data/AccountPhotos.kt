package app.budgetsync.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.File

/** A picked photo for an account's look: cut to a square and kept small, in the app's private storage (filesDir/account_looks/). */
object AccountPhotos {
    const val SIZE = 256

    private fun dir(context: Context) = File(context.applicationContext.filesDir, "account_looks")
    fun file(context: Context, account: String) = File(dir(context), AccountLooks.photoFileName(account))

    fun exists(context: Context, account: String) = file(context, account).isFile

    /** Reads the picked image, centre-crops it to a square and scales it to about [SIZE] px. Null if it cannot be read. Run off the main thread. */
    fun decodeSquare(context: Context, uri: Uri): Bitmap? = runCatching {
        val resolver = context.applicationContext.contentResolver
        val raw: Bitmap = if (Build.VERSION.SDK_INT >= 28) {
            // ImageDecoder also applies the photo's rotation.
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val side = minOf(info.size.width, info.size.height)
                decoder.setTargetSampleSize(sampleFor(side))
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleFor(minOf(bounds.outWidth, bounds.outHeight)) }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        }
        squareOf(raw)
    }.getOrNull()

    /** The biggest power of two that still leaves the shorter side at [SIZE] px or more. */
    internal fun sampleFor(shorterSide: Int): Int {
        var s = 1
        while (shorterSide / (s * 2) >= SIZE) s *= 2
        return s
    }

    private fun squareOf(raw: Bitmap): Bitmap {
        val side = minOf(raw.width, raw.height)
        val cropped = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side)
        val target = minOf(SIZE, side)
        return if (cropped.width == target) cropped else Bitmap.createScaledBitmap(cropped, target, target, true)
    }

    /** Writes [bitmap] as the account's PNG, replacing any earlier one. Returns the new version (a timestamp), or 0 on failure. */
    fun save(context: Context, account: String, bitmap: Bitmap): Long = runCatching {
        val d = dir(context).also { it.mkdirs() }
        val target = file(context, account)
        val tmp = File(d, target.name + ".tmp")
        tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!tmp.renameTo(target)) { target.delete(); tmp.renameTo(target) }
        maxOf(System.currentTimeMillis(), 1L)
    }.getOrDefault(0L)

    fun delete(context: Context, account: String) {
        runCatching { file(context, account).delete() }
    }

    /** Moves an account's photo to its new name (after a rename). */
    fun rename(context: Context, from: String, to: String) {
        runCatching { file(context, from).takeIf { it.isFile }?.renameTo(file(context, to)) }
    }

    fun load(context: Context, account: String): Bitmap? =
        runCatching { BitmapFactory.decodeFile(file(context, account).path) }.getOrNull()
}
