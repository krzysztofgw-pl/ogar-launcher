package com.kgwlabs.ogar.notifications

import android.app.Notification
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.UserManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val REFRESH_DELAY_MS = 200L

/**
 * Apps with a waiting notification, as `AppEntry.packageKey`. Nothing else is kept: the texts are
 * neither read nor stored, and nothing leaves the phone.
 */
object NotificationDots {
    private val mutableApps = MutableStateFlow<Set<String>>(emptySet())
    val apps: StateFlow<Set<String>> = mutableApps.asStateFlow()

    internal fun set(apps: Set<String>) {
        mutableApps.value = apps
    }

    fun component(context: Context) = ComponentName(context, NotificationDotsService::class.java)

    /** Test versions from the internet come without the service, see `src/preview/AndroidManifest.xml`. */
    fun isAvailable(context: Context): Boolean = try {
        context.packageManager.getServiceInfo(component(context), 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun isAllowed(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java).isNotificationListenerAccessGranted(component(context))
}

/** Runs only after the user allows it in the system settings. */
class NotificationDotsService : NotificationListenerService() {
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = Runnable { NotificationDots.set(appsWithDots()) }

    override fun onListenerConnected() = scheduleRefresh()

    override fun onNotificationPosted(notification: StatusBarNotification?) = scheduleRefresh()

    override fun onNotificationRemoved(notification: StatusBarNotification?) = scheduleRefresh()

    override fun onNotificationRankingUpdate(ranking: RankingMap?) = scheduleRefresh()

    override fun onListenerDisconnected() {
        handler.removeCallbacks(refresh)
        NotificationDots.set(emptySet())
    }

    /** Notifications often come in groups. */
    private fun scheduleRefresh() {
        handler.removeCallbacks(refresh)
        handler.postDelayed(refresh, REFRESH_DELAY_MS)
    }

    private fun appsWithDots(): Set<String> {
        val active = try {
            activeNotifications ?: return emptySet()
        } catch (_: SecurityException) {
            // The user has just taken the permission back.
            return emptySet()
        }
        val users = getSystemService(UserManager::class.java)
        val ranking = Ranking()
        return active
            .filter { hasDot(it, currentRanking.getRanking(it.key, ranking) && ranking.canShowBadge()) }
            .mapTo(HashSet()) { "${users.getSerialNumberForUser(it.user)}:${it.packageName}" }
    }
}

/** Music, navigation and the like stay visible all the time, so a dot would say nothing. */
internal fun hasDot(notification: StatusBarNotification, canShowBadge: Boolean): Boolean =
    canShowBadge && !notification.isOngoing &&
        notification.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
