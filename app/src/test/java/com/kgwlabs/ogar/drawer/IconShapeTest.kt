package com.kgwlabs.ogar.drawer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.get
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class IconShapeTest {
    private val size = 96

    private fun render(source: Bitmap, isRound: Boolean) =
        renderIcon(source.toDrawable(RuntimeEnvironment.getApplication().resources), size, isRound)

    @Test
    fun `square legacy icon is cut without a plate`() {
        val square = createBitmap(size, size).apply { eraseColor(Color.RED) }
        for (isRound in listOf(true, false)) {
            val icon = render(square, isRound)
            assertEquals(0, Color.alpha(icon[0, 0]))
            assertEquals(Color.RED, icon[size / 2, 2])
        }
    }

    @Test
    fun `legacy icon with its own outline gets a plate`() {
        val dot = createBitmap(size, size)
        Canvas(dot).drawCircle(size / 2f, size / 2f, size / 4f, Paint().apply { color = Color.BLUE })
        val icon = render(dot, isRound = true)
        assertEquals(0, Color.alpha(icon[0, 0]))
        assertEquals(Color.WHITE, icon[size / 2, 6])
        assertEquals(Color.BLUE, icon[size / 2, size / 2])
    }
}
