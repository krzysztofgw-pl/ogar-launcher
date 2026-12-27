package com.kgwlabs.ogar.drawer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kgwlabs.ogar.R

/** An open folder on top of the drawer. Tapping outside or going back closes it. */
@Composable
fun FolderPanel(
    contents: FolderContents?,
    icons: IconSource,
    iconEpoch: Int,
    onClose: () -> Unit,
    onOpen: (AppEntry) -> Unit,
    onOptions: (AppEntry) -> Unit,
    onEdit: (Folder) -> Unit,
    onAddApps: (Folder) -> Unit,
) {
    BackHandler(enabled = contents != null, onBack = onClose)
    // The closing animation needs the last contents.
    var last by remember { mutableStateOf(contents) }
    if (contents != null && contents != last) last = contents

    AnimatedVisibility(visible = contents != null, enter = fadeIn(), exit = fadeOut()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClose,
                )
                .safeDrawingPadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            val shown = last ?: return@Box
            Surface(
                modifier = Modifier
                    .animateEnterExit(enter = scaleIn(initialScale = 0.9f))
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures { } },
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = shown.folder.name,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = 8.dp),
                        )
                        IconButton(onClick = { onAddApps(shown.folder) }) {
                            Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_apps))
                        }
                        IconButton(onClick = { onEdit(shown.folder) }) {
                            Icon(painterResource(R.drawable.ic_edit), stringResource(R.string.edit_folder))
                        }
                    }
                    if (shown.apps.isEmpty()) {
                        Text(stringResource(R.string.folder_empty), Modifier.padding(8.dp))
                        TextButton(onClick = { onAddApps(shown.folder) }) { Text(stringResource(R.string.add_apps)) }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(LocalTileStyle.current.grid.columns.coerceAtMost(4)),
                            modifier = Modifier.padding(top = 8.dp).heightIn(max = 480.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(shown.apps, key = { it.id }) { app ->
                                AppTile(app, icons, iconEpoch, { onOpen(app) }, { onOptions(app) })
                            }
                        }
                    }
                }
            }
        }
    }
}
