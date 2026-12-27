package com.kgwlabs.ogar.home

import kotlin.math.ceil
import kotlinx.serialization.Serializable

const val HOME_PAGES = 3
const val HOME_COLUMNS = 5
const val HOME_ROWS = 8

/** Position and size on a page, counted in cells. */
@Serializable
data class GridArea(val column: Int, val row: Int, val width: Int, val height: Int) {
    val isInsideGrid: Boolean
        get() = column >= 0 && row >= 0 && width > 0 && height > 0 &&
            column + width <= HOME_COLUMNS && row + height <= HOME_ROWS

    fun overlaps(other: GridArea): Boolean =
        column < other.column + other.width && other.column < column + width &&
            row < other.row + other.height && other.row < row + height
}

@Serializable
data class PlacedWidget(
    /** Number given by Android. It is valid only on this phone and only for this installation. */
    val id: Int,
    val page: Int,
    val area: GridArea,
)

@Serializable
data class HomeLayout(val version: Int = 1, val widgets: List<PlacedWidget> = emptyList()) {
    fun canPlace(id: Int, page: Int, area: GridArea): Boolean =
        area.isInsideGrid && widgets.none { it.id != id && it.page == page && it.area.overlaps(area) }

    /** Unchanged when the place is taken or outside the grid. */
    fun withArea(id: Int, area: GridArea): HomeLayout {
        val widget = widgets.find { it.id == id } ?: return this
        if (!canPlace(id, widget.page, area)) return this
        return copy(widgets = widgets.map { if (it.id == id) it.copy(area = area) else it })
    }

    /**
     * Puts a new widget in the first free place, starting from [page]. A widget that fits nowhere
     * in its own size is made smaller. Null when all pages are full.
     */
    fun withNewWidget(id: Int, page: Int, width: Int, height: Int): HomeLayout? {
        val pages = (page until HOME_PAGES) + (0 until page)
        val sizes = generateSequence(width.coerceIn(1, HOME_COLUMNS) to height.coerceIn(1, HOME_ROWS)) { (w, h) ->
            if (w == 1 && h == 1) null else (w - 1).coerceAtLeast(1) to (h - 1).coerceAtLeast(1)
        }
        for ((w, h) in sizes) {
            for (candidate in pages) {
                val area = freeArea(id, candidate, w, h) ?: continue
                return copy(widgets = widgets + PlacedWidget(id, candidate, area))
            }
        }
        return null
    }

    private fun freeArea(id: Int, page: Int, width: Int, height: Int): GridArea? {
        for (row in 0..HOME_ROWS - height) {
            for (column in 0..HOME_COLUMNS - width) {
                val area = GridArea(column, row, width, height)
                if (canPlace(id, page, area)) return area
            }
        }
        return null
    }
}

/** Cells needed for a widget. Newer widgets name the number of cells themselves. */
fun cellsFor(targetCells: Int, minSizeDp: Float, cellDp: Float, max: Int): Int {
    val cells = if (targetCells > 0) targetCells else ceil(minSizeDp / cellDp).toInt()
    return cells.coerceIn(1, max)
}
