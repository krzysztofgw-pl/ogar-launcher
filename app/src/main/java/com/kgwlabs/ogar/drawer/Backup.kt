package com.kgwlabs.ogar.drawer

import android.content.Context
import android.net.Uri
import com.kgwlabs.ogar.home.HomeLayout
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

private const val MAX_BACKUP_BYTES = 5_000_000

/** Folders, rules, places of apps, icons on the home screens and settings. Launch counts stay out, as they describe the user's habits. */
@Serializable
data class Backup(
    /** Has no default, so that a random JSON file is not taken for an empty backup. */
    val ogarBackup: Int,
    val layout: Layout,
    val settings: Settings,
    /** Without widgets, whose numbers mean nothing on another phone. Older backups do not have it. */
    val home: HomeLayout? = null,
)

private const val BACKUP_VERSION = 1

fun encodeBackup(layout: Layout, settings: Settings, home: HomeLayout? = null): String =
    storageJson.encodeToString(Backup.serializer(), Backup(BACKUP_VERSION, layout, settings, home))

/** Null when the text is not a backup this version can read. */
fun decodeBackup(text: String): Backup? = try {
    storageJson.decodeFromString(Backup.serializer(), text)
        .takeIf { it.ogarBackup <= BACKUP_VERSION }
        ?.let { it.copy(layout = it.layout.copy(folders = it.layout.folders.distinctBy(Folder::id)), settings = it.settings.sanitized()) }
} catch (_: SerializationException) {
    null
}

suspend fun writeText(context: Context, uri: Uri, text: String): Boolean = withContext(Dispatchers.IO) {
    try {
        // "wt" also shortens a longer file that is being replaced.
        val stream = context.contentResolver.openOutputStream(uri, "wt") ?: return@withContext false
        stream.use { it.write(text.encodeToByteArray()) }
        true
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

suspend fun readText(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val content = ByteArrayOutputStream()
            val chunk = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = stream.read(chunk)
                if (count < 0) break
                content.write(chunk, 0, count)
                // Someone can pick a film by mistake.
                if (content.size() > MAX_BACKUP_BYTES) return@withContext null
            }
            content.toByteArray().decodeToString()
        }
    } catch (_: IOException) {
        null
    } catch (_: SecurityException) {
        null
    }
}
