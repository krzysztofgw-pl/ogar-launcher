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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.viewinterop.AndroidView
import com.kgwlabs.ogar.R
import kotlin.math.roundToInt

private val WidgetGap = 4.dp

/** Pages with widgets. [widgetContent] draws one widget and reports a finger held on it. */
@Composable
fun HomeScreen(
    state: HomeState,
    actions: HomeActions,
    homePress: HomePress? = null,
    onAdd: (WidgetChoice, page: Int) -> Unit,
    onOpenDrawer: () -> Unit,
    canReconfigure: (id: Int) -> Boolean,
    onReconfigure: (id: Int) -> Unit,
    preview: suspend (WidgetChoice, maxSizePx: Int) -> ImageBitmap?,
    widgetContent: @Composable (PlacedWidget, onHold: () -> Unit, Modifier) -> Unit,
) {
    var isEditing by rememberSaveable { mutableStateOf(false) }
    var isPicking by rememberSaveable { mutableStateOf(false) }
    val pager = rememberPagerState { HOME_PAGES }
    val snackbar = remember { SnackbarHostState() }

    BackHandler(enabled = isEditing) { isEditing = false }
    MessageEffect(state.message, snackbar, actions)
    LaunchedEffect(homePress) {
        if (homePress == null) return@LaunchedEffect
        isEditing = false
        isPicking = false
        if (homePress.wasVisible) pager.animateScrollToPage(0)
    }

    Scaffold(
        containerColor = Color.Transparent,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            BottomBar(
                page = pager.currentPage,
                isEditing = isEditing,
                onAdd = { isPicking = true },
                onEdit = { isEditing = !isEditing },
                onOpenDrawer = onOpenDrawer,
            )
        },
    ) { padding ->
        // All pages stay ready, because a widget created again on every swipe would blink.
        HorizontalPager(
            state = pager,
            beyondViewportPageCount = HOME_PAGES - 1,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) { page ->
            val widgets = state.layout.widgets.filter { it.page == page }
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .padding(8.dp)
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { isEditing = true }) },
            ) {
                val cell = DpSize(maxWidth / HOME_COLUMNS, maxHeight / HOME_ROWS)
                LaunchedEffect(cell) { actions.setCellSize(cell.width.value, cell.height.value) }
                if (state.isLoaded && state.layout.widgets.isEmpty() && page == 0) EmptyHint(Modifier.align(Alignment.Center))
                for (widget in widgets) {
                    key(widget.id) {
                        WidgetTile(
                            widget = widget,
                            cell = cell,
                            isEditing = isEditing,
                            canPlace = { state.layout.canPlace(widget.id, page, it) },
                            onMove = { actions.move(widget.id, it) },
                            onRemove = { actions.remove(widget.id) },
                            onReconfigure = if (canReconfigure(widget.id)) ({ onReconfigure(widget.id) }) else null,
                        ) { widgetContent(widget, { isEditing = true }, Modifier.fillMaxSize()) }
                    }
                }
            }
        }
    }

    if (isPicking) {
        WidgetPicker(
            choices = state.choices,
            onOpen = actions::findChoices,
            preview = preview,
            onPick = {
                isPicking = false
                onAdd(it, pager.currentPage)
            },
            onDismiss = { isPicking = false },
        )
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

@Composable
private fun BottomBar(page: Int, isEditing: Boolean, onAdd: () -> Unit, onEdit: () -> Unit, onOpenDrawer: () -> Unit) {
    // Its own background, as the wallpaper can have any color.
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.navigationBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onOpenDrawer) { Text(stringResource(R.string.apps)) }
            PageDots(page, Modifier.weight(1f))
            TextButton(onClick = onAdd) { Text(stringResource(R.string.add_widget)) }
            TextButton(onClick = onEdit) {
                Text(stringResource(if (isEditing) R.string.done else R.string.edit_widgets))
            }
        }
    }
}

@Composable
private fun PageDots(page: Int, modifier: Modifier) {
    val description = stringResource(R.string.page_of, page + 1, HOME_PAGES)
    Row(
        modifier = modifier.semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        repeat(HOME_PAGES) {
            val color = if (it == page) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.size(8.dp).background(color, CircleShape))
        }
    }
}

@Composable
private fun WidgetTile(
    widget: PlacedWidget,
    cell: DpSize,
    isEditing: Boolean,
    canPlace: (GridArea) -> Boolean,
    onMove: (GridArea) -> Unit,
    onRemove: () -> Unit,
    onReconfigure: (() -> Unit)?,
    content: @Composable () -> Unit,
) {
    val area = widget.area
    var moved by remember { mutableStateOf(Offset.Zero) }
    var resized by remember { mutableStateOf(Offset.Zero) }
    val cellPx = with(LocalDensity.current) { Offset(cell.width.toPx(), cell.height.toPx()) }
    val findTarget = {
        GridArea(
            column = area.column + (moved.x / cellPx.x).roundToInt(),
            row = area.row + (moved.y / cellPx.y).roundToInt(),
            width = (area.width + (resized.x / cellPx.x).roundToInt()).coerceAtLeast(1),
            height = (area.height + (resized.y / cellPx.y).roundToInt()).coerceAtLeast(1),
        )
    }
    val target = findTarget()
    // The gestures outlive a recomposition. The target is counted again, as the last move may not be drawn yet.
    val finish by rememberUpdatedState {
        onMove(findTarget())
        moved = Offset.Zero
        resized = Offset.Zero
    }

    if (isEditing && target != area) {
        val color = if (canPlace(target)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        Box(Modifier.gridArea(target, cell).background(color.copy(alpha = 0.3f), RoundedCornerShape(16.dp)))
    }

    Box(
        Modifier
            .gridArea(area, cell)
            .offset { IntOffset(moved.x.roundToInt(), moved.y.roundToInt()) }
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
                .pointerInput(widget.id) {
                    detectDragGestures(onDragEnd = { finish() }, onDragCancel = { moved = Offset.Zero }) { change, amount ->
                        change.consume()
                        moved += amount
                    }
                },
        )
        FilledIconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(36.dp)) {
            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove_widget), Modifier.size(18.dp))
        }
        if (onReconfigure != null) {
            FilledIconButton(onClick = onReconfigure, modifier = Modifier.align(Alignment.TopStart).size(36.dp)) {
                Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.configure_widget), Modifier.size(18.dp))
            }
        }
        val resizeLabel = stringResource(R.string.resize_widget)
        Surface(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(36.dp)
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

private fun Modifier.gridArea(area: GridArea, cell: DpSize): Modifier =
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
