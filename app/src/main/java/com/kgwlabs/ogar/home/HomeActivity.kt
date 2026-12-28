package com.kgwlabs.ogar.home

import android.annotation.SuppressLint
import android.app.Activity
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kgwlabs.ogar.OgarApp
import com.kgwlabs.ogar.OgarTheme
import com.kgwlabs.ogar.drawer.AppEntry
import com.kgwlabs.ogar.drawer.DrawerActions
import com.kgwlabs.ogar.drawer.DrawerScreen
import com.kgwlabs.ogar.drawer.DrawerViewModel
import com.kgwlabs.ogar.drawer.HomeSearch
import com.kgwlabs.ogar.drawer.Overlay
import com.kgwlabs.ogar.drawer.SwipeDown
import com.kgwlabs.ogar.drawer.isDark
import com.kgwlabs.ogar.drawer.mostUsed
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val FIRST_DOCK_SIZE = 5
private const val ADD_REQUEST = 1
private const val RECONFIGURE_REQUEST = 2

/** The home app. It can also be opened from the drawer, to try it before choosing it in the system. */
class HomeActivity : ComponentActivity() {
    private val home: HomeViewModel by lazy { (application as OgarApp).home }
    private val drawer: DrawerViewModel by lazy { (application as OgarApp).drawer }
    private var homePress by mutableStateOf<HomePress?>(null)
    private var isLeaving = false
    private var isHomeApp = false

