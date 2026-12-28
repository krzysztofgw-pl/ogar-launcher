package com.kgwlabs.ogar.claude

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.DrawerState
import com.kgwlabs.ogar.drawer.Help
import com.kgwlabs.ogar.drawer.backgroundOpacity
import com.kgwlabs.ogar.drawer.label
import com.kgwlabs.ogar.drawer.suggestBackgroundPercent
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/**
 * One command and Claude's answer. Before the first one the user agrees to what is sent with every command.
 * [onRun] gets the actions that Ogar does by itself.
 */
@Composable
fun CommandScreen(
    text: String,
    state: DrawerState,
    actions: ClaudeActions,
    onRun: (CommandAction) -> Unit,
    onSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    val language = stringResource(R.string.claude_language)
    val look = lookOf(state)
    val command = remember(text) {
        commandOf(
            text, state.apps, state.arranged.folders, state.claude.record.excluded, language,
            canSeeCalendar = state.claude.record.calendarIds.isNotEmpty(),
            look = look,
        )
    }
    val context = LocalContext.current
    val work = state.claude.command
    var hasNoApp by remember { mutableStateOf(false) }

    fun run(action: CommandAction) {
        val intent = action.toIntent()
        when {
            intent == null -> onRun(action)
            open(context, intent) -> onDismiss()
            else -> hasNoApp = true
        }
    }

    BackHandler(onBack = onDismiss)
    DisposableEffect(Unit) { onDispose { actions.resetCommand() } }
    LaunchedEffect(Unit) { if (state.claude.record.areCommandsAllowed) actions.ask(command) }
    LaunchedEffect(work) {
        val answer = (work as? CommandWork.Answered)?.answer ?: return@LaunchedEffect
        answer.actions.singleOrNull()?.takeIf { it.runsAtOnce }?.let(::run)
    }

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(top = 16.dp)) {
            Text(
                text = stringResource(R.string.claude),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Text(text, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                when (work) {
                    CommandWork.None -> if (!state.claude.record.areCommandsAllowed) Consent(command)
                    CommandWork.Asking -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() }
                    is CommandWork.Failed -> Problem(work.problem)
                    is CommandWork.Answered -> Answer(work.answer, ::run)
                }
                if (hasNoApp) {
                    Text(
                        text = stringResource(R.string.command_no_app),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                if (work is CommandWork.Failed) {
                    TextButton(onClick = onSettings) { Text(stringResource(R.string.settings)) }
                    Button(onClick = { actions.ask(command) }) { Text(stringResource(R.string.try_again)) }
                }
                if (work == CommandWork.None && !state.claude.record.areCommandsAllowed) {
                    Button(
                        onClick = {
                            actions.allowCommands(true)
                            actions.ask(command)
                        },
                    ) { Text(stringResource(R.string.command_agree)) }
                }
            }
        }
    }
}

@Composable
private fun lookOf(state: DrawerState): LookPart {
    val colors = MaterialTheme.colorScheme
    val covered = suggestBackgroundPercent(colors.surface.toArgb(), colors.onSurface.toArgb(), state.wallpaperColors)
    return LookPart(
        visiblePercent = 100 - (backgroundOpacity(state) * 100).roundToInt(),
        colorMode = state.settings.look.colorMode,
        readablePercent = (100 - covered).takeIf { state.wallpaperColors.isNotEmpty() },
    )
}

@Composable
private fun Consent(command: Command) {
    var isTextVisible by remember { mutableStateOf(false) }
    Help(R.string.command_consent)
    Help(R.string.claude_cost, dollars(command.request.maxCostNanos))
    TextButton(onClick = { isTextVisible = !isTextVisible }, modifier = Modifier.padding(horizontal = 12.dp)) {
        Text(stringResource(if (isTextVisible) R.string.claude_hide_text else R.string.claude_show_text))
    }
    if (isTextVisible) {
        Column(Modifier.padding(horizontal = 24.dp)) { SentText(command.request.system + "\n\n" + command.request.text) }
    }
}

@Composable
private fun Answer(answer: CommandAnswer, onRun: (CommandAction) -> Unit) {
    SelectionContainer {
        Text(answer.text, Modifier.padding(horizontal = 24.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyLarge)
    }
    for (action in answer.actions) {
        FilledTonalButton(onClick = { onRun(action) }, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)) {
            Text(labelOf(action))
        }
    }
}

@Composable
private fun labelOf(action: CommandAction): String {
    val locale = LocalConfiguration.current.locales[0]
    return when (action) {
        is CommandAction.OpenApp -> stringResource(R.string.command_open, action.app.label)
        is CommandAction.Alarm -> stringResource(
            R.string.command_alarm, action.time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)),
        )
        is CommandAction.Timer -> stringResource(
            R.string.command_timer, "%d:%02d:%02d".format(locale, action.seconds / 3600, action.seconds / 60 % 60, action.seconds % 60),
        )
        is CommandAction.Navigate -> stringResource(R.string.command_navigate, action.place)
        is CommandAction.SearchWeb -> stringResource(R.string.command_search, action.query)
        is CommandAction.AddEvent -> stringResource(
            R.string.command_event,
            action.title,
            action.start.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)),
        )
        is CommandAction.WriteMessage -> stringResource(R.string.command_message, action.text)
        is CommandAction.MoveApps -> stringResource(
            if (action.folder == null) R.string.command_move_new else R.string.command_move,
            action.name,
            action.apps.joinToString { it.label },
        )
        is CommandAction.ChangeLook -> listOfNotNull(
            action.visiblePercent?.let { stringResource(R.string.wallpaper_visibility, it) },
            action.colorMode?.let { stringResource(it.label) },
        ).joinToString()
    }
}
