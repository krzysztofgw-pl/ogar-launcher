package com.kgwlabs.ogar.home

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.kgwlabs.ogar.OgarTheme
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.AppEntry
import com.kgwlabs.ogar.drawer.DrawerState
import com.kgwlabs.ogar.drawer.Folder
import com.kgwlabs.ogar.drawer.HomeSearch
import com.kgwlabs.ogar.drawer.HomeSettings
import com.kgwlabs.ogar.drawer.IconSource
import com.kgwlabs.ogar.drawer.Layout
import com.kgwlabs.ogar.drawer.Settings
import com.kgwlabs.ogar.drawer.arrange
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "pl-w411dp-h891dp-xxhdpi")
class HomeScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf(HomeState(isLoaded = true))
    private val added = mutableListOf<Pair<String, Int>>()
    private var cellWidthDp = 0f

    private val actions = object : HomeActions {
        override fun setCellSize(widthDp: Float, heightDp: Float) { cellWidthDp = widthDp }
        override fun findChoices() {
            state = state.copy(
                choices = listOf(
                    WidgetChoice("a", "Kalendarz", "Plan dnia", 4, 3),
                    WidgetChoice("b", "Kalendarz", "Miesiąc", 5, 4),
                    WidgetChoice("c", "Pogoda", "Prognoza", 5, 2),
                ),
            )
        }
        override fun moveWidget(id: Int, page: Int, area: GridArea) { state = state.copy(layout = state.layout.withArea(id, page, area)) }
        override fun moveIcon(item: HomeItem, place: IconPlace) { state = state.copy(layout = state.layout.withIconMoved(item, place)) }
        override fun removeIcon(item: HomeItem) { state = state.copy(layout = state.layout.withoutIcon(item)) }
        override fun addIcons(shortcuts: List<Shortcut>, page: Int) {
            state = state.copy(layout = shortcuts.fold(state.layout) { layout, icon -> layout.withNewIcon(icon, page)!! })
        }
        override fun remove(id: Int) {
            val widget = state.layout.widgets.first { it.id == id }
            state = state.copy(
                layout = HomeLayout(widgets = state.layout.widgets - widget),
                message = HomeMessage(R.string.widget_removed, widget),
            )
        }
        override fun restore(widget: PlacedWidget) {
            state = state.copy(layout = HomeLayout(widgets = state.layout.widgets + widget))
        }
        override fun messageShown(message: HomeMessage) { state = state.copy(message = null) }
    }

    private val drawerApps = listOf("Aparat", "Budzik", "Galeria", "Mapa rowerowa", "Muzyka", "Notatnik", "Pogoda", "Radio", "Szachy")
        .map { AppEntry("test.${it.lowercase().replace(' ', '.')}", "Main", it) }
    private val launched = mutableListOf<String>()
    private var searches = 0
    private var homeSettings by mutableStateOf(HomeSettings())
    private val icons = object : IconSource {
        override fun cached(app: AppEntry): ImageBitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(android.graphics.Color.HSVToColor(floatArrayOf((app.label.hashCode() and 0xff) * 1.4f, 0.5f, 0.8f))) }
            .asImageBitmap()
        override suspend fun load(app: AppEntry) = cached(app)
    }

    private fun shortcut(label: String) = Shortcut(appId = drawerApps.first { it.label == label }.id)

    private fun show(vararg widgets: PlacedWidget) = show(HomeLayout(widgets = widgets.toList()))

    private fun show(layout: HomeLayout) {
        state = state.copy(layout = layout)
        val drawerLayout = Layout(folders = listOf(Folder("media", "Media", listOf("muzyka", "radio"))))
        rule.setContent {
            OgarTheme {
                val apps = HomeApps(
                    state = DrawerState(true, drawerApps, drawerLayout, arrange(drawerApps, drawerLayout), settings = Settings(home = homeSettings)),
                    icons = icons, isWallpaperDark = false, onLaunch = { launched += it.label },
                    onOptions = {}, onEditFolder = {}, onPickApps = {},
                )
                HomeScreen(
                    state, actions, apps,
                    onAdd = { choice, page -> added += choice.label to page },
                    onOpenDrawer = {}, onSearch = { searches++ }, canReconfigure = { it == 1 }, onReconfigure = {}, preview = { _, _ -> null },
                ) { widget, _, modifier ->
                    Box(modifier.background(Color(0xFFBBD0F0), RoundedCornerShape(16.dp)), Alignment.Center) {
                        Text("Widget ${widget.id}")
                    }
                }
            }
        }
    }

    @Test
    fun `the search bar stands above the dock and can be hidden`() {
        show(HomeLayout(widgets = listOf(PlacedWidget(1, 0, GridArea(0, 0, 5, 3))), dock = listOf(shortcut("Aparat"), shortcut("Radio"))))
        val bar = rule.onNodeWithText("Szukaj w Google")
        screenshot("home-search")
        bar.performClick()
        assertEquals(1, searches)
        startArranging()
        bar.performClick()
        assertEquals(1, searches)
        homeSettings = HomeSettings(search = HomeSearch.HIDDEN)
        bar.assertDoesNotExist()
    }

    @Test
    fun `a widget is chosen from the list`() {
        show()
        startArranging()
        rule.onNodeWithText("Dodaj widget").performClick()
        screenshot("home-picker")
        rule.onNode(hasSetTextAction()).performTextInput("pogoda")
        rule.onNodeWithText("Miesiąc").assertDoesNotExist()
        rule.onNodeWithText("Prognoza").performClick()
        assertEquals(listOf("Prognoza" to 0), added)
    }

    @Test
    fun `widgets are moved, resized, removed and brought back`() {
        val other = PlacedWidget(2, 0, GridArea(0, 4, 5, 2))
        show(PlacedWidget(1, 0, GridArea(0, 0, 3, 3)), other)
        startArranging()
        screenshot("home-edit")
        val cell = cellWidthDp * rule.density.density

        rule.onNodeWithText("Widget 1").performTouchInput { swipe(center, center.copy(x = center.x + cell * 2.3f), 400) }
        assertEquals(GridArea(2, 0, 3, 3), state.layout.widgets.first().area)

        rule.onAllNodesWithContentDescription("Zmień rozmiar").onFirst().performTouchInput { swipe(center, center.copy(x = center.x - cell * 1.3f), 400) }
        assertEquals(GridArea(2, 0, 2, 3), state.layout.widgets.first().area)

        // The place is taken, so nothing changes.
        rule.onNodeWithText("Widget 1").performTouchInput { swipe(center, center.copy(y = center.y + cell * 3f), 400) }
        assertEquals(GridArea(2, 0, 2, 3), state.layout.widgets.first().area)

        actions.remove(1)
        rule.onNodeWithText("Widget 1").assertDoesNotExist()
        rule.onNodeWithText("Cofnij").performClick()
        rule.waitForIdle()
        assertEquals(setOf(1, 2), state.layout.widgets.map { it.id }.toSet())
    }

    @Test
    fun `apps and folders are added, opened and dragged to the dock and to the next page`() {
        show(HomeLayout(widgets = listOf(PlacedWidget(1, 0, GridArea(0, 0, 5, 2))), dock = listOf("Aparat", "Budzik", "Galeria").map(::shortcut)))
        startArranging()
        rule.onNodeWithText("Dodaj aplikacje").performClick()
        screenshot("home-icons")
        rule.onNodeWithText("Media").performClick()
        rule.onNodeWithText("Pogoda").performClick()
        rule.onNodeWithText("Mapa rowerowa").performClick()
        rule.onNodeWithText("Zapisz").performClick()
        rule.onNodeWithText("Pogoda").performClick()
        assertEquals(emptyList<String>(), launched)
        screenshot("home-arranging")
        rule.onNodeWithText("Gotowe").performClick()
        screenshot("home-ready")
        rule.onNodeWithText("Pogoda").performClick()
        rule.onNodeWithText("Media").performClick()
        rule.onNodeWithText("Radio").performClick()
        rule.onNodeWithContentDescription("Budzik").performClick()
        assertEquals(listOf("Pogoda", "Radio", "Budzik"), launched)

        startArranging()
        val dock = rule.onNodeWithContentDescription("Budzik").getBoundsInRoot()
        val target = with(rule.density) { Offset(dock.left.toPx(), dock.top.toPx() + 40) }
        val weather = rule.onNodeWithText("Pogoda").getBoundsInRoot()
        val start = with(rule.density) { Offset((weather.left + weather.width / 2).toPx(), (weather.top + weather.height / 2).toPx()) }
        rule.onRoot().performTouchInput { swipe(start, target, 400) }
        rule.waitForIdle()
        assertEquals(listOf("Aparat", "Pogoda", "Budzik", "Galeria").map(::shortcut), state.layout.dockIcons)

        // Holding at the edge turns the page.
        val map = rule.onNodeWithText("Mapa rowerowa").getBoundsInRoot()
        val from = with(rule.density) { Offset((map.left + map.width / 2).toPx(), (map.top + map.height / 2).toPx()) }
        rule.onRoot().performTouchInput {
            down(from)
            moveTo(Offset(width - 5f, from.y))
            advanceEventTime(200)
        }
        rule.mainClock.advanceTimeBy(1_100)
        rule.onRoot().performTouchInput {
            moveTo(Offset(width / 2f, height / 3f))
            up()
        }
        rule.waitForIdle()
        assertEquals(1, state.layout.icons.first { it.shortcut == shortcut("Mapa rowerowa") }.page)

        rule.onNodeWithContentDescription("Usuń Aparat z ekranu głównego").performClick()
        assertEquals(3, state.layout.dockIcons.size)
    }

    private fun startArranging() {
        rule.onRoot().performTouchInput { longClick(Offset(width * 0.5f, height * 0.68f)) }
        rule.waitForIdle()
    }

    private fun screenshot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(image)) }
        val folder = File("build/screenshots").apply { mkdirs() }
        File(folder, "$name-0.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
