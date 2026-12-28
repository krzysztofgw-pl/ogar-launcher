package com.kgwlabs.ogar.drawer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.kgwlabs.ogar.OgarTheme
import com.kgwlabs.ogar.claude.ClaudeActions
import com.kgwlabs.ogar.claude.ClaudePlan
import com.kgwlabs.ogar.claude.ClaudeRecord
import com.kgwlabs.ogar.claude.ClaudeState
import com.kgwlabs.ogar.claude.ClaudeWork
import com.kgwlabs.ogar.claude.Command
import com.kgwlabs.ogar.claude.CommandWork
import com.kgwlabs.ogar.claude.SentRequest
import com.kgwlabs.ogar.claude.SortingTask
import com.kgwlabs.ogar.claude.readCommandAnswer
import com.kgwlabs.ogar.claude.readFolderPlan
import com.kgwlabs.ogar.notifications.NotificationDots
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "pl-w411dp-h891dp-xxhdpi")
class DrawerScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val apps = listOf(
        "Aparat", "Bank Testowy", "Budzik", "Dyktafon", "Galeria", "Gra w kropki", "Kalkulator", "Kurier Express",
        "Latarka", "Mapa rowerowa", "Muzyka", "Notatnik", "Paczkomat Test", "Pogoda", "Przeglądarka", "Radio",
        "Rozkład jazdy", "Szachy", "Tłumacz", "Zdrowie i bardzo długa nazwa", "Zegar", "Łamigłówki",
    ).map { AppEntry("test.${normalize(it).replace(" ", "")}", "Main", it) }

    private fun app(label: String) = apps.single { it.label == label }

    private val icons = object : IconSource {
        override fun cached(app: AppEntry): ImageBitmap {
            val size = 168
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.color = Color.HSVToColor(floatArrayOf((app.label.hashCode() and 0xffff) % 360f, 0.55f, 0.8f))
            Canvas(bitmap).drawCircle(size / 2f, size / 2f, size / 2f, paint)
            return bitmap.asImageBitmap()
        }
        override suspend fun load(app: AppEntry) = cached(app)
    }

    private var state by mutableStateOf(DrawerState())
    private val launched = mutableListOf<String>()

    /** Behaves like the view model, without the system and without saving to disk. */
    private val actions = object : DrawerActions {
        override val claude = object : ClaudeActions {
            private fun update(change: (ClaudeState) -> ClaudeState) { state = state.copy(claude = change(state.claude)) }
            override fun setKey(key: String) = update { it.copy(hasKey = true) }
            override fun deleteKey() = update { it.copy(hasKey = false) }
            override fun setLimit(dollars: Int) = update { it.copy(record = it.record.copy(limitDollars = dollars)) }
            override fun clearLog() = update { it.copy(record = it.record.copy(log = emptyList())) }
            override fun sort(task: SortingTask) {
                val sent = SentRequest(0, task.apps.size, task.request.text, 1_500_000, true)
                val plan = readFolderPlan("""{"folders":[{"name":"Dom","apps":[1,2,3]}]}""", task.apps, task.folders)!!
                update {
                    it.copy(
                        record = it.record.copy(excluded = task.excluded, log = listOf(sent)),
                        spentNanos = sent.costNanos,
                        work = ClaudeWork.Ready(ClaudePlan(plan, task.isFromScratch)),
                    )
                }
            }
            override fun allowCommands(areAllowed: Boolean) = update { it.copy(record = it.record.copy(areCommandsAllowed = areAllowed)) }
            override fun ask(command: Command) {
                if (command.text.startsWith("Dobierz")) {
                    val look = """{"reply":"Tapeta będzie widoczna w 30%.","actions":[{"kind":"change_look","apps":[],"text":"","place":"","start":"","end":"","seconds":0,"percent":30}]}"""
                    return update { it.copy(command = CommandWork.Answered(readCommandAnswer(look, command)!!)) }
                }
                val numbers = listOf("Gra w kropki", "Muzyka").map { label -> command.apps.indexOfFirst { it.label == label } + 1 }
                val json = """{"reply":"Przeniosę dwie aplikacje.","actions":[{"kind":"move_apps","apps":$numbers,"text":"Rozrywka","place":"","start":"","end":"","seconds":0}]}"""
                update { it.copy(command = CommandWork.Answered(readCommandAnswer(json, command)!!)) }
            }
            override fun findCalendars() = Unit
            override fun showCalendar(id: Long, isVisible: Boolean) = Unit
            override fun resetCommand() = update { it.copy(command = CommandWork.None) }
            override fun reset() = update { it.copy(work = ClaudeWork.None) }
        }
        private fun set(layout: Layout, message: DrawerMessage? = null) {
            state = state.copy(layout = layout, arranged = arrange(state.apps, layout), message = message)
        }
        override fun launch(app: AppEntry) { launched += app.label }
        override fun showInfo(app: AppEntry) = Unit
        override fun uninstall(app: AppEntry) = Unit
        override fun moveTo(app: AppEntry, folderId: String?) = set(
            state.layout.withPin(app, folderId),
            DrawerMessage(com.kgwlabs.ogar.R.string.moved_out, listOf(app.label), Undo(state.layout)),
        )
        override fun setHidden(app: AppEntry, isHidden: Boolean) {
            val layout = state.layout.copy(hidden = if (isHidden) state.layout.hidden + app.id else state.layout.hidden - app.id)
            val (hidden, visible) = splitHidden(state.apps + state.hiddenApps, layout.hidden)
            state = state.copy(apps = visible, hiddenApps = hidden, layout = layout, arranged = arrange(visible, layout))
        }
        override fun moveAll(apps: List<AppEntry>, folderId: String?, name: String) {
            val folder = state.layout.folders.find { it.id == folderId } ?: Folder("new", name)
            set(apps.fold(state.layout.withFolder(folder)) { layout, app -> layout.withPin(app, folder.id) })
        }
        override fun useRules(app: AppEntry) = set(state.layout.withoutPin(app, state.apps))
        override fun saveFolder(folderId: String?, name: String, ruleWords: List<String>, appToMove: AppEntry?) {
            val folder = Folder(folderId ?: "new", name, ruleWords)
            val layout = state.layout.withFolder(folder)
            set(if (appToMove == null) layout else layout.withPin(appToMove, folder.id))
        }
        override fun deleteFolder(folder: Folder) = set(state.layout.withoutFolder(folder.id))
        override fun setFolderApps(folder: Folder, selected: Set<String>) =
            set(state.layout.withFolderApps(folder.id, selected, state.apps))
        override fun acceptSuggestions(accepted: List<AcceptedFolder>, isFromScratch: Boolean) =
            set((if (isFromScratch) state.layout.withoutSuggestions(state.apps) else state.layout).withAccepted(accepted) { "new${state.layout.pins.size}" })
        override fun closeCard(card: DrawerCard) { state = state.copy(card = null) }
        override fun setSettings(settings: Settings) { state = state.copy(settings = settings) }
        override fun exportBackup(uri: Uri) = Unit
        override fun importBackup(uri: Uri) = Unit
        override fun importNovaFolders(uri: Uri) = Unit
        override fun findIconPacks() {
            state = state.copy(iconPacks = listOf(IconPackInfo("test.pack", "Kropki")))
        }
        override fun undo(undo: Undo) = set(undo.layout)
        override fun messageShown(message: DrawerMessage) { state = state.copy(message = null) }
    }

    private fun showUnorganized() {
        val arranged = arrange(apps, Layout())
        val suggestions = suggestFolders(arranged)
        state = DrawerState(
            isLoaded = true, apps = apps, arranged = arranged, suggestions = suggestions,
            card = DrawerCard.Organize(suggestions.sumOf { it.apps.size }, suggestions.size),
        )
        rule.setContent { OgarTheme { DrawerScreen(state, icons, actions, onOpenHome = {}, onAddToHome = {}) } }
    }

    private fun show(usage: Map<String, Double> = emptyMap()) {
        val layout = Layout(folders = listOf(Folder("gry", "Gry", listOf("gra", "szachy", "łamigłówki")), Folder("paczki", "Paczki", listOf("kurier", "paczkomat"))))
        state = DrawerState(true, apps, layout, arrange(apps, layout), usage)
        rule.setContent { OgarTheme { DrawerScreen(state, icons, actions, onOpenHome = {}, onAddToHome = {}) } }
    }

    @Test
    fun `a command goes to Claude after the consent and moves apps after a tap`() {
        show()
        state = state.copy(claude = ClaudeState(hasKey = true))
        rule.onNode(hasSetTextAction()).performTextInput("przenieś gry i muzykę do rozrywki")
        rule.onNode(hasText("Zapytaj Claude", substring = true)).performClick()
        screenshot("command-consent")
        rule.onNodeWithText("Zgadzam się, wyślij").performClick()
        rule.onNodeWithText("Przeniosę dwie aplikacje.").assertExists()
        screenshot("command-answer")
        assertEquals(null, state.layout.folders.find { it.name == "Rozrywka" })
        rule.onNode(hasText("Utwórz folder Rozrywka", substring = true)).performClick()
        rule.onNodeWithText("Rozrywka").assertExists()
        assertEquals(2, state.arranged.folders.single { it.folder.name == "Rozrywka" }.apps.size)
        assertEquals(true, state.claude.record.areCommandsAllowed)
    }

    @Test
    fun `Claude suggests the look and a tap applies it`() {
        show()
        state = state.copy(claude = ClaudeState(hasKey = true, record = ClaudeRecord(areCommandsAllowed = true)))
        rule.onNodeWithContentDescription("Więcej opcji").performClick()
        rule.onNodeWithText("Ustawienia").performClick()
        rule.onNodeWithText("Poproś Claude o propozycję").performScrollTo().performClick()
        rule.onNodeWithText("Tapeta będzie widoczna w 30%.").assertExists()
        assertEquals(100, state.settings.look.backgroundPercent)
        screenshot("command-look")
        rule.onNodeWithText("Widoczność tapety: 30%").performClick()
        assertEquals(70, state.settings.look.backgroundPercent)
    }

    @Test
    fun `a hidden app is gone until it is shown again in the settings`() {
        show()
        rule.onNodeWithContentDescription("Budzik").performTouchInput { longClick() }
        rule.onNodeWithText("Ukryj").performClick()
        rule.onNodeWithContentDescription("Budzik").assertDoesNotExist()
        rule.onNode(hasSetTextAction()).performTextInput("budzik")
        rule.onNodeWithContentDescription("Budzik").assertDoesNotExist()
        rule.onNodeWithContentDescription("Więcej opcji").performClick()
        rule.onNodeWithText("Ustawienia").performClick()
        rule.onNodeWithText("Pokaż").performScrollTo().performClick()
        assertEquals(emptyList<AppEntry>(), state.hiddenApps)
        assertEquals(apps.size, state.apps.size)
    }

    @Test
    fun `a dot marks an app and its folder`() {
        NotificationDots.set(setOf(app("Budzik").packageKey, app("Szachy").packageKey, "10:test.zegar"))
        try {
            show()
            screenshot("dots")
            val marked = hasStateDescription("ma powiadomienie")
            rule.onAllNodes(marked).assertCountEquals(2)
            rule.onNode(marked and hasContentDescription("Budzik")).assertExists()
            rule.onNode(marked and hasText("Gry")).assertExists()
        } finally {
            NotificationDots.set(emptySet())
        }
    }

    @Test
    fun `suggested folders can be corrected before they are applied`() {
        showUnorganized()
        screenshot("card")
        rule.onNodeWithText("Zobacz plan").performClick()
        screenshot("organize")
        rule.onAllNodesWithText("Latarka").onLast().performClick()
        rule.onNodeWithText("Narzędzia").performTextReplacement("Podręczne")
        rule.onNodeWithText("Zastosuj").performClick()
        val folder = state.arranged.folders.single { it.folder.name == "Podręczne" }
        assertEquals(false, app("Latarka") in folder.apps)
        assertEquals(true, app("Kalkulator") in folder.apps)
    }

    @Test
    fun `earlier suggestions can be made again`() {
        val bag = AcceptedFolder(null, "Worek", listOf("Kalkulator", "Latarka", "Zegar").map(::app))
        val layout = Layout().withAccepted(listOf(bag)) { "bag" }
        state = DrawerState(true, apps, layout, arrange(apps, layout))
        rule.setContent { OgarTheme { DrawerScreen(state, icons, actions, onOpenHome = {}, onAddToHome = {}) } }
        rule.onNodeWithContentDescription("Więcej opcji").performClick()
        rule.onNodeWithText("Zaproponuj foldery").performClick()
        screenshot("organize-again")
        rule.onNodeWithText("Zastosuj").performClick()
        assertEquals(false, state.layout.folders.any { it.name == "Worek" })
        assertEquals(true, state.arranged.folders.any { app("Kalkulator") in it.apps })
    }

    @Test
    fun `Claude sorts only the apps that the user agreed to send`() {
        showUnorganized()
        rule.onNodeWithText("Zobacz plan").performClick()
        rule.onNodeWithText("Poproś Claude o propozycje").performClick()
        rule.onAllNodes(hasSetTextAction()).onLast().performTextInput("sk-ant-test")
        screenshot("claude-key")
        rule.onNodeWithText("Zapisz").performClick()
        rule.onNodeWithText("Zamknij").performClick()
        rule.onAllNodesWithText("Aparat").onLast().performClick()
        screenshot("claude-send")
        rule.onNodeWithText("Wyślij (${apps.size - 1})").performClick()
        screenshot("claude-plan")
        rule.onNodeWithText("Zastosuj").performClick()
        val folder = state.arranged.folders.single()
        assertEquals("Dom", folder.folder.name)
        assertEquals(listOf("Bank Testowy", "Budzik", "Dyktafon"), folder.apps.map { it.label })
        rule.waitForIdle()
        assertEquals(ClaudeWork.None, state.claude.work)

        rule.onNodeWithContentDescription("Więcej opcji").performClick()
        rule.onNodeWithText("Ustawienia").performClick()
        rule.onNodeWithText("Ustaw Claude").performScrollTo().performClick()
        screenshot("claude-settings")
    }

    @Test
    fun `icon theme and shape are chosen in settings`() {
        show()
        rule.onNodeWithContentDescription("Więcej opcji").performClick()
        rule.onNodeWithText("Ustawienia").performClick()
        screenshot("settings")
        rule.onNodeWithText("Zaokrąglony kwadrat").performScrollTo().performClick()
        rule.onNodeWithText("Paczka ikon: Kropki").performScrollTo().performClick()
        screenshot("settings-icons")
        assertEquals(IconStyle(IconTheme.PACK, "test.pack", IconShape.ROUNDED_SQUARE), state.settings.icons)
    }

    @Test
    fun `grid, folder order and background follow the settings`() {
        show()
        state = state.copy(
            settings = Settings(
                grid = GridSettings(columns = 4, iconDp = 72, labelLines = 1),
                folders = FolderSettings(areFirst = false, previewCount = 9),
                look = LookSettings(backgroundPercent = 40),
            ),
        )
        screenshot("custom")
        val folder = rule.onNodeWithText("Gry").getBoundsInRoot()
        val before = rule.onNodeWithText("Galeria").getBoundsInRoot()
        assertEquals(true, folder.top > before.top || folder.left > before.left)
    }

    @Test
    fun `the search bar can be at the top`() {
        show()
        val app = rule.onAllNodesWithText("Aparat").onFirst()
        val search = rule.onNode(hasSetTextAction())
        assertTrue(search.getBoundsInRoot().top > app.getBoundsInRoot().bottom)
        rule.onNodeWithContentDescription("Więcej opcji").performClick()
        rule.onNodeWithText("Ustawienia").performClick()
        rule.onNodeWithText("Wyszukiwarka na górze").performScrollTo().performClick()
        rule.onNodeWithText("Zamknij").performClick()
        screenshot("search-on-top")
        assertTrue(search.getBoundsInRoot().bottom <= app.getBoundsInRoot().top)
        search.performTextInput("sza")
        assertTrue(search.getBoundsInRoot().bottom <= rule.onNodeWithText("Szachy").getBoundsInRoot().top)
    }

    @Test
    fun `moving the slider turns off the automatic background`() {
        show()
        state = state.copy(
            settings = Settings(look = LookSettings(isBackgroundAutomatic = true)),
            wallpaperColors = listOf(Color.WHITE),
        )
        rule.onNodeWithContentDescription("Więcej opcji").performClick()
        rule.onNodeWithText("Ustawienia").performClick()
        // A white wallpaper under a light theme hides nothing, so the lowest background is enough.
        rule.onNodeWithText("Widoczność tapety: 70%").assertExists()
        rule.onNodeWithContentDescription("Widoczność tapety: 70%").performSemanticsAction(SemanticsActions.SetProgress) { it(20f); Unit }
        assertEquals(LookSettings(backgroundPercent = 80), state.settings.look)
    }

    private fun screenshot(name: String) {
        val folder = File("build/screenshots").apply { mkdirs() }
        // Windows above the drawer have their own roots. Each one is drawn to a separate file.
        val roots = rule.onAllNodes(isRoot())
        repeat(roots.fetchSemanticsNodes().size) { index ->
            val view = (roots[index].fetchSemanticsNode().root as ViewRootForTest).view
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { view.draw(Canvas(image)) }
            File(folder, "$name-$index.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun `drawer shows most used apps, folders and apps`() {
        show(listOf("Aparat", "Bank Testowy", "Muzyka", "Pogoda", "Zegar").associate { app(it).id to 3.0 })
        rule.onNodeWithText("Najczęściej używane").assertExists()
        rule.onNodeWithText("Gry").assertExists()
        rule.onNodeWithText("Szachy").assertDoesNotExist()
        screenshot("drawer")
        rule.onAllNodesWithText("Aparat").onFirst().performClick()
        assertEquals(listOf("Aparat"), launched)
    }

    @Test
    fun `search finds an app inside a folder and opens it from the keyboard`() {
        show()
        rule.onNode(hasSetTextAction()).performTextInput("lamig")
        rule.onNodeWithText("Łamigłówki").assertExists()
        rule.onNode(hasSetTextAction()).performImeAction()
        assertEquals(listOf("Łamigłówki"), launched)
    }

    @Test
    @Config(qualifiers = "de")
    fun `other languages fall back to English`() {
        show()
        rule.onNodeWithText("Search apps").assertExists()
    }

    @Test
    fun `no results lead to the store`() {
        show()
        rule.onNode(hasSetTextAction()).performTextInput("qqq")
        rule.onNodeWithText("Szukaj w Sklepie Play").assertExists()
    }

    @Test
    fun `folder opens and closes with back`() {
        show()
        rule.onNodeWithText("Gry").performClick()
        rule.onNodeWithText("Szachy").assertExists()
        screenshot("folder")
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.onNodeWithText("Szachy").assertDoesNotExist()
    }

    @Test
    fun `long press moves an app and undo restores it`() {
        show()
        rule.onNodeWithText("Budzik").performTouchInput { longClick() }
        screenshot("options")
        rule.onAllNodesWithText("Gry").onLast().performClick()
        rule.waitForIdle()
        assertEquals("gry", state.arranged.placements[app("Budzik").id]?.folderId)
        rule.onNodeWithText("Cofnij").performClick()
        rule.waitForIdle()
        assertEquals(null, state.arranged.placements[app("Budzik").id]?.folderId)
    }

    @Test
    fun `new folder with a rule collects matching apps`() {
        show()
        rule.onNodeWithContentDescription("Nowy folder").performClick()
        rule.onNodeWithText("Nazwa").performTextInput("Dojazdy")
        rule.onNodeWithText("Reguła: słowa z nazw aplikacji").performTextInput("mapa, rozkład")
        rule.onNodeWithText("Teraz pasują: Mapa rowerowa, Rozkład jazdy").assertExists()
        screenshot("rule")
        rule.onNodeWithText("Zapisz").performClick()
        assertEquals("new", state.arranged.placements[app("Mapa rowerowa").id]?.folderId)
    }

    @Test
    fun `many apps can be added at once`() {
        show()
        rule.onNodeWithText("Gry").performClick()
        rule.onNodeWithContentDescription("Dodaj aplikacje").performClick()
        rule.onNodeWithText("Aplikacje w folderze „Gry”").assertExists()
        rule.onAllNodesWithText("Aparat").onLast().performClick()
        rule.onAllNodesWithText("Budzik").onLast().performClick()
        screenshot("picker")
        rule.onNodeWithText("Zapisz").performClick()
        assertEquals(setOf(app("Aparat").id, app("Budzik").id), state.layout.pins.keys)
    }
}
