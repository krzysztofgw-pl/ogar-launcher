package com.kgwlabs.ogar.drawer

import kotlinx.serialization.Serializable

enum class IconTheme { ORIGINAL, SYSTEM_COLORS, PACK }

enum class IconShape { SYSTEM, ROUND, ROUNDED_SQUARE }

@Serializable
data class IconStyle(
    val theme: IconTheme = IconTheme.ORIGINAL,
    /** Package name of the icon pack, used only with [IconTheme.PACK]. */
    val pack: String? = null,
    val shape: IconShape = IconShape.SYSTEM,
)

@Serializable
data class Settings(val icons: IconStyle = IconStyle())
