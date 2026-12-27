package com.kgwlabs.ogar.drawer

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrangerTest {
    private val polish = labelOrder(Locale.forLanguageTag("pl"))
    private val parcels = Folder("f1", "Paczki", listOf("kurier", "paczkatest"))
    private val travel = Folder("f2", "Dojazdy")

    private fun app(label: String, packageName: String = "test.${normalize(label).replace(" ", "")}", activity: String = "Main") =
        AppEntry(packageName, activity, label)

    private fun ArrangedApps.names(folderId: String) =
        folders.single { it.folder.id == folderId }.apps.map { it.label }

    @Test
    fun `folders and apps follow Polish alphabetical order`() {
        val result = arrange(listOf(app("Zegar"), app("Łąka"), app("Lampa"), app("mapa")), Layout(folders = listOf(parcels, travel)), polish)
        assertEquals(listOf("Dojazdy", "Paczki"), result.folders.map { it.folder.name })
        assertEquals(listOf("Lampa", "Łąka", "mapa", "Zegar"), result.loose.map { it.label })
    }

    @Test
    fun `rule catches a word in the label and a package segment`() {
        val apps = listOf(app("Szybki Kurier"), app("Moje przesyłki", "pl.paczkatest.app"), app("Prokurier"))
        val result = arrange(apps, Layout(folders = listOf(parcels)), polish)
        assertEquals(listOf("Moje przesyłki", "Szybki Kurier"), result.names("f1"))
        assertEquals(listOf("Prokurier"), result.loose.map { it.label })
    }

    @Test
    fun `manual setting beats a rule`() {
        val courier = app("Kurier")
        val base = Layout(folders = listOf(parcels, travel))
        assertEquals(Placement("f1", PlacementSource.RULE), arrange(listOf(courier), base).placements[courier.id])
        assertEquals(
            Placement("f2", PlacementSource.MANUAL),
            arrange(listOf(courier), base.withPin(courier, "f2")).placements[courier.id],
        )
        assertEquals(
            Placement(null, PlacementSource.MANUAL),
            arrange(listOf(courier), base.withPin(courier, null)).placements[courier.id],
        )
    }

    @Test
    fun `more specific rule wins`() {
        val general = Folder("a", "A", listOf("mapa"))
        val exact = Folder("b", "B", listOf("mapa rowerowa"))
        val app = app("Mapa rowerowa")
        assertEquals("b", arrange(listOf(app), Layout(folders = listOf(general, exact))).placements[app.id]?.folderId)
    }

    @Test
    fun `setting survives a launcher activity rename`() {
        val before = app("Notes", "test.notes", "Main")
        val after = app("Notes", "test.notes", "NewMain")
        val layout = Layout(folders = listOf(travel)).withPin(before, "f2")
        assertEquals("f2", arrange(listOf(after), layout).placements[after.id]?.folderId)

        val released = layout.withoutPin(after, listOf(after))
        assertEquals(PlacementSource.NONE, arrange(listOf(after), released).placements[after.id]?.source)
    }

    @Test
    fun `two icons of one package have separate places`() {
        val phone = app("Telefon", "test.phone", "Dial")
        val contacts = app("Kontakty", "test.phone", "Contacts")
        val layout = Layout(folders = listOf(travel)).withPin(phone, "f2")
        val result = arrange(listOf(phone, contacts), layout)
        assertEquals(listOf("Telefon"), result.names("f2"))
        assertEquals(listOf("Kontakty"), result.loose.map { it.label })
    }

    @Test
    fun `deleting a folder returns its apps to the rules`() {
        val courier = app("Kurier")
        val layout = Layout(folders = listOf(parcels, travel)).withPin(courier, "f2").withoutFolder("f2")
        assertEquals(Placement("f1", PlacementSource.RULE), arrange(listOf(courier), layout).placements[courier.id])
    }

    @Test
    fun `selection changes only the switched apps`() {
        val courier = app("Kurier")
        val parcel = app("Paczkatest")
        val clock = app("Zegar")
        val apps = listOf(courier, parcel, clock)
        val layout = Layout(folders = listOf(parcels)).withFolderApps("f1", setOf(courier.id, clock.id), apps)
        assertFalse(courier.id in layout.pins)
        assertEquals(Pin(null), layout.pins[parcel.id])
        assertEquals(Pin("f1"), layout.pins[clock.id])
    }

    @Test
    fun `search ignores diacritics and puts label starts first`() {
        val apps = listOf(app("Moja Łódź"), app("Pogłodzony"), app("Łódź"))
        assertEquals(listOf("Łódź", "Moja Łódź", "Pogłodzony"), search(apps, "lodz", emptyMap()).map { it.label })
        assertTrue(search(apps, "  ", emptyMap()).isEmpty())
        assertTrue(search(apps, "xyz", emptyMap()).isEmpty())
    }

    @Test
    fun `rule words are cleaned up`() {
        assertEquals(listOf("Kurier", "paczka"), parseRuleWords(" Kurier, ,paczka;kurier,-"))
    }

    @Test
    fun `recent launches weigh more than old ones`() {
        val week = 7L * 24 * 60 * 60 * 1000
        val old = app("Stara")
        val fresh = app("Nowa")
        var usage = Usage().withLaunch(old.id, 0).withLaunch(old.id, 0)
        usage = usage.withLaunch(fresh.id, 2 * week)
        val scores = usage.scores(2 * week)
        assertEquals(0.5, scores.getValue(old.id), 1e-9)
        assertEquals(listOf("Nowa", "Stara"), mostUsed(listOf(old, fresh, app("Nigdy")), scores, 5).map { it.label })
    }
}
