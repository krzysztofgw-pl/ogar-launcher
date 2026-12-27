package com.kgwlabs.ogar

import android.graphics.PixelFormat
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class MainActivityTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `new folder is saved to disk`() {
        val file = File(rule.activity.filesDir, "layout.json")
        rule.waitUntil(5_000) { rule.runOnUiThread { rule.activity.isDrawerLoaded } }
        rule.onNodeWithContentDescription("New folder").performClick()
        rule.onNodeWithText("Name").performTextInput("Travel")
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("Travel").assertExists()
        rule.waitUntil(5_000) { file.exists() && "Travel" in file.readText() }
        assertTrue(file.length() > 0)
    }

    @Test
    fun `window is see-through from the start, whatever its background`() {
        rule.waitUntil(5_000) { rule.runOnUiThread { rule.activity.isDrawerLoaded } }
        rule.waitForIdle()
        assertEquals(PixelFormat.TRANSLUCENT, rule.activity.window.attributes.format)
    }
}
