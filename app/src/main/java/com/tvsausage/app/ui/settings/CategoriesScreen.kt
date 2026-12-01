package com.tvsausage.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.GroupKind
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.ui.components.CompactRow
import com.tvsausage.app.ui.components.PillButton
import com.tvsausage.app.ui.components.requestFocusSoon
import com.tvsausage.app.ui.theme.Brand
import com.tvsausage.app.ui.theme.Overline
import com.tvsausage.app.ui.theme.TextMuted
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Catégories masquées (TV, films, séries) de la playlist active. OK (ou un appui) sur une
 * catégorie la masque ou la réaffiche. Une catégorie masquée disparaît des listes, et son
 * contenu de « Tout », des ajouts récents et de la recherche. Partagé par la TV et le téléphone.
 */
@Composable
fun CategoriesScreen(
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 48.dp,
    /** Sélection télécommande sur le premier bouton (TV) ; pas sur téléphone, où elle prêterait à confusion. */
    initialFocus: Boolean = true,
) {
    val container = LocalContext.current.appContainer
    val repo = container.playlists
    val playlistId by repo.activePlaylistId.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf(GroupKind.LIVE) }
    val scope = rememberCoroutineScope()

    val names by remember(playlistId, kind) {
        when {
            playlistId == PlaylistRepository.NO_PLAYLIST -> flowOf(emptyList())
            kind == GroupKind.LIVE -> repo.groups(playlistId).map { list -> list.map { it.name to it.channelCount } }
            kind == MediaKind.VOD -> container.media.vodGroups(playlistId).map { list -> list.map { it.name to it.itemCount } }
            else -> container.media.seriesGroups(playlistId).map { list -> list.map { it.name to it.itemCount } }
        }
    }.collectAsState(initial = emptyList())
    val hidden by remember(playlistId, kind) { repo.hiddenGroups(playlistId, kind) }.collectAsState(initial = emptySet())
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (initialFocus) firstFocus.requestFocusSoon() }

    Column(modifier.fillMaxSize().padding(horizontal = horizontalPadding, vertical = 24.dp)) {
        Text(stringResource(R.string.settings_hidden_categories), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.categories_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            modifier = Modifier.padding(top = 6.dp, bottom = 16.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                GroupKind.LIVE to R.string.tab_live,
                MediaKind.VOD to R.string.tab_movies,
                MediaKind.SERIES to R.string.tab_series,
            ).forEachIndexed { i, (k, label) ->
                PillButton(
                    onClick = { kind = k },
                    primary = kind == k,
                    modifier = if (i == 0) Modifier.focusRequester(firstFocus) else Modifier,
                ) { Text(stringResource(label)) }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (names.isEmpty()) {
            Text(stringResource(R.string.no_items), color = TextMuted, style = MaterialTheme.typography.bodyMedium)
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            contentPadding = PaddingValues(bottom = 32.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(names, key = { it.first }) { (name, count) ->
                val isHidden = name in hidden
                CompactRow(
                    onClick = { scope.launch { repo.setGroupHidden(playlistId, kind, name, !isHidden) } },
                    height = 44.dp,
                ) {
                    Box(Modifier.width(30.dp)) {
                        if (!isHidden) Icon(Icons.Filled.Check, contentDescription = null, tint = Brand, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        name.ifEmpty { stringResource(R.string.group_uncategorized) },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isHidden) LocalContentColor.current.copy(alpha = 0.45f) else LocalContentColor.current,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isHidden) {
                        Text(stringResource(R.string.category_hidden).uppercase(), style = Overline)
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(count.toString(), style = MaterialTheme.typography.labelSmall, color = LocalContentColor.current.copy(alpha = 0.6f))
                }
            }
        }
    }
}
