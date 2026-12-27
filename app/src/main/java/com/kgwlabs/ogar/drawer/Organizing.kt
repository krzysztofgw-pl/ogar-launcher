package com.kgwlabs.ogar.drawer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.claude.ClaudeActions
import com.kgwlabs.ogar.claude.ClaudeWork
import com.kgwlabs.ogar.claude.SendToClaude

/** One short question above the list: organize everything, or place a new app. */
@Composable
fun SuggestionCard(
    card: DrawerCard,
    icons: IconSource,
    iconEpoch: Int,
    actions: DrawerActions,
    onOrganize: () -> Unit,
    onOtherFolder: (AppEntry) -> Unit,
) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp)) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)) {
            when (card) {
                is DrawerCard.Organize -> {
                    Text(stringResource(R.string.organize_card_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = stringResource(R.string.organize_card_text, card.appCount, card.folderCount),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    CardButtons {
                        TextButton(onClick = { actions.closeCard(card) }) { Text(stringResource(R.string.not_now)) }
                        Button(onClick = onOrganize) { Text(stringResource(R.string.see_suggestions)) }
                    }
                }
                is DrawerCard.NewApp -> {
                    val (app, folder) = card.suggestion
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppIcon(app, icons, iconEpoch, 40.dp)
                        Text(stringResource(R.string.new_app_card, app.label, folder.name))
                    }
                    CardButtons {
                        TextButton(onClick = { actions.closeCard(card) }) { Text(stringResource(R.string.leave)) }
                        TextButton(
                            onClick = {
                                actions.closeCard(card)
                                onOtherFolder(app)
                            },
                        ) {
                            Text(stringResource(R.string.other_folder))
                        }
                        Button(
                            onClick = {
                                actions.closeCard(card)
                                actions.moveTo(app, folder.id)
                            },
                        ) {
                            Text(stringResource(R.string.yes))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CardButtons(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
        content()
    }
}

const val PLAN_COLUMNS = 5

/** The user's corrections to one suggestion. */
private class Draft(suggestion: FolderSuggestion, name: String) {
    var isAccepted by mutableStateOf(true)
    var name by mutableStateOf(name)
    val skipped = mutableStateMapOf<String, Unit>()
    val folderId = suggestion.folderId
    val apps = suggestion.apps

    fun accepted() = AcceptedFolder(folderId, name, if (isAccepted) apps.filterNot { it.id in skipped } else emptyList())
    val isValid get() = !isAccepted || folderId != null || name.isNotBlank()
}

/** Preview of suggested folders. Nothing changes until the user accepts it. */
@Composable
fun OrganizeScreen(
    state: DrawerState,
    icons: IconSource,
    claude: ClaudeActions,
    isSendingFirst: Boolean,
    isFromScratchFirst: Boolean?,
    onClaudeSettings: (isFromScratch: Boolean) -> Unit,
    onAccept: (List<AcceptedFolder>, isFromScratch: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    // The preview must not change under the user's finger, even if an app is installed meanwhile.
    val hasEarlier = remember { state.arranged.placements.values.any { it.source == PlacementSource.SUGGESTION } }
    var isSending by remember { mutableStateOf(isSendingFirst) }
    val plan = (state.claude.work as? ClaudeWork.Ready)?.plan
    var isFromScratch by remember {
        mutableStateOf(isFromScratchFirst ?: (hasEarlier && state.suggestions.isEmpty()))
    }
    val layout = remember(isFromScratch) {
        if (isFromScratch) state.layout.withoutSuggestions(state.apps) else state.layout
    }
    val arranged = remember(isFromScratch) { if (isFromScratch) arrange(state.apps, layout) else state.arranged }
    val candidates = remember(isFromScratch) {
        arranged.loose.filter { arranged.placements[it.id]?.source == PlacementSource.NONE }
    }
    val suggestions = remember(isFromScratch, plan) {
        plan?.suggestions ?: if (isFromScratch) suggestFolders(arranged) else state.suggestions
    }
    val names = suggestions.map { suggestion ->
        layout.folders.find { it.id == suggestion.folderId }?.name
            ?: suggestion.name
            ?: suggestion.topic?.let { stringResource(it.title) }.orEmpty()
    }
    val drafts = remember(suggestions) { suggestions.zip(names, ::Draft) }

    // A plan or an unfinished request belongs to this screen only.
    DisposableEffect(Unit) { onDispose { claude.reset() } }
    val isAsking = isSending && plan == null
    val stopSending = {
        claude.reset()
        isSending = false
    }
    BackHandler(onBack = if (isAsking) stopSending else onDismiss)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(top = 16.dp)) {
            Text(
                text = stringResource(if (isAsking) R.string.claude_send_title else R.string.organize_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            if (isAsking) {
                SendToClaude(
                    candidates = candidates,
                    folders = arranged.folders,
                    isFromScratch = isFromScratch,
                    state = state.claude,
                    actions = claude,
                    icons = icons,
                    iconEpoch = state.iconEpoch,
                    onSettings = { onClaudeSettings(isFromScratch) },
                    onBack = stopSending,
                )
                return@Column
            }
            Text(
                text = stringResource(if (drafts.isEmpty()) R.string.organize_nothing else R.string.organize_help),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            if (hasEarlier && plan == null) {
                SwitchRow(stringResource(R.string.organize_from_scratch), isFromScratch) { isFromScratch = it }
            }
            if (candidates.isNotEmpty() && plan == null) {
                TextButton(
                    onClick = {
                        isSending = true
                        if (!state.claude.hasKey) onClaudeSettings(isFromScratch)
                    },
                    modifier = Modifier.padding(horizontal = 12.dp),
                ) {
                    Text(stringResource(R.string.claude_ask))
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(drafts) { draft -> DraftCard(draft, icons, state.iconEpoch) }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(if (drafts.isEmpty()) R.string.close else R.string.cancel))
                }
                if (drafts.isNotEmpty()) {
                    val accepted = drafts.map { it.accepted() }
                    Button(
                        onClick = { onAccept(accepted, isFromScratch) },
                        enabled = drafts.all { it.isValid } && accepted.any { it.apps.isNotEmpty() },
                    ) {
                        Text(stringResource(R.string.organize_accept))
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftCard(draft: Draft, icons: IconSource, iconEpoch: Int) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val description = stringResource(R.string.accept_folder, draft.name)
                Checkbox(
                    checked = draft.isAccepted,
                    onCheckedChange = { draft.isAccepted = it },
                    modifier = Modifier.semantics { contentDescription = description },
                )
                if (draft.folderId != null) {
                    Text(
                        text = stringResource(R.string.add_to_folder, draft.name),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                } else {
                    OutlinedTextField(
                        value = draft.name,
                        onValueChange = { draft.name = it },
                        label = { Text(stringResource(R.string.new_folder)) },
                        singleLine = true,
                        enabled = draft.isAccepted,
                        isError = !draft.isValid,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (draft.isAccepted) {
                Column(Modifier.padding(top = 8.dp)) {
                    for (row in draft.apps.chunked(PLAN_COLUMNS)) {
                        Row {
                            for (app in row) {
                                PickableApp(
                                    app = app,
                                    isIncluded = app.id !in draft.skipped,
                                    icons = icons,
                                    iconEpoch = iconEpoch,
                                    onChange = { if (it) draft.skipped.remove(app.id) else draft.skipped[app.id] = Unit },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(PLAN_COLUMNS - row.size) { Box(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PickableApp(
    app: AppEntry,
    isIncluded: Boolean,
    icons: IconSource,
    iconEpoch: Int,
    onChange: (Boolean) -> Unit,
    modifier: Modifier,
) {
    Column(
        modifier = modifier
            .toggleable(isIncluded, role = Role.Checkbox, onValueChange = onChange)
            .alpha(if (isIncluded) 1f else 0.3f)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        AppIcon(app, icons, iconEpoch, 44.dp)
        Text(
            text = app.label,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
