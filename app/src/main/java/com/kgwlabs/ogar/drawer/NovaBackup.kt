package com.kgwlabs.ogar.drawer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_DATABASE_BYTES = 64_000_000L

/** Names used by different versions of Nova. */
private val databaseNames = setOf("nova.db", "launcher.db", "backup.db")

/** Groups in the drawer have numbers from here down when their apps are listed among home screen items. */
private const val DRAWER_GROUP_CONTAINER = -200

/** Set on folders that Nova filled by itself from store categories. */
private const val AUTOMATIC_FOLDER_FLAG = 128

/** An app as another launcher saved it. */
data class ImportedApp(val packageName: String, val activityName: String, val isMainProfile: Boolean)

data class ImportedFolder(val name: String, val apps: List<ImportedApp>)

/**
 * Reads folders from a Nova Launcher backup, a ZIP file with an SQLite database. Nova publishes no
 * description of it, so every table and column may be missing. Null means a file of another kind.
 */
suspend fun readNovaFolders(context: Context, uri: Uri): List<ImportedFolder>? = withContext(Dispatchers.IO) {
    val copy = File(context.cacheDir, "nova-import.db")
    try {
        val entries = context.contentResolver.openInputStream(uri)?.use(::databaseEntries).orEmpty()
        val entry = entries.find { it.substringAfterLast('/') in databaseNames } ?: entries.firstOrNull()
            ?: return@withContext null
        context.contentResolver.openInputStream(uri)?.use { copyDatabase(it, entry, copy) }
        // Opened for writing, because a read-only database in the WAL mode may refuse to open.
        SQLiteDatabase.openDatabase(copy.path, null, SQLiteDatabase.OPEN_READWRITE).use(::readFolders)
    } catch (e: IOException) {
        Log.w("Ogar", "Cannot read the Nova backup", e)
        null
    } catch (e: SQLiteException) {
        Log.w("Ogar", "Cannot read the Nova backup", e)
        null
    } catch (e: SecurityException) {
        Log.w("Ogar", "Cannot read the Nova backup", e)
        null
    } finally {
        SQLiteDatabase.deleteDatabase(copy)
    }
}

/** Unlike UTF-8, this charset accepts any bytes in the names, so a strange file cannot cause a crash. */
private fun openZip(input: InputStream) = ZipInputStream(input, Charsets.ISO_8859_1)

private fun databaseEntries(input: InputStream): List<String> {
    val zip = openZip(input)
    return generateSequence { zip.nextEntry }.map { it.name }.filter { it.endsWith(".db") }.toList()
}

/** Names inside the archive are only compared, never used as paths. */
private fun copyDatabase(input: InputStream, name: String, target: File) {
    val zip = openZip(input)
    while (true) {
        val entry = zip.nextEntry ?: throw IOException("The database has disappeared")
        if (entry.name != name) continue
        target.outputStream().use { output ->
            val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val count = zip.read(chunk)
                if (count < 0) return
                total += count
                if (total > MAX_DATABASE_BYTES) throw IOException("The database is too large")
                output.write(chunk, 0, count)
            }
        }
    }
}

