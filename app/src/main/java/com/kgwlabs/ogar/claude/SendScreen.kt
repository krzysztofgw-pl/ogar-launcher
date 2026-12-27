package com.kgwlabs.ogar.claude

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.AppEntry
import com.kgwlabs.ogar.drawer.FolderContents
import com.kgwlabs.ogar.drawer.Help
import com.kgwlabs.ogar.drawer.IconSource
import com.kgwlabs.ogar.drawer.PLAN_COLUMNS
import com.kgwlabs.ogar.drawer.PickableApp
import com.kgwlabs.ogar.drawer.packageKey

/** Says what goes to Claude before every request. The user can hold back any app. */
@Composable
fun ColumnScope.SendToClaude(
    candidates: List<AppEntry>,
    folders: List<FolderContents>,
    isFromScratch: Boolean,
    state: ClaudeState,
    actions: ClaudeActions,
    icons: IconSource,
    iconEpoch: Int,
    onSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val language = stringResource(R.string.claude_language)
    var excluded by remember { mutableStateOf(state.record.excluded) }
    var isTextVisible by remember { mutableStateOf(false) }
    val task = remember(candidates, folders, excluded, language) {
        SortingTask(candidates.filter { it.packageKey !in excluded }, folders, excluded, language, isFromScratch)
    }

    if (state.work == ClaudeWork.Asking) {
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                CircularProgressIndicator()
                Text(stringResource(R.string.claude_asking))
            }
        }
    } else {
        LazyColumn(Modifier.weight(1f)) {
            item {
                (state.work as? ClaudeWork.Failed)?.let { Problem(it.problem) }
                Help(R.string.claude_consent)
                Help(R.string.claude_cost, dollars(task.request.maxCostNanos))
                TextButton(onClick = { isTextVisible = !isTextVisible }, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(stringResource(if (isTextVisible) R.string.claude_hide_text else R.string.claude_show_text))
                }
                if (isTextVisible) {
                    Column(Modifier.padding(horizontal = 24.dp)) { SentText(task.request.system + "\n\n" + task.request.text) }
                }
            }
            items(candidates.chunked(PLAN_COLUMNS)) { row ->
                Row(Modifier.padding(horizontal = 16.dp)) {
                    for (app in row) {
                        PickableApp(
                            app = app,
                            isIncluded = app.packageKey !in excluded,
                            icons = icons,
                            iconEpoch = iconEpoch,
                            onChange = { excluded = if (it) excluded - app.packageKey else excluded + app.packageKey },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(PLAN_COLUMNS - row.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
        TextButton(onClick = onBack) { Text(stringResource(R.string.cancel)) }
        if (state.work != ClaudeWork.Asking) {
            if (state.hasKey) {
                TextButton(onClick = onSettings) { Text(stringResource(R.string.settings)) }
                Button(onClick = { actions.sort(task) }, enabled = task.apps.isNotEmpty()) {
                    Text(stringResource(R.string.claude_send, task.apps.size))
                }
            } else {
                Button(onClick = onSettings) { Text(stringResource(R.string.claude_settings)) }
            }
        }
    }
}

@Composable
internal fun Problem(problem: ClaudeProblem) {
    Text(
        text = stringResource(
            when (problem) {
                ClaudeProblem.KEY -> R.string.claude_problem_key
                ClaudeProblem.CREDIT -> R.string.claude_problem_credit
                ClaudeProblem.LIMIT -> R.string.claude_problem_limit
                ClaudeProblem.BUSY -> R.string.claude_problem_busy
                ClaudeProblem.OFFLINE -> R.string.claude_problem_offline
                ClaudeProblem.TIMEOUT -> R.string.claude_problem_timeout
                ClaudeProblem.ANSWER -> R.string.claude_problem_answer
                ClaudeProblem.OTHER -> R.string.claude_problem_other
            },
        ),
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
    )
}
