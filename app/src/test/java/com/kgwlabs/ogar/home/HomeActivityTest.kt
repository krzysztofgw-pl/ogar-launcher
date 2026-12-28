package com.kgwlabs.ogar.home

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Button
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.test.platform.app.InstrumentationRegistry
import com.kgwlabs.ogar.OgarApp
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.HomeSearch
import com.kgwlabs.ogar.drawer.HomeSettings
import com.kgwlabs.ogar.drawer.Settings
import com.kgwlabs.ogar.drawer.SwipeDown
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class HomeActivityTest {
    private val compose = createAndroidComposeRule<HomeActivity>()

    private val info = AppWidgetProviderInfo()

    private val widgetOnPhone = object : ExternalResource() {
        override fun before() {
            val context: Context = RuntimeEnvironment.getApplication()
            info.apply {
                provider = ComponentName(context, "TestWidget")
                label = "Test clock"
                minWidth = 100
                minHeight = 100
                widgetCategory = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
            }
            val activity = ActivityInfo().apply {
                applicationInfo = ApplicationInfo(context.applicationInfo)
                packageName = context.packageName
                name = "TestWidget"
                nonLocalizedLabel = "Test clock"
            }
            ReflectionHelpers.setField(info, "providerInfo", activity)
            val manager = shadowOf(AppWidgetManager.getInstance(context))
            manager.addInstalledProvider(info)
            manager.addInstalledProvidersForProfile(Process.myUserHandle(), info)
        }
    }

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(widgetOnPhone).around(compose)

    @Test
    fun `the system offers Ogar as a home app`() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addCategory(Intent.CATEGORY_DEFAULT)
            .setPackage(compose.activity.packageName)
        val found = compose.activity.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        assertEquals(listOf(HomeActivity::class.java.name), found.map { it.activityInfo.name })
        assertTrue(found.single().activityInfo.exported)
    }

    @Test
    fun `the drawer slides up and the Home button or going back closes it`() {
        val drawer = compose.onNodeWithContentDescription("New folder")
        val home = compose.onNodeWithContentDescription("Page 1 of 3")
        drawer.assertIsNotDisplayed()

        compose.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) }
        drawer.assertIsDisplayed()
        home.assertIsNotDisplayed()
        pressHome()
        drawer.assertIsNotDisplayed()
        home.assertIsDisplayed()

        compose.onNodeWithContentDescription("Apps").performClick()
        drawer.assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        drawer.assertIsNotDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertFalse(compose.activity.isFinishing)
    }

    @Test
    fun `swiping down can open the search`() {
        val drawer = (compose.activity.application as OgarApp).drawer
        compose.waitUntil(5_000) {
            // The apps are loaded in the background and handed over through the main thread.
            shadowOf(Looper.getMainLooper()).idle()
            drawer.state.value.isLoaded
        }
        compose.runOnUiThread { drawer.setSettings(Settings(home = HomeSettings(SwipeDown.SEARCH))) }
        compose.onRoot().performTouchInput { swipeDown(startY = height * 0.3f, endY = height * 0.6f) }
        compose.onNode(hasSetTextAction()).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `icons on the home screens come back from a backup and undo removes them`() {
        val app = compose.activity.application as OgarApp
        fun waitFor(condition: () -> Boolean) = compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            condition()
        }
        waitFor { app.drawer.state.value.isLoaded && app.home.state.value.isLoaded }
        val file = File(app.cacheDir, "backup.json")
        val icon = Shortcut(appId = "0:test/Main")
        compose.runOnUiThread {
            app.home.addIcon(icon, page = 1)
            app.drawer.exportBackup(Uri.fromFile(file))
        }
        waitFor { app.drawer.state.value.message?.text == R.string.backup_saved }

        val placed = app.home.state.value.layout.icons.single { it.shortcut == icon }
        compose.runOnUiThread {
            app.home.removeIcon(HomeItem.OfIcon(placed))
            app.drawer.importBackup(Uri.fromFile(file))
        }
        waitFor { placed in app.home.state.value.layout.icons }

        compose.runOnUiThread { app.drawer.undo(app.drawer.state.value.message!!.undo!!) }
        waitFor { placed !in app.home.state.value.layout.icons }
    }

    @Test
    fun `the search bar opens Google or the search of Ogar`() {
        val drawer = (compose.activity.application as OgarApp).drawer
        compose.waitUntil(5_000) {
            shadowOf(Looper.getMainLooper()).idle()
            drawer.state.value.isLoaded
        }
        compose.onNodeWithText("Search with Google").performClick()
        val opened = shadowOf(compose.activity).nextStartedActivity
        assertEquals("com.google.android.googlequicksearchbox", opened.`package`)

        compose.runOnUiThread { drawer.setSettings(Settings(home = HomeSettings(search = HomeSearch.OGAR))) }
        compose.onNode(hasText("Search apps") and hasSetTextAction().not()).performClick()
        compose.onNode(hasSetTextAction()).assertIsDisplayed().assertIsFocused()
    }

    @Test
    fun `the Home button ends arranging and shows the first page`() {
        pressHome()
        compose.onRoot().performTouchInput { swipeLeft() }
        compose.onNodeWithContentDescription("Page 2 of 3").assertIsDisplayed()
        startArranging()
        compose.onNodeWithText("Done").assertIsDisplayed()
        pressHome()
        compose.onNodeWithText("Done").assertDoesNotExist()
        compose.onNodeWithContentDescription("Page 1 of 3").assertIsDisplayed()
    }

    private fun startArranging() = compose.onRoot().performTouchInput { longClick(Offset(width * 0.3f, height * 0.3f)) }

    private fun pressHome() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        compose.runOnUiThread {
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(compose.activity, intent)
        }
        compose.waitForIdle()
    }

    @Test
    fun `chosen widget is saved after the user agrees`() {
        val file = File(compose.activity.filesDir, "home.json")
        startArranging()
        compose.onNodeWithText("Add widget").performClick()
        compose.waitUntil(5_000) { runCatching { compose.onNodeWithText("Test clock").assertExists() }.isSuccess }
        compose.onNodeWithText("Test clock").performClick()
        compose.waitForIdle()

        val request = shadowOf(compose.activity).nextStartedActivity
        assertEquals(AppWidgetManager.ACTION_APPWIDGET_BIND, request.action)
        val id = request.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1)
        shadowOf(AppWidgetManager.getInstance(compose.activity)).putWidgetInfo(id, info)
        compose.runOnUiThread { shadowOf(compose.activity).receiveResult(request, Activity.RESULT_OK, null) }
        compose.waitUntil(5_000) { file.exists() && "\"area\"" in file.readText() }
    }

    @Test
    fun `a held finger is noticed over a button and does not press it`() {
        var held = 0
        var clicks = 0
        val view = WidgetView(compose.activity) { held++ }
        val button = Button(compose.activity).apply { setOnClickListener { clicks++ } }
        compose.runOnUiThread {
            view.addView(button, FrameLayout.LayoutParams(300, 300))
            compose.activity.addContentView(view, FrameLayout.LayoutParams(300, 300))
        }
        compose.waitForIdle()
        fun touch(action: Int) = compose.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            view.dispatchTouchEvent(MotionEvent.obtain(now, now, action, 50f, 50f, 0))
        }

        touch(MotionEvent.ACTION_DOWN)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        touch(MotionEvent.ACTION_UP)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1 to 0, held to clicks)

        touch(MotionEvent.ACTION_DOWN)
        touch(MotionEvent.ACTION_UP)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(1 to 1, held to clicks)
    }
}
