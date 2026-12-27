package com.kgwlabs.ogar.claude

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Instances
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_EVENTS = 100

data class CalendarInfo(val id: Long, val name: String, val account: String)

/** The [end] of an event for whole days is midnight after its last day. */
data class CalendarEvent(
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val isAllDay: Boolean,
    val place: String = "",
)

interface CalendarSource {
    suspend fun calendars(): List<CalendarInfo>
    /** Events that touch any of the days, both [first] and [last] included. */
    suspend fun events(calendarIds: Set<Long>, first: LocalDate, last: LocalDate): List<CalendarEvent>
}

/** Reads only the calendars chosen by the user. Without the permission everything is empty. */
class CalendarReader(private val context: Context) : CalendarSource {
    private val isAllowed: Boolean
        get() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    override suspend fun calendars(): List<CalendarInfo> = query(
        uri = Calendars.CONTENT_URI,
        columns = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME),
        order = Calendars.CALENDAR_DISPLAY_NAME,
    ) { CalendarInfo(it.getLong(0), it.getString(1).orEmpty(), it.getString(2).orEmpty()) }

    override suspend fun events(calendarIds: Set<Long>, first: LocalDate, last: LocalDate): List<CalendarEvent> {
        if (calendarIds.isEmpty()) return emptyList()
        val zone = ZoneId.systemDefault()
        val from = first.atStartOfDay(zone).toInstant()
        val to = last.plusDays(1).atStartOfDay(zone).toInstant()
        val uri = Instances.CONTENT_URI.buildUpon()
            .also {
                // A day more on both sides, as events for whole days are kept in another time zone.
                ContentUris.appendId(it, from.minusSeconds(DAY_SECONDS).toEpochMilli())
                ContentUris.appendId(it, to.plusSeconds(DAY_SECONDS).toEpochMilli())
            }
            .build()
        return query(
            uri = uri,
            columns = arrayOf(
                Instances.CALENDAR_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.EVENT_LOCATION,
            ),
            order = Instances.BEGIN,
        ) { row ->
            val isAllDay = row.getInt(4) != 0
            val eventZone = if (isAllDay) ZoneOffset.UTC else zone
            fun time(column: Int) = LocalDateTime.ofInstant(Instant.ofEpochMilli(row.getLong(column)), eventZone)
            val event = CalendarEvent(row.getString(1).orEmpty(), time(2), time(3), isAllDay, row.getString(5).orEmpty())
            event.takeIf { row.getLong(0) in calendarIds && it.touches(first, last) }
        }.take(MAX_EVENTS)
    }

    private suspend fun <T : Any> query(uri: Uri, columns: Array<String>, order: String, read: (Cursor) -> T?): List<T> {
        if (!isAllowed) return emptyList()
        return withContext(Dispatchers.IO) {
            context.contentResolver.query(uri, columns, null, null, order)?.use { cursor ->
                buildList { while (cursor.moveToNext()) read(cursor)?.let(::add) }
            }.orEmpty()
        }
    }
}

private const val DAY_SECONDS = 24 * 60 * 60L

internal fun CalendarEvent.touches(first: LocalDate, last: LocalDate): Boolean {
    val from = first.atStartOfDay()
    val to = last.plusDays(1).atStartOfDay()
    return start < to && (end > from || start == end && start >= from)
}
