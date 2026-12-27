package com.kgwlabs.ogar.claude

import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.kgwlabs.ogar.drawer.AppEntry
import com.kgwlabs.ogar.drawer.Folder
import com.kgwlabs.ogar.drawer.FolderContents
import com.kgwlabs.ogar.drawer.packageKey
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CommandsTest {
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
}
