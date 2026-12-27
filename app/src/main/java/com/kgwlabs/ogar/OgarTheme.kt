package com.kgwlabs.ogar

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kgwlabs.ogar.drawer.LocalDots
import com.kgwlabs.ogar.notifications.NotificationDots

/** Colors come from the user's wallpaper (Material You). Tiles also hear about notifications here. */
@Composable
fun OgarTheme(isDark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = if (isDark) {
        dynamicDarkColorScheme(context)
    } else {
        dynamicLightColorScheme(context)
    }
    val dots by NotificationDots.apps.collectAsStateWithLifecycle()
    MaterialTheme(colorScheme = colors) { CompositionLocalProvider(LocalDots provides dots, content) }
}
