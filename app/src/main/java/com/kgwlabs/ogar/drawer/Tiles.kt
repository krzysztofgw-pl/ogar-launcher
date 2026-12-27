package com.kgwlabs.ogar.drawer

import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kgwlabs.ogar.R

private val IconSize = InstalledApps.ICON_DP.dp

@Composable
fun AppIcon(app: AppEntry, icons: IconSource, iconEpoch: Int, size: Dp, modifier: Modifier = Modifier) {
    val icon by produceState(icons.cached(app), app.id, iconEpoch) { value = icons.load(app) }
    Box(modifier.size(size)) {
        icon?.let { Image(bitmap = it, contentDescription = null, modifier = Modifier.size(size)) }
    }
}

@Composable
fun AppTile(
    app: AppEntry,
    icons: IconSource,
    iconEpoch: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = if (app.isMainProfile) app.label else stringResource(R.string.work_app, app.label)
    Tile(
        label = app.label,
        onClick = onClick,
        onLongClick = onLongClick,
        longClickLabel = stringResource(R.string.app_options),
        modifier = modifier.semantics { contentDescription = description },
    ) {
        AppIcon(app, icons, iconEpoch, IconSize)
    }
}

@Composable
fun FolderTile(
    contents: FolderContents,
    icons: IconSource,
    iconEpoch: Int,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Tile(
        label = contents.folder.name,
        onClick = onClick,
        onLongClick = onLongClick,
        longClickLabel = stringResource(R.string.edit_folder),
        modifier = modifier,
    ) {
        Surface(
            modifier = Modifier.size(IconSize),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (row in contents.apps.take(4).chunked(2)) {
                    Row(Modifier.size(width = 43.dp, height = 20.dp), Arrangement.spacedBy(3.dp)) {
                        for (app in row) AppIcon(app, icons, iconEpoch, 20.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Tile(
    label: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    longClickLabel: String,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onLongClickLabel = longClickLabel, onLongClick = onLongClick, onClick = onClick)
            .fillMaxWidth()
            .padding(horizontal = 1.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon()
        TileLabel(label)
    }
}

/** Always takes two lines, so that rows keep the same height. A long word gets a smaller font instead of being cut. */
@Composable
private fun TileLabel(label: String) {
    val longestWord = remember(label) { label.split(' ').maxOf { it.length } }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = when {
                longestWord <= 11 -> 12.sp
                longestWord <= 13 -> 11.sp
                else -> 10.sp
            },
            lineHeight = 15.sp,
            letterSpacing = 0.sp,
        ),
        textAlign = TextAlign.Center,
        // A single word cannot be split well, so it ends with an ellipsis if it still does not fit.
        maxLines = if (label.any(Char::isWhitespace)) 2 else 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.height(with(LocalDensity.current) { 30.sp.toDp() }),
    )
}
