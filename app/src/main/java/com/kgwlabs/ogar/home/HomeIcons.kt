package com.kgwlabs.ogar.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.toSize
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.AppIcon
import com.kgwlabs.ogar.drawer.AppTile
import com.kgwlabs.ogar.drawer.FolderTile
import com.kgwlabs.ogar.drawer.LocalTileStyle
import com.kgwlabs.ogar.drawer.normalize
import com.kgwlabs.ogar.drawer.search

/** The tile of an app or a folder. An app that is gone for now shows up only while arranging. */
@Composable
private fun ShortcutTile(shortcut: Shortcut, apps: HomeApps, onOpen: () -> Unit, onHold: () -> Unit) {
    val app = apps.app(shortcut)
    val folder = apps.folder(shortcut)
    when {
        app != null -> AppTile(app, apps.icons, apps.state.iconEpoch, onOpen, onHold)
        folder != null -> FolderTile(folder, apps.icons, apps.state.iconEpoch, onOpen, onHold)
    }
}

@Composable
private fun labelOf(shortcut: Shortcut, apps: HomeApps): String =
    apps.app(shortcut)?.label ?: apps.folder(shortcut)?.folder?.name ?: stringResource(R.string.missing_app)

@Composable
internal fun HomeIcon(
    shortcut: Shortcut,
    apps: HomeApps,
    isEditing: Boolean,
    isDragged: Boolean,
    onOpen: (Shortcut) -> Unit,
    onHold: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
) {
    val isMissing = apps.app(shortcut) == null && apps.folder(shortcut) == null
    if (isMissing && !isEditing) return
    Box(modifier.alpha(if (isDragged) 0.3f else 1f), Alignment.Center) {
        ShortcutTile(shortcut, apps, { if (!isEditing) onOpen(shortcut) }, onHold)
        if (isMissing) {
            val size = LocalTileStyle.current.grid.iconDp.dp
            Box(Modifier.size(size).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape))
        }
        if (isEditing) RemoveButton(labelOf(shortcut, apps), onRemove)
    }
}

@Composable
private fun BoxScope.RemoveButton(label: String, onRemove: () -> Unit) {
    FilledIconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(IconButtonSize)) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove_icon, label), Modifier.size(14.dp))
    }
}

/** Icons without labels, spread evenly. */
@Composable
internal fun Dock(
    layout: HomeLayout,
    apps: HomeApps,
    drag: HomeDrag,
    isEditing: Boolean,
    onOpen: (Shortcut) -> Unit,
    onHold: () -> Unit,
    onRemove: (index: Int) -> Unit,
) {
    val style = LocalTileStyle.current
    val iconDp = style.grid.iconDp
    val shape = RoundedCornerShape(24.dp)
    val frame = if (isEditing) {
        val color = MaterialTheme.colorScheme.primary
        Modifier.border(1.dp, color, shape).background(color.copy(alpha = if (drag.item != null && drag.isOverDock) 0.4f else 0.1f), shape)
    } else {
        Modifier
    }
    CompositionLocalProvider(LocalTileStyle provides style.copy(grid = style.grid.copy(labelLines = 0))) {
        Row(
            modifier = Modifier
                .navigationBarsPadding()
                .padding(horizontal = PagePadding)
                .padding(bottom = 8.dp)
                .fillMaxWidth()
                .height(iconDp.dp + 20.dp)
                .then(frame)
                .onGloballyPositioned { drag.dock = Rect(it.positionInWindow(), it.size.toSize()) },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            layout.dockIcons.forEachIndexed { index, shortcut ->
                Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) {
                    HomeIcon(
                        shortcut = shortcut,
                        apps = apps,
                        isEditing = isEditing,
                        isDragged = drag.item == HomeItem.OfDock(index),
                        onOpen = onOpen,
                        onHold = onHold,
                        onRemove = { onRemove(index) },
                        modifier = Modifier.size(iconDp.dp + 20.dp),
                    )
                }
            }
        }
    }
}

/** Shows where the dragged item will land. */
@Composable
internal fun DropTarget(drag: HomeDrag, layout: HomeLayout, page: Int, isCurrent: Boolean, cell: DpSize) {
    val item = drag.item ?: return
    if (!isCurrent) return
    val (area, canPlace) = if (item is HomeItem.OfWidget) {
        drag.widgetTarget(item.widget).let { it to layout.canPlace(item.widget.id, page, it) }
    } else {
        val place = drag.iconTarget(item, layout, page) as? IconPlace.OnPage ?: return
        GridArea(place.column, place.row, 1, 1) to layout.canPlaceIcon(place)
    }
    if (!area.isInsideGrid) return
    val color = if (canPlace) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    Box(Modifier.gridArea(area, cell).background(color.copy(alpha = 0.3f), RoundedCornerShape(16.dp)))
}

/** The copy under the finger, above the pages and the dock. */
@Composable
internal fun DraggedItem(drag: HomeDrag, layout: HomeLayout, apps: HomeApps, page: Int) {
    val item = drag.item ?: return
    val cell = with(LocalDensity.current) { DpSize(drag.cell.width.toDp(), drag.cell.height.toDp()) }
    val modifier = Modifier.offset { drag.itemCorner.round() }
    if (item is HomeItem.OfWidget) {
        // On its own page the widget itself moves.
        if (item.widget.page == page) return
        val (_, _, width, height) = item.widget.area
        val color = MaterialTheme.colorScheme.primary
        Box(
            modifier.size(cell.width * width, cell.height * height)
                .background(color.copy(alpha = 0.2f), RoundedCornerShape(16.dp))
                .border(2.dp, color, RoundedCornerShape(16.dp)),
        )
    } else {
        val shortcut = layout.shortcutOf(item) ?: return
        Box(modifier.size(cell), Alignment.Center) { ShortcutTile(shortcut, apps, {}, {}) }
    }
}

/** Folders first, then all apps. Several can be added at once. */
@Composable
internal fun IconPicker(apps: HomeApps, onSave: (List<Shortcut>) -> Unit, onDismiss: () -> Unit) {
    val state = apps.state
    val selected = remember { mutableStateListOf<Shortcut>() }
    var query by rememberSaveable { mutableStateOf("") }
    val folders = remember(query, state.arranged) {
        state.arranged.folders.filter { normalize(query) in normalize(it.folder.name) }
    }
    val found = remember(query, state.apps) { if (query.isBlank()) state.apps else search(state.apps, query, state.usage) }

    BackHandler(onBack = onDismiss)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(top = 16.dp)) {
            Text(
                text = stringResource(R.string.add_icons_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                items(folders, key = { "folder ${it.folder.id}" }) { contents ->
                    PickerRow(contents.folder.name, Shortcut(folderId = contents.folder.id), selected) {
                        Icon(painterResource(R.drawable.ic_apps), contentDescription = null, Modifier.size(40.dp))
                    }
                }
                items(found, key = { it.id }) { app ->
                    PickerRow(app.label, Shortcut(appId = app.id), selected) {
                        AppIcon(app, apps.icons, state.iconEpoch, 40.dp)
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Button(onClick = { onSave(selected.toList()) }) { Text(stringResource(R.string.save)) }
            }
        }
    }
}

@Composable
private fun PickerRow(label: String, shortcut: Shortcut, selected: MutableList<Shortcut>, icon: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(shortcut in selected, role = Role.Checkbox) {
                if (it) selected += shortcut else selected -= shortcut
            }
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        icon()
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Checkbox(checked = shortcut in selected, onCheckedChange = null)
    }
}
