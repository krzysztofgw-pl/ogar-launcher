package com.kgwlabs.ogar.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class HomeLayoutTest {
    @Test
    fun `new widgets fill free places and then the next page`() {
        val layout = HomeLayout().withNewWidget(1, 0, 5, 3)!!.withNewWidget(2, 0, 2, 5)!!.withNewWidget(3, 0, 4, 4)!!
        assertEquals(
            listOf(
                PlacedWidget(1, 0, GridArea(0, 0, 5, 3)),
                PlacedWidget(2, 0, GridArea(0, 3, 2, 5)),
                PlacedWidget(3, 1, GridArea(0, 0, 4, 4)),
            ),
            layout.widgets,
        )
    }

    @Test
    fun `a widget shrinks when its size fits nowhere`() {
        val full = (0 until HOME_PAGES).fold(HomeLayout()) { layout, page -> layout.withNewWidget(page, page, 5, 6)!! }
        assertEquals(GridArea(0, 6, 4, 2), full.withNewWidget(9, 1, 5, 3)!!.widgets.last().area)
    }

    @Test
    fun `full pages take no more widgets`() {
        val full = (0 until HOME_PAGES).fold(HomeLayout()) { layout, page -> layout.withNewWidget(page, page, 9, 9)!! }
        assertNull(full.withNewWidget(9, 0, 1, 1))
    }

    @Test
    fun `widgets do not overlap or leave the page`() {
        val layout = HomeLayout().withNewWidget(1, 0, 5, 3)!!.withNewWidget(2, 0, 2, 2)!!
        assertSame(layout, layout.withArea(2, 0, GridArea(0, 2, 2, 2)))
        assertSame(layout, layout.withArea(2, 0, GridArea(4, 5, 2, 2)))
        assertEquals(GridArea(3, 6, 2, 2), layout.withArea(2, 0, GridArea(3, 6, 2, 2)).widgets.last().area)
    }

    @Test
    fun `size in cells comes from the widget or from its minimum size`() {
        assertEquals(4, cellsFor(4, 40f, 76f, HOME_COLUMNS))
        assertEquals(3, cellsFor(0, 180f, 76f, HOME_COLUMNS))
        assertEquals(HOME_COLUMNS, cellsFor(0, 900f, 76f, HOME_COLUMNS))
    }

    private fun app(id: String) = Shortcut(appId = id)

    @Test
    fun `icons share pages with widgets`() {
        val layout = HomeLayout().withNewWidget(1, 0, 5, 7)!!.withNewIcon(app("a"), 0)!!.withNewIcon(app("b"), 0)!!
        assertEquals(listOf(PlacedIcon(app("a"), 0, 0, 7), PlacedIcon(app("b"), 0, 1, 7)), layout.icons)
        val item = HomeItem.OfIcon(layout.icons[0])
        assertSame(layout, layout.withIconMoved(item, IconPlace.OnPage(0, 2, 2)))
        assertSame(layout, layout.withArea(1, 0, GridArea(0, 1, 5, 7)))
        val full = layout.withNewWidget(2, 1, 5, 8)!!.withNewWidget(3, 2, 5, 8)!!
        val filled = (0 until 3).fold(full) { all, id -> all.withNewIcon(app("$id"), 1)!! }
        assertNull(filled.withNewIcon(app("c"), 0))
    }

    @Test
    fun `an icon dropped on another one changes places with it`() {
        val layout = HomeLayout(icons = listOf(PlacedIcon(app("a"), 0, 0, 0), PlacedIcon(app("b"), 1, 3, 3)))
        val moved = layout.withIconMoved(HomeItem.OfIcon(layout.icons[0]), IconPlace.OnPage(1, 3, 3))
        assertEquals(setOf(PlacedIcon(app("a"), 1, 3, 3), PlacedIcon(app("b"), 0, 0, 0)), moved.icons.toSet())
        assertSame(layout, layout.withIconMoved(HomeItem.OfIcon(layout.icons[0]), IconPlace.OnPage(0, 0, 0)))
    }

    @Test
    fun `icons move between the dock and the pages`() {
        val dock = listOf("a", "b", "c").map(::app)
        val icon = PlacedIcon(app("x"), 0, 2, 2)
        val layout = HomeLayout(icons = listOf(icon), dock = dock)
        fun names(changed: HomeLayout) = changed.dockIcons.joinToString("") { it.appId!! } to changed.icons.joinToString("") { it.shortcut.appId!! }

        assertEquals("bca" to "x", names(layout.withIconMoved(HomeItem.OfDock(0), IconPlace.InDock(2))))
        assertEquals("abxc" to "", names(layout.withIconMoved(HomeItem.OfIcon(icon), IconPlace.InDock(2))))
        assertEquals("ac" to "xb", names(layout.withIconMoved(HomeItem.OfDock(1), IconPlace.OnPage(0, 0, 0))))
        assertEquals("axc" to "b", names(layout.withIconMoved(HomeItem.OfDock(1), IconPlace.OnPage(0, 2, 2))))
        val full = layout.copy(dock = "abcdef".map { app("$it") })
        assertEquals("xbcdef" to "a", names(full.withIconMoved(HomeItem.OfIcon(icon), IconPlace.InDock(0))))
        assertEquals("ab" to "x", names(layout.withoutIcon(HomeItem.OfDock(2))))
    }

    @Test
    fun `restored icons keep the widgets and move out of their way`() {
        val maps = Shortcut(appId = "maps")
        val notes = Shortcut(appId = "notes")
        val games = Shortcut(folderId = "games")
        val saved = HomeLayout(
            widgets = listOf(PlacedWidget(9, 1, GridArea(0, 0, 5, 8))),
            icons = listOf(PlacedIcon(maps, 0, 0, 0), PlacedIcon(notes, 0, 4, 7), PlacedIcon(games, 7, 0, 0)),
            dock = List(DOCK_SIZE + 1) { Shortcut(appId = "app $it") },
        )
        val widget = PlacedWidget(3, 0, GridArea(0, 0, 5, 1))
        val restored = HomeLayout(widgets = listOf(widget), icons = listOf(PlacedIcon(games, 0, 4, 7))).withIconsFrom(saved)

        assertEquals(listOf(widget), restored.widgets)
        assertEquals(listOf(PlacedIcon(notes, 0, 4, 7), PlacedIcon(maps, 0, 0, 1)), restored.icons)
        assertEquals(DOCK_SIZE, restored.dockIcons.size)
    }
}
