package com.kgwlabs.ogar.drawer

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.claude.ClaudeSettingsScreen
import com.kgwlabs.ogar.claude.CommandAction
import com.kgwlabs.ogar.claude.CommandScreen

@Composable
fun isDark(settings: Settings): Boolean = when (settings.look.colorMode) {
    ColorMode.SYSTEM -> isSystemInDarkTheme()
    ColorMode.LIGHT -> false
    ColorMode.DARK -> true
}

/** How much of the drawer background covers the wallpaper, from 0 to 1. */
@Composable
fun backgroundOpacity(state: DrawerState): Float {
    val look = state.settings.look
    if (!look.isBackgroundAutomatic) return look.backgroundPercent / 100f
    val background = MaterialTheme.colorScheme.surface.toArgb()
    val text = MaterialTheme.colorScheme.onSurface.toArgb()
    return remember(background, text, state.wallpaperColors) {
        suggestBackgroundPercent(background, text, state.wallpaperColors) / 100f
    }
}

/** What is open on top of the drawer. */
/** A screen or a sheet on top of the drawer. */
sealed interface Overlay {
    data class AppOptions(val appId: String) : Overlay
    data class EditFolder(val folderId: String?, val appToMove: AppEntry? = null) : Overlay
    data class PickApps(val folderId: String) : Overlay
    /** [isSending] opens the part about Claude, with [isFromScratch] as the user left it. */
    data class Organize(val isSending: Boolean = false, val isFromScratch: Boolean? = null) : Overlay
    data object Settings : Overlay
    data class Claude(val previous: Overlay?) : Overlay
    data class Command(val text: String) : Overlay
}

