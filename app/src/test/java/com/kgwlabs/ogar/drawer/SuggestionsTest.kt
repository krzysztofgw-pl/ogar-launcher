package com.kgwlabs.ogar.drawer

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SuggestionsTest {
    private var nextId = 0

    private fun app(label: String, packageName: String = "test.x${nextId++}", category: Int = -1) =
        AppEntry(packageName, "Main", label, systemCategory = category)

    private val shops = listOf(app("Sklep Alfa"), app("Zakupy Beta"), app("Shop Gamma"))

    @Test
    fun `the category declared by the author does not decide`() {
        assertNull(findTopic(app("Alfa", category = ApplicationInfo.CATEGORY_PRODUCTIVITY)))
        assertNull(findTopic(app("Alfa", category = ApplicationInfo.CATEGORY_MAPS)))
        assertEquals(AppTopic.FINANCE, findTopic(app("Bank Testowy", category = ApplicationInfo.CATEGORY_MAPS)))
        assertEquals(AppTopic.GAMES, findTopic(app("Bank Tycoon", category = ApplicationInfo.CATEGORY_GAME)))
    }

    @Test
    fun `words match whole or by a marked prefix only`() {
        assertNull(findTopic(app("Grafik")))
        assertNull(findTopic(app("Mapowanie")))
        assertEquals(AppTopic.PARCELS, findTopic(app("Paczkomaty")))
    }

    @Test
    fun `contradicting clues leave the app outside folders`() {
        assertNull(findTopic(app("Bank Pizza")))
        assertEquals(AppTopic.WEATHER, findTopic(app("Mapa nieba")))
    }

    @Test
    fun `a small detailed topic joins the broader one`() {
        val apps = listOf(app("Chrome"), app("Firefox"), app("Kalkulator"))
        assertEquals(AppTopic.TOOLS, suggestFolders(arrange(apps, Layout())).single().topic)
        val more = apps + listOf(app("Opera"), app("Zegar"), app("Latarka"))
        assertEquals(setOf(AppTopic.TOOLS, AppTopic.BROWSERS), suggestFolders(arrange(more, Layout())).map { it.topic }.toSet())
        // The user keeps browsers together with tools, so a separate folder is not pushed.
        val tools = Layout(folders = listOf(Folder("t", "Narzędzia")))
        assertEquals("t", suggestFolders(arrange(more, tools)).single().folderId)
    }

    @Test
    fun `suggestions can be made again without losing manual settings`() {
        val layout = Layout(folders = listOf(Folder("mine", "Moje")))
            .withAccepted(listOf(AcceptedFolder(null, "Worek", shops)), { "bag" })
            .withPin(shops[0], "mine")
        val base = layout.withoutSuggestions(shops)
        assertEquals(listOf("mine"), base.folders.map { it.id })
        assertEquals(setOf(shops[0].id), base.pins.keys)
    }

    @Test
    fun `new folder needs three apps and skips decided ones`() {
        val layout = Layout()
        assertEquals(shops.toSet(), suggestFolders(arrange(shops, layout)).single().apps.toSet())
        assertTrue(suggestFolders(arrange(shops.take(2), layout)).isEmpty())
        assertTrue(suggestFolders(arrange(shops, layout.withPin(shops[0], null))).isEmpty())
    }

    @Test
    fun `existing folder is recognized by name or contents`() {
        val byName = Layout(folders = listOf(Folder("z", "Moje zakupy")))
        assertEquals("z", suggestFolders(arrange(shops.take(1), byName)).single().folderId)

        val byContents = Layout(folders = listOf(Folder("s", "Różne"))).withPin(shops[0], "s").withPin(shops[1], "s")
        assertEquals("s", suggestFolders(arrange(shops, byContents)).single().folderId)
    }

    @Test
    fun `accepted suggestion yields to a rule and to a manual setting`() {
        val accepted = Layout().withAccepted(listOf(AcceptedFolder(null, " Sklepy ", shops)), { "new" })
        assertEquals("Sklepy", accepted.folders.single().name)
        assertEquals(Placement("new", PlacementSource.SUGGESTION), arrange(shops, accepted).placements[shops[0].id])

        val withRule = accepted.withFolder(Folder("r", "Alfa", listOf("alfa")))
        assertEquals(Placement("r", PlacementSource.RULE), arrange(shops, withRule).placements[shops[0].id])

        val manual = withRule.withPin(shops[0], null)
        assertEquals(Placement(null, PlacementSource.MANUAL), arrange(shops, manual).placements[shops[0].id])
    }

    @Test
    fun `accepting reuses a folder with the same name and ignores empty ones`() {
        val layout = Layout(folders = listOf(Folder("z", "Zakupy")))
        val result = layout.withAccepted(
            listOf(AcceptedFolder(null, "zakupy", shops), AcceptedFolder(null, "Puste", emptyList())),
            { "new" },
        )
        assertEquals(listOf("z"), result.folders.map { it.id })
    }

    @Test
    fun `only unknown apps get a card`() {
        val layout = Layout(folders = listOf(Folder("z", "Zakupy")))
        val suggestions = suggestFolders(arrange(shops, layout))
        assertNull(suggestForNewApp(suggestions, layout, SuggestionHistory()))
        val known = SuggestionHistory(shops.drop(1).mapTo(HashSet()) { it.packageKey })
        assertEquals(shops[0], suggestForNewApp(suggestions, layout, known)?.app)
        val all = SuggestionHistory(shops.mapTo(HashSet()) { it.packageKey })
        assertNull(suggestForNewApp(suggestions, layout, all))
    }
}
