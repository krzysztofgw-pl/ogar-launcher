package com.kgwlabs.ogar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kgwlabs.ogar.drawer.DrawerScreen
import com.kgwlabs.ogar.drawer.DrawerViewModel

class MainActivity : ComponentActivity() {
    private val drawer: DrawerViewModel by viewModels()

    @get:VisibleForTesting
    internal val isDrawerLoaded: Boolean get() = drawer.state.value.isLoaded

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by drawer.state.collectAsStateWithLifecycle()
            OgarTheme {
                DrawerScreen(state = state, icons = drawer.icons, actions = drawer)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        drawer.refresh()
    }
}