@Composable
fun DrawerScreen(
    state: DrawerState,
    icons: IconSource,
    actions: DrawerActions,
    /** Null when the drawer is already a part of the home screens. */
    onOpenHome: (() -> Unit)?,
    onAddToHome: (AppEntry) -> Unit,
    isVisible: Boolean = true,
    overlayState: MutableState<Overlay?> = remember { mutableStateOf(null) },
    gridModifier: Modifier = Modifier,
    searchFocus: FocusRequester = remember { FocusRequester() },
) {
    var query by rememberSaveable { mutableStateOf("") }
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var overlay by overlayState
    val gridState = rememberLazyGridState()
    val snackbar = remember { SnackbarHostState() }
    val focusManager = LocalFocusManager.current

    // After leaving for another app, the drawer is ready from the top again.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        query = ""
        openFolderId = null
        focusManager.clearFocus()
        gridState.requestScrollToItem(0)
    }

    // Closed with the Home button, it also forgets what was open on top of it.
    LaunchedEffect(isVisible) {
        if (isVisible) return@LaunchedEffect
        query = ""
        openFolderId = null
        overlay = null
        gridState.requestScrollToItem(0)
    }

    LaunchedEffect(query) { gridState.scrollToItem(0) }
    BackHandler(enabled = query.isNotEmpty()) { query = "" }
    MessageEffect(state.message, snackbar, actions)

    val showOptions: (AppEntry) -> Unit = { overlay = Overlay.AppOptions(it.id) }
    val askClaude = {
        if (query.isNotBlank()) overlay = Overlay.Command(query.trim())
        focusManager.clearFocus()
    }
    val opacity = backgroundOpacity(state)
    val items = remember(state.arranged, state.settings.folders.areFirst) {
        drawerItems(state.arranged, state.settings.folders.areFirst)
    }
    val tileStyle = remember(state.settings) { TileStyle(state.settings.grid, state.settings.folders) }

    CompositionLocalProvider(LocalTileStyle provides tileStyle) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface.copy(alpha = opacity))) {
            if (overlay == Overlay.Settings) {
                // Replaces the drawer instead of covering it, so the chosen background is visible at once.
                SettingsScreen(
                    state = state,
                    icons = icons,
                    actions = actions,
                    onClaude = { overlay = Overlay.Claude(Overlay.Settings) },
                    onAsk = { overlay = Overlay.Command(it) },
                    onDismiss = { overlay = null },
                )
                return@Box
            }

            val isSearchOnTop = state.settings.look.isSearchOnTop
            val searchBar = @Composable {
                SearchBar(
                    isOnTop = isSearchOnTop,
                    opacity = opacity,
                    query = query,
                    focus = searchFocus,
                    onQueryChange = { query = it },
                    onSearch = {
                        val found = search(state.apps, query, state.usage).firstOrNull()
                        if (found != null) actions.launch(found) else if (state.claude.hasKey) askClaude()
                    },
                    onNewFolder = { overlay = Overlay.EditFolder(folderId = null) },
                    onOrganize = { overlay = Overlay.Organize() },
                    onSettings = { overlay = Overlay.Settings },
                    onHome = onOpenHome,
                )
            }
            val sides = WindowInsetsSides.Top + WindowInsetsSides.Horizontal
            Scaffold(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onSurface,
                contentWindowInsets = WindowInsets.safeDrawing.only(if (isSearchOnTop) sides + WindowInsetsSides.Bottom else sides),
                snackbarHost = { SnackbarHost(snackbar) },
                topBar = { if (isSearchOnTop) searchBar() },
                bottomBar = { if (!isSearchOnTop) searchBar() },
            ) { padding ->
                when {
                    !state.isLoaded -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    query.isNotBlank() -> SearchResults(
                        query, state, icons, padding, onOpen = actions::launch, onOptions = showOptions, onAsk = askClaude,
                    )
                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(state.settings.grid.columns),
                        state = gridState,
                        contentPadding = gridPadding(padding, isSearchOnTop),
                        modifier = gridModifier.searchBarPadding(padding, isSearchOnTop),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        state.card?.let { card ->
                            item(key = "card", span = { GridItemSpan(maxLineSpan) }) {
                                SuggestionCard(
                                    card = card,
                                    icons = icons,
                                    iconEpoch = state.iconEpoch,
                                    actions = actions,
                                    onOrganize = { overlay = Overlay.Organize() },
                                    onOtherFolder = showOptions,
                                )
                            }
                        }
                        val mostUsed = state.settings.mostUsed
                        val frequent = if (mostUsed.isVisible) mostUsed(state.apps, state.usage, mostUsed.count) else emptyList()
                        if (frequent.isNotEmpty()) {
                            item(key = "most-used-header", span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    text = stringResource(R.string.most_used),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                            }
                            items(frequent, key = { "most-used ${it.id}" }) { app ->
                                AppTile(app, icons, state.iconEpoch, { actions.launch(app) }, { showOptions(app) })
                            }
                            item(key = "divider", span = { GridItemSpan(maxLineSpan) }) {
                                HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                            }
                        }
                        items(
                            items = items,
                            key = {
                                when (it) {
                                    is DrawerItem.OfFolder -> "folder ${it.contents.folder.id}"
                                    is DrawerItem.OfApp -> it.app.id
                                }
                            },
                        ) { item ->
                            when (item) {
                                is DrawerItem.OfFolder -> FolderTile(
                                    contents = item.contents,
                                    icons = icons,
                                    iconEpoch = state.iconEpoch,
                                    onClick = { openFolderId = item.contents.folder.id },
                                    onLongClick = { overlay = Overlay.EditFolder(item.contents.folder.id) },
                                    modifier = Modifier.animateItem(),
                                )
                                is DrawerItem.OfApp -> AppTile(
                                    item.app, icons, state.iconEpoch, { actions.launch(item.app) }, { showOptions(item.app) },
                                    Modifier.animateItem(),
                                )
                            }
                        }
                    }
                }
            }

            FolderPanel(
                contents = state.arranged.folders.find { it.folder.id == openFolderId },
                icons = icons,
                iconEpoch = state.iconEpoch,
                onClose = { openFolderId = null },
                onOpen = actions::launch,
                onOptions = showOptions,
                onEdit = { overlay = Overlay.EditFolder(it.id) },
                onAddApps = { overlay = Overlay.PickApps(it.id) },
            )

            when (val current = overlay) {
                is Overlay.AppOptions -> {
                    val app = (state.apps + state.hiddenApps).find { it.id == current.appId }
                    if (app == null) {
                        overlay = null
                    } else {
                        AppOptionsSheet(
                            app = app,
                            state = state,
                            icons = icons,
                            actions = actions,
                            onNewFolder = { overlay = Overlay.EditFolder(folderId = null, appToMove = app) },
                            onAddToHome = { onAddToHome(app) },
                            onDismiss = { if (overlay == current) overlay = null },
                        )
                    }
                }
                is Overlay.EditFolder -> FolderEditor(
                    folder = state.layout.folders.find { it.id == current.folderId },
                    state = state,
                    onSave = { name, words ->
                        actions.saveFolder(current.folderId, name, words, current.appToMove)
                        overlay = null
                    },
                    onDelete = {
                        actions.deleteFolder(it)
                        openFolderId = null
                        overlay = null
                    },
                    onDismiss = { overlay = null },
                )
                is Overlay.PickApps -> {
                    val contents = state.arranged.folders.find { it.folder.id == current.folderId }
                    if (contents == null) {
                        overlay = null
                    } else {
                        AppPicker(
                            contents = contents,
                            state = state,
                            icons = icons,
                            onSave = {
                                actions.setFolderApps(contents.folder, it)
                                overlay = null
                            },
                            onDismiss = { overlay = null },
                        )
                    }
                }
                is Overlay.Claude -> ClaudeSettingsScreen(
                    state = state.claude,
                    actions = actions.claude,
                    onDismiss = { overlay = current.previous },
                )
                is Overlay.Command -> CommandScreen(
                    text = current.text,
                    state = state,
                    actions = actions.claude,
                    onRun = { action ->
                        overlay = null
                        query = ""
                        when (action) {
                            is CommandAction.OpenApp -> actions.launch(action.app)
                            is CommandAction.MoveApps -> actions.moveAll(action.apps, action.folder?.id, action.name)
                            is CommandAction.ChangeLook -> actions.setSettings(state.settings.withLook(action.visiblePercent, action.colorMode))
                            else -> Unit
                        }
                    },
                    onSettings = { overlay = Overlay.Claude(previous = null) },
                    onDismiss = { overlay = null },
                )
                is Overlay.Organize -> OrganizeScreen(
                    state = state,
                    icons = icons,
                    claude = actions.claude,
                    isSendingFirst = current.isSending,
                    isFromScratchFirst = current.isFromScratch,
                    onClaudeSettings = { overlay = Overlay.Claude(Overlay.Organize(isSending = true, isFromScratch = it)) },
                    onAccept = { accepted, isFromScratch ->
                        actions.acceptSuggestions(accepted, isFromScratch)
                        overlay = null
                    },
                    onDismiss = { overlay = null },
                )
                Overlay.Settings, null -> Unit
            }
        }
    }
}

