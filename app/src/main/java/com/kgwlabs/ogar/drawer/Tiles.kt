package com.kgwlabs.ogar.drawer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kgwlabs.ogar.R

/** Apps with a waiting notification, as [AppEntry.packageKey]. */
val LocalDots = compositionLocalOf<Set<String>> { emptySet() }

/** Keeps labels readable on the wallpaper. */
val LocalLabelShadow = compositionLocalOf<Shadow?> { null }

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
        hasDot = app.packageKey in LocalDots.current,
        modifier = modifier.semantics { contentDescription = description },
    ) {
        AppIcon(app, icons, iconEpoch, LocalTileStyle.current.grid.iconDp.dp)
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
        hasDot = contents.apps.any { it.packageKey in LocalDots.current },
        modifier = modifier,
    ) {
        val size = LocalTileStyle.current.grid.iconDp.dp
        val count = LocalTileStyle.current.folders.previewCount
        val columns = if (count > 4) 3 else 2
        val gap = 3.dp
        // The small icons take about three quarters of the tile, whatever its size.
        val smallIcon = (size * 0.77f - gap * (columns - 1)) / columns
        Surface(
            modifier = Modifier.size(size),
            shape = RoundedCornerShape(size * 0.32f),
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (row in contents.apps.take(count).chunked(columns)) {
                    Row(Modifier.width(size * 0.77f), Arrangement.spacedBy(gap)) {
                        for (app in row) AppIcon(app, icons, iconEpoch, smallIcon)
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
    hasDot: Boolean,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    val dotDescription = stringResource(R.string.has_notification)
    Column(
        modifier = modifier
            .semantics { if (hasDot) stateDescription = dotDescription }
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onLongClickLabel = longClickLabel, onLongClick = onLongClick, onClick = onClick)
            .fillMaxWidth()
            .padding(horizontal = 1.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box {
            icon()
            if (hasDot) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(14.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                )
            }
        }
        TileLabel(label)
    }
}

/** Always takes the chosen number of lines, so that rows keep the same height. A long word gets a smaller font instead of being cut. */
@Composable
private fun TileLabel(label: String) {
    val (_, _, labelPercent, labelLines) = LocalTileStyle.current.grid
    if (labelLines == 0) return
    val scale = labelPercent / 100f
    val longestWord = remember(label) { label.split(' ').maxOf { it.length } }
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium.copy(
            fontSize = when {
                longestWord <= 11 -> 12.sp * scale
                longestWord <= 13 -> 11.sp * scale
                else -> 10.sp * scale
            },
            lineHeight = 15.sp * scale,
            letterSpacing = 0.sp,
            shadow = LocalLabelShadow.current,
        ),
        textAlign = TextAlign.Center,
        // A single word cannot be split well, so it ends with an ellipsis if it still does not fit.
        maxLines = if (label.any(Char::isWhitespace)) labelLines else 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.height(with(LocalDensity.current) { (15.sp * scale * labelLines).toDp() }),
    )
}
