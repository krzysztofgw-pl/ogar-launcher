package com.kgwlabs.ogar.drawer

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.kgwlabs.ogar.R
import kotlinx.coroutines.launch

/** Long press options: where the app is, why, and where to move it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppOptionsSheet(
    app: AppEntry,
    state: DrawerState,
    icons: IconSource,
    actions: DrawerActions,
    onNewFolder: () -> Unit,
    onAddToHome: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden)
    val scope = rememberCoroutineScope()
    val placement = state.arranged.placements[app.id] ?: Placement(null, PlacementSource.NONE)
    fun closeAfter(action: () -> Unit) {
        action()
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        LazyColumn(Modifier.fillMaxWidth()) {
            item {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AppIcon(app, icons, state.iconEpoch, 48.dp)
                    Column {
                        Text(app.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = stringResource(
                                when (placement.source) {
                                    PlacementSource.MANUAL -> R.string.placed_manually
                                    PlacementSource.RULE -> R.string.placed_by_rule
                                    PlacementSource.SUGGESTION -> R.string.placed_by_suggestion
                                    PlacementSource.NONE -> R.string.placed_nowhere
                                },
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                    TextButton(onClick = { closeAfter { actions.showInfo(app) } }) {
                        Text(stringResource(R.string.app_info))
                    }
                    if (app.canUninstall) {
                        TextButton(onClick = { closeAfter { actions.uninstall(app) } }) {
                            Text(stringResource(R.string.uninstall))
                        }
                    }
                    if (state.hiddenApps.none { it.id == app.id }) {
                        TextButton(onClick = { closeAfter { actions.setHidden(app, true) } }) {
                            Text(stringResource(R.string.hide_app))
                        }
                    }
                }
                TextButton(onClick = { closeAfter(onAddToHome) }, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(stringResource(R.string.add_to_home))
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.choose_folder),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onNewFolder) { Text(stringResource(R.string.new_folder)) }
                }
                if (placement.source == PlacementSource.MANUAL) {
                    TextButton(
                        onClick = { closeAfter { actions.useRules(app) } },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        Text(stringResource(R.string.use_rules))
                    }
                }
                RadioRow(stringResource(R.string.no_folder), placement.folderId == null) {
                    closeAfter { actions.moveTo(app, null) }
                }
            }
            items(state.arranged.folders, key = { it.folder.id }) { (folder) ->
                RadioRow(folder.name, placement.folderId == folder.id) {
                    closeAfter { actions.moveTo(app, folder.id) }
                }
            }
        }
    }
}

@Composable
fun RadioRow(name: String, isSelected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = isSelected, onClick = null)
        Text(name, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Folder name and rule, with a live preview of the apps the rule catches. */
@Composable
fun FolderEditor(
    folder: Folder?,
    state: DrawerState,
    onSave: (String, List<String>) -> Unit,
    onDelete: (Folder) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(folder?.name.orEmpty()) }
    var rule by rememberSaveable { mutableStateOf(folder?.ruleWords.orEmpty().joinToString(", ")) }
    val words = remember(rule) { parseRuleWords(rule) }
    val matches = remember(words, state.apps) {
        state.apps.filter { app -> words.any { matchesRuleWord(app, it) } }.map { it.label }.distinct()
    }
    val isNameTaken = state.layout.folders.any { it.id != folder?.id && it.name.trim().equals(name.trim(), true) }

    BackHandler(onBack = onDismiss)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
            Text(
                text = stringResource(if (folder == null) R.string.new_folder else R.string.edit_folder),
                style = MaterialTheme.typography.titleLarge,
            )
            Column(
                modifier = Modifier.weight(1f).padding(top = 16.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.folder_name)) },
                    singleLine = true,
                    isError = isNameTaken,
                    supportingText = if (isNameTaken) {
                        { Text(stringResource(R.string.folder_name_taken)) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    value = rule,
                    onValueChange = { rule = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.folder_rule)) },
                    supportingText = { Text(stringResource(R.string.folder_rule_help)) },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                )
                if (words.isNotEmpty()) {
                    Text(
                        text = if (matches.isEmpty()) {
                            stringResource(R.string.folder_rule_no_matches)
                        } else {
                            stringResource(R.string.folder_rule_matches, matches.joinToString(", "))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                if (folder != null) {
                    TextButton(onClick = { onDelete(folder) }) {
                        Text(stringResource(R.string.delete_folder), color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Button(onClick = { onSave(name, words) }, enabled = name.isNotBlank() && !isNameTaken) {
                    Text(stringResource(R.string.save))
                }
            }
        }
    }
}

/** Selects many apps at once. Apps outside folders come right after the ones already inside. */
@Composable
fun AppPicker(
    contents: FolderContents,
    state: DrawerState,
    icons: IconSource,
    onSave: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val initial = remember(contents.folder.id) { contents.apps.mapTo(HashSet()) { it.id } as Set<String> }
    var selected by remember(contents.folder.id) { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf("") }
    val folderNames = remember(state.layout) { state.layout.folders.associate { it.id to it.name } }
    val apps = remember(query, state.arranged) {
        val all = contents.apps + state.arranged.loose +
            state.arranged.folders.filter { it.folder.id != contents.folder.id }.flatMap { it.apps }
        if (query.isBlank()) all else search(all, query, state.usage)
    }

    BackHandler(onBack = onDismiss)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(top = 16.dp)) {
            Text(
                text = stringResource(R.string.picker_title, contents.folder.name),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                items(apps, key = { it.id }) { app ->
                    val otherFolder = state.arranged.placements[app.id]?.folderId?.takeIf { it != contents.folder.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(app.id in selected, role = Role.Checkbox) {
                                selected = if (it) selected + app.id else selected - app.id
                            }
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        AppIcon(app, icons, state.iconEpoch, 40.dp)
                        Column(Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.bodyLarge)
                            otherFolder?.let(folderNames::get)?.let {
                                Text(
                                    text = stringResource(R.string.picker_other_folder, it),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Checkbox(checked = app.id in selected, onCheckedChange = null)
                    }
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                Button(onClick = { onSave(selected) }) { Text(stringResource(R.string.save)) }
            }
        }
    }
}
