package com.kgwlabs.ogar.drawer

import android.graphics.Color
import com.kgwlabs.ogar.home.HomeLayout
import com.kgwlabs.ogar.home.PlacedIcon
import com.kgwlabs.ogar.home.Shortcut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SettingsTest {
    private val layout = Layout(folders = listOf(Folder("f", "Gry", listOf("gra"))), pins = mapOf("0:a/B" to Pin("f")))

    @Test
    fun `automatic background grows only when labels need it`() {
        val light = suggestBackgroundPercent(Color.WHITE, Color.BLACK, listOf(Color.WHITE))
        val dark = suggestBackgroundPercent(Color.WHITE, Color.BLACK, listOf(Color.WHITE, Color.BLACK))
        assertEquals(30, light)
        assertTrue(dark in 55..70)
        assertEquals(100, suggestBackgroundPercent(Color.WHITE, Color.BLACK, emptyList()))
    }

    @Test
    fun `backup comes back unchanged`() {
        val settings = Settings(grid = GridSettings(columns = 4), look = LookSettings(ColorMode.DARK, 40))
        assertEquals(Backup(1, layout, settings), decodeBackup(encodeBackup(layout, settings)))
        val home = HomeLayout(icons = listOf(PlacedIcon(Shortcut(folderId = "f"), 1, 2, 3)), dock = listOf(Shortcut("0:a/B")))
        assertEquals(home, decodeBackup(encodeBackup(layout, settings, home))!!.home)
    }

    @Test
    fun `other files are rejected`() {
        assertNull(decodeBackup("{}"))
        assertNull(decodeBackup("not json"))
        assertNull(decodeBackup("""{"ogarBackup":99,"layout":{},"settings":{}}"""))
    }

    @Test
    fun `odd values are corrected`() {
        val text = """{"ogarBackup":1,"layout":{},"settings":{"grid":{"columns":0,"iconDp":9000},"look":{"colorMode":"PINK"}}}"""
        val settings = decodeBackup(text)!!.settings
        assertEquals(GridSettings(columns = 3, iconDp = 72), settings.grid)
        assertEquals(ColorMode.SYSTEM, settings.look.colorMode)
    }

    @Test
    fun `folders can be mixed with apps`() {
        val apps = listOf("Aparat", "Zegar").map { AppEntry("test.$it", "Main", it) }
        val arranged = arrange(apps, layout)
        fun names(areFirst: Boolean) = drawerItems(arranged, areFirst).map {
            when (it) {
                is DrawerItem.OfApp -> it.app.label
                is DrawerItem.OfFolder -> it.contents.folder.name
            }
        }
        assertEquals(listOf("Gry", "Aparat", "Zegar"), names(true))
        assertEquals(listOf("Aparat", "Gry", "Zegar"), names(false))
    }
}
