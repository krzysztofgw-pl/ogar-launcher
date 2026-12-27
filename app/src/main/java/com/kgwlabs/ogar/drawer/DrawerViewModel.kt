package com.kgwlabs.ogar.drawer

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kgwlabs.ogar.OgarApp
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.claude.CalendarReader
import com.kgwlabs.ogar.claude.ClaudeActions
import com.kgwlabs.ogar.claude.ClaudeAssistant
import com.kgwlabs.ogar.claude.ClaudeRecord
import com.kgwlabs.ogar.claude.ClaudeState
import com.kgwlabs.ogar.claude.KeyVault
import com.kgwlabs.ogar.home.HomeLayout
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** State from before a change. [settings] and [home] are given only if they changed too. */
data class Undo(val layout: Layout, val settings: Settings? = null, val home: HomeLayout? = null)

/** A message at the bottom of the screen. */
data class DrawerMessage(@StringRes val text: Int, val args: List<String> = emptyList(), val undo: Undo? = null)

/** A question above the drawer. At most one is shown at a time. */
sealed interface DrawerCard {
    data class Organize(val appCount: Int, val folderCount: Int) : DrawerCard
    data class NewApp(val suggestion: NewAppSuggestion) : DrawerCard
}

data class DrawerState(
    val isLoaded: Boolean = false,
    /** Without the hidden ones. */
    val apps: List<AppEntry> = emptyList(),
    val layout: Layout = Layout(),
    val arranged: ArrangedApps = ArrangedApps(),
    val usage: Map<String, Double> = emptyMap(),
    val suggestions: List<FolderSuggestion> = emptyList(),
    val card: DrawerCard? = null,
    val settings: Settings = Settings(),
    val iconPacks: List<IconPackInfo> = emptyList(),
    val wallpaperColors: List<Int> = emptyList(),
    val message: DrawerMessage? = null,
    val claude: ClaudeState = ClaudeState(),
    /** Grows when icons must be loaded again. */
    val iconEpoch: Int = 0,
    val hiddenApps: List<AppEntry> = emptyList(),
)

interface DrawerActions {
    val claude: ClaudeActions

    fun launch(app: AppEntry)
    fun showInfo(app: AppEntry)
    fun uninstall(app: AppEntry)
    fun moveTo(app: AppEntry, folderId: String?)
    /** No [folderId] makes a new folder called [name]. */
    fun moveAll(apps: List<AppEntry>, folderId: String?, name: String)
    fun useRules(app: AppEntry)
    fun setHidden(app: AppEntry, isHidden: Boolean)
    fun saveFolder(folderId: String?, name: String, ruleWords: List<String>, appToMove: AppEntry?)
    fun deleteFolder(folder: Folder)
    fun setFolderApps(folder: Folder, selected: Set<String>)
    /** [isFromScratch] first takes back all suggestions accepted earlier. */
    fun acceptSuggestions(accepted: List<AcceptedFolder>, isFromScratch: Boolean)
    fun closeCard(card: DrawerCard)
    fun setSettings(settings: Settings)
    fun findIconPacks()
    fun exportBackup(uri: Uri)
    fun importBackup(uri: Uri)
    fun importNovaFolders(uri: Uri)
    fun undo(undo: Undo)
    fun messageShown(message: DrawerMessage)
}

class DrawerViewModel(application: Application) : AndroidViewModel(application), DrawerActions {
    private val installedApps = InstalledApps(application)
    private val layoutStore = JsonStore(File(application.filesDir, "layout.json"), Layout.serializer(), Layout())
    private val usageStore = JsonStore(File(application.filesDir, "usage.json"), Usage.serializer(), Usage())
    private val historyStore =
        JsonStore(File(application.filesDir, "suggestions.json"), SuggestionHistory.serializer(), SuggestionHistory())
    private val settingsStore = JsonStore(File(application.filesDir, "settings.json"), Settings.serializer(), Settings())
    private val writeLock = Mutex()
    private val iconStyleLock = Mutex()
    private var history = SuggestionHistory()
    private var usage = Usage()
    private var settingsSave: Job? = null

    private val assistant = ClaudeAssistant(
        scope = viewModelScope,
        // Outside of every backup, as the key works only on this phone.
        vault = KeyVault(File(application.noBackupFilesDir, "claude-key")),
        store = JsonStore(File(application.noBackupFilesDir, "claude.json"), ClaudeRecord.serializer(), ClaudeRecord()),
        calendar = CalendarReader(application),
    )
    override val claude: ClaudeActions get() = assistant

    private val mutableState = MutableStateFlow(DrawerState())
    val state: StateFlow<DrawerState> = mutableState.asStateFlow()
    val icons: IconSource get() = installedApps

    private val stored: Job = viewModelScope.launch {
        val (layout, settings) = withContext(Dispatchers.IO) {
            usage = usageStore.read()
            history = historyStore.read()
            layoutStore.read() to settingsStore.read().sanitized()
        }
        mutableState.update { it.copy(layout = layout, settings = settings) }
    }

