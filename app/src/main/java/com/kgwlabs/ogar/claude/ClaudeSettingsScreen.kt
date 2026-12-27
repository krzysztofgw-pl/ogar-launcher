package com.kgwlabs.ogar.claude

import android.Manifest
import android.content.pm.PackageManager
import android.icu.text.NumberFormat
import android.icu.util.Currency
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.Help
import com.kgwlabs.ogar.drawer.SectionTitle
import com.kgwlabs.ogar.drawer.SliderRow
import com.kgwlabs.ogar.drawer.SwitchRow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val KEYS_PAGE = "https://platform.claude.com/keys/api-keys"
private const val KEY_PREFIX = "sk-ant-"

/** The API key, the spending limit and the log of everything that was sent. */
@Composable
fun ClaudeSettingsScreen(state: ClaudeState, actions: ClaudeActions, onDismiss: () -> Unit) {
    BackHandler(onBack = onDismiss)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(top = 16.dp)) {
            Text(
                text = stringResource(R.string.claude),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                Help(R.string.claude_help)
                KeySection(state.hasKey, actions)
                if (state.hasKey) {
                    SectionTitle(R.string.commands)
                    Help(R.string.commands_help)
                    SwitchRow(stringResource(R.string.commands_allowed), state.record.areCommandsAllowed, actions::allowCommands)
                    CalendarSection(state, actions)
                }
                SectionTitle(R.string.claude_spending)
                Help(R.string.claude_spent, dollars(state.spentNanos))
                SliderRow(
                    title = stringResource(R.string.claude_limit, state.record.limitDollars),
                    value = state.record.limitDollars,
                    range = ClaudeRecord.LIMIT_DOLLARS,
                    onChange = actions::setLimit,
                )
                Help(R.string.claude_limit_help)
                LogSection(state.record.log, actions)
            }
            TextButton(onClick = onDismiss, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.close))
            }
        }
    }
}

@Composable
private fun KeySection(hasKey: Boolean, actions: ClaudeActions) {
    SectionTitle(R.string.claude_key)
    if (hasKey) {
        Help(R.string.claude_key_saved)
        TextButton(onClick = actions::deleteKey, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(stringResource(R.string.claude_key_delete))
        }
        return
    }
    // Not saveable on purpose: the system would write the key to disk in plain text.
    var key by remember { mutableStateOf("") }
    val isValid = key.trim().startsWith(KEY_PREFIX) && key.trim().none { it.isWhitespace() }
    val uriHandler = LocalUriHandler.current
    Help(R.string.claude_key_help)
    OutlinedTextField(
        value = key,
        onValueChange = { key = it },
        label = { Text(stringResource(R.string.claude_key)) },
        supportingText = { if (key.isNotBlank() && !isValid) Text(stringResource(R.string.claude_key_wrong, KEY_PREFIX)) },
        isError = key.isNotBlank() && !isValid,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
    )
    Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        Button(onClick = { actions.setKey(key) }, enabled = isValid) { Text(stringResource(R.string.save)) }
        TextButton(onClick = { uriHandler.openUri(KEYS_PAGE) }) { Text(stringResource(R.string.claude_key_get)) }
    }
}

/** Every calendar is off until the user turns it on. */
@Composable
private fun CalendarSection(state: ClaudeState, actions: ClaudeActions) {
    val context = LocalContext.current
    fun isGranted() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    var isAllowed by remember { mutableStateOf(isGranted()) }
    var isRefused by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        isAllowed = it
        isRefused = !it
    }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { isAllowed = isGranted() }
    LaunchedEffect(isAllowed) { if (isAllowed) actions.findCalendars() }

    SectionTitle(R.string.calendar)
    Help(R.string.calendar_help)
    if (!isAllowed) {
        if (isRefused) Help(R.string.calendar_refused)
        TextButton(
            onClick = { request.launch(Manifest.permission.READ_CALENDAR) },
            modifier = Modifier.padding(horizontal = 12.dp),
        ) { Text(stringResource(R.string.calendar_choose)) }
        return
    }
    if (state.calendars.isEmpty()) Help(R.string.calendar_none)
    for (calendar in state.calendars) {
        val name = if (calendar.account.isEmpty() || calendar.account == calendar.name) calendar.name else "${calendar.name} (${calendar.account})"
        SwitchRow(name, calendar.id in state.record.calendarIds) { actions.showCalendar(calendar.id, it) }
    }
}

@Composable
private fun LogSection(log: List<SentRequest>, actions: ClaudeActions) {
    var opened by remember { mutableStateOf<Long?>(null) }
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
            .withZone(ZoneId.systemDefault())
    }

    SectionTitle(R.string.claude_log)
    Help(if (log.isEmpty()) R.string.claude_log_empty else R.string.claude_log_help)
    for (entry in log) {
        val isOpen = opened == entry.timeMillis
        Column(
            Modifier
                .fillMaxWidth()
                .clickable { opened = if (isOpen) null else entry.timeMillis }
                .padding(horizontal = 24.dp, vertical = 8.dp),
        ) {
            Text(formatter.format(Instant.ofEpochMilli(entry.timeMillis)), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(
                    if (entry.isAnswered) R.string.claude_log_entry else R.string.claude_log_entry_unanswered,
                    entry.appCount,
                    dollars(entry.costNanos),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isOpen) SentText(entry.text)
        }
    }
    if (log.isNotEmpty()) {
        TextButton(onClick = actions::clearLog, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(stringResource(R.string.claude_log_clear))
        }
    }
}

@Composable
fun SentText(text: String) {
    Text(text, Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
}

/** One request costs a fraction of a cent, so up to four decimal places are shown. */
@Composable
fun dollars(nanos: Long): String {
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) {
        NumberFormat.getCurrencyInstance(locale).apply {
            currency = Currency.getInstance("USD")
            minimumFractionDigits = 2
            maximumFractionDigits = 4
        }
    }
    return format.format(nanos.toDouble() / NANOS_IN_DOLLAR)
}
