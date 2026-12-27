package com.kgwlabs.ogar.drawer

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JsonStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val layout = Layout(folders = listOf(Folder("f", "Gry", listOf("gra"))), pins = mapOf("0:a/B" to Pin("f"), "0:c/D" to Pin()))

    @Test
    fun `saved layout comes back unchanged`() {
        val file = File(temporary.root, "layout.json")
        JsonStore(file, Layout.serializer(), Layout()).write(layout)
        assertEquals(layout, JsonStore(file, Layout.serializer(), Layout()).read())
    }

    @Test
    fun `missing file gives the default layout`() {
        assertEquals(Layout(), JsonStore(File(temporary.root, "missing.json"), Layout.serializer(), Layout()).read())
    }

    @Test
    fun `damaged file is kept`() {
        val file = File(temporary.root, "layout.json").apply { writeText("{\"folders\":[") }
        assertEquals(Layout(), JsonStore(file, Layout.serializer(), Layout()).read())
        assertTrue(File(file.path + ".damaged").exists())
    }
}