/** The side of the search bar is left out, because with a see-through background the list must not go under it. */
private fun gridPadding(scaffold: PaddingValues, isSearchOnTop: Boolean) = PaddingValues(
    start = 8.dp,
    end = 8.dp,
    top = 12.dp + if (isSearchOnTop) 0.dp else scaffold.calculateTopPadding(),
    bottom = 12.dp + if (isSearchOnTop) scaffold.calculateBottomPadding() else 0.dp,
)

private fun Modifier.searchBarPadding(scaffold: PaddingValues, isSearchOnTop: Boolean) =
    if (isSearchOnTop) padding(top = scaffold.calculateTopPadding()) else padding(bottom = scaffold.calculateBottomPadding())

@Composable
private fun MessageEffect(message: DrawerMessage?, snackbar: SnackbarHostState, actions: DrawerActions) {
    val resources = LocalResources.current
    LaunchedEffect(message) {
        if (message == null) return@LaunchedEffect
        val result = snackbar.showSnackbar(
            message = resources.getString(message.text, *message.args.toTypedArray()),
            actionLabel = message.undo?.let { resources.getString(R.string.undo) },
            duration = if (message.undo != null) SnackbarDuration.Long else SnackbarDuration.Short,
        )
        actions.messageShown(message)
        if (result == SnackbarResult.ActionPerformed) message.undo?.let(actions::undo)
    }
}

