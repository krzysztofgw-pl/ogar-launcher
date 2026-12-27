package com.kgwlabs.ogar.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.normalize

private val PreviewSize = 112.dp

/** All widgets on the phone, grouped by app. */
@Composable
fun WidgetPicker(
    choices: List<WidgetChoice>?,
    onOpen: () -> Unit,
    preview: suspend (WidgetChoice, maxSizePx: Int) -> ImageBitmap?,
    onPick: (WidgetChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val groups = remember(choices, query) {
        val wanted = normalize(query.trim())
        choices.orEmpty()
            .filter { wanted in normalize(it.appLabel) || wanted in normalize(it.label) }
            .groupBy { it.appLabel }
    }

    LaunchedEffect(Unit) { onOpen() }
    BackHandler(onBack = onDismiss)

    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding().padding(top = 16.dp)) {
            Text(
                text = stringResource(R.string.add_widget),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.search_widgets)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            )
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    choices == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    groups.isEmpty() -> Text(stringResource(R.string.widgets_not_found), Modifier.align(Alignment.Center))
                    else -> LazyColumn {
                        for ((app, widgets) in groups) {
                            item(key = "app $app") {
                                Text(
                                    text = app,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 4.dp),
                                )
                            }
                            items(widgets, key = { it.key }) { ChoiceRow(it, preview) { onPick(it) } }
                        }
                    }
                }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    choice: WidgetChoice,
    preview: suspend (WidgetChoice, maxSizePx: Int) -> ImageBitmap?,
    onClick: () -> Unit,
) {
    val maxSizePx = with(LocalDensity.current) { PreviewSize.roundToPx() }
    val image by produceState<ImageBitmap?>(null, choice.key) { value = preview(choice, maxSizePx) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(PreviewSize), Alignment.Center) {
            image?.let { Image(it, contentDescription = null) }
        }
        Column {
            Text(choice.label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(R.string.widget_size, choice.width, choice.height),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
