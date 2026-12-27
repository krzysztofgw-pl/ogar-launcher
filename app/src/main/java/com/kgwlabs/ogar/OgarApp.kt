package com.kgwlabs.ogar

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.kgwlabs.ogar.drawer.AppEntry
import com.kgwlabs.ogar.drawer.DrawerViewModel
import com.kgwlabs.ogar.home.HomeViewModel
import com.kgwlabs.ogar.home.Shortcut

/**
 * Android can keep the home screen and the app opened from its icon side by side. They share these
 * models, because two copies would overwrite each other's saved layout.
 */
class OgarApp : Application(), ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()

    private val models by lazy {
        ViewModelProvider.create(this, ViewModelProvider.AndroidViewModelFactory(this))
    }
    val drawer: DrawerViewModel get() = models[DrawerViewModel::class]
    val home: HomeViewModel get() = models[HomeViewModel::class]

    /** The home screens may be out of sight, so a toast says what happened. */
    fun addToHome(app: AppEntry) {
        val page = home.addIcon(Shortcut(appId = app.id), page = 0)
        val text = if (page == null) getString(R.string.no_room_for_icon) else getString(R.string.added_to_home, app.label, page + 1)
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }
}
