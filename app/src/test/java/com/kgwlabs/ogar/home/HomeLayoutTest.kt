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
        assertSame(layout, layout.withArea(2, GridArea(0, 2, 2, 2)))
        assertSame(layout, layout.withArea(2, GridArea(4, 5, 2, 2)))
        assertEquals(GridArea(3, 6, 2, 2), layout.withArea(2, GridArea(3, 6, 2, 2)).widgets.last().area)
    }

    @Test
    fun `size in cells comes from the widget or from its minimum size`() {
        assertEquals(4, cellsFor(4, 40f, 76f, HOME_COLUMNS))
        assertEquals(3, cellsFor(0, 180f, 76f, HOME_COLUMNS))
        assertEquals(HOME_COLUMNS, cellsFor(0, 900f, 76f, HOME_COLUMNS))
    }
}
