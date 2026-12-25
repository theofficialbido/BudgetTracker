package app.budgetsync.data

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.room.RoomDatabase
import app.budgetsync.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipInputStream

/** A backup that cannot be imported; [message] is written for the person using the app. */
class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Takes over everything from the earlier private build (package com.bido.budgetsync), which saves a zip with its database,
 * its settings and its account photos (see [parseManifest] for the file layout). The first half of this object is plain
 * Kotlin so it can be tested; [inspect] and [apply] do the file work.
 */
object BackupImport {
    const val FORMAT = "budgetsync-backup"
    const val FORMAT_VERSION = 1

    /** The database version of this app: a backup up to this version is brought up to date by Room before it is taken over. */
    const val DB_VERSION = AppDatabase.VERSION

    private const val DB_NAME = "budgetsync.db"
    private const val PHOTO_DIR = "account_looks"
    private const val MANIFEST_ENTRY = "manifest.json"
    private const val DB_ENTRY = "budgetsync.db"
    private const val PREFS_ENTRY = "prefs.json"
    private const val NEWER = "This backup is from a newer version; update BudgetSync first."
    private const val NOT_A_BACKUP = "This file is not a BudgetSync backup."

    private const val TOO_LARGE = "This backup is too large to import."

    /** The most entries a backup may hold, whatever they are. */
    private const val MAX_ENTRIES = 1000

    /** What an entry of each kind may unpack to at most (guards against a zip bomb). A photo is a 256 px PNG. */
    private fun maxBytes(kind: Kind): Long = when (kind) {
        Kind.MANIFEST -> 1L shl 20
        Kind.PREFS -> 4L shl 20
        Kind.PHOTO -> 5L shl 20
        Kind.DATABASE -> 256L shl 20
    }

    /** Settings that belong to this install, not to the backup: the pairing code, the sample data mark, sync state and whether notifications were asked for (Android's permission is per app). */
    private val SKIPPED_KEYS = setOf("token", Prefs.TOKEN_SEALED, "sampleLoaded", "cachedState", "lastSyncOkMs", "lastSyncTryMs", "askedNotifications")

    /** What the manifest says about the backup. */
    data class Manifest(
        val appVersionName: String,
        val appVersionCode: Long,
        val dbVersion: Int,
        val createdAt: Long,
        val entries: Int,
        val packageName: String = "",
    ) {
        /** The backup was made by the earlier private build, whose built-in categories and fixed accounts differ from this app's. */
        val fromLegacyBuild: Boolean get() = packageName == LEGACY_PACKAGE
    }

    /** The package of the earlier private build. */
    const val LEGACY_PACKAGE = "com.bido.budgetsync"

    /** The earlier private build's four accounts, in the order it always showed them; QNB was its main account. */
    val LEGACY_ACCOUNT_ORDER = listOf("QNB", "HSBC", "Telda", "Cash")

    /**
     * Puts the accounts of a database from the earlier private build in [LEGACY_ACCOUNT_ORDER], other names after them.
     * That build saved accounts with "insert or replace", which moves an edited row to the end, while the update to this
     * app's database (MIGRATION_10_11) takes each account's place, and the main account, from the row order. Rewriting the
     * rows in order first makes QNB the main account and keeps QNB, HSBC, Telda, Cash. For a database before version 11.
     */
    fun legacyAccountOrderSql(): List<String> {
        val rank = LEGACY_ACCOUNT_ORDER.withIndex()
            .joinToString(" ") { (i, name) -> "WHEN '${name.lowercase()}' THEN $i" }
        return listOf(
            "CREATE TEMP TABLE accounts_in_order AS SELECT * FROM accounts",
            "DELETE FROM accounts",
            "INSERT INTO accounts SELECT * FROM accounts_in_order " +
                "ORDER BY CASE lower(name) $rank ELSE ${LEGACY_ACCOUNT_ORDER.size} END, lower(name)",
            "DROP TABLE accounts_in_order",
        )
    }

    /** What kind of file a zip entry is. [name] is the file name for a photo and empty for the others. */
    enum class Kind { MANIFEST, DATABASE, PREFS, PHOTO }

    data class Slot(val kind: Kind, val name: String = "")

