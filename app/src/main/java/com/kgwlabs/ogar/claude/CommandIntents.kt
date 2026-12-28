package com.kgwlabs.ogar.claude

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.util.Log
import androidx.core.net.toUri
import java.time.LocalDateTime
import java.time.ZoneId

/** Null for actions that Ogar does by itself. */
internal fun CommandAction.toIntent(): Intent? = when (this) {
    is CommandAction.OpenApp, is CommandAction.MoveApps, is CommandAction.ChangeLook -> null
    is CommandAction.Alarm -> Intent(AlarmClock.ACTION_SET_ALARM)
        .putExtra(AlarmClock.EXTRA_HOUR, time.hour)
        .putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
        .putExtra(AlarmClock.EXTRA_MESSAGE, label)
    is CommandAction.Timer -> Intent(AlarmClock.ACTION_SET_TIMER)
        .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
        .putExtra(AlarmClock.EXTRA_MESSAGE, label)
    is CommandAction.Navigate -> Intent(Intent.ACTION_VIEW, ("geo:0,0?q=" + Uri.encode(place)).toUri())
    is CommandAction.SearchWeb -> Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query)
    is CommandAction.AddEvent -> Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, title)
        .putExtra(CalendarContract.Events.EVENT_LOCATION, place)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.toMillis())
        .apply { if (end != null) putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end.toMillis()) }
    is CommandAction.WriteMessage -> Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null,
    )
}

private fun LocalDateTime.toMillis(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

/** False when no app on the phone can do it. */
internal fun open(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    Log.w("Ogar", "No app for the action", e)
    false
} catch (e: SecurityException) {
    Log.w("Ogar", "The app does not allow the action", e)
    false
}
