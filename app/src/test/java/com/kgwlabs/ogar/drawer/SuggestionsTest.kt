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
    fun `name beats package and the declared category is a fallback`() {
        assertEquals(AppCategory.FINANCE, categorize(app("Bank Testowy", "test.shop", ApplicationInfo.CATEGORY_NEWS)))
        assertEquals(AppCategory.SHOPPING, categorize(app("Alfa", "test.shop")))
        assertEquals(AppCategory.MEDIA, categorize(app("Alfa", "test.alfa", ApplicationInfo.CATEGORY_AUDIO)))
        assertEquals(AppCategory.GAMES, categorize(app("Bank Tycoon", category = ApplicationInfo.CATEGORY_GAME)))
        assertNull(categorize(app("Alfa", "com.google.android.apps.alfa")))
    }

    @Test
    fun `words match whole or by a marked prefix only`() {
        assertNull(categorize(app("Grafik")))
        assertNull(categorize(app("Mapowanie")))
        assertEquals(AppCategory.PARCELS, categorize(app("Paczkomaty")))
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
