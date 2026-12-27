package com.kgwlabs.ogar.home

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.DeadObjectException
import android.os.TransactionTooLargeException
import android.os.UserManager
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.core.view.children
import androidx.core.view.isVisible
import java.text.Collator
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val HOST_ID = 1

/** A widget that can be added. */
data class WidgetChoice(
    val key: String,
    val appLabel: String,
    val label: String,
    val width: Int,
    val height: Int,
    /** Null only in tests. */
    val info: AppWidgetProviderInfo? = null,
)

/** The widgets of other apps, as Android gives them to launchers. */
class Widgets(private val context: Context, onRemoved: (Int) -> Unit) {
    private val manager = AppWidgetManager.getInstance(context)
    private val density = context.resources.displayMetrics.density

    /** Called with the widget's ID when the user holds a finger on it. */
    var onLongPress: () -> Unit = {}

    private val host = object : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
            WidgetView(context, onTouch = { isTouchInList = it }) { onLongPress() }

        // The app with the widget was uninstalled.
        override fun onAppWidgetRemoved(appWidgetId: Int) = onRemoved(appWidgetId)
    }

    private var listeners = 0

    /** The finger is on a part of a widget that scrolls up and down by itself. */
    var isTouchInList = false
        private set

    val ids: Set<Int> get() = host.appWidgetIds.toSet()

    fun startListening() {
        if (listeners++ > 0) return
        try {
            host.startListening()
        } catch (e: RuntimeException) {
            // Many large widgets can exceed the limit for one answer. They still get later updates.
            if (e.cause !is TransactionTooLargeException && e.cause !is DeadObjectException) throw e
            Log.w("Ogar", "Widgets did not send their content", e)
        }
    }

    fun stopListening() {
        if (--listeners == 0) host.stopListening()
    }

    fun allocate(): Int = host.allocateAppWidgetId()

    fun delete(id: Int) = host.deleteAppWidgetId(id)

    fun info(id: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(id)

    /** False when Android first has to ask the user. */
    fun bind(id: Int, info: AppWidgetProviderInfo): Boolean =
        manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null)

    fun bindRequest(id: Int, info: AppWidgetProviderInfo): Intent =
        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)

    fun mustConfigure(info: AppWidgetProviderInfo): Boolean {
        val optional = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE or
            AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL
        return info.configure != null && info.widgetFeatures and optional != optional
    }

    fun canReconfigure(info: AppWidgetProviderInfo): Boolean =
        info.configure != null && info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0

    /** The result comes to [Activity.onActivityResult], because the screen may be closed to other apps. */
    fun configure(activity: Activity, id: Int, requestCode: Int): Boolean = try {
        host.startAppWidgetConfigureActivityForResult(activity, id, 0, requestCode, startOptions())
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("Ogar", "Cannot configure the widget", e)
        false
    } catch (e: SecurityException) {
        Log.w("Ogar", "Cannot configure the widget", e)
        false
    }

    /** From Android 14 an app must say that a screen it opens on behalf of the system may show up. */
    private fun startOptions(): Bundle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
        } else {
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        }
        return ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(mode).toBundle()
    }

    fun createView(context: Context, id: Int, info: AppWidgetProviderInfo): AppWidgetHostView =
        host.createView(context, id, info)

    fun widthInCells(info: AppWidgetProviderInfo, cellWidthDp: Float): Int =
        cellsFor(info.targetCellWidth, info.minWidth / density, cellWidthDp, HOME_COLUMNS)

    fun heightInCells(info: AppWidgetProviderInfo, cellHeightDp: Float): Int =
        cellsFor(info.targetCellHeight, info.minHeight / density, cellHeightDp, HOME_ROWS)

    suspend fun choices(cellWidthDp: Float, cellHeightDp: Float): List<WidgetChoice> = withContext(Dispatchers.IO) {
        val collator = Collator.getInstance()
        context.getSystemService(UserManager::class.java).userProfiles
            .flatMap(manager::getInstalledProvidersForProfile)
            .filter {
                it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 &&
                    it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0
            }
            .map { info ->
                WidgetChoice(
                    key = "${info.profile.hashCode()}:${info.provider.flattenToString()}",
                    appLabel = appLabel(info),
                    label = info.loadLabel(context.packageManager).orEmpty(),
                    width = widthInCells(info, cellWidthDp),
                    height = heightInCells(info, cellHeightDp),
                    info = info,
                )
            }
            .sortedWith(compareBy(collator, WidgetChoice::appLabel).thenBy(collator, WidgetChoice::label))
    }

    private fun appLabel(info: AppWidgetProviderInfo): String {
        val packageName = info.provider.packageName
        return try {
            context.getSystemService(LauncherApps::class.java)
                .getApplicationInfo(packageName, 0, info.profile)
                .loadLabel(context.packageManager).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
    }

    suspend fun preview(choice: WidgetChoice, maxSizePx: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val info = choice.info ?: return@withContext null
        val drawable = info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0) ?: return@withContext null
        val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxSizePx
        val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxSizePx
        val scale = min(1f, maxSizePx.toFloat() / maxOf(width, height))
        drawable.toBitmap((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
            .asImageBitmap()
    }
}

/** Notices a held finger even over buttons and lists inside the widget. */
@SuppressLint("ViewConstructor")
class WidgetView(
    context: Context,
    private val onTouch: (isInList: Boolean) -> Unit = {},
    private val onHold: () -> Unit,
) : AppWidgetHostView(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var isHeld = false

    private val hold = Runnable {
        isHeld = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        cancelTouchInside()
        onHold()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isHeld = false
                downX = event.x
                downY = event.y
                onTouch(hasListAt(this, event.x, event.y))
                removeCallbacks(hold)
                postDelayed(hold, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (hypot(event.x - downX, event.y - downY) > slop) removeCallbacks(hold)
            else -> removeCallbacks(hold)
        }
        if (!isHeld) super.dispatchTouchEvent(event)
        // Without this the rest of the touch would not come when nothing inside reacts to it.
        return true
    }

    private fun hasListAt(view: View, x: Float, y: Float): Boolean {
        if (view.canScrollVertically(1) || view.canScrollVertically(-1)) return true
        if (view !is ViewGroup) return false
        return view.children.any { child ->
            val childX = x + view.scrollX - child.left
            val childY = y + view.scrollY - child.top
            child.isVisible && childX >= 0 && childY >= 0 && childX < child.width && childY < child.height &&
                hasListAt(child, childX, childY)
        }
    }

    /** The widget must not open anything when the finger that was held goes up. */
    private fun cancelTouchInside() {
        val cancel = MotionEvent.obtain(0, 0, MotionEvent.ACTION_CANCEL, downX, downY, 0)
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hold)
        super.onDetachedFromWindow()
    }
}
