package com.kgwlabs.ogar.drawer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.AdaptiveIconDrawable
import android.util.Xml
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.get
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class IconRenderingTest {
    private val size = 96

    private fun render(source: Bitmap, shape: IconShape) =
        renderIcon(source.toDrawable(RuntimeEnvironment.getApplication().resources), size, shape)

    @Test
    fun `square legacy icon is cut without a plate`() {
        val square = createBitmap(size, size).apply { eraseColor(Color.RED) }
        for (shape in IconShape.entries) {
            val icon = render(square, shape)
            assertEquals(0, Color.alpha(icon[0, 0]))
            assertEquals(Color.RED, icon[size / 2, 2])
        }
    }

    @Test
    fun `legacy icon with its own outline gets a plate`() {
        val dot = createBitmap(size, size)
        Canvas(dot).drawCircle(size / 2f, size / 2f, size / 4f, Paint().apply { color = Color.BLUE })
        val icon = render(dot, IconShape.ROUND)
        assertEquals(0, Color.alpha(icon[0, 0]))
        assertEquals(Color.WHITE, icon[size / 2, 6])
        assertEquals(Color.BLUE, icon[size / 2, size / 2])
    }

    @Test
    fun `system colors apply only to icons that support them`() {
        val colors = IconColors(background = Color.YELLOW, foreground = Color.BLACK)
        val red = Color.RED.toDrawable()
        val single = AdaptiveIconDrawable(red, null, Color.GREEN.toDrawable())
        assertEquals(Color.BLACK, renderIcon(single, size, IconShape.ROUND, colors)[size / 2, size / 2])
        assertEquals(Color.RED, renderIcon(single, size, IconShape.ROUND)[size / 2, size / 2])
        val plain = AdaptiveIconDrawable(red, null)
        assertEquals(Color.RED, renderIcon(plain, size, IconShape.ROUND, colors)[size / 2, size / 2])
    }

    @Test
    fun `icon pack is read and matched`() {
        val xml = """
            <resources>
                <iconback img1="back" /><scale factor="0.5" />
                <item component="ComponentInfo{test.notes/test.notes.Main}" drawable="notes" />
                <item component="ComponentInfo{test.maps/.Main}" drawable="maps" />
                <item component=":BROWSER" drawable="ignored" />
                <calendar component="ComponentInfo{test.cal/test.cal.Main}" prefix="day_" />
            </resources>
        """
        val filter = parseAppFilter(Xml.newPullParser().apply { setInput(xml.reader()) })
        val asked = mutableListOf<String>()
        val pack = IconPack(filter) { asked += it; Color.BLUE.toDrawable() }
        pack.icon(AppEntry("test.notes", "test.notes.Main", "Notes"), 7)
        pack.icon(AppEntry("test.maps", "test.maps.Main", "Maps"), 7)
        pack.icon(AppEntry("test.cal", "test.cal.Main", "Calendar"), 7)
        val other = AppEntry("test.other", "Main", "Other")
        assertNull(pack.icon(other, 7))
        assertEquals(listOf("notes", "maps", "day_7"), asked)

        val red = createBitmap(size, size).apply { eraseColor(Color.RED) }
        val framed = renderFramed(red, pack.frame(other)!!)
        assertEquals(Color.BLUE, framed[2, 2])
        assertEquals(Color.RED, framed[size / 2, size / 2])
    }
}