    /** What the confirmation dialog shows, and what [apply] needs: the unpacked pieces in a temporary folder. */
    data class Preview(
        val dir: File,
        val manifest: Manifest,
        val prefs: Map<String, Any>,
        val entries: Int,
        val accounts: Int,
        val categories: Int,
        val photos: Int,
    )

    // ---- the pure part ---------------------------------------------------------------------------------------------

    /** Reads and checks manifest.json. Throws [BackupException] with a clear message when this app cannot import the backup. */
    fun parseManifest(json: String, maxDbVersion: Int = DB_VERSION): Manifest {
        val o = try { JSONObject(json) } catch (e: JSONException) { throw BackupException(NOT_A_BACKUP, e) }
        if (o.optString("format") != FORMAT) throw BackupException(NOT_A_BACKUP)
        val formatVersion = o.optInt("formatVersion", 0)
        if (formatVersion > FORMAT_VERSION) throw BackupException(NEWER)
        if (formatVersion != FORMAT_VERSION) throw BackupException(NOT_A_BACKUP)
        val dbVersion = o.optInt("dbVersion", 0)
        if (dbVersion > maxDbVersion) throw BackupException(NEWER)
        if (dbVersion < 1) throw BackupException(NOT_A_BACKUP)
        return Manifest(
            appVersionName = o.optString("appVersionName", "").ifBlank { "unknown" },
            appVersionCode = o.optLong("appVersionCode", 0L),
            dbVersion = dbVersion,
            createdAt = o.optLong("createdAt", 0L),
            entries = o.optInt("entries", 0),
            packageName = o.optString("package", ""),
        )
    }

    private val BOOLEANS = setOf(
        "dynamicColor", "autoDiscover", "smsEnabled", "teldaEnabled", "trainingLog", "smsIncome", "incomeBackfilled",
        "alertsCategory", "alertsReminder", "syncEnabled", "dayTotals",
    )
    private val INTS = setOf("themeAccent", "themeBannerStart", "themeBannerEnd", "parserBackfillVersion", "reminderHour")
    private val STRINGS = setOf(
        "themeMode", "themePreset", "host", "lastHost", "alertState", "monthStarts", "lastReminderDate", "lastCheckIn",
        "senderAccounts", "cardAccounts", "lastExpenseAccount", "lastIncomeAccount", "categoryOrder", "sampleOpeningDay",
        Prefs.BUILT_IN_CATEGORIES,
    )
    /** An account's look, kept under these and the account's name (see [AccountLooks]). */
    private val LOOK_KEYS = listOf("accountIcon.", "accountColor.", "accountLookKind.", "accountEmoji.", "accountApp.")

    /** Whether [value] is of the type [Prefs] reads [key] as. Reading a setting of another type would stop the app at every start. */
    fun hasRightType(key: String, value: Any): Boolean = when {
        key in BOOLEANS -> value is Boolean
        key in INTS -> value is Int
        key in STRINGS -> value is String
        key == "senders" -> value is Set<*>
        key == "lastScanMs" || key.startsWith("balanceCheckedAt.") || key.startsWith("accountPhotoVersion.") -> value is Long
        LOOK_KEYS.any { key.startsWith(it) } -> value is String
        else -> true   // not read by this app
    }

    /** Whether a setting from the backup may be written here (never the pairing code, sample mark, update or sync state). */
    fun isImportableKey(key: String): Boolean = key !in SKIPPED_KEYS && !key.startsWith("update")

    /**
     * Turns prefs.json into typed values: String, Boolean, Int, Long, Float or Set of String. Keys that must not be imported
     * (see [isImportableKey]) and values of an unknown type are left out. Throws [BackupException] if the file is not valid.
     */
    fun decodePrefs(json: String): Map<String, Any> {
        val o = try { JSONObject(json) } catch (e: JSONException) { throw BackupException("The settings in this backup are damaged.", e) }
        val out = LinkedHashMap<String, Any>()
        for (key in o.keys()) {
            if (!isImportableKey(key)) continue
            val item = o.optJSONObject(key) ?: continue
            val value: Any = try {
                when (item.getString("t")) {
                    "s" -> item.getString("v")
                    "b" -> item.getBoolean("v")
                    "i" -> item.getInt("v")
                    "l" -> item.getLong("v")
                    "f" -> item.getDouble("v").toFloat()
                    "ss" -> item.getJSONArray("v").let { a: JSONArray -> (0 until a.length()).map { a.getString(it) }.toSet() }
                    else -> continue
                }
            } catch (e: JSONException) {
                throw BackupException("The settings in this backup are damaged.", e)
            }
            if (!hasRightType(key, value)) throw BackupException("The settings in this backup are damaged.")
            out[key] = value
        }
        return out
    }