    private val bindConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) configureOrPlace() else home.cancelAdding()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isHomeApp = intent.hasCategory(Intent.CATEGORY_HOME)
        window.setFormat(PixelFormat.TRANSLUCENT)
        setContent {
            val state by home.state.collectAsStateWithLifecycle()
            val drawerState by drawer.state.collectAsStateWithLifecycle()
            val slide = rememberSaveable(saver = DrawerSlide.Saver) { DrawerSlide() }
            val isDark = isDark(drawerState.settings)

            // Behind the home screens there is only the wallpaper.
            val isBehindDark = if (slide.isOpen) isDark else drawerState.wallpaperColors.isDarkWallpaper(isDark)
            LaunchedEffect(isBehindDark) {
                val barStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { isBehindDark }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
            }
            // The home app is the last screen, so going back must not close it.
            BackHandler { if (!isHomeApp) finish() }
            // After opening an app the drawer closes out of sight.
            LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
                if (isLeaving) homePress = HomePress(wasVisible = false)
                isLeaving = false
            }

            OgarTheme(isDark) {
                val overlay = remember { mutableStateOf<Overlay?>(null) }
                val searchFocus = remember { FocusRequester() }
                val scope = rememberCoroutineScope()
                var isPlain by remember { mutableStateOf(true) }
                LaunchedEffect(state.isLoaded, drawerState.isLoaded) {
                    if (drawerState.isLoaded) home.fillDock(mostUsed(drawerState.apps, drawerState.usage, FIRST_DOCK_SIZE).map { it.id })
                }
                fun openInDrawer(screen: Overlay) {
                    overlay.value = screen
                    slide.animateTo(scope, true)
                }
                val searchInDrawer = {
                    slide.animateTo(scope, true)
                    scope.launch {
                        // The field can take the focus once the drawer is on the screen.
                        snapshotFlow { slide.value }.first { it > 0f }
                        withFrameNanos { }
                        searchFocus.requestFocus()
                    }
                    Unit
                }
                HomeShell(
                    slide = slide,
                    homePress = homePress,
                    canSwipe = { isPlain && !home.widgets.isTouchInList },
                    onSwipeDown = when (drawerState.settings.home.swipeDown) {
                        SwipeDown.NOTIFICATIONS -> ({ showNotifications(this) })
                        SwipeDown.SEARCH -> searchInDrawer
                        SwipeDown.NOTHING -> null
                    },
                    home = { onOpenDrawer ->
                        HomeScreen(
                            state = state,
                            actions = home,
                            apps = HomeApps(
                                state = drawerState,
                                icons = drawer.icons,
                                isWallpaperDark = drawerState.wallpaperColors.isDarkWallpaper(isDark),
                                onLaunch = drawer::launch,
                                onOptions = { openInDrawer(Overlay.AppOptions(it.id)) },
                                onEditFolder = { openInDrawer(Overlay.EditFolder(it.id)) },
                                onPickApps = { openInDrawer(Overlay.PickApps(it.id)) },
                            ),
                            onPlainChange = { isPlain = it },
                            homePress = homePress,
                            onAdd = { choice, page -> choice.info?.let { add(it, page) } },
                            onOpenDrawer = onOpenDrawer,
                            onSearch = {
                                if (drawerState.settings.home.search == HomeSearch.OGAR) searchInDrawer() else openGoogleSearch(this)
                            },
                            canReconfigure = { id -> home.widgets.info(id)?.let(home.widgets::canReconfigure) == true },
                            onReconfigure = ::reconfigure,
                            preview = home.widgets::preview,
                        ) { widget, onHold, modifier -> HostedWidget(home.widgets, widget, onHold, modifier) }
                    },
                    drawer = { isVisible, pullDown ->
                        DrawerScreen(
                            state = drawerState,
                            icons = drawer.icons,
                            actions = drawerActions,
                            onOpenHome = null,
                            onAddToHome = { (application as OgarApp).addToHome(it) },
                            isVisible = isVisible,
                            overlayState = overlay,
                            gridModifier = pullDown,
                            searchFocus = searchFocus,
                        )
                    },
                )
            }
        }
    }

    private val drawerActions by lazy {
        object : DrawerActions by drawer {
            override fun launch(app: AppEntry) {
                isLeaving = true
                drawer.launch(app)
            }
        }
    }

    /** Comes when the Home button is pressed while this screen already exists. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        isHomeApp = intent.hasCategory(Intent.CATEGORY_HOME)
        // Coming from another app, the screen is already started here but does not have the focus yet.
        homePress = HomePress(wasVisible = hasWindowFocus())
    }

    override fun onStart() {
        super.onStart()
        drawer.refresh()
        home.widgets.startListening()
    }

    override fun onStop() {
        home.widgets.stopListening()
        super.onStop()
    }

    private fun add(info: AppWidgetProviderInfo, page: Int) {
        val id = home.startAdding(page)
        if (home.widgets.bind(id, info)) return configureOrPlace()
        try {
            bindConsent.launch(home.widgets.bindRequest(id, info))
        } catch (_: ActivityNotFoundException) {
            fail()
        }
    }

    private fun configureOrPlace() {
        val id = home.pendingId ?: return
        val info = home.widgets.info(id) ?: return fail()
        if (!home.widgets.mustConfigure(info)) return home.finishAdding()
        if (!home.widgets.configure(this, id, ADD_REQUEST)) fail()
    }

    private fun reconfigure(id: Int) {
        if (!home.widgets.configure(this, id, RECONFIGURE_REQUEST)) home.showFailure()
    }

    private fun fail() {
        home.cancelAdding()
        home.showFailure()
    }

    // The system opens the configuration screen for us and answers only this way.
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != ADD_REQUEST) return
        if (resultCode == Activity.RESULT_OK) home.finishAdding() else home.cancelAdding()
    }
}

/** The first color is the most common one. */
private fun List<Int>.isDarkWallpaper(default: Boolean) =
    firstOrNull()?.let { ColorUtils.calculateLuminance(it) < 0.5 } ?: default

/** Android has no public way to do it, but all launchers use this one and it has its own permission. */
@SuppressLint("WrongConstant")
private fun showNotifications(context: Context) {
    try {
        val statusBar = context.getSystemService("statusbar") ?: return
        statusBar.javaClass.getMethod("expandNotificationsPanel").invoke(statusBar)
    } catch (e: ReflectiveOperationException) {
        Log.w("Ogar", "Cannot open the notifications", e)
    }
}