    init {
        viewModelScope.launch {
            assistant.state.collect { claude -> mutableState.update { it.copy(claude = claude) } }
        }
        viewModelScope.launch {
            installedApps.changes().collect { packageName ->
                installedApps.forgetIcons(packageName)
                mutableState.update { it.copy(iconEpoch = it.iconEpoch + 1) }
                refresh()
            }
        }
    }

    /** Called on every return to the screen, as apps may have changed while the process was asleep. */
    fun refresh() {
        viewModelScope.launch {
            stored.join()
            applyIconStyle()
            val wallpaperColors = installedApps.wallpaperColors()
            val apps = installedApps.load()
            if (history.knownPackages == null) {
                setHistory(history.copy(knownPackages = apps.mapTo(HashSet()) { it.packageKey }))
            }
            val scores = usage.scores(System.currentTimeMillis())
            mutableState.update {
                it.copy(isLoaded = true, apps = apps, hiddenApps = emptyList(), usage = scores, wallpaperColors = wallpaperColors).arranged()
            }
        }
    }

    override fun launch(app: AppEntry) {
        if (!installedApps.launch(app)) return showFailure(app)
        usage = usage.withLaunch(app.id, System.currentTimeMillis())
        save { usageStore.write(usage) }
    }

    override fun showInfo(app: AppEntry) {
        if (!installedApps.showInfo(app)) showFailure(app)
    }

    override fun uninstall(app: AppEntry) {
        if (!installedApps.uninstall(app)) showFailure(app)
    }

    override fun moveTo(app: AppEntry, folderId: String?) = change { layout ->
        val folder = layout.folders.find { it.id == folderId }
        val message = if (folder == null) {
            DrawerMessage(R.string.moved_out, listOf(app.label), Undo(layout))
        } else {
            DrawerMessage(R.string.moved_to_folder, listOf(app.label, folder.name), Undo(layout))
        }
        layout.withPin(app, folder?.id) to message
    }

    override fun moveAll(apps: List<AppEntry>, folderId: String?, name: String) = change { layout ->
        val folder = layout.folders.find { it.id == folderId } ?: Folder(UUID.randomUUID().toString(), name)
        apps.fold(layout.withFolder(folder)) { changed, app -> changed.withPin(app, folder.id) } to
            DrawerMessage(R.string.folder_apps_changed, listOf(folder.name), Undo(layout))
    }

    override fun useRules(app: AppEntry) = change { layout ->
        layout.withoutPin(app, state.value.apps) to DrawerMessage(R.string.moved_automatic, listOf(app.label), Undo(layout))
    }

    override fun setHidden(app: AppEntry, isHidden: Boolean) = change { layout ->
        if (isHidden) {
            layout.copy(hidden = layout.hidden + app.id) to DrawerMessage(R.string.app_hidden, listOf(app.label), Undo(layout))
        } else {
            layout.copy(hidden = layout.hidden - app.id) to null
        }
    }

    override fun saveFolder(folderId: String?, name: String, ruleWords: List<String>, appToMove: AppEntry?) =
        change { layout ->
            val folder = Folder(folderId ?: UUID.randomUUID().toString(), name.trim(), ruleWords)
            val saved = layout.withFolder(folder)
            if (appToMove == null) {
                saved to null
            } else {
                saved.withPin(appToMove, folder.id) to
                    DrawerMessage(R.string.moved_to_folder, listOf(appToMove.label, folder.name), Undo(layout))
            }
        }

    override fun deleteFolder(folder: Folder) = change { layout ->
        layout.withoutFolder(folder.id) to DrawerMessage(R.string.folder_deleted, listOf(folder.name), Undo(layout))
    }

    override fun setFolderApps(folder: Folder, selected: Set<String>) = change { layout ->
        val changed = layout.withFolderApps(folder.id, selected, state.value.apps)
        changed to DrawerMessage(R.string.folder_apps_changed, listOf(folder.name), Undo(layout)).takeIf { changed != layout }
    }

    override fun acceptSuggestions(accepted: List<AcceptedFolder>, isFromScratch: Boolean) {
        setHistory(history.copy(isStartCardClosed = true))
        change { layout ->
            val count = accepted.sumOf { it.apps.size }
            val base = if (isFromScratch) layout.withoutSuggestions(state.value.apps) else layout
            base.withAccepted(accepted) { UUID.randomUUID().toString() } to
                DrawerMessage(R.string.suggestions_accepted, listOf(count.toString()), Undo(layout)).takeIf { count > 0 }
        }
    }

    override fun closeCard(card: DrawerCard) {
        setHistory(
            when (card) {
                is DrawerCard.Organize -> history.copy(isStartCardClosed = true)
                is DrawerCard.NewApp ->
                    history.copy(knownPackages = history.knownPackages.orEmpty() + card.suggestion.app.packageKey)
            },
        )
        mutableState.update { it.arranged() }
    }

