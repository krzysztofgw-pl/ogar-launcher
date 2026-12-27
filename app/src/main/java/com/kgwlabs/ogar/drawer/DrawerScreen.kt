package com.kgwlabs.ogar.drawer

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.kgwlabs.ogar.BuildConfig
import com.kgwlabs.ogar.R

const val DRAWER_COLUMNS = 5

/** What is open on top of the drawer. */
private sealed interface Overlay {
    data class AppOptions(val appId: String) : Overlay
    data class EditFolder(val folderId: String?, val appToMove: AppEntry? = null) : Overlay
    data class PickApps(val folderId: String) : Overlay
    data object Organize : Overlay
}

@Composable
fun DrawerScreen(state: DrawerState, icons: IconSource, actions: DrawerActions) {
    var query by rememberSaveable { mutableStateOf("") }
    var openFolderId by rememberSaveable { mutableStateOf<String?>(null) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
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

    LaunchedEffect(query) { gridState.scrollToItem(0) }
    BackHandler(enabled = query.isNotEmpty()) { query = "" }
    MessageEffect(state.message, snackbar, actions)

    val showOptions: (AppEntry) -> Unit = { overlay = Overlay.AppOptions(it.id) }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                SearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    onSearch = {
                        search(state.apps, query, state.usage).firstOrNull()?.let(actions::launch)
                    },
                    onNewFolder = { overlay = Overlay.EditFolder(folderId = null) },
                    onOrganize = { overlay = Overlay.Organize },
                    hasRoundIcons = state.layout.hasRoundIcons,
                    onRoundIconsChange = actions::setRoundIcons,
                )
            },
        ) { padding ->
            when {
                !state.isLoaded -> Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) {
                    CircularProgressIndicator()
                }
                query.isNotBlank() -> SearchResults(
                    query, state, icons, padding, onOpen = actions::launch, onOptions = showOptions,
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(DRAWER_COLUMNS),
                    state = gridState,
                    contentPadding = gridPadding(padding),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    state.card?.let { card ->
                        item(key = "card", span = { GridItemSpan(maxLineSpan) }) {
                            SuggestionCard(
                                card = card,
                                icons = icons,
                                iconEpoch = state.iconEpoch,
                                actions = actions,
                                onOrganize = { overlay = Overlay.Organize },
                                onOtherFolder = showOptions,
                            )
                        }
                    }
                    val frequent = mostUsed(state.apps, state.usage, DRAWER_COLUMNS)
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
                    items(state.arranged.folders, key = { "folder ${it.folder.id}" }) { contents ->
                        FolderTile(
                            contents = contents,
                            icons = icons,
                            iconEpoch = state.iconEpoch,
                            onClick = { openFolderId = contents.folder.id },
                            onLongClick = { overlay = Overlay.EditFolder(contents.folder.id) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                    items(state.arranged.loose, key = { it.id }) { app ->
                        AppTile(
                            app, icons, state.iconEpoch, { actions.launch(app) }, { showOptions(app) },
                            Modifier.animateItem(),
                        )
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
                val app = state.apps.find { it.id == current.appId }
                if (app == null) {
                    overlay = null
                } else {
                    AppOptionsSheet(
                        app = app,
                        state = state,
                        icons = icons,
                        actions = actions,
                        onNewFolder = { overlay = Overlay.EditFolder(folderId = null, appToMove = app) },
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
            Overlay.Organize -> OrganizeScreen(
                state = state,
                icons = icons,
                onAccept = {
                    actions.acceptSuggestions(it)
                    overlay = null
                },
                onDismiss = { overlay = null },
            )
            null -> Unit
        }
    }
}

private fun gridPadding(scaffold: PaddingValues) = PaddingValues(
    start = 8.dp,
    end = 8.dp,
    top = scaffold.calculateTopPadding() + 12.dp,
    bottom = scaffold.calculateBottomPadding() + 12.dp,
)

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
) {
    val results = remember(query, state.apps, state.usage) { search(state.apps, query, state.usage) }
    if (results.isEmpty()) {
        NoResults(query, Modifier.padding(padding))
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(DRAWER_COLUMNS),
        contentPadding = gridPadding(padding),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(results, key = { it.id }) { app ->
            AppTile(app, icons, state.iconEpoch, { onOpen(app) }, { onOptions(app) })
        }
    }
}

@Composable
private fun NoResults(query: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.no_results, query.trim()), textAlign = TextAlign.Center)
        TextButton(
            onClick = {
                val uri = "market://search".toUri().buildUpon()
                    .appendQueryParameter("q", query.trim())
                    .appendQueryParameter("c", "apps")
                    .build()
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (_: ActivityNotFoundException) {
                    // A phone without the store has nothing to open.
                }
            },
        ) {
            Text(stringResource(R.string.search_in_store))
        }
    }
}

@Composable
private fun SearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onNewFolder: () -> Unit,
    onOrganize: () -> Unit,
    hasRoundIcons: Boolean,
    onRoundIconsChange: (Boolean) -> Unit,
) {
    // The bar has its own background up to the screen edge, so the list never shows through.
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier.weight(1f).fillMaxWidth(),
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
            OptionsMenu(onOrganize, hasRoundIcons, onRoundIconsChange)
        }
    }
}

@Composable
private fun OptionsMenu(onOrganize: () -> Unit, hasRoundIcons: Boolean, onRoundIconsChange: (Boolean) -> Unit) {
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
                text = { Text(stringResource(R.string.round_icons)) },
                onClick = {
                    isOpen = false
                    onRoundIconsChange(!hasRoundIcons)
                },
                trailingIcon = { Checkbox(checked = hasRoundIcons, onCheckedChange = null) },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.installed_version, BuildConfig.VERSION_NAME)) },
                onClick = {},
                enabled = false,
            )
        }
    }
}
