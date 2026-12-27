package com.kgwlabs.ogar.home

import android.app.Application
import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.JsonStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** A message at the bottom. [removed] is a widget that can still be brought back. */
data class HomeMessage(@StringRes val text: Int, val removed: PlacedWidget? = null)

data class HomeState(
    val isLoaded: Boolean = false,
    val layout: HomeLayout = HomeLayout(),
    /** Null until the list of widgets is read. */
    val choices: List<WidgetChoice>? = null,
    val message: HomeMessage? = null,
)

interface HomeActions {
    fun setCellSize(widthDp: Float, heightDp: Float)
    fun findChoices()
    fun moveWidget(id: Int, page: Int, area: GridArea)
    fun moveIcon(item: HomeItem, place: IconPlace)
    fun removeIcon(item: HomeItem)
    fun addIcons(shortcuts: List<Shortcut>, page: Int)
    fun remove(id: Int)
    fun restore(widget: PlacedWidget)
    fun messageShown(message: HomeMessage)
}

private const val NO_ID = -1
private const val PENDING_ID = "pendingId"
private const val PENDING_PAGE = "pendingPage"

class HomeViewModel(application: Application) : AndroidViewModel(application), HomeActions {
    // Widget numbers mean nothing on another phone, so only icons go to the settings backup.
    private val store = JsonStore(File(application.filesDir, "home.json"), HomeLayout.serializer(), HomeLayout())
    private val saved = application.getSharedPreferences("home", Context.MODE_PRIVATE)
    private val writeLock = Mutex()
    private var cellWidthDp = 76f
    private var cellHeightDp = 90f

    private val mutableState = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = mutableState.asStateFlow()
    val widgets = Widgets(application) { forget(it) }

    /** The widget waiting for a consent or a configuration screen. Survives closing the app in the meantime. */
    val pendingId: Int? get() = saved.getInt(PENDING_ID, NO_ID).takeIf { it != NO_ID }

    private val stored = viewModelScope.launch {
        val layout = withContext(Dispatchers.IO) { store.read() }
        mutableState.update { it.copy(isLoaded = true, layout = layout) }
        // Left behind when adding was interrupted.
        val known = layout.widgets.mapTo(HashSet()) { it.id }
        for (id in widgets.ids) if (id !in known && id != pendingId) widgets.delete(id)
    }

    fun startAdding(page: Int): Int {
        cancelAdding()
        val id = widgets.allocate()
        saved.edit { putInt(PENDING_ID, id).putInt(PENDING_PAGE, page) }
        return id
    }

    fun finishAdding() {
        val id = pendingId ?: return
        val page = saved.getInt(PENDING_PAGE, 0)
        viewModelScope.launch {
            stored.join()
            val info = widgets.info(id)
            val layout = info?.let {
                state.value.layout.withNewWidget(
                    id, page, widgets.widthInCells(it, cellWidthDp), widgets.heightInCells(it, cellHeightDp),
                )
            }
            if (layout == null) {
                cancelAdding()
                show(HomeMessage(if (info == null) R.string.widget_failed else R.string.no_room_for_widget))
            } else {
                clearPending()
                setLayout(layout)
            }
        }
    }

    fun cancelAdding() {
        pendingId?.let(widgets::delete)
        clearPending()
    }

    fun showFailure() = show(HomeMessage(R.string.widget_failed))

    private fun clearPending() = saved.edit { clear() }

    override fun setCellSize(widthDp: Float, heightDp: Float) {
        cellWidthDp = widthDp
        cellHeightDp = heightDp
    }

    override fun findChoices() {
        viewModelScope.launch {
            val choices = widgets.choices(cellWidthDp, cellHeightDp)
            mutableState.update { it.copy(choices = choices) }
        }
    }

    override fun moveWidget(id: Int, page: Int, area: GridArea) = setLayout(state.value.layout.withArea(id, page, area))

    override fun moveIcon(item: HomeItem, place: IconPlace) = setLayout(state.value.layout.withIconMoved(item, place))

    override fun removeIcon(item: HomeItem) = setLayout(state.value.layout.withoutIcon(item))

    override fun addIcons(shortcuts: List<Shortcut>, page: Int) {
        for (shortcut in shortcuts) addIcon(shortcut, page) ?: return show(HomeMessage(R.string.no_room_for_icon))
    }

    /** Returns the page where the icon was put, or null when there is no room. */
    fun addIcon(shortcut: Shortcut, page: Int): Int? {
        if (!state.value.isLoaded) return null
        val layout = state.value.layout.withNewIcon(shortcut, page) ?: return null
        setLayout(layout)
        return layout.icons.last().page
    }

    /** The first dock holds the apps the user opens most. Later only the user changes it. */
    fun fillDock(appIds: List<String>) {
        val layout = state.value.layout
        if (!state.value.isLoaded || layout.dock != null || appIds.isEmpty()) return
        setLayout(layout.copy(dock = appIds.map { Shortcut(appId = it) }))
    }

    /** What the backup keeps. */
    suspend fun savedIcons(): HomeLayout {
        stored.join()
        return state.value.layout.copy(widgets = emptyList())
    }

    suspend fun restoreIcons(saved: HomeLayout) {
        stored.join()
        setLayout(state.value.layout.withIconsFrom(saved))
    }

    /** Android forgets the widget only after the message is gone, so that it can come back with its configuration. */
    override fun remove(id: Int) {
        val layout = state.value.layout
        val widget = layout.widgets.find { it.id == id } ?: return
        setLayout(layout.copy(widgets = layout.widgets - widget))
        show(HomeMessage(R.string.widget_removed, widget))
    }

    override fun restore(widget: PlacedWidget) {
        val layout = state.value.layout
        if (layout.canPlace(widget.id, widget.page, widget.area)) {
            setLayout(layout.copy(widgets = layout.widgets + widget))
        } else {
            widgets.delete(widget.id)
            show(HomeMessage(R.string.no_room_for_widget))
        }
    }

    override fun messageShown(message: HomeMessage) {
        mutableState.update { if (it.message == message) it.copy(message = null) else it }
        val id = message.removed?.id ?: return
        if (state.value.layout.widgets.none { it.id == id }) widgets.delete(id)
    }

    /** The app of the widget is gone. */
    private fun forget(id: Int) {
        viewModelScope.launch {
            stored.join()
            val layout = state.value.layout
            setLayout(layout.copy(widgets = layout.widgets.filter { it.id != id }))
        }
    }

    private fun show(message: HomeMessage) {
        // The previous message is replaced, so its widget can no longer be brought back.
        state.value.message?.let(::messageShown)
        mutableState.update { it.copy(message = message) }
    }

    private fun setLayout(layout: HomeLayout) {
        if (layout == state.value.layout) return
        mutableState.update { it.copy(layout = layout) }
        viewModelScope.launch(Dispatchers.IO) {
            writeLock.withLock { store.write(state.value.layout) }
        }
    }
}
