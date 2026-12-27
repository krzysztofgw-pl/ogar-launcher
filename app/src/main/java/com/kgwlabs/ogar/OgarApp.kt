package com.kgwlabs.ogar

import android.app.Application
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.kgwlabs.ogar.drawer.DrawerViewModel
import com.kgwlabs.ogar.home.HomeViewModel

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
}
