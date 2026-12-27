package com.kgwlabs.ogar.home

import kotlin.math.ceil
import kotlinx.serialization.Serializable

const val HOME_PAGES = 3
const val HOME_COLUMNS = 5
const val HOME_ROWS = 8
const val DOCK_SIZE = 6
private const val NO_WIDGET = -1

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

/** What an icon opens: one app or one folder from the drawer. */
@Serializable
data class Shortcut(val appId: String? = null, val folderId: String? = null)

@Serializable
data class PlacedIcon(val shortcut: Shortcut, val page: Int, val column: Int, val row: Int) {
    val area: GridArea get() = GridArea(column, row, 1, 1)
}

/** Something the user can drag. */
sealed interface HomeItem {
    data class OfWidget(val widget: PlacedWidget) : HomeItem
    data class OfIcon(val icon: PlacedIcon) : HomeItem
    data class OfDock(val index: Int) : HomeItem
}

/** Where an icon can be dropped. */
sealed interface IconPlace {
    data class OnPage(val page: Int, val column: Int, val row: Int) : IconPlace
    data class InDock(val index: Int) : IconPlace
}

@Serializable
data class HomeLayout(
    val version: Int = 1,
    val widgets: List<PlacedWidget> = emptyList(),
    val icons: List<PlacedIcon> = emptyList(),
    /** The row of icons visible on every page. Null until it is filled for the first time. */
    val dock: List<Shortcut>? = null,
) {
    val dockIcons: List<Shortcut> get() = dock.orEmpty()

    fun canPlace(id: Int, page: Int, area: GridArea): Boolean =
        area.isInsideGrid && widgets.none { it.id != id && it.page == page && it.area.overlaps(area) } &&
            icons.none { it.page == page && it.area.overlaps(area) }

    /** Unchanged when the place is taken or outside the grid. */
    fun withArea(id: Int, page: Int, area: GridArea): HomeLayout {
        if (!canPlace(id, page, area)) return this
        return copy(widgets = widgets.map { if (it.id == id) it.copy(page = page, area = area) else it })
    }

    fun shortcutOf(item: HomeItem): Shortcut? = when (item) {
        is HomeItem.OfWidget -> null
        is HomeItem.OfIcon -> item.icon.shortcut
        is HomeItem.OfDock -> dockIcons.getOrNull(item.index)
    }

    fun canPlaceIcon(place: IconPlace): Boolean = when (place) {
        is IconPlace.InDock -> true
        is IconPlace.OnPage -> {
            val area = GridArea(place.column, place.row, 1, 1)
            area.isInsideGrid && widgets.none { it.page == place.page && it.area.overlaps(area) }
        }
    }

    /** An icon dropped on another one takes its place, and the other one goes where the first one was. */
    fun withIconMoved(item: HomeItem, place: IconPlace): HomeLayout {
        val shortcut = shortcutOf(item) ?: return this
        if (!canPlaceIcon(place)) return this
        return when (place) {
            is IconPlace.OnPage -> {
                val other = icons.find { it.page == place.page && it.column == place.column && it.row == place.row }
                val placed = PlacedIcon(shortcut, place.page, place.column, place.row)
                when {
                    item is HomeItem.OfIcon && item.icon == other -> this
                    item is HomeItem.OfIcon -> copy(
                        icons = icons - setOfNotNull(item.icon, other) + placed +
                            listOfNotNull(other?.let { item.icon.copy(shortcut = it.shortcut) }),
                    )
                    else -> {
                        val index = (item as HomeItem.OfDock).index
                        val rest = dockIcons.toMutableList().apply {
                            if (other == null) removeAt(index) else set(index, other.shortcut)
                        }
                        copy(icons = icons - setOfNotNull(other) + placed, dock = rest)
                    }
                }
            }
            is IconPlace.InDock -> {
                val changed = dockIcons.toMutableList()
                when {
                    item is HomeItem.OfDock -> {
                        changed.removeAt(item.index)
                        changed.add(place.index.coerceIn(0, changed.size), shortcut)
                        copy(dock = changed)
                    }
                    changed.size < DOCK_SIZE -> {
                        changed.add(place.index.coerceIn(0, changed.size), shortcut)
                        copy(icons = icons - (item as HomeItem.OfIcon).icon, dock = changed)
                    }
                    else -> {
                        val icon = (item as HomeItem.OfIcon).icon
                        val other = changed.set(place.index.coerceIn(0, changed.lastIndex), shortcut)
                        copy(icons = icons - icon + icon.copy(shortcut = other), dock = changed)
                    }
                }
            }
        }
    }

    fun withoutIcon(item: HomeItem): HomeLayout = when (item) {
        is HomeItem.OfWidget -> this
        is HomeItem.OfIcon -> copy(icons = icons - item.icon)
        is HomeItem.OfDock -> copy(dock = dockIcons.filterIndexed { index, _ -> index != item.index })
    }

    /**
     * Replaces the icons and the dock with those from [saved] and keeps the widgets of this phone. An icon
     * whose place is taken by a widget goes to a free one, and is left out only when all pages are full.
     */
    fun withIconsFrom(saved: HomeLayout): HomeLayout {
        val known = saved.icons.filter { it.page in 0 until HOME_PAGES }
        var result = copy(icons = emptyList(), dock = saved.dock?.take(DOCK_SIZE) ?: dock)
        val moved = mutableListOf<PlacedIcon>()
        for (icon in known) {
            if (result.canPlace(NO_WIDGET, icon.page, icon.area)) {
                result = result.copy(icons = result.icons + icon)
            } else {
                moved += icon
            }
        }
        for (icon in moved) result = result.withNewIcon(icon.shortcut, icon.page) ?: break
        return result
    }

    /** Puts an icon in the first free cell, starting from [page]. Null when all pages are full. */
    fun withNewIcon(shortcut: Shortcut, page: Int): HomeLayout? {
        for (candidate in pagesFrom(page)) {
            val area = freeArea(NO_WIDGET, candidate, 1, 1) ?: continue
            return copy(icons = icons + PlacedIcon(shortcut, candidate, area.column, area.row))
        }
        return null
    }

    /**
     * Puts a new widget in the first free place, starting from [page]. A widget that fits nowhere
     * in its own size is made smaller. Null when all pages are full.
     */
    fun withNewWidget(id: Int, page: Int, width: Int, height: Int): HomeLayout? {
        val sizes = generateSequence(width.coerceIn(1, HOME_COLUMNS) to height.coerceIn(1, HOME_ROWS)) { (w, h) ->
            if (w == 1 && h == 1) null else (w - 1).coerceAtLeast(1) to (h - 1).coerceAtLeast(1)
        }
        for ((w, h) in sizes) {
            for (candidate in pagesFrom(page)) {
                val area = freeArea(id, candidate, w, h) ?: continue
                return copy(widgets = widgets + PlacedWidget(id, candidate, area))
            }
        }
        return null
    }

    private fun pagesFrom(page: Int) = (page until HOME_PAGES) + (0 until page)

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
