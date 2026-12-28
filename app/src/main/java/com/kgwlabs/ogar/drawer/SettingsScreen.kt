package com.kgwlabs.ogar.drawer

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kgwlabs.ogar.BuildConfig
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.notifications.NotificationDots
import kotlin.math.roundToInt

private const val BACKUP_FILE = "ogar-backup.json"

/** Changes apply at once. The icons and the background show the result. */
@Composable
fun SettingsScreen(
    state: DrawerState,
    icons: IconSource,
    actions: DrawerActions,
    onClaude: () -> Unit,
    /** Asks Claude to do what the text says. */
    onAsk: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val settings = state.settings
    val preview = remember(state.apps, state.usage, settings.grid.columns) {
        val columns = settings.grid.columns
        (mostUsed(state.apps, state.usage, columns) + state.apps).distinctBy { it.id }.take(columns)
    }

    // Also after coming back from the store with a new pack.
    LifecycleEventEffect(Lifecycle.Event.ON_START) { actions.findIconPacks() }
    BackHandler(onBack = onDismiss)

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 16.dp)) {
            Text(
                text = stringResource(R.string.settings),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) {
                for (app in preview) AppTile(app, icons, state.iconEpoch, {}, {}, Modifier.weight(1f))
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                LookSection(state, actions, onAsk)
                HomeAppSection(settings, actions)
                DotsSection()
                GridSection(settings, actions)
                ListSection(settings, actions)
                IconSection(state, actions)
                SectionTitle(R.string.claude)
                Help(if (state.claude.hasKey) R.string.claude_on else R.string.claude_off)
                TextButton(onClick = onClaude, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(stringResource(R.string.claude_settings))
                }
                HiddenSection(state, icons, actions)
                BackupSection(actions, onDismiss)
                Help(R.string.installed_version, BuildConfig.VERSION_NAME)
            }
            TextButton(onClick = onDismiss, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.close))
            }
        }
    }
}

@get:StringRes
val ColorMode.label: Int
    get() = when (this) {
        ColorMode.SYSTEM -> R.string.color_mode_system
        ColorMode.LIGHT -> R.string.color_mode_light
        ColorMode.DARK -> R.string.color_mode_dark
    }

@Composable
private fun LookSection(state: DrawerState, actions: DrawerActions, onAsk: (String) -> Unit) {
    val look = state.settings.look
    fun set(value: LookSettings) = actions.setSettings(state.settings.copy(look = value))

    SectionTitle(R.string.look)
    Choices(
        options = ColorMode.entries.map { it to stringResource(it.label) },
        selected = look.colorMode,
        onSelect = { set(look.copy(colorMode = it)) },
    )
    // The slider also shows what the automatic choice came to.
    val visiblePercent = 100 - (backgroundOpacity(state) * 100).roundToInt()
    SliderRow(
        title = stringResource(R.string.wallpaper_visibility, visiblePercent),
        value = visiblePercent,
        range = 0..100,
        step = 5,
    ) {
        set(look.copy(backgroundPercent = 100 - it, isBackgroundAutomatic = false))
    }
    SwitchRow(stringResource(R.string.wallpaper_automatic), look.isBackgroundAutomatic) {
        // Switching off keeps the picked value as a starting point.
        set(look.copy(isBackgroundAutomatic = it, backgroundPercent = 100 - visiblePercent))
    }
    Help(R.string.wallpaper_automatic_help)
    if (state.claude.hasKey) {
        val question = stringResource(R.string.look_question)
        TextButton(onClick = { onAsk(question) }, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(stringResource(R.string.look_ask))
        }
    }
}

@Composable
private fun GridSection(settings: Settings, actions: DrawerActions) {
    val grid = settings.grid
    fun set(value: GridSettings) = actions.setSettings(settings.copy(grid = value))

    SectionTitle(R.string.grid)
    SliderRow(stringResource(R.string.grid_columns, grid.columns), grid.columns, GridSettings.COLUMNS) {
        set(grid.copy(columns = it))
    }
    SliderRow(stringResource(R.string.icon_size, grid.iconDp), grid.iconDp, GridSettings.ICON_DP, step = 4) {
        set(grid.copy(iconDp = it))
    }
    SliderRow(stringResource(R.string.label_size, grid.labelPercent), grid.labelPercent, GridSettings.LABEL_PERCENT, step = 10) {
        set(grid.copy(labelPercent = it))
    }
    Choices(
        options = listOf(
            0 to stringResource(R.string.labels_hidden),
            1 to stringResource(R.string.labels_one_line),
            2 to stringResource(R.string.labels_two_lines),
        ),
        selected = grid.labelLines,
        onSelect = { set(grid.copy(labelLines = it)) },
    )
}

