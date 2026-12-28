package com.kgwlabs.ogar.home

import android.R as AndroidR
import android.appwidget.AppWidgetProviderInfo
import android.os.Bundle
import android.util.SizeF
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.AppEntry
import com.kgwlabs.ogar.drawer.DrawerState
import com.kgwlabs.ogar.drawer.Folder
import com.kgwlabs.ogar.drawer.FolderContents
import com.kgwlabs.ogar.drawer.FolderPanel
import com.kgwlabs.ogar.drawer.IconSource
import com.kgwlabs.ogar.drawer.LocalLabelShadow
import com.kgwlabs.ogar.drawer.LocalTileStyle
import com.kgwlabs.ogar.drawer.TileStyle
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val WidgetGap = 4.dp
private const val PAGE_TURN_MS = 700L
private const val LABEL_ROOM_DP = 34
private const val MIN_ICON_DP = 32
/** The same in both modes, so that arranging does not change the size of the pages. */
private val PageRowHeight = 48.dp

/** Apps and folders for the icons, and what can be done with them. */
class HomeApps(
    val state: DrawerState,
    val icons: IconSource,
    val isWallpaperDark: Boolean,
    val onLaunch: (AppEntry) -> Unit,
    val onOptions: (AppEntry) -> Unit,
    val onEditFolder: (Folder) -> Unit,
    val onPickApps: (Folder) -> Unit,
) {
    private val appsById = (state.apps + state.hiddenApps).associateBy { it.id }
    private val foldersById = state.arranged.folders.associateBy { it.folder.id }

    fun app(shortcut: Shortcut): AppEntry? = appsById[shortcut.appId]
    fun folder(shortcut: Shortcut): FolderContents? = foldersById[shortcut.folderId]
}

private enum class Picking { WIDGET, ICONS }

/**
 * Pages with widgets and icons, with the search bar and the dock below them. [widgetContent] draws one widget and
 * reports a finger held on it. [onPlainChange] hears false while something covers the pages or they are arranged.
 */
