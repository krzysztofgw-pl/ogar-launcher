package com.kgwlabs.ogar.drawer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.get

/** Adaptive icon layers reach a quarter of the icon size beyond each edge. */
private const val LAYER_MARGIN = 0.25f
private const val LEGACY_SCALE = 0.7f

/** Gives every icon the same outline: the one set in the system, or a circle. */
fun renderIcon(icon: Drawable, size: Int, isRound: Boolean): Bitmap {
    val result = createBitmap(size, size)
    val canvas = Canvas(result)
    if (icon is AdaptiveIconDrawable) {
        val margin = (size * LAYER_MARGIN).toInt()
        listOfNotNull(icon.background, icon.foreground).forEach { layer ->
            layer.setBounds(-margin, -margin, size + margin, size + margin)
            layer.draw(canvas)
        }
    } else {
        val legacy = icon.toBitmap(size, size)
        if (fillsSquare(legacy)) {
            canvas.drawBitmap(legacy, 0f, 0f, null)
        } else {
            // An icon with its own outline goes on a white plate, like in the system launcher.
            canvas.drawColor(Color.WHITE)
            canvas.translate(size * (1 - LEGACY_SCALE) / 2, size * (1 - LEGACY_SCALE) / 2)
            canvas.scale(LEGACY_SCALE, LEGACY_SCALE)
            canvas.drawBitmap(legacy, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }
    return cut(result, outline(size, isRound))
}

private fun outline(size: Int, isRound: Boolean): Path =
    if (isRound) {
        Path().apply { addCircle(size / 2f, size / 2f, size / 2f, Path.Direction.CW) }
    } else {
        AdaptiveIconDrawable(ColorDrawable(Color.BLACK), null).apply { setBounds(0, 0, size, size) }.iconMask
    }

private fun cut(source: Bitmap, outline: Path): Bitmap {
    val result = createBitmap(source.width, source.height)
    val canvas = Canvas(result)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    canvas.drawPath(outline, paint)
    paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    canvas.drawBitmap(source, 0f, 0f, paint)
    return result
}

/** True when the picture covers nearly the whole square, so cutting it leaves no gaps. */
private fun fillsSquare(bitmap: Bitmap): Boolean {
    val steps = 16
    val opaque = (0 until steps * steps).count { index ->
        val x = (index % steps) * (bitmap.width - 1) / (steps - 1)
        val y = (index / steps) * (bitmap.height - 1) / (steps - 1)
        Color.alpha(bitmap[x, y]) > 200
    }
    return opaque >= steps * steps * 0.95
}
