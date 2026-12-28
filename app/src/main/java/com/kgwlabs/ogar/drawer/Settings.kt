package com.kgwlabs.ogar.drawer

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

enum class IconTheme { ORIGINAL, SYSTEM_COLORS, PACK }

enum class IconShape { ROUND, ROUNDED_SQUARE, SYSTEM }

enum class ColorMode { SYSTEM, LIGHT, DARK }

@Serializable
data class IconStyle(
    val theme: IconTheme = IconTheme.ORIGINAL,
    /** Package name of the icon pack, used only with [IconTheme.PACK]. */
    val pack: String? = null,
    val shape: IconShape = IconShape.ROUND,
)

@Serializable
data class GridSettings(
    val columns: Int = 5,
    val iconDp: Int = 56,
    val labelPercent: Int = 100,
    /** Zero hides the labels. */
    val labelLines: Int = 2,
) {
    companion object {
        val COLUMNS = 3..7
        val ICON_DP = 40..72
        val LABEL_PERCENT = 80..140
        val LABEL_LINES = 0..2
    }
}

@Serializable
data class FolderSettings(val areFirst: Boolean = true, val previewCount: Int = 4)

@Serializable
data class MostUsedSettings(val isVisible: Boolean = true, val count: Int = 5) {
    companion object {
        val COUNT = 3..14
    }
}

@Serializable
data class LookSettings(
    val colorMode: ColorMode = ColorMode.SYSTEM,
    /** At 100 the wallpaper is hidden. */
    val backgroundPercent: Int = 100,
    /** Picks the background from the wallpaper. Moving the slider turns it off. */
    val isBackgroundAutomatic: Boolean = false,
    val isSearchOnTop: Boolean = false,
)

enum class SwipeDown { NOTIFICATIONS, SEARCH, NOTHING }

/** What the search bar above the dock opens. */
enum class HomeSearch { GOOGLE, OGAR, HIDDEN }

@Serializable
data class HomeSettings(
    val swipeDown: SwipeDown = SwipeDown.NOTIFICATIONS,
    val search: HomeSearch = HomeSearch.GOOGLE,
)

@Serializable
data class Settings(
    val icons: IconStyle = IconStyle(),
    val grid: GridSettings = GridSettings(),
    val folders: FolderSettings = FolderSettings(),
    val mostUsed: MostUsedSettings = MostUsedSettings(),
    val look: LookSettings = LookSettings(),
    val home: HomeSettings = HomeSettings(),
) {
    /** A chosen visibility turns off the automatic one, just like the slider. What is null stays as it is. */
    fun withLook(visiblePercent: Int?, colorMode: ColorMode?) = copy(
        look = look.copy(
            colorMode = colorMode ?: look.colorMode,
            backgroundPercent = visiblePercent?.let { 100 - it } ?: look.backgroundPercent,
            isBackgroundAutomatic = look.isBackgroundAutomatic && visiblePercent == null,
        ),
    )

    /** A backup can be edited by hand, so numbers are brought back to what the screen can show. */
    fun sanitized() = copy(
        grid = GridSettings(
            columns = grid.columns.coerceIn(GridSettings.COLUMNS),
            iconDp = grid.iconDp.coerceIn(GridSettings.ICON_DP),
            labelPercent = grid.labelPercent.coerceIn(GridSettings.LABEL_PERCENT),
            labelLines = grid.labelLines.coerceIn(GridSettings.LABEL_LINES),
        ),
        folders = folders.copy(previewCount = if (folders.previewCount > 4) 9 else 4),
        mostUsed = mostUsed.copy(count = mostUsed.count.coerceIn(MostUsedSettings.COUNT)),
        look = look.copy(backgroundPercent = look.backgroundPercent.coerceIn(0, 100)),
    )
}

/** Grid and folder settings needed by every tile. */
data class TileStyle(val grid: GridSettings = GridSettings(), val folders: FolderSettings = FolderSettings())

val LocalTileStyle = staticCompositionLocalOf { TileStyle() }

private const val READABLE_CONTRAST = 7.0
private const val MIN_AUTOMATIC_PERCENT = 30
private const val PERCENT_STEP = 5

/**
 * The most see-through background that keeps labels readable on each main wallpaper color.
 * Without wallpaper colors the background stays solid.
 */
fun suggestBackgroundPercent(background: Int, text: Int, wallpaperColors: List<Int>): Int {
    if (wallpaperColors.isEmpty()) return 100
    return (MIN_AUTOMATIC_PERCENT..100 step PERCENT_STEP).firstOrNull { percent ->
        val translucent = ColorUtils.setAlphaComponent(background, (percent * 2.55f).roundToInt())
        wallpaperColors.all { wallpaper ->
            val opaqueWallpaper = ColorUtils.setAlphaComponent(wallpaper, 255)
            val seen = ColorUtils.compositeColors(translucent, opaqueWallpaper)
            ColorUtils.calculateContrast(text, seen) >= READABLE_CONTRAST
        }
    } ?: 100
}
