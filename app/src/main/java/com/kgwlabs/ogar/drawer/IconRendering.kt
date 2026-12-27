package com.kgwlabs.ogar.drawer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.get
import androidx.core.graphics.scale

/** Adaptive icon layers reach a quarter of the icon size beyond each edge. */
private const val LAYER_MARGIN = 0.25f
private const val LEGACY_SCALE = 0.7f

private const val ROUNDED_CORNER = 0.28f

data class IconColors(val background: Int, val foreground: Int)

/** Gives every icon the same outline. With [colors], icons that support it are drawn in two system colors. */
fun renderIcon(icon: Drawable, size: Int, shape: IconShape, colors: IconColors? = null): Bitmap {
    val result = createBitmap(size, size)
    val canvas = Canvas(result)
    if (icon is AdaptiveIconDrawable) {
        val margin = (size * LAYER_MARGIN).toInt()
        val single = if (colors != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) icon.monochrome else null
        val layers = if (colors != null && single != null) {
            listOf(colors.background.toDrawable(), single.mutate().apply { setTint(colors.foreground) })
        } else {
            listOfNotNull(icon.background, icon.foreground)
        }
        layers.forEach { layer ->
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
    return cut(result, outline(size, shape))
}

/** Draws an app the pack does not know with the pack's own background, mask and overlay. */
fun renderFramed(icon: Bitmap, frame: IconFrame): Bitmap {
    val size = icon.width
    val result = createBitmap(size, size)
    val canvas = Canvas(result)
    val scaled = (size * frame.scale).toInt()
    val offset = (size - scaled) / 2f
    canvas.drawBitmap(icon.scale(scaled, scaled), offset, offset, null)
    fun draw(layer: Drawable?, mode: PorterDuff.Mode) {
        val bitmap = layer?.toBitmap(size, size) ?: return
        canvas.drawBitmap(bitmap, 0f, 0f, Paint().apply { xfermode = PorterDuffXfermode(mode) })
    }
    // In this format the mask marks what to remove.
    draw(frame.mask, PorterDuff.Mode.DST_OUT)
    draw(frame.back, PorterDuff.Mode.DST_OVER)
    draw(frame.overlay, PorterDuff.Mode.SRC_OVER)
    return result
}

private fun outline(size: Int, shape: IconShape): Path {
    val edge = size.toFloat()
    return when (shape) {
        IconShape.SYSTEM ->
            AdaptiveIconDrawable(Color.BLACK.toDrawable(), null).apply { setBounds(0, 0, size, size) }.iconMask
        IconShape.ROUND -> Path().apply { addCircle(edge / 2, edge / 2, edge / 2, Path.Direction.CW) }
        IconShape.ROUNDED_SQUARE -> Path().apply {
            addRoundRect(0f, 0f, edge, edge, edge * ROUNDED_CORNER, edge * ROUNDED_CORNER, Path.Direction.CW)
        }
    }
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
