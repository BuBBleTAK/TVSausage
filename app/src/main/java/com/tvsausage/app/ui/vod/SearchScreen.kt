package com.tvsausage.app.ui.vod

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.data.db.PosterItem
import com.tvsausage.app.ui.components.TvTextField
import com.tvsausage.app.ui.components.requestFocusSoon
import com.tvsausage.app.ui.live.CenteredMessage
import com.tvsausage.app.ui.theme.Brand
import kotlinx.coroutines.delay

/** Recherche de films ou de séries par titre ; résultats en affiches. */
@Composable
fun SearchScreen(kind: String, onOpen: (id: Long) -> Unit) {
    val container = LocalContext.current.appContainer
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PosterItem>?>(null) }
    val fieldFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) { fieldFocus.requestFocusSoon() }
    // Recherche lancée quand on arrête de taper (300 ms).
    LaunchedEffect(query) {
        if (query.isBlank()) { results = null; return@LaunchedEffect }
        delay(300)
        results = container.media.search(kind, container.playlists.activePlaylistId.value, query)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, contentDescription = null, tint = Brand, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(if (kind == MediaKind.VOD) R.string.search_movies else R.string.search_series),
                style = MaterialTheme.typography.headlineSmall,
            )
        }
        TvTextField(
            value = query,
            onValueChange = { query = it },
            label = stringResource(R.string.search_hint),
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Search,
            modifier = Modifier.padding(top = 16.dp).fillMaxWidth(0.6f).focusRequester(fieldFocus),
        )
        val list = results
        when {
            list == null -> Unit
            list.isEmpty() -> CenteredMessage(stringResource(R.string.search_no_results))
            else -> {
                Text(
                    "${list.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                )
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 112.dp),
                    contentPadding = PaddingValues(bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(list, key = { it.id }) { item ->
                        PosterCard(item = item, onClick = { onOpen(item.id) })
                    }
                }
            }
        }
    }
}
