package com.kgwlabs.ogar.home

import android.app.Activity
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kgwlabs.ogar.OgarTheme

private const val ADD_REQUEST = 1
private const val RECONFIGURE_REQUEST = 2

/**
 * Trial of the home screens. It opens from the drawer and does not offer itself as the home app yet,
 * so the current launcher keeps working.
 */
class HomeActivity : ComponentActivity() {
    private val home: HomeViewModel by viewModels()

    private val bindConsent = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) configureOrPlace() else home.cancelAdding()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val state by home.state.collectAsStateWithLifecycle()
            OgarTheme {
                HomeScreen(
                    state = state,
                    actions = home,
                    onAdd = { choice, page -> choice.info?.let { add(it, page) } },
                    onOpenDrawer = ::finish,
                    canReconfigure = { id -> home.widgets.info(id)?.let(home.widgets::canReconfigure) == true },
                    onReconfigure = ::reconfigure,
                    preview = home.widgets::preview,
                ) { widget, onHold, modifier -> HostedWidget(home.widgets, widget, onHold, modifier) }
            }
        }
    }

    override fun onStart() {
        super.onStart()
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