    /**
     * What a zip entry is, or null for one to ignore (a folder, or something this app does not use). Throws [BackupException]
     * for a name that tries to leave the folder it is unpacked into (".." or a leading or backslash path separator).
     */
    fun classifyEntry(name: String): Slot? {
        if (name.contains("..") || name.startsWith("/") || name.startsWith("\\") || name.contains('\\')) {
            throw BackupException("This backup contains an unsafe file name and was not opened.")
        }
        return when {
            name == MANIFEST_ENTRY -> Slot(Kind.MANIFEST)
            name == DB_ENTRY -> Slot(Kind.DATABASE)
            name == PREFS_ENTRY -> Slot(Kind.PREFS)
            name.startsWith("$PHOTO_DIR/") -> name.removePrefix("$PHOTO_DIR/").takeIf { it.isNotEmpty() && '/' !in it }?.let { Slot(Kind.PHOTO, it) }
            else -> null
        }
    }

    // ---- reading a backup ------------------------------------------------------------------------------------------

    /**
     * Unpacks the backup at [uri] into a new temporary folder, checks it and counts what it holds. Nothing in the app changes.
     * Call [discard] with the result if it is not applied.
     */
    suspend fun inspect(context: Context, uri: Uri): Preview = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        app.cacheDir.listFiles { f -> f.name.startsWith("import-") }?.forEach { it.deleteRecursively() }
        val dir = File(app.cacheDir, "import-${System.currentTimeMillis()}").also { it.mkdirs() }
        try {
            val input = app.contentResolver.openInputStream(uri) ?: throw BackupException("Could not open that file.")
            unpack(input, dir)
            val manifestFile = File(dir, MANIFEST_ENTRY)
            val dbFile = File(dir, DB_ENTRY)
            if (!manifestFile.isFile || !dbFile.isFile) throw BackupException(NOT_A_BACKUP)
            val manifest = parseManifest(manifestFile.readText())
            val prefs = File(dir, PREFS_ENTRY).takeIf { it.isFile }?.let { decodePrefs(it.readText()) } ?: emptyMap()
            val counts = readCounts(dbFile)
            Preview(dir, manifest, prefs, counts[0], counts[1], counts[2], File(dir, PHOTO_DIR).list()?.size ?: 0)
        } catch (e: Throwable) {
            dir.deleteRecursively()
            throw if (e is BackupException) e else BackupException("Could not read this backup file.", e)
        }
    }

    /** Removes the temporary folder of a preview that will not be applied. */
    fun discard(preview: Preview) {
        runCatching { preview.dir.deleteRecursively() }
    }

    internal fun unpack(input: InputStream, dir: File) {
        ZipInputStream(input.buffered()).use { zip ->
            var seen = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++seen > MAX_ENTRIES) throw BackupException(TOO_LARGE)
                val slot = classifyEntry(entry.name)
                if (entry.isDirectory || slot == null) continue
                val target = when (slot.kind) {
                    Kind.MANIFEST -> File(dir, MANIFEST_ENTRY)
                    Kind.DATABASE -> File(dir, DB_ENTRY)
                    Kind.PREFS -> File(dir, PREFS_ENTRY)
                    Kind.PHOTO -> File(File(dir, PHOTO_DIR).also { it.mkdirs() }, slot.name)
                }
                target.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > maxBytes(slot.kind)) throw BackupException(TOO_LARGE)
                        out.write(buf, 0, n)
                    }
                }
            }
        }
    }

    /** Opens the unpacked database read-only, checks it looks like this app's and returns the number of entries, accounts and categories. */
    private fun readCounts(dbFile: File): IntArray {
        val db = try {
            SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READONLY)
        } catch (e: Exception) {
            throw BackupException("The database in this backup could not be opened.", e)
        }
        db.use {
            val version = db.version
            if (version > DB_VERSION) throw BackupException(NEWER)
            if (version < 1) throw BackupException("The database in this backup is not valid.")
            fun tableExists(name: String) =
                db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(name)).use { it.moveToFirst() }
            fun count(table: String) =
                if (!tableExists(table)) 0 else db.rawQuery("SELECT COUNT(*) FROM $table", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            if (!tableExists("expenses")) throw BackupException("The database in this backup is not valid.")
            return intArrayOf(count("expenses"), count("accounts"), count("custom_categories"))
        }
    }

    // ---- taking it over --------------------------------------------------------------------------------------------

    /**
     * Replaces this app's data with the backup in [preview] and restarts the app, so every part reloads and Room migrates the
     * database to the current version. Does not return normally: the process ends. Throws [BackupException] when it fails
     * before touching the current data. It switches to the IO dispatcher itself.
     */
    suspend fun apply(context: Context, preview: Preview) {
        val app = context.applicationContext
        withContext(Dispatchers.IO) {
            val source = File(preview.dir, DB_ENTRY)
            if (!source.isFile) throw BackupException("The backup is no longer available. Choose the file again.")
            val dbFile = app.getDatabasePath(DB_NAME)
            val dbDir = dbFile.parentFile ?: throw BackupException("This phone's database folder could not be found.")
            val companions = listOf("-wal", "-shm", "-journal")
            val staged = File(dbDir, "$DB_NAME.import")
            val safety = File(app.filesDir, "before-import")
            try {
                dbDir.mkdirs()
                // 1. Everything that can fail while the current data is still in use: stage the new database next to the
                //    old one, and keep a copy of the old one (after folding its write-ahead log in).
                stage(app, source, staged, preview.manifest.fromLegacyBuild)
                runCatching { AppDatabase.get(app).openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() } }
                safety.deleteRecursively()
                safety.mkdirs()
                for (suffix in listOf("") + companions) {
                    val f = File(dbDir, DB_NAME + suffix)
                    if (f.isFile) f.copyTo(File(safety, f.name), overwrite = true)
                }
            } catch (e: Exception) {
                staged.delete()
                if (e is BackupException) throw e
                throw BackupException("Could not prepare the import. Nothing was changed: ${e.message ?: "unknown error"}.", e)
            }

            // 2. Settings and photos, while the app is still running normally: once the database is closed, a screen still
            //    reading it may end the process at any moment. The current settings are kept to put back if the swap fails.
            val sp = app.getSharedPreferences("budgetsync", Context.MODE_PRIVATE)
            val oldPrefs = sp.all.filterValues { it != null }.mapValues { it.value!! }
            writePrefs(app, preview.prefs, legacyCategories = preview.manifest.fromLegacyBuild)
            runCatching { copyPhotos(app, File(preview.dir, PHOTO_DIR)) }

            // 3. Point of no return: close Room and swap the files. If the swap fails, put the old database and settings back.
            AppDatabase.closeForRestore()
            try {
                // Closing folded the write-ahead log into the old file, so only that file is left to replace, in one step:
                // if the phone stops here, it holds either the old database or the new one, never none.
                for (suffix in companions) File(dbDir, DB_NAME + suffix).delete()
                Files.move(staged.toPath(), dbFile.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                staged.delete()
                runCatching {
                    safety.listFiles()?.forEach { it.copyTo(File(dbDir, it.name), overwrite = true) }
                }
                runCatching { restorePrefs(sp, oldPrefs) }
                restart(app)
                throw BackupException("Could not replace the database; your earlier data was put back.", e)
            }
            runCatching { preview.dir.deleteRecursively() }
            restart(app)
        }
    }

    /**
     * Copies the backup's database [source] to [staged] (next to the app's own), checks it and brings it up to this app's
     * version with the normal migrations. Room compares every table with what the app expects, so a damaged or foreign
     * database fails here, while the current data is still in use, and not at the next start. Throws [BackupException].
     */
    internal fun stage(app: Context, source: File, staged: File, fromLegacyBuild: Boolean) {
        source.copyTo(staged, overwrite = true)
        try {
            val expenses = countExpenses(staged)
            if (fromLegacyBuild) orderLegacyAccounts(staged)
            val db = Room.databaseBuilder(app, AppDatabase::class.java, staged.name)
                .addMigrations(*AppDatabase.MIGRATIONS)
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)   // everything stays in the one file that is moved into place
                .build()
            try {
                // Android answers a corrupt file by deleting it, and Room then starts an empty one: that must not pass for the backup.
                val kept = db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM expenses").use { it.moveToFirst(); it.getLong(0) }
                check(kept == expenses) { "entries were lost" }
            } finally {
                db.close()
            }
        } catch (e: Exception) {
            throw BackupException("The database in this backup is damaged or not from BudgetSync. Nothing was changed.", e)
        } finally {
            dropCompanions(staged)
        }
    }

    /** Checks that [file] is a sound database, without the usual deleting of a corrupt one, and counts its entries. */
    private fun countExpenses(file: File): Long =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE, { }).use { db ->
            db.rawQuery("PRAGMA quick_check(1)", null).use { check(it.moveToFirst() && it.getString(0) == "ok") { "quick_check failed" } }
            db.rawQuery("SELECT COUNT(*) FROM expenses", null).use { it.moveToFirst(); it.getLong(0) }
        }

    private fun dropCompanions(file: File) = listOf("-wal", "-shm", "-journal").forEach { File(file.path + it).delete() }

    /**
     * Rewrites the staged database's accounts in [LEGACY_ACCOUNT_ORDER] (see [legacyAccountOrderSql]), before Room updates
     * it. Skipped for a database that already has this app's account columns (version 11 and later).
     */
    private fun orderLegacyAccounts(file: File) {
        val db = SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            val version = db.rawQuery("PRAGMA user_version", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }
            if (version >= 11) return
            db.beginTransaction()
            try {
                legacyAccountOrderSql().forEach { db.execSQL(it) }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } finally {
            db.close()
        }
        // A clean close folds any write-ahead log back in; leave nothing beside the file that is renamed into place.
        dropCompanions(file)
    }

    private fun writePrefs(context: Context, prefs: Map<String, Any>, legacyCategories: Boolean) {
        val sp = context.getSharedPreferences("budgetsync", Context.MODE_PRIVATE)
        val edit = sp.edit()
        // Everything of this install's own stays (pairing code, update and sync state); the rest is replaced by the backup.
        sp.all.keys.filter { isImportableKey(it) && it !in prefs }.forEach { edit.remove(it) }
        // The earlier private build had other built-in categories; keep them, so its plans and renamed categories still fit.
        if (legacyCategories) edit.putString(Prefs.BUILT_IN_CATEGORIES, Calc.LEGACY_CATEGORIES.joinToString("\n"))
        for ((key, value) in prefs) {
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        edit.putBoolean("sampleLoaded", false)
        edit.commit()
    }

    /** Puts back exactly the settings that were there before the import. */
    private fun restorePrefs(sp: android.content.SharedPreferences, old: Map<String, Any>) {
        val edit = sp.edit().clear()
        for ((key, value) in old) {
            when (value) {
                is String -> edit.putString(key, value)
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Float -> edit.putFloat(key, value)
                is Set<*> -> edit.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
        }
        edit.commit()
    }

    private fun copyPhotos(context: Context, from: File) {
        val to = File(context.filesDir, PHOTO_DIR)
        to.listFiles()?.forEach { it.delete() }
        val files = from.listFiles() ?: return
        to.mkdirs()
        files.filter { it.isFile }.forEach { it.copyTo(File(to, it.name), overwrite = true) }
    }

    /**
     * Ends this process and opens the app again in a fresh one, so every singleton (the assistant's provider keeps its own
     * database handle) and Room start from the new files. [RestartActivity] runs in a process of its own: it waits for this
     * one to be gone, then opens [MainActivity]. Opening MainActivity directly from here would start it in this process.
     */
    private fun restart(context: Context) {
        try {
            context.startActivity(
                Intent(context, RestartActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                    .putExtra(RestartActivity.EXTRA_PID, android.os.Process.myPid())
            )
        } catch (_: Exception) {
            // The user can open the app again by hand; the process still has to end so it does not keep the old database.
        }
        Runtime.getRuntime().exit(0)
    }
}
