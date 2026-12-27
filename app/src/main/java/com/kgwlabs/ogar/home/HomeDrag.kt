package com.kgwlabs.ogar.home

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.roundToInt

internal val PagePadding = 8.dp
internal val WidgetButton = 36.dp
internal val IconButtonSize = 24.dp
private val PageTurnEdge = 20.dp

/**
 * A widget or an icon carried by a finger. The finger is followed by the whole screen and not by the
 * item, so that the item can go to another page or to the dock. Positions are counted from [root].
 */
@Stable
class HomeDrag(density: Density) {
    private val padding = with(density) { PagePadding.toPx() }
    private val widgetButton = with(density) { (WidgetButton + 4.dp).toPx() }
    private val iconButton = with(density) { IconButtonSize.toPx() }
    private val edge = with(density) { PageTurnEdge.toPx() }

    var root by mutableStateOf(Offset.Zero)
    /** Both in the window. */
    var pages by mutableStateOf(Rect.Zero)
    var dock by mutableStateOf(Rect.Zero)

    var item by mutableStateOf<HomeItem?>(null)
        private set
    private var finger by mutableStateOf(Offset.Zero)
    /** From the corner of the item to the finger. */
    private var grip = Offset.Zero

    val cell: Size get() = Size((pages.width - 2 * padding) / HOME_COLUMNS, (pages.height - 2 * padding) / HOME_ROWS)
    private val gridCorner: Offset get() = pages.topLeft - root + Offset(padding, padding)
    val itemCorner: Offset get() = finger - grip

    /** -1 or 1 when the finger waits at the edge of the screen. */
    val pageTurn: Int by derivedStateOf {
        when {
            item == null || isOverDock -> 0
            finger.x < pages.left - root.x + edge -> -1
            finger.x > pages.right - root.x - edge -> 1
            else -> 0
        }
    }
    val isOverDock: Boolean get() = item !is HomeItem.OfWidget && dock.contains(finger + root)

    fun cornerOf(area: GridArea): Offset = gridCorner + Offset(area.column * cell.width, area.row * cell.height)

    /** How far a widget is from its own place. */
    fun shift(area: GridArea): Offset = itemCorner - cornerOf(area)

    fun start(item: HomeItem, down: Offset) {
        val corner = when (item) {
            is HomeItem.OfWidget -> cornerOf(item.widget.area)
            is HomeItem.OfIcon -> cornerOf(item.icon.area)
            // The copy under the finger is as large as a cell, whatever the width of a place in the dock.
            is HomeItem.OfDock -> down - Offset(cell.width / 2, cell.height / 2)
        }
        grip = down - corner
        finger = down
        this.item = item
    }

    fun moveTo(position: Offset) {
        finger = position
    }

    fun stop() {
        item = null
    }

    /** The item that can be dragged from [position]. Its buttons are left alone. */
    fun itemAt(position: Offset, layout: HomeLayout, page: Int, canReconfigure: (Int) -> Boolean): HomeItem? {
        if (dock.contains(position + root)) {
            val count = layout.dockIcons.size
            if (count == 0) return null
            val width = dock.width / count
            val x = position.x + root.x - dock.left
            val index = (x / width).toInt().coerceIn(0, count - 1)
            val buttonLeft = index * width + (width + cell.width) / 2 - iconButton
            if (x > buttonLeft && position.y + root.y - dock.top < iconButton) return null
            return HomeItem.OfDock(index)
        }
        for (widget in layout.widgets.filter { it.page == page }) {
            val area = Rect(cornerOf(widget.area), Size(widget.area.width * cell.width, widget.area.height * cell.height))
            if (!area.contains(position)) continue
            val isAtRight = position.x > area.right - widgetButton
            val isOnButton = isAtRight && (position.y < area.top + widgetButton || position.y > area.bottom - widgetButton) ||
                position.x < area.left + widgetButton && position.y < area.top + widgetButton && canReconfigure(widget.id)
            return if (isOnButton) null else HomeItem.OfWidget(widget)
        }
        for (icon in layout.icons.filter { it.page == page }) {
            val area = Rect(cornerOf(icon.area), cell)
            if (!area.contains(position)) continue
            val isOnButton = position.x > area.right - iconButton && position.y < area.top + iconButton
            return if (isOnButton) null else HomeItem.OfIcon(icon)
        }
        return null
    }

    fun widgetTarget(widget: PlacedWidget): GridArea {
        val position = itemCorner - gridCorner
        return widget.area.copy(
            column = (position.x / cell.width).roundToInt(),
            row = (position.y / cell.height).roundToInt(),
        )
    }

    fun iconTarget(item: HomeItem, layout: HomeLayout, page: Int): IconPlace {
        if (isOverDock) {
            val count = layout.dockIcons.size
            // A new icon needs a place of its own, unless the dock is full.
            val places = if (item is HomeItem.OfDock || count == DOCK_SIZE) count else count + 1
            val x = finger.x + root.x - dock.left
            return IconPlace.InDock((x / dock.width * places).toInt().coerceIn(0, places - 1))
        }
        val position = finger - gridCorner
        return IconPlace.OnPage(page, floor(position.x / cell.width).toInt(), floor(position.y / cell.height).toInt())
    }
}

/** Takes the finger before the pages and the widgets do, but only once it moves. */
internal suspend fun PointerInputScope.detectItemDrags(
    drag: HomeDrag,
    findItem: (Offset) -> HomeItem?,
    onDrop: (HomeItem) -> Unit,
) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
    val item = findItem(down.position) ?: return@awaitEachGesture
    try {
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.find { it.id == down.id } ?: break
            if (drag.item == null) {
                if (!change.pressed) break
                if ((change.position - down.position).getDistance() < viewConfiguration.touchSlop) continue
                drag.start(item, down.position)
            }
            drag.moveTo(change.position)
            change.consume()
            if (!change.pressed) {
                onDrop(item)
                break
            }
        }
    } finally {
        drag.stop()
    }
}