@Composable
private fun ListSection(settings: Settings, actions: DrawerActions) {
    val folders = settings.folders
    val mostUsed = settings.mostUsed

    SectionTitle(R.string.app_list)
    SwitchRow(stringResource(R.string.search_on_top), settings.look.isSearchOnTop) {
        actions.setSettings(settings.copy(look = settings.look.copy(isSearchOnTop = it)))
    }
    SwitchRow(stringResource(R.string.folders_first), folders.areFirst) {
        actions.setSettings(settings.copy(folders = folders.copy(areFirst = it)))
    }
    SwitchRow(stringResource(R.string.folder_preview_nine), folders.previewCount > 4) {
        actions.setSettings(settings.copy(folders = folders.copy(previewCount = if (it) 9 else 4)))
    }
    SwitchRow(stringResource(R.string.most_used), mostUsed.isVisible) {
        actions.setSettings(settings.copy(mostUsed = mostUsed.copy(isVisible = it)))
    }
    if (mostUsed.isVisible) {
        SliderRow(stringResource(R.string.most_used_count, mostUsed.count), mostUsed.count, MostUsedSettings.COUNT) {
            actions.setSettings(settings.copy(mostUsed = mostUsed.copy(count = it)))
        }
    }
}

@Composable
private fun IconSection(state: DrawerState, actions: DrawerActions) {
    val context = LocalContext.current
    val style = state.settings.icons
    fun set(value: IconStyle) = actions.setSettings(state.settings.copy(icons = value))

    SectionTitle(R.string.icon_shape)
    Choices(
        options = IconShape.entries.map { it to stringResource(it.title) },
        selected = style.shape,
        onSelect = { set(style.copy(shape = it)) },
    )
    SectionTitle(R.string.icon_theme)
    Column(Modifier.selectableGroup()) {
        RadioRow(stringResource(R.string.icon_theme_original), style.theme == IconTheme.ORIGINAL) {
            set(style.copy(theme = IconTheme.ORIGINAL))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            RadioRow(stringResource(R.string.icon_theme_system_colors), style.theme == IconTheme.SYSTEM_COLORS) {
                set(style.copy(theme = IconTheme.SYSTEM_COLORS))
            }
        }
        for (pack in state.iconPacks) {
            val isSelected = style.theme == IconTheme.PACK && style.pack == pack.packageName
            RadioRow(stringResource(R.string.icon_theme_pack, pack.label), isSelected) {
                set(style.copy(theme = IconTheme.PACK, pack = pack.packageName))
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
    TextButton(onClick = { searchInStore(context, "icon pack") }, modifier = Modifier.padding(horizontal = 12.dp)) {
        Text(stringResource(R.string.find_icon_packs))
    }
}

/** Android lets only the user choose the home app, on its own screen. */
@Composable
private fun HomeAppSection(settings: Settings, actions: DrawerActions) {
    val context = LocalContext.current
    var isHomeApp by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        isHomeApp = context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
    }
    SectionTitle(R.string.home_app)
    Help(if (isHomeApp) R.string.home_app_on else R.string.home_app_off)
    TextButton(
        onClick = {
            try {
                context.startActivity(Intent(SystemSettings.ACTION_HOME_SETTINGS))
            } catch (e: ActivityNotFoundException) {
                Log.w("Ogar", "No system screen with home apps", e)
            }
        },
        modifier = Modifier.padding(horizontal = 12.dp),
    ) {
        Text(stringResource(R.string.home_app_choose))
    }
    Text(
        text = stringResource(R.string.swipe_down),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
    )
    Choices(
        options = listOf(
            SwipeDown.NOTIFICATIONS to stringResource(R.string.swipe_down_notifications),
            SwipeDown.SEARCH to stringResource(R.string.swipe_down_search),
            SwipeDown.NOTHING to stringResource(R.string.swipe_down_nothing),
        ),
        selected = settings.home.swipeDown,
        onSelect = { actions.setSettings(settings.copy(home = settings.home.copy(swipeDown = it))) },
    )
    Text(
        text = stringResource(R.string.home_search),
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
    )
    Choices(
        options = listOf(
            HomeSearch.GOOGLE to stringResource(R.string.home_search_google),
            HomeSearch.OGAR to stringResource(R.string.home_search_ogar),
            HomeSearch.HIDDEN to stringResource(R.string.home_search_hidden),
        ),
        selected = settings.home.search,
        onSelect = { actions.setSettings(settings.copy(home = settings.home.copy(search = it))) },
    )
}

/** Only the user can give access to notifications, on a screen of the system. */
@Composable
private fun DotsSection() {
    val context = LocalContext.current
    if (remember { !NotificationDots.isAvailable(context) }) return
    var isAllowed by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { isAllowed = NotificationDots.isAllowed(context) }
    SectionTitle(R.string.dots)
    Help(if (isAllowed) R.string.dots_on else R.string.dots_off)
    TextButton(
        onClick = {
            val intent = Intent(SystemSettings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                SystemSettings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                NotificationDots.component(context).flattenToString(),
            )
            try {
                context.startActivity(intent)
            } catch (e: ActivityNotFoundException) {
                Log.w("Ogar", "No system screen for access to notifications", e)
            }
        },
        modifier = Modifier.padding(horizontal = 12.dp),
    ) {
        Text(stringResource(R.string.dots_change))
    }
}

@Composable
private fun HiddenSection(state: DrawerState, icons: IconSource, actions: DrawerActions) {
    SectionTitle(R.string.hidden_apps)
    Help(R.string.hidden_apps_help)
    for (app in state.hiddenApps) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            AppIcon(app, icons, state.iconEpoch, 40.dp)
            Text(app.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            TextButton(onClick = { actions.setHidden(app, false) }) { Text(stringResource(R.string.show_app)) }
        }
    }
}

/** The result shows up as a message under the drawer, so the settings close after picking a file. */
@Composable
private fun BackupSection(actions: DrawerActions, onDismiss: () -> Unit) {
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            actions.exportBackup(uri)
            onDismiss()
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            actions.importBackup(uri)
            onDismiss()
        }
    }
    val importNova = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            actions.importNovaFolders(uri)
            onDismiss()
        }
    }

    SectionTitle(R.string.backup)
    Help(R.string.backup_help)
    Row(Modifier.padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { save.launch(BACKUP_FILE) }) { Text(stringResource(R.string.backup_save)) }
        // File managers often do not know the JSON type, so every file can be picked.
        TextButton(onClick = { restore.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.backup_restore)) }
    }
    SectionTitle(R.string.nova_title)
    Help(R.string.nova_help)
    TextButton(onClick = { importNova.launch(arrayOf("*/*")) }, modifier = Modifier.padding(horizontal = 12.dp)) {
        Text(stringResource(R.string.nova_import))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for ((option, label) in options) {
            FilterChip(selected = option == selected, onClick = { onSelect(option) }, label = { Text(label) })
        }
    }
}

@Composable
fun SliderRow(title: String, value: Int, range: IntRange, step: Int = 1, onChange: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = value.toFloat(),
            onValueChange = {
                val rounded = range.first + ((it - range.first) / step).roundToInt() * step
                if (rounded != value) onChange(rounded)
            },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
fun SwitchRow(title: String, isOn: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(isOn, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = isOn, onCheckedChange = null)
    }
}

private val IconShape.title: Int
    get() = when (this) {
        IconShape.SYSTEM -> R.string.icon_shape_system
        IconShape.ROUND -> R.string.icon_shape_round
        IconShape.ROUNDED_SQUARE -> R.string.icon_shape_rounded_square
    }

@Composable
fun SectionTitle(text: Int) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Composable
fun Help(text: Int, vararg args: Any) {
    Text(
        text = stringResource(text, *args),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
}