private fun readFolders(database: SQLiteDatabase): List<ImportedFolder> {
    val groups = database.rows("drawer_groups", "_id", "title", "groupType", "flags")
        .filter { it["groupType"] == "FOLDER_APP_GROUP" }
    // Automatic folders repeat the store categories, so they are worse than what Ogar suggests.
    val own = groups.filter { (it["flags"]?.toIntOrNull() ?: 0) and AUTOMATIC_FOLDER_FLAG == 0 }
    val members = database.rows("appgroups", "groupId", "component").groupBy({ it["groupId"] }, { it["component"] })
    val items = database.rows("favorites", "_id", "title", "intent", "container", "itemType", "profileId")
    val itemsByContainer = items.groupBy { it["container"]?.toDoubleOrNull()?.toInt() }

    val fromDrawer = own.mapNotNull { group ->
        val id = group["_id"]?.toIntOrNull() ?: return@mapNotNull null
        val listed = members[group["_id"]].orEmpty().mapNotNull { it?.let(::parseComponent) }
        importedFolder(group["title"], listed + itemsByContainer[DRAWER_GROUP_CONTAINER - id].orEmpty().mapNotNull(::appFromItem))
    }
    if (fromDrawer.isNotEmpty()) return fromDrawer

    // Without folders in the drawer, the ones from the home screen are the next best thing.
    return items.filter { it["itemType"] == "2" }.mapNotNull { folder ->
        importedFolder(folder["title"], itemsByContainer[folder["_id"]?.toIntOrNull()].orEmpty().mapNotNull(::appFromItem))
    }
}

private fun importedFolder(title: String?, apps: List<ImportedApp>): ImportedFolder? {
    val name = title?.trim().orEmpty()
    return if (name.isEmpty() || apps.isEmpty()) null else ImportedFolder(name, apps.distinct())
}

private fun appFromItem(item: Map<String, String?>): ImportedApp? {
    val component = Regex("[;]component=([^;]+)").find(item["intent"].orEmpty())?.groupValues?.get(1) ?: return null
    val profile = item["profileId"]?.toIntOrNull() ?: 0
    return parseComponent("${Uri.decode(component)}#$profile")
}

/** Reads `package/.Activity#profile`. The main profile is -1 or 0. */
internal fun parseComponent(text: String): ImportedApp? {
    val component = text.substringBefore('#')
    val packageName = component.substringBefore('/')
    val activityName = component.substringAfter('/', "")
    // Nova writes its own things, such as a folder inside a folder, under its own name.
    if (packageName.isEmpty() || activityName.isEmpty() || activityName.startsWith("FOLDER")) return null
    return ImportedApp(
        packageName = packageName,
        activityName = if (activityName.startsWith('.')) packageName + activityName else activityName,
        isMainProfile = (text.substringAfter('#', "0").toIntOrNull() ?: 0) <= 0,
    )
}

/** Reads only the wanted columns, as icons stored in the others can be too large for one row. */
private fun SQLiteDatabase.rows(table: String, vararg columns: String): List<Map<String, String?>> {
    val existing = rawQuery("PRAGMA table_info($table)", null).use { cursor ->
        buildList { while (cursor.moveToNext()) add(cursor.getString(1)) }
    }
    val wanted = columns.filter { it in existing }
    if (wanted.isEmpty()) return emptyList()
    return query(table, wanted.toTypedArray(), null, null, null, null, null).use { cursor ->
        buildList {
            while (cursor.moveToNext()) add(wanted.withIndex().associate { (index, column) -> column to cursor.getString(index) })
        }
    }
}

/**
 * Adds folders brought from another launcher. They are the user's own choice, so they replace
 * earlier suggestions, but what was already set by hand in Ogar stays.
 */
fun Layout.withImported(imported: List<ImportedFolder>, apps: List<AppEntry>, newId: () -> String): Layout {
    val byActivity = apps.associateBy { ImportedApp(it.packageName, it.activityName, it.isMainProfile) }
    val byPackage = apps.groupBy { it.packageName to it.isMainProfile }
    return imported.fold(withoutSuggestions(apps)) { layout, item ->
        val installed = item.apps.mapNotNull {
            // An update can rename the activity. With a single icon there is no doubt which app it is.
            byActivity[it] ?: byPackage[it.packageName to it.isMainProfile]?.singleOrNull()
        }.filter { it.id !in layout.pins }
        if (installed.isEmpty()) return@fold layout
        val folder = layout.folders.find { normalize(it.name) == normalize(item.name) } ?: Folder(newId(), item.name)
        layout.withFolder(folder).copy(pins = layout.pins + installed.associate { it.id to Pin(folder.id) })
    }
}