@Composable
fun HomeScreen(
    state: HomeState,
    actions: HomeActions,
    apps: HomeApps,
    homePress: HomePress? = null,
    onPlainChange: (Boolean) -> Unit = {},
    onAdd: (WidgetChoice, page: Int) -> Unit,
    onOpenDrawer: () -> Unit,
    onSearch: () -> Unit,
    canReconfigure: (id: Int) -> Boolean,
    onReconfigure: (id: Int) -> Unit,
    preview: suspend (WidgetChoice, maxSizePx: Int) -> ImageBitmap?,
    widgetContent: @Composable (PlacedWidget, onHold: () -> Unit, Modifier) -> Unit,
) {
    var isEditing by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf<Picking?>(null) }
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    val pager = rememberPagerState { HOME_PAGES }
    val snackbar = remember { SnackbarHostState() }
    val density = LocalDensity.current
    val drag = remember(density) { HomeDrag(density) }
    val layout = state.layout

    BackHandler(enabled = isEditing) { isEditing = false }
    MessageEffect(state.message, snackbar, actions)
    LaunchedEffect(homePress) {
        if (homePress == null) return@LaunchedEffect
        isEditing = false
        picking = null
        openFolderId = null
        if (homePress.wasVisible) pager.animateScrollToPage(0)
    }
    val isPlain = !isEditing && picking == null && openFolderId == null
    LaunchedEffect(isPlain) { onPlainChange(isPlain) }
    // Holding something at the edge of the screen turns the page.
    val turn = drag.pageTurn
    LaunchedEffect(turn) {
        while (turn != 0) {
            delay(PAGE_TURN_MS)
            pager.animateScrollToPage((pager.currentPage + turn).coerceIn(0, HOME_PAGES - 1))
        }
    }

    val grid = apps.state.settings.grid
    // A cell also has to hold the label.
    val roomDp = with(density) { drag.cell.height.toDp() }.value.toInt() - LABEL_ROOM_DP
    val iconDp = grid.iconDp.coerceAtMost(if (roomDp > 0) roomDp.coerceAtLeast(MIN_ICON_DP) else grid.iconDp)
    val tileStyle = remember(grid, apps.state.settings.folders) {
        TileStyle(grid.copy(iconDp = iconDp, labelLines = grid.labelLines.coerceAtMost(1)), apps.state.settings.folders)
    }
    val onOpen: (Shortcut) -> Unit = { shortcut ->
        apps.app(shortcut)?.let(apps.onLaunch)
        apps.folder(shortcut)?.let { openFolderId = it.folder.id }
    }

    val latestLayout by rememberUpdatedState(layout)
    val onDrop by rememberUpdatedState { item: HomeItem ->
        if (item is HomeItem.OfWidget) {
            actions.moveWidget(item.widget.id, pager.currentPage, drag.widgetTarget(item.widget))
        } else {
            actions.moveIcon(item, drag.iconTarget(item, latestLayout, pager.currentPage))
        }
    }
    CompositionLocalProvider(LocalTileStyle provides tileStyle) {
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { drag.root = it.positionInWindow() }
                .pointerInput(isEditing, picking) {
                    if (isEditing && picking == null) {
                        detectItemDrags(drag, { drag.itemAt(it, latestLayout, pager.currentPage, canReconfigure) }) { onDrop(it) }
                    }
                },
        ) {
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    Column {
                        if (isEditing) {
                            EditBar(
                                onAddWidget = { picking = Picking.WIDGET },
                                onAddIcons = { picking = Picking.ICONS },
                                onDone = { isEditing = false },
                            )
                        }
                        OnWallpaper(apps.isWallpaperDark) {
                            if (!isEditing) PageRow(pager.currentPage, onOpenDrawer)
                            HomeSearchBar(
                                search = apps.state.settings.home.search,
                                isEditing = isEditing,
                                onOpen = onSearch,
                                onHold = { isEditing = true },
                            )
                            Dock(
                                layout = layout,
                                apps = apps,
                                drag = drag,
                                isEditing = isEditing,
                                onOpen = onOpen,
                                onHold = { isEditing = true },
                                onRemove = { actions.removeIcon(HomeItem.OfDock(it)) },
                            )
                        }
                    }
                },
            ) { padding ->
                // All pages stay ready, because a widget created again on every swipe would blink.
                HorizontalPager(
                    state = pager,
                    beyondViewportPageCount = HOME_PAGES - 1,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .onGloballyPositioned {
                            drag.pages = Rect(it.positionInWindow(), it.size.toSize())
                            val cell = with(density) { DpSize(drag.cell.width.toDp(), drag.cell.height.toDp()) }
                            actions.setCellSize(cell.width.value, cell.height.value)
                        },
                ) { page ->
                    BoxWithConstraints(
                        Modifier
                            .fillMaxSize()
                            .padding(PagePadding)
                            .pointerInput(Unit) { detectTapGestures(onLongPress = { isEditing = true }) },
                    ) {
                        val cell = DpSize(maxWidth / HOME_COLUMNS, maxHeight / HOME_ROWS)
                        val isEmpty = layout.widgets.isEmpty() && layout.icons.isEmpty()
                        if (state.isLoaded && isEmpty && page == 0 && !isEditing) EmptyHint(Modifier.align(Alignment.Center))
                        DropTarget(drag, layout, page, isCurrent = page == pager.currentPage, cell)
                        for (widget in layout.widgets.filter { it.page == page }) {
                            key(widget.id) {
                                WidgetTile(
                                    widget = widget,
                                    cell = cell,
                                    isEditing = isEditing,
                                    drag = drag,
                                    isPageVisible = page == pager.currentPage,
                                    canPlace = { layout.canPlace(widget.id, page, it) },
                                    onResize = { actions.moveWidget(widget.id, page, it) },
                                    onRemove = { actions.remove(widget.id) },
                                    onReconfigure = if (canReconfigure(widget.id)) ({ onReconfigure(widget.id) }) else null,
                                ) { widgetContent(widget, { isEditing = true }, Modifier.fillMaxSize()) }
                            }
                        }
                        OnWallpaper(apps.isWallpaperDark) {
                            for (icon in layout.icons.filter { it.page == page }) {
                                key(icon) {
                                    val item = HomeItem.OfIcon(icon)
                                    HomeIcon(
                                        shortcut = icon.shortcut,
                                        apps = apps,
                                        isEditing = isEditing,
                                        isDragged = drag.item == item,
                                        onOpen = onOpen,
                                        onHold = { isEditing = true },
                                        onRemove = { actions.removeIcon(item) },
                                        modifier = Modifier.gridArea(icon.area, cell),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OnWallpaper(apps.isWallpaperDark) { DraggedItem(drag, layout, apps, pager.currentPage) }
            FolderPanel(
                contents = apps.state.arranged.folders.find { it.folder.id == openFolderId },
                icons = apps.icons,
                iconEpoch = apps.state.iconEpoch,
                onClose = { openFolderId = null },
                onOpen = {
                    openFolderId = null
                    apps.onLaunch(it)
                },
                onOptions = apps.onOptions,
                onEdit = apps.onEditFolder,
                onAddApps = apps.onPickApps,
            )
        }
    }

    when (picking) {
        Picking.WIDGET -> WidgetPicker(
            choices = state.choices,
            onOpen = actions::findChoices,
            preview = preview,
            onPick = {
                picking = null
                onAdd(it, pager.currentPage)
            },
            onDismiss = { picking = null },
        )
        Picking.ICONS -> IconPicker(
            apps = apps,
            onSave = {
                picking = null
                actions.addIcons(it, pager.currentPage)
            },
            onDismiss = { picking = null },
        )
        null -> Unit
    }
}

@Composable
private fun MessageEffect(message: HomeMessage?, snackbar: SnackbarHostState, actions: HomeActions) {
    val resources = LocalResources.current
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = resources.getString(message.text),
            actionLabel = message.removed?.let { resources.getString(R.string.undo) },
            duration = if (message.removed != null) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        // The widget must be back in the layout before the message goes away, otherwise it is deleted for good.
        if (result == SnackbarResult.ActionPerformed) message.removed?.let(actions::restore)
        actions.messageShown(message)
    }
}

@Composable
private fun EmptyHint(modifier: Modifier) {
    Surface(modifier.padding(24.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Text(stringResource(R.string.home_empty), Modifier.padding(20.dp), textAlign = TextAlign.Center)
    }
}

/** Text and icons drawn straight on the wallpaper. */
@Composable
private fun OnWallpaper(isDark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalContentColor provides if (isDark) Color.White else Color.Black,
        LocalLabelShadow provides Shadow(if (isDark) Color.Black.copy(alpha = 0.7f) else Color.White, blurRadius = 6f),
        content = content,
    )
}

@Composable
private fun EditBar(onAddWidget: () -> Unit, onAddIcons: () -> Unit, onDone: () -> Unit) {
    // Its own background, as the wallpaper can have any color.
    Surface(modifier = Modifier.fillMaxWidth().height(PageRowHeight), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onAddWidget) { Text(stringResource(R.string.add_widget)) }
            TextButton(onClick = onAddIcons) { Text(stringResource(R.string.add_icons)) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onDone) { Text(stringResource(R.string.done)) }
        }
    }
}

@Composable
private fun PageRow(page: Int, onOpenDrawer: () -> Unit) {
    val description = stringResource(R.string.page_of, page + 1, HOME_PAGES)
    Box(Modifier.fillMaxWidth().height(PageRowHeight)) {
        Row(
            modifier = Modifier.align(Alignment.Center).semantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            repeat(HOME_PAGES) {
                Box(Modifier.size(8.dp).background(LocalContentColor.current.copy(alpha = if (it == page) 1f else 0.4f), CircleShape))
            }
        }
        IconButton(onClick = onOpenDrawer, modifier = Modifier.align(Alignment.CenterEnd)) {
            Icon(painterResource(R.drawable.ic_apps), stringResource(R.string.apps))
        }
    }
}

@Composable
private fun WidgetTile(
    widget: PlacedWidget,
    cell: DpSize,
    isEditing: Boolean,
    drag: HomeDrag,
    isPageVisible: Boolean,
    canPlace: (GridArea) -> Boolean,
    onResize: (GridArea) -> Unit,
    onRemove: () -> Unit,
    onReconfigure: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val area = widget.area
    var resized by remember { mutableStateOf(Offset.Zero) }
    val cellPx = with(LocalDensity.current) { Offset(cell.width.toPx(), cell.height.toPx()) }
    val findTarget = {
        GridArea(
            column = area.column,
            row = area.row,
            width = (area.width + (resized.x / cellPx.x).roundToInt()).coerceAtLeast(1),
            height = (area.height + (resized.y / cellPx.y).roundToInt()).coerceAtLeast(1),
        )
    }
    val target = findTarget()
    // The gestures outlive a recomposition. The target is counted again, as the last move may not be drawn yet.
    val finish by rememberUpdatedState {
        onResize(findTarget())
        resized = Offset.Zero
    }

    if (isEditing && target != area) {
        val color = if (canPlace(target)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        Box(Modifier.gridArea(target, cell).background(color.copy(alpha = 0.3f), RoundedCornerShape(16.dp)))
    }

    // On another page only the frame from [DraggedItem] follows the finger.
    val isMoving = isPageVisible && (drag.item as? HomeItem.OfWidget)?.widget?.id == widget.id

    Box(
        Modifier
            .gridArea(area, cell)
            .zIndex(if (isMoving) 1f else 0f)
            .offset { if (isMoving) drag.shift(area).round() else IntOffset.Zero }
            .padding(WidgetGap),
    ) {
        content()
        if (!isEditing) return@Box

        // Covers the widget, so that arranging does not press anything inside it.
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp))
                .pointerInput(Unit) { detectTapGestures { } },
        )
        FilledIconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(WidgetButton)) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove_widget), Modifier.size(18.dp))
        }
        if (onReconfigure != null) {
            FilledIconButton(onClick = onReconfigure, modifier = Modifier.align(Alignment.TopStart).size(WidgetButton)) {
                Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.configure_widget), Modifier.size(18.dp))
            }
        }
        val resizeLabel = stringResource(R.string.resize_widget)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(WidgetButton)
                .semantics { contentDescription = resizeLabel }
                .pointerInput(widget.id) {
                    detectDragGestures(onDragEnd = { finish() }, onDragCancel = { resized = Offset.Zero }) { change, amount ->
                        change.consume()
                        resized += amount
                    }
                },
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
        ) {
            Icon(painterResource(R.drawable.ic_resize), contentDescription = null, Modifier.padding(9.dp))
        }
    }
}

