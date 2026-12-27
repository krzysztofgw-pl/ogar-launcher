package com.kgwlabs.ogar.home

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.MotionEvent
import android.widget.Button
import android.widget.FrameLayout
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import java.io.File
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.ExternalResource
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
    fun `chosen widget is saved after the user agrees`() {
        val file = File(compose.activity.filesDir, "home.json")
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
