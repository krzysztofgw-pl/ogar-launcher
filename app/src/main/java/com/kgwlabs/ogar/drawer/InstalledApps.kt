package com.kgwlabs.ogar.drawer

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.drawable.toDrawable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext

interface IconSource {
    fun cached(app: AppEntry): ImageBitmap?
    suspend fun load(app: AppEntry): ImageBitmap?
}

/** Apps the system exposes to launchers, including the work profile and cloned apps. */
class InstalledApps(private val context: Context) : IconSource {
    private val launcherApps = context.getSystemService(LauncherApps::class.java)
    private val userManager = context.getSystemService(UserManager::class.java)
    private val iconSize = (ICON_DP * context.resources.displayMetrics.density).toInt()
    private val icons = LruCache<String, ImageBitmap>(600)

    /** Icons already loaded keep the old shape, so the cache is emptied. */
    var isRound: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                icons.evictAll()
            }
        }

    suspend fun load(): List<AppEntry> = withContext(Dispatchers.IO) {
        launcherApps.profiles.flatMap { user ->
            val serial = userManager.getSerialNumberForUser(user)
            launcherApps.getActivityList(null, user)
                .filterNot { it.componentName.packageName == context.packageName }
                .map { it.toEntry(serial, user) }
        }.distinctBy { it.id }
    }

    /** Emits the name of a package that was added, changed or removed. */
    fun changes(): Flow<String> = callbackFlow {
        val callback = object : LauncherApps.Callback() {
            override fun onPackageAdded(packageName: String, user: UserHandle) { trySend(packageName) }
            override fun onPackageChanged(packageName: String, user: UserHandle) { trySend(packageName) }
            override fun onPackageRemoved(packageName: String, user: UserHandle) { trySend(packageName) }
            override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
                packageNames.forEach { trySend(it) }
            }
            override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) {
                packageNames.forEach { trySend(it) }
            }
        }
        launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
        awaitClose { launcherApps.unregisterCallback(callback) }
    }

    override fun cached(app: AppEntry): ImageBitmap? = icons.get(app.id)

    override suspend fun load(app: AppEntry): ImageBitmap? = icons.get(app.id) ?: withContext(Dispatchers.IO) {
        val user = userOf(app) ?: return@withContext null
        val info = launcherApps.resolveActivity(Intent().setComponent(app.component()), user) ?: return@withContext null
        val icon = renderIcon(info.getIcon(0), iconSize, isRound).toDrawable(context.resources)
        context.packageManager.getUserBadgedIcon(icon, user)
            .toBitmap(iconSize, iconSize)
            .asImageBitmap()
            .also { icons.put(app.id, it) }
    }

    fun forgetIcons(packageName: String) {
        icons.snapshot().keys
            .filter { it.substringAfter(':').substringBefore('/') == packageName }
            .forEach(icons::remove)
    }

    fun launch(app: AppEntry): Boolean = start(app) { launcherApps.startMainActivity(app.component(), it, null, null) }

    fun showInfo(app: AppEntry): Boolean =
        start(app) { launcherApps.startAppDetailsActivity(app.component(), it, null, null) }

    fun uninstall(app: AppEntry): Boolean = start(app) { user ->
        context.startActivity(
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", app.packageName, null))
                .putExtra(Intent.EXTRA_USER, user)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun start(app: AppEntry, action: (UserHandle) -> Unit): Boolean {
        val user = userOf(app) ?: return false
        return try {
            action(user)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun userOf(app: AppEntry): UserHandle? = userManager.getUserForSerialNumber(app.userSerial)

    private fun AppEntry.component() = ComponentName(packageName, activityName)

    private fun LauncherActivityInfo.toEntry(serial: Long, user: UserHandle) = AppEntry(
        packageName = componentName.packageName,
        activityName = componentName.className,
        label = label.toString().trim().ifEmpty { componentName.packageName },
        userSerial = serial,
        isMainProfile = user == Process.myUserHandle(),
        canUninstall = applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0,
        systemCategory = applicationInfo.category,
    )

    companion object {
        const val ICON_DP = 56
    }
}