internal fun Modifier.gridArea(area: GridArea, cell: DpSize): Modifier =
    offset(cell.width * area.column, cell.height * area.row).size(cell.width * area.width, cell.height * area.height)

/** A real widget drawn by its app. */
@Composable
fun HostedWidget(widgets: Widgets, widget: PlacedWidget, onHold: () -> Unit, modifier: Modifier = Modifier) {
    SideEffect { widgets.onLongPress = onHold }
    val info: AppWidgetProviderInfo? = remember(widget.id) { widgets.info(widget.id) }
    val shape = RoundedCornerShape(dimensionResource(AndroidR.dimen.system_app_widget_background_radius))
    if (info == null) {
        Surface(modifier, shape, color = MaterialTheme.colorScheme.surfaceContainer) {
            Box(contentAlignment = Alignment.Center) { Text(stringResource(R.string.widget_unavailable)) }
        }
        return
    }
    BoxWithConstraints(modifier.clip(shape)) {
        val width: Dp = maxWidth
        val height: Dp = maxHeight
        AndroidView(
            factory = { context ->
                widgets.createView(context, widget.id, info).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            modifier = Modifier.fillMaxSize(),
            // The app picks a layout for this size, so it must hear about every change.
            update = { it.updateAppWidgetSize(Bundle(), listOf(SizeF(width.value, height.value))) },
        )
    }
}
