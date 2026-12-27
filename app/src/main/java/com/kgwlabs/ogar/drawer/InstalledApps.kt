package com.kgwlabs.ogar.drawer

import android.app.WallpaperManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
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
import java.time.LocalDate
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

    /** Replaced as a whole, so an icon still being drawn in the old look never lands among the new ones. */
    @Volatile
    private var iconSet = IconSet(IconLook(IconStyle(), 1, null, 0), null)

    /**
     * Switches to a new look of icons. Colors and the date also count, because system colors follow
     * the wallpaper and calendar icons show the day. Returns true if icons must be drawn again.
     */
    suspend fun setIconStyle(style: IconStyle, sizeDp: Int, isDark: Boolean): Boolean = withContext(Dispatchers.IO) {
        val look = IconLook(
            style = style,
            size = (sizeDp * context.resources.displayMetrics.density).toInt(),
            colors = if (style.theme == IconTheme.SYSTEM_COLORS) systemColors(isDark) else null,
            dayOfMonth = LocalDate.now().dayOfMonth,
        )
        if (look == iconSet.look) return@withContext false
        val pack = style.pack?.takeIf { style.theme == IconTheme.PACK }?.let { IconPack.load(context, it) }
        iconSet = IconSet(look, pack)
        true
    }

    suspend fun iconPacks(): List<IconPackInfo> = withContext(Dispatchers.IO) { IconPack.installed(context) }

    /** The same pairs of colors as in the system launcher. */
    private fun systemColors(isDark: Boolean): IconColors =
        if (isDark) {
            IconColors(context.getColor(android.R.color.system_neutral1_800), context.getColor(android.R.color.system_accent1_200))
        } else {
            IconColors(context.getColor(android.R.color.system_accent1_100), context.getColor(android.R.color.system_neutral2_700))
        }

    /** The main colors are available without any permission, unlike the picture itself. */
    suspend fun wallpaperColors(): List<Int> = withContext(Dispatchers.IO) {
        val colors = WallpaperManager.getInstance(context).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
        listOfNotNull(colors?.primaryColor, colors?.secondaryColor, colors?.tertiaryColor).map { it.toArgb() }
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

    override fun cached(app: AppEntry): ImageBitmap? = iconSet.cache.get(app.id)

    override suspend fun load(app: AppEntry): ImageBitmap? {
        val set = iconSet
        return set.cache.get(app.id) ?: withContext(Dispatchers.IO) {
            val user = userOf(app) ?: return@withContext null
            val info = launcherApps.resolveActivity(Intent().setComponent(app.component()), user) ?: return@withContext null
            val icon = draw(app, info, set).toDrawable(context.resources)
            context.packageManager.getUserBadgedIcon(icon, user)
                .toBitmap(set.look.size, set.look.size)
                .asImageBitmap()
                .also { set.cache.put(app.id, it) }
        }
    }

    private fun draw(app: AppEntry, info: LauncherActivityInfo, set: IconSet): Bitmap {
        val shape = set.look.style.shape
        val size = set.look.size
        when (val fromPack = set.pack?.icon(app, set.look.dayOfMonth)) {
            null -> Unit
            is AdaptiveIconDrawable -> return renderIcon(fromPack, size, shape)
            // Flat icons from a pack already have their intended outline.
            else -> return fromPack.toBitmap(size, size)
        }
        val icon = renderIcon(info.getIcon(0), size, shape, set.look.colors)
        return set.pack?.frame(app)?.let { renderFramed(icon, it) } ?: icon
    }

    fun forgetIcons(packageName: String) {
        val cache = iconSet.cache
        cache.snapshot().keys
            .filter { it.substringAfter(':').substringBefore('/') == packageName }
            .forEach(cache::remove)
    }

    private data class IconLook(val style: IconStyle, val size: Int, val colors: IconColors?, val dayOfMonth: Int)

    private class IconSet(val look: IconLook, val pack: IconPack?) {
        val cache = LruCache<String, ImageBitmap>(600)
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
}
