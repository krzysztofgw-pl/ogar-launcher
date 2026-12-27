package com.kgwlabs.ogar

import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kgwlabs.ogar.drawer.ColorMode
import com.kgwlabs.ogar.drawer.DrawerScreen
import com.kgwlabs.ogar.drawer.DrawerViewModel
import com.kgwlabs.ogar.drawer.backgroundOpacity
import com.kgwlabs.ogar.home.HomeActivity

class MainActivity : ComponentActivity() {
    private val drawer: DrawerViewModel by viewModels()

    @get:VisibleForTesting
    internal val isDrawerLoaded: Boolean get() = drawer.state.value.isLoaded

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The renderer learns only once, before the first frame, that it has to clear the window. Without
        // this, a see-through background chosen later would keep traces of the previous frames.
        window.setFormat(PixelFormat.TRANSLUCENT)
        setContent {
            val state by drawer.state.collectAsStateWithLifecycle()
            val isDark = when (state.settings.look.colorMode) {
                ColorMode.SYSTEM -> isSystemInDarkTheme()
                ColorMode.LIGHT -> false
                ColorMode.DARK -> true
            }
            LaunchedEffect(isDark) {
                val barStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isDark }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            OgarTheme(isDark) {
                val background = MaterialTheme.colorScheme.surface
                val opacity = backgroundOpacity(state)
                LaunchedEffect(background, opacity < 1f) { showWallpaper(opacity < 1f, background.toArgb()) }
                DrawerScreen(
                    state = state,
                    icons = drawer.icons,
                    actions = drawer,
                    onOpenHome = { startActivity(Intent(this, HomeActivity::class.java)) },
                )
            }
        }
    }

    /** The window itself must be see-through, otherwise the system does not draw the wallpaper behind it. */
    private fun showWallpaper(isVisible: Boolean, background: Int) {
        if (isVisible) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(Color.TRANSPARENT.toDrawable())
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(background.toDrawable())
        }
    }

    override fun onStart() {
        super.onStart()
        drawer.refresh()
    }
}