    override fun setSettings(settings: Settings) {
        if (!state.value.isLoaded) return
        mutableState.update { it.copy(settings = settings) }
        // Kept apart from saving: cancelled halfway, it would change the icons without redrawing them.
        viewModelScope.launch { applyIconStyle() }
        // A slider sends many values in a row, only the last one is worth saving.
        settingsSave?.cancel()
        settingsSave = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            save { settingsStore.write(state.value.settings) }
        }
    }

    private suspend fun applyIconStyle() = iconStyleLock.withLock {
        val settings = state.value.settings
        val isDark = when (settings.look.colorMode) {
            ColorMode.SYSTEM -> getApplication<Application>().resources.configuration.isNightModeActive
            ColorMode.LIGHT -> false
            ColorMode.DARK -> true
        }
        if (installedApps.setIconStyle(settings.icons, settings.grid.iconDp, isDark)) {
            mutableState.update { it.copy(iconEpoch = it.iconEpoch + 1) }
        }
    }

    override fun findIconPacks() {
        viewModelScope.launch {
            val packs = installedApps.iconPacks()
            mutableState.update { it.copy(iconPacks = packs) }
        }
    }

    /** Taken only when needed, because both models are created by the application. */
    private val home get() = getApplication<OgarApp>().home

    override fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val text = encodeBackup(state.value.layout, state.value.settings, home.savedIcons())
            val isSaved = writeText(getApplication(), uri, text)
            showMessage(DrawerMessage(if (isSaved) R.string.backup_saved else R.string.backup_save_failed))
        }
    }

    override fun importBackup(uri: Uri) {
        viewModelScope.launch {
            val backup = readText(getApplication(), uri)?.let(::decodeBackup)
                ?: return@launch showMessage(DrawerMessage(R.string.backup_unreadable))
            val previous = Undo(state.value.layout, state.value.settings, backup.home?.let { home.savedIcons() })
            change { backup.layout to DrawerMessage(R.string.backup_restored, undo = previous) }
            setSettings(backup.settings)
            backup.home?.let { home.restoreIcons(it) }
        }
    }

    override fun importNovaFolders(uri: Uri) {
        viewModelScope.launch {
            val folders = readNovaFolders(getApplication(), uri)
                ?: return@launch showMessage(DrawerMessage(R.string.nova_unreadable))
            val previous = state.value.layout
            val imported = previous.withImported(folders, state.value.apps) { UUID.randomUUID().toString() }
            val count = imported.pins.count { (id, pin) -> previous.pins[id] != pin }
            if (count == 0) return@launch showMessage(DrawerMessage(R.string.nova_no_folders))
            // The remaining apps can now be suggested for the imported folders.
            setHistory(history.copy(isStartCardClosed = false))
            change { imported to DrawerMessage(R.string.nova_imported, listOf(count.toString()), Undo(previous)) }
        }
    }

    override fun undo(undo: Undo) {
        change { undo.layout to null }
        undo.settings?.let(::setSettings)
        undo.home?.let { viewModelScope.launch { home.restoreIcons(it) } }
    }

    override fun messageShown(message: DrawerMessage) {
        mutableState.update { if (it.message === message) it.copy(message = null) else it }
    }

    private fun change(transform: (Layout) -> Pair<Layout, DrawerMessage?>) {
        // Before the saved layout is read, a change would overwrite it.
        if (!state.value.isLoaded) return
        val (layout, message) = transform(state.value.layout)
        mutableState.update { it.copy(layout = layout, message = message).arranged() }
        save { layoutStore.write(state.value.layout) }
    }

    /** Recomputes everything that follows from the installed apps, the layout and the history. */
    private fun DrawerState.arranged(): DrawerState {
        val (hiddenApps, apps) = splitHidden(apps + hiddenApps, layout.hidden)
        val arranged = arrange(apps, layout)
        val suggestions = suggestFolders(arranged)
        val newApp = suggestForNewApp(suggestions, layout, history)
        val card = when {
            newApp != null -> DrawerCard.NewApp(newApp)
            suggestions.isNotEmpty() && !history.isStartCardClosed ->
                DrawerCard.Organize(suggestions.sumOf { it.apps.size }, suggestions.size)
            else -> null
        }
        return copy(apps = apps, hiddenApps = hiddenApps, arranged = arranged, suggestions = suggestions, card = card)
    }

    private fun setHistory(value: SuggestionHistory) {
        history = value
        save { historyStore.write(value) }
    }

    private fun save(write: () -> Unit) {
        viewModelScope.launch {
            try {
                writeLock.withLock { withContext(Dispatchers.IO) { write() } }
            } catch (_: IOException) {
                mutableState.update { it.copy(message = DrawerMessage(R.string.save_failed)) }
            }
        }
    }

    private fun showFailure(app: AppEntry) {
        showMessage(DrawerMessage(R.string.launch_failed, listOf(app.label)))
    }

    private fun showMessage(message: DrawerMessage) {
        mutableState.update { it.copy(message = message) }
    }

    private companion object {
        const val SAVE_DELAY_MS = 300L
    }
}
