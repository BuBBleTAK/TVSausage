package com.tvsausage.app.ui.vod

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.data.db.PosterItem
import com.tvsausage.app.ui.components.CompactRow
import com.tvsausage.app.ui.components.requestFocusSoon
import com.tvsausage.app.ui.live.CenteredMessage
import kotlinx.coroutines.delay

/** Films ou séries : catégories à gauche, affiches à droite, résumé de l'affiche survolée en haut. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MediaBrowserScreen(vm: MediaViewModel, onOpen: (id: Long) -> Unit) {
    val playlistId by vm.playlistId.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val selected by vm.selectedGroup.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()

    if (playlistId == PlaylistRepository.NO_PLAYLIST) {
        CenteredMessage(stringResource(R.string.welcome_text))
        return
    }
    if (groups.isEmpty()) {
        CenteredMessage(stringResource(if (vm.kind == MediaKind.VOD) R.string.no_vod else R.string.no_series))
        return
    }

    Row(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.width(220.dp).fillMaxHeight().focusRestorer(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(groups, key = { it.key }) { group ->
                val name = when (group.key) {
                    GroupKey.ALL -> stringResource(R.string.group_all_media)
                    GroupKey.RECENT -> stringResource(R.string.group_recent)
                    GroupKey.CONTINUE -> stringResource(R.string.group_continue)
                    else -> group.name?.ifEmpty { null } ?: stringResource(R.string.group_uncategorized)
                }
                CompactRow(
                    selected = group.key == selected,
                    onClick = { vm.selectGroup(group.key) },
                    modifier = Modifier.onFocusChanged { if (it.isFocused) vm.selectGroup(group.key) },
                ) {
                    Text(
                        name,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    group.count?.let {
                        Text(
                            it.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            SummaryHeader(focused, Modifier.fillMaxWidth().height(150.dp))
            val list = items
            when {
                list == null -> CenteredMessage(stringResource(R.string.loading))
                list.isEmpty() -> CenteredMessage(stringResource(R.string.no_items))
                else -> PosterGrid(
                    items = list,
                    groupKey = selected,
                    restoreId = vm.lastOpenedId,
                    shouldRestoreFocus = vm::consumeFocusRestore,
                    onFocused = vm::onFocused,
                    onOpen = { id -> vm.onOpen(id); onOpen(id) },
                )
            }
        }
    }
}

@Composable
private fun SummaryHeader(summary: MediaSummary?, modifier: Modifier) {
    Column(modifier.padding(bottom = 12.dp)) {
        if (summary == null) return@Column
        Text(
            summary.name,
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val meta = metaLine(summary.year, summary.durationSecs, summary.rating, summary.genre)
        if (meta.isNotEmpty()) {
            Text(
                meta,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        summary.plot?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp).fillMaxWidth(0.85f),
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PosterGrid(
    items: List<PosterItem>,
    groupKey: String,
    restoreId: Long,
    shouldRestoreFocus: () -> Boolean,
    onFocused: (Long) -> Unit,
    onOpen: (Long) -> Unit,
) {
    val gridState = rememberLazyGridState()
    val restoreIndex = remember(groupKey) { items.indexOfFirst { it.id == restoreId } }
    val restoreFocus = remember { FocusRequester() }

    LaunchedEffect(groupKey) {
        if (restoreIndex >= 0 && shouldRestoreFocus()) {
            gridState.scrollToItem(restoreIndex)
            restoreFocus.requestFocusSoon()
        } else {
            gridState.scrollToItem(0)
        }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 104.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp, start = 8.dp, end = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier.fillMaxSize().focusRestorer(),
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
            PosterCard(
                item = item,
                onClick = { onOpen(item.id) },
                modifier = (if (index == restoreIndex) Modifier.focusRequester(restoreFocus) else Modifier)
                    .onFocusChanged { if (it.hasFocus) onFocused(item.id) },
            )
        }
    }
}
