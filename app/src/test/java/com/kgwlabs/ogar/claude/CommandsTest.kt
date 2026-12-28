package com.kgwlabs.ogar.claude

import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.kgwlabs.ogar.drawer.AppEntry
import com.kgwlabs.ogar.drawer.ColorMode
import com.kgwlabs.ogar.drawer.Folder
import com.kgwlabs.ogar.drawer.FolderContents
import com.kgwlabs.ogar.drawer.JsonStore
import com.kgwlabs.ogar.drawer.LookSettings
import com.kgwlabs.ogar.drawer.Settings
import com.kgwlabs.ogar.drawer.packageKey
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import javax.crypto.KeyGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CommandsTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val parcels = AppEntry("test.parcels", "Main", "Parcel Test")
    private val chess = AppEntry("test.chess", "Main", "Chess")
    private val secret = AppEntry("test.secret", "Main", "Secret")
    private val games = Folder("games", "Games")
    private val start = LocalDateTime.of(2027, 1, 4, 18, 5)

    private val command = commandOf(
        "wake me up at 6:30", listOf(parcels, chess, secret), listOf(FolderContents(games, emptyList())),
        excluded = setOf(secret.packageKey), language = "English", now = start.atZone(ZoneId.of("Europe/Warsaw")),
    )

    private fun action(
        kind: String, apps: String = "[]", text: String = "", place: String = "", start: String = "", end: String = "", seconds: Int = 0,
    ) = """{"kind":"$kind","apps":$apps,"text":"$text","place":"$place","start":"$start","end":"$end","seconds":$seconds}"""

    private fun read(vararg actions: String) =
        readCommandAnswer("""{"reply":"OK","actions":[${actions.joinToString()}]}""", command)!!.actions

    @Test
    fun `request holds the command, the time and only the allowed apps`() {
        val text = command.request.text
        assertTrue("Command: wake me up at 6:30" in text)
        assertTrue("Monday, 2027-01-04T18:05" in text)
        assertTrue("2. Chess (test.chess)" in text)
        assertFalse("Secret" in text)
    }

    @Test
    fun `answers become actions`() {
        assertEquals(
            listOf(
                CommandAction.OpenApp(parcels),
                CommandAction.Alarm(LocalTime.of(6, 30), "Work"),
                CommandAction.Timer(300, ""),
                CommandAction.Navigate("Test Street 1"),
                CommandAction.AddEvent("Dentist", start, null, ""),
                CommandAction.MoveApps(listOf(chess), games, "Games"),
                CommandAction.MoveApps(listOf(chess, parcels), null, "New one"),
            ),
            read(
                action("open_app", "[1]"),
                action("alarm", text = "Work", start = "06:30"),
                action("timer", seconds = 300),
                action("navigate", place = "Test Street 1"),
                action("add_event", text = "Dentist", start = "2027-01-04T18:05", end = "2027-01-04T17:00"),
                action("move_apps", "[2]", text = "games"),
                action("move_apps", "[2,1,2]", text = "New one"),
            ),
        )
    }

    @Test
    fun `actions that make no sense are left out`() {
        val actions = read(
            action("open_app", "[3]"), action("open_app", "[1,2]"), action("alarm", start = "25:00"), action("timer", seconds = -5),
            action("add_event", text = "Dentist", start = "tomorrow"), action("move_apps", "[9]", text = "Games"), action("navigate"),
        )
        assertEquals(emptyList<CommandAction>(), actions)
        assertNull(readCommandAnswer("not json", command))
        assertNull(readCommandAnswer("""{"reply":"","actions":[]}""", command))
    }

    @Test
    fun `only actions that are easy to take back run at once`() {
        assertTrue(CommandAction.OpenApp(chess).runsAtOnce)
        assertFalse(CommandAction.WriteMessage("Hi").runsAtOnce)
        assertFalse(CommandAction.AddEvent("Dentist", start, null, "").runsAtOnce)
        assertFalse(CommandAction.MoveApps(listOf(chess), games, "Games").runsAtOnce)
    }

    @Test
    fun `actions open the right screens`() {
        val alarm = CommandAction.Alarm(LocalTime.of(6, 30), "Work").toIntent()!!
        assertEquals(AlarmClock.ACTION_SET_ALARM, alarm.action)
        assertEquals(6 to 30, alarm.getIntExtra(AlarmClock.EXTRA_HOUR, -1) to alarm.getIntExtra(AlarmClock.EXTRA_MINUTES, -1))
        assertEquals("geo:0,0?q=Test%20Street%201%20%26%202", CommandAction.Navigate("Test Street 1 & 2").toIntent()!!.dataString)
        val event = CommandAction.AddEvent("Dentist", start, start.plusHours(1), "").toIntent()!!
        assertEquals(Intent.ACTION_INSERT, event.action)
        val length = event.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0) - event.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0)
        assertEquals(3_600_000L, length)
        assertNull(CommandAction.OpenApp(chess).toIntent())
    }

    private val dentist = CalendarEvent("Dentist", start, start.plusHours(1), isAllDay = false, place = "Test Street 1")

    @Test
    fun `the calendar is asked for only when allowed and only once`() {
        val asking = """{"reply":"","actions":[${action("read_calendar", start = "2027-01-05", end = "2027-03-01")}]}"""
        assertNull(readCommandAnswer(asking, command))
        val allowed = command.copy(canSeeCalendar = true)
        val days = readCommandAnswer(asking, allowed)!!.needsCalendar!!
        assertEquals(CalendarDays(LocalDate.of(2027, 1, 5), LocalDate.of(2027, 2, 5)), days)

        val holiday = CalendarEvent("Holiday", days.first.atStartOfDay(), days.first.plusDays(2).atStartOfDay(), isAllDay = true)
        val second = allowed.copy(calendar = CalendarPart(days, listOf(dentist, holiday)))
        assertTrue("- 2027-01-04T18:05 to 2027-01-04T19:05; Dentist; Test Street 1" in second.request.text)
        assertTrue("- 2027-01-05 to 2027-01-06, all day; Holiday" in second.request.text)
        assertNull(readCommandAnswer(asking, second))
    }

    @Test
    fun `events count for every day they touch`() {
        val day = start.toLocalDate()
        assertTrue(dentist.touches(day, day))
        assertFalse(dentist.touches(day.plusDays(1), day.plusDays(2)))
        val holiday = CalendarEvent("Holiday", day.atStartOfDay(), day.plusDays(1).atStartOfDay(), isAllDay = true)
        assertTrue(holiday.touches(day, day))
        assertFalse(holiday.touches(day.plusDays(1), day.plusDays(1)))
    }

    @Test
    fun `only the days Claude asks for are read, from the chosen calendars`() = runBlocking {
        val day = LocalDate.of(2027, 1, 5)
        val sent = mutableListOf<ClaudeRequest>()
        val read = mutableListOf<Triple<Set<Long>, LocalDate, LocalDate>>()
        val source = object : CalendarSource {
            override suspend fun calendars() = emptyList<CalendarInfo>()
            override suspend fun events(calendarIds: Set<Long>, first: LocalDate, last: LocalDate): List<CalendarEvent> {
                read += Triple(calendarIds, first, last)
                return listOf(dentist)
            }
        }
        val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val assistant = ClaudeAssistant(
            scope = CoroutineScope(Dispatchers.Default),
            vault = KeyVault(File(directory.root, "key")) { secret }.apply { write("sk-ant-test") },
            store = JsonStore(File(directory.root, "claude.json"), ClaudeRecord.serializer(), ClaudeRecord(calendarIds = setOf(7))),
            calendar = source,
            client = { _, request ->
                sent += request
                val isFirst = sent.size == 1
                val actions = if (isFirst) action("read_calendar", start = "2027-01-05") else ""
                ClaudeReply("""{"reply":"${if (isFirst) "" else "You have the dentist."}","actions":[$actions]}""", 1_000)
            },
        )
        assistant.ask(command.copy(canSeeCalendar = true))
        val state = withTimeout(10_000) {
            assistant.state.first { it.command is CommandWork.Answered || it.command is CommandWork.Failed }
        }

        assertEquals("You have the dentist.", (state.command as CommandWork.Answered).answer.text)
        assertEquals(listOf(Triple(setOf(7L), day, day)), read)
        assertFalse("Dentist" in sent[0].text)
        assertTrue("Dentist" in sent[1].text)
        assertEquals(2, state.record.log.size)
        assertEquals(2_000L, state.spentNanos)
    }

    @Test
    fun `the look goes with the command and only sensible changes come back`() {
        fun look(percent: Int, mode: String) =
            """{"kind":"change_look","apps":[],"text":"$mode","place":"","start":"","end":"","seconds":0,"percent":$percent}"""
        assertEquals(
            listOf(CommandAction.ChangeLook(40, null), CommandAction.ChangeLook(null, ColorMode.DARK)),
            read(look(40, ""), look(-1, "dark"), look(140, ""), look(-1, "PINK")),
        )
        val sent = command.copy(look = LookPart(0, ColorMode.SYSTEM, 45)).request.text
        assertTrue("Look: 0% of the wallpaper shows through, mode SYSTEM, labels stay readable up to 45%" in sent)

        val automatic = Settings(look = LookSettings(isBackgroundAutomatic = true))
        assertEquals(LookSettings(backgroundPercent = 60), automatic.withLook(40, null).look)
        assertEquals(LookSettings(ColorMode.DARK, isBackgroundAutomatic = true), automatic.withLook(null, ColorMode.DARK).look)
    }
}
