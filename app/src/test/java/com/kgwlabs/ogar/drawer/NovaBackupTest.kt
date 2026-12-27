package com.kgwlabs.ogar.drawer

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.net.toUri
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NovaBackupTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    /** A made-up backup with the tables and columns that Nova uses. */
    private fun backup(vararg statements: String): File {
        val database = File(context.cacheDir, "source.db")
        SQLiteDatabase.openOrCreateDatabase(database, null).use { db ->
            db.execSQL(
                "CREATE TABLE favorites (_id INTEGER, title TEXT, intent TEXT, container INTEGER, itemType INTEGER, " +
                    "profileId INTEGER, icon BLOB)",
            )
            db.execSQL("CREATE TABLE drawer_groups (_id INTEGER, title TEXT, groupType TEXT, flags INTEGER)")
            db.execSQL("CREATE TABLE appgroups (groupId INTEGER, component TEXT)")
            statements.forEach(db::execSQL)
        }
        val file = File(context.cacheDir, "test.novabackup")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("nova.xml"))
            zip.write("<map />".encodeToByteArray())
            zip.putNextEntry(ZipEntry("databases/other.db"))
            zip.write("something else".encodeToByteArray())
            zip.putNextEntry(ZipEntry("nova.db"))
            zip.write(database.readBytes())
        }
        SQLiteDatabase.deleteDatabase(database)
        return file
    }

    private fun read(file: File) = runBlocking { readNovaFolders(context, file.toUri()) }

    @Test
    fun `drawer folders are read without tabs and automatic folders`() {
        val file = backup(
            "INSERT INTO drawer_groups VALUES (1, 'Apps', 'TAB_APPS', 0), (2, 'Paczki', 'FOLDER_APP_GROUP', 0), " +
                "(3, 'Tools', 'FOLDER_APP_GROUP', 128)",
            "INSERT INTO appgroups VALUES (2, 'test.kurier/.Main#-1'), (3, 'test.zegar/.Main#-1'), " +
                "(2, 'com.teslacoilsw.launcher/FOLDER:-203#-1')",
            "INSERT INTO favorites VALUES (9, 'X', '#Intent;component=test.poczta/test.poczta.Start;end', -202, 0, 10, NULL)",
        )
        val apps = listOf(
            ImportedApp("test.kurier", "test.kurier.Main", true),
            ImportedApp("test.poczta", "test.poczta.Start", false),
        )
        assertEquals(listOf(ImportedFolder("Paczki", apps)), read(file))
    }

    @Test
    fun `home screen folders are used when the drawer has none`() {
        val file = backup(
            "INSERT INTO favorites VALUES (5, 'Gry', NULL, -100, 2, -1, NULL), " +
                "(6, 'Kropki', '#Intent;action=android.intent.action.MAIN;component=test.kropki/.Main;end', 5, 0, -1, NULL)",
        )
        assertEquals(listOf(ImportedFolder("Gry", listOf(ImportedApp("test.kropki", "test.kropki.Main", true)))), read(file))
    }

    @Test
    fun `other files are rejected`() {
        val file = File(context.cacheDir, "other").apply { writeText("not a zip") }
        assertNull(read(file))
    }

    @Test
    fun `imported folders replace suggestions and keep manual settings`() {
        val kurier = AppEntry("test.kurier", "test.kurier.NewMain", "Kurier")
        val poczta = AppEntry("test.poczta", "test.poczta.Main", "Poczta")
        val apps = listOf(kurier, poczta)
        val layout = Layout()
            .withAccepted(listOf(AcceptedFolder(null, "Worek", listOf(kurier))), { "bag" })
            .withPin(poczta, null)
        val imported = ImportedFolder("Paczki", listOf("test.kurier/.Main", "test.poczta/.Main", "test.brak/.Main").map { parseComponent(it)!! })
        val result = layout.withImported(listOf(imported), apps) { "new" }
        assertEquals(listOf("Paczki"), result.folders.map { it.name })
        assertEquals(mapOf(kurier.id to Pin("new"), poczta.id to Pin(null)), result.pins)
    }
}
