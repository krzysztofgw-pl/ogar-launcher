package com.kgwlabs.ogar.home

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.kgwlabs.ogar.R
import com.kgwlabs.ogar.drawer.HomeSearch

private const val GOOGLE_APP = "com.google.android.googlequicksearchbox"

/** Only opens a search, so typing always happens in the app that answers. */
@Composable
internal fun HomeSearchBar(search: HomeSearch, isEditing: Boolean, onOpen: () -> Unit, onHold: () -> Unit) {
    val text = when (search) {
        HomeSearch.GOOGLE -> R.string.search_google
        HomeSearch.OGAR -> R.string.search_hint
        HomeSearch.HIDDEN -> return
    }
    Surface(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .height(48.dp)
            .clip(CircleShape)
            .combinedClickable(role = Role.Button, onLongClick = onHold) { if (!isEditing) onOpen() },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(painterResource(R.drawable.ic_search), contentDescription = null)
            Text(stringResource(text), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A phone without the Google app gets the search page in the browser. */
internal fun openGoogleSearch(context: Context) {
    val requests = listOf(
        Intent(SearchManager.INTENT_ACTION_GLOBAL_SEARCH).setPackage(GOOGLE_APP),
        Intent(Intent.ACTION_WEB_SEARCH).setPackage(GOOGLE_APP),
        Intent(Intent.ACTION_VIEW, "https://www.google.com/".toUri()),
    )
    for (request in requests) {
        try {
            return context.startActivity(request.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        } catch (e: ActivityNotFoundException) {
            Log.w("Ogar", "Cannot open the search with ${request.action}", e)
        } catch (e: SecurityException) {
            Log.w("Ogar", "Not allowed to open the search with ${request.action}", e)
        }
    }
}