@Composable
private fun SearchResults(
    query: String,
    state: DrawerState,
    icons: IconSource,
    padding: PaddingValues,
    onOpen: (AppEntry) -> Unit,
    onOptions: (AppEntry) -> Unit,
    onAsk: () -> Unit,
) {
    val isSearchOnTop = state.settings.look.isSearchOnTop
    val results = remember(query, state.apps, state.usage) { search(state.apps, query, state.usage) }
    if (results.isEmpty()) {
        NoResults(query, onAsk.takeIf { state.claude.hasKey }, Modifier.padding(padding))
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(state.settings.grid.columns),
        contentPadding = gridPadding(padding, isSearchOnTop),
        modifier = Modifier.searchBarPadding(padding, isSearchOnTop),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(results, key = { it.id }) { app ->
            AppTile(app, icons, state.iconEpoch, { onOpen(app) }, { onOptions(app) })
        }
        if (state.claude.hasKey) {
            item(key = "ask", span = { GridItemSpan(maxLineSpan) }) {
                TextButton(onClick = onAsk) { Text(stringResource(R.string.ask_claude, query.trim())) }
            }
        }
    }
}

@Composable
private fun NoResults(query: String, onAsk: (() -> Unit)?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.no_results, query.trim()), textAlign = TextAlign.Center)
        if (onAsk != null) {
            Button(onClick = onAsk) { Text(stringResource(R.string.ask_claude, query.trim())) }
        }
        TextButton(
            onClick = { searchInStore(context, query.trim()) },
        ) {
            Text(stringResource(R.string.search_in_store))
        }
    }
}

fun searchInStore(context: Context, query: String) {
    val uri = "market://search".toUri().buildUpon()
        .appendQueryParameter("q", query)
        .appendQueryParameter("c", "apps")
        .build()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // A phone without the store has nothing to open.
    }
}

@Composable
private fun SearchBar(
    isOnTop: Boolean,
    opacity: Float,
    query: String,
    focus: FocusRequester,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onNewFolder: () -> Unit,
    onOrganize: () -> Unit,
    onSettings: () -> Unit,
    onHome: (() -> Unit)?,
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = opacity)) {
        Row(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .then(if (isOnTop) Modifier.statusBarsPadding() else Modifier.navigationBarsPadding().imePadding())
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f).fillMaxWidth().focusRequester(focus),
                placeholder = { Text(stringResource(R.string.search_hint)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                trailingIcon = if (query.isEmpty()) {
                    null
                } else {
                    {
                        IconButton(onClick = { onQueryChange("") }) {
                            Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear_search))
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onSearch() }),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            IconButton(onClick = onNewFolder) {
                Icon(painterResource(R.drawable.ic_new_folder), stringResource(R.string.new_folder))
            }
            OptionsMenu(onOrganize, onSettings, onHome)
        }
    }
}

@Composable
private fun OptionsMenu(onOrganize: () -> Unit, onSettings: () -> Unit, onHome: (() -> Unit)?) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more_options))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.organize_apps)) },
                onClick = {
                    isOpen = false
                    onOrganize()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.settings)) },
                onClick = {
                    isOpen = false
                    onSettings()
                },
            )
            if (onHome != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.home_screens)) },
                    onClick = {
                        isOpen = false
                        onHome()
                    },
                )
            }
        }
    }
}
