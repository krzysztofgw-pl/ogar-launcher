package com.kgwlabs.ogar.drawer

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kgwlabs.ogar.R
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A message at the bottom of the screen. [undo] is the layout from before the change. */
data class DrawerMessage(@StringRes val text: Int, val args: List<String> = emptyList(), val undo: Layout? = null)

data class DrawerState(
    val isLoaded: Boolean = false,
    val apps: List<AppEntry> = emptyList(),
    val layout: Layout = Layout(),
    val arranged: ArrangedApps = ArrangedApps(),
    val usage: Map<String, Double> = emptyMap(),
    val message: DrawerMessage? = null,
    /** Grows when icons must be loaded again. */
    val iconEpoch: Int = 0,
)

interface DrawerActions {
    fun launch(app: AppEntry)
    fun showInfo(app: AppEntry)
    fun uninstall(app: AppEntry)
    fun moveTo(app: AppEntry, folderId: String?)
    fun useRules(app: AppEntry)
    fun saveFolder(folderId: String?, name: String, ruleWords: List<String>, appToMove: AppEntry?)
    fun deleteFolder(folder: Folder)
    fun setFolderApps(folder: Folder, selected: Set<String>)
    fun undo(layout: Layout)
    fun messageShown(message: DrawerMessage)
}

class DrawerViewModel(application: Application) : AndroidViewModel(application), DrawerActions {
    private val installedApps = InstalledApps(application)
    private val layoutStore = JsonStore(File(application.filesDir, "layout.json"), Layout.serializer(), Layout())
    private val usageStore = JsonStore(File(application.filesDir, "usage.json"), Usage.serializer(), Usage())
    private val writeLock = Mutex()
    private var usage = Usage()

    private val mutableState = MutableStateFlow(DrawerState())
    val state: StateFlow<DrawerState> = mutableState.asStateFlow()
    val icons: IconSource get() = installedApps

    private val stored: Job = viewModelScope.launch {
        val (layout, savedUsage) = withContext(Dispatchers.IO) { layoutStore.read() to usageStore.read() }
        usage = savedUsage
        mutableState.update { it.copy(layout = layout) }
    }

    init {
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
            val apps = installedApps.load()
            mutableState.update {
                it.copy(
                    isLoaded = true,
                    apps = apps,
                    arranged = arrange(apps, it.layout),
                    usage = usage.scores(System.currentTimeMillis()),
                )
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
            DrawerMessage(R.string.moved_out, listOf(app.label), layout)
        } else {
            DrawerMessage(R.string.moved_to_folder, listOf(app.label, folder.name), layout)
        }
        layout.withPin(app, folder?.id) to message
    }

    override fun useRules(app: AppEntry) = change { layout ->
        layout.withoutPin(app, state.value.apps) to DrawerMessage(R.string.moved_automatic, listOf(app.label), layout)
    }

    override fun saveFolder(folderId: String?, name: String, ruleWords: List<String>, appToMove: AppEntry?) =
        change { layout ->
            val folder = Folder(folderId ?: UUID.randomUUID().toString(), name.trim(), ruleWords)
            val saved = layout.withFolder(folder)
            if (appToMove == null) {
                saved to null
            } else {
                saved.withPin(appToMove, folder.id) to
                    DrawerMessage(R.string.moved_to_folder, listOf(appToMove.label, folder.name), layout)
            }
        }

    override fun deleteFolder(folder: Folder) = change { layout ->
        layout.withoutFolder(folder.id) to DrawerMessage(R.string.folder_deleted, listOf(folder.name), layout)
    }

    override fun setFolderApps(folder: Folder, selected: Set<String>) = change { layout ->
        val changed = layout.withFolderApps(folder.id, selected, state.value.apps)
        changed to DrawerMessage(R.string.folder_apps_changed, listOf(folder.name), layout).takeIf { changed != layout }
    }

    override fun undo(layout: Layout) = change { layout to null }

    override fun messageShown(message: DrawerMessage) {
        mutableState.update { if (it.message === message) it.copy(message = null) else it }
    }

    private fun change(transform: (Layout) -> Pair<Layout, DrawerMessage?>) {
        // Before the saved layout is read, a change would overwrite it.
        if (!state.value.isLoaded) return
        val (layout, message) = transform(state.value.layout)
        mutableState.update { it.copy(layout = layout, arranged = arrange(it.apps, layout), message = message) }
        save { layoutStore.write(state.value.layout) }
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
        mutableState.update { it.copy(message = DrawerMessage(R.string.launch_failed, listOf(app.label))) }
    }
}
