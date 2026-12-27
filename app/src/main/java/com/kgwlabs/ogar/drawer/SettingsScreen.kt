package com.kgwlabs.ogar.drawer

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kgwlabs.ogar.BuildConfig
import com.kgwlabs.ogar.R

/** Changes apply at once, and the row of icons at the top shows the result. */
@Composable
fun SettingsScreen(state: DrawerState, icons: IconSource, actions: DrawerActions, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val style = state.settings.icons
    val preview = remember(state.apps, state.usage) {
        (mostUsed(state.apps, state.usage, DRAWER_COLUMNS) + state.apps).distinctBy { it.id }.take(DRAWER_COLUMNS)
    }

    // Also after coming back from the store with a new pack.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { actions.findIconPacks() }
    BackHandler(onBack = onDismiss)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(top = 16.dp)) {
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                for (app in preview) AppIcon(app, icons, state.iconEpoch, 56.dp)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SectionTitle(R.string.icon_theme)
                Column(Modifier.selectableGroup()) {
                    RadioRow(stringResource(R.string.icon_theme_original), style.theme == IconTheme.ORIGINAL) {
                        actions.setIconStyle(style.copy(theme = IconTheme.ORIGINAL))
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        RadioRow(stringResource(R.string.icon_theme_system_colors), style.theme == IconTheme.SYSTEM_COLORS) {
                            actions.setIconStyle(style.copy(theme = IconTheme.SYSTEM_COLORS))
                        }
                    }
                    for (pack in state.iconPacks) {
                        val isSelected = style.theme == IconTheme.PACK && style.pack == pack.packageName
                        RadioRow(stringResource(R.string.icon_theme_pack, pack.label), isSelected) {
                            actions.setIconStyle(style.copy(theme = IconTheme.PACK, pack = pack.packageName))
                        }
                    }
                }
                Help(
                    when (style.theme) {
                        IconTheme.ORIGINAL -> R.string.icon_theme_help
                        IconTheme.SYSTEM_COLORS -> R.string.icon_theme_system_colors_help
                        IconTheme.PACK -> R.string.icon_theme_pack_help
                    },
                )
                TextButton(
                    onClick = { searchInStore(context, "icon pack") },
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(stringResource(R.string.find_icon_packs))
                }

                SectionTitle(R.string.icon_shape)
                Column(Modifier.selectableGroup()) {
                    for (shape in IconShape.entries) {
                        RadioRow(stringResource(shape.title), style.shape == shape) {
                            actions.setIconStyle(style.copy(shape = shape))
                        }
                    }
                }
                Help(R.string.installed_version, BuildConfig.VERSION_NAME)
            }
            TextButton(onClick = onDismiss, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.close))
            }
        }
    }
}

private val IconShape.title: Int
    get() = when (this) {
        IconShape.SYSTEM -> R.string.icon_shape_system
        IconShape.ROUND -> R.string.icon_shape_round
        IconShape.ROUNDED_SQUARE -> R.string.icon_shape_rounded_square
    }

@Composable
private fun SectionTitle(text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
private fun Help(text: Int, vararg args: Any) {
    Text(
        text = stringResource(text, *args),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
}
