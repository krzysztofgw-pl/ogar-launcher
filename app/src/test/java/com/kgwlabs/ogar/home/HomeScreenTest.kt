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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.kgwlabs.ogar.OgarTheme
import com.kgwlabs.ogar.R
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
        override fun move(id: Int, area: GridArea) { state = state.copy(layout = state.layout.withArea(id, area)) }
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

    private fun show(vararg widgets: PlacedWidget) {
        state = state.copy(layout = HomeLayout(widgets = widgets.toList()))
        rule.setContent {
            OgarTheme {
                HomeScreen(
                    state, actions,
                    onAdd = { choice, page -> added += choice.label to page },
                    onOpenDrawer = {}, canReconfigure = { it == 1 }, onReconfigure = {}, preview = { _, _ -> null },
                ) { widget, _, modifier ->
                    Box(modifier.background(Color(0xFFBBD0F0), RoundedCornerShape(16.dp)), Alignment.Center) {
                        Text("Widget ${widget.id}")
                    }
                }
            }
        }
    }

    @Test
    fun `a widget is chosen from the list`() {
        show()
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
        rule.onNodeWithText("Ułóż").performClick()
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

    private fun screenshot(name: String) {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(image)) }
        val folder = File("build/screenshots").apply { mkdirs() }
        File(folder, "$name-0.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
