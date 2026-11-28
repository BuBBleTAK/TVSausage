package com.tvsausage.app.ui.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
import androidx.tv.material3.Button
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.ui.components.ChannelLogo
import com.tvsausage.app.ui.theme.Brand
import kotlinx.coroutines.delay

@Composable
fun LiveScreen(
    vm: LiveViewModel,
    onPlay: (playlistId: Long, channelId: Long, group: String) -> Unit,
    onAddPlaylist: () -> Unit,
) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val playlistId by vm.playlistId.collectAsStateWithLifecycle()

    when {
        playlists == null -> CenteredMessage(stringResource(R.string.loading))
        playlists!!.isEmpty() || playlistId == PlaylistRepository.NO_PLAYLIST ->
            WelcomeScreen(vm = vm, onAddPlaylist = onAddPlaylist)
        else -> ChannelBrowser(vm = vm, playlistId = playlistId, onPlay = onPlay)
    }
}

@Composable
private fun WelcomeScreen(vm: LiveViewModel, onAddPlaylist: () -> Unit) {
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    var demoLoading by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.welcome_title), style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.welcome_text),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(32.dp))
        Button(onClick = onAddPlaylist, modifier = Modifier.focusRequester(focus)) {
            Text(stringResource(R.string.add_playlist))
        }
        Spacer(Modifier.height(16.dp))
        Button(
            enabled = !demoLoading && !refreshing,
            onClick = {
                demoLoading = true
                error = null
                vm.addDemoPlaylist { e ->
                    demoLoading = false
                    error = e.message ?: e.javaClass.simpleName
                }
            },
        ) {
            Text(if (demoLoading) stringResource(R.string.refreshing) else stringResource(R.string.add_demo_playlist))
        }
        error?.let {
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.error_load_failed, it), color = MaterialTheme.colorScheme.error)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ChannelBrowser(
    vm: LiveViewModel,
    playlistId: Long,
    onPlay: (playlistId: Long, channelId: Long, group: String) -> Unit,
) {
    val groups by vm.groups.collectAsStateWithLifecycle()
    val selectedGroup by vm.selectedGroup.collectAsStateWithLifecycle()
    val channels by vm.channels.collectAsStateWithLifecycle()

    Row(Modifier.fillMaxSize()) {
        // Colonne des groupes : le simple fait de passer dessus change la liste des chaînes.
        LazyColumn(
            modifier = Modifier.width(300.dp).fillMaxHeight().focusRestorer(),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(groups, key = { _, g -> g.key }) { _, group ->
                val name = when (group.key) {
                    GroupKey.ALL -> stringResource(R.string.group_all)
                    GroupKey.FAVORITES -> stringResource(R.string.group_favorites)
                    else -> group.name?.ifEmpty { null } ?: stringResource(R.string.group_uncategorized)
                }
                ListItem(
                    selected = group.key == selectedGroup,
                    onClick = { vm.selectGroup(group.key) },
                    modifier = Modifier.onFocusChanged { if (it.isFocused) vm.selectGroup(group.key) },
                    scale = ListItemDefaults.scale(focusedScale = 1f),
                    leadingContent = if (group.key == GroupKey.FAVORITES) {
                        { Icon(Icons.Filled.Star, contentDescription = null, tint = Brand) }
                    } else null,
                    headlineContent = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = {
                        Text(
                            group.count.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                )
            }
        }
        Spacer(Modifier.width(24.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            val list = channels
            when {
                list == null -> CenteredMessage(stringResource(R.string.loading))
                list.isEmpty() -> CenteredMessage(
                    if (selectedGroup == GroupKey.FAVORITES) stringResource(R.string.hint_favorite)
                    else stringResource(R.string.no_channels),
                )
                else -> ChannelList(
                    channels = list,
                    groupKey = selectedGroup,
                    restoreChannelId = vm.lastPlayedChannelId,
                    onToggleFavorite = vm::toggleFavorite,
                    onPlay = { channel ->
                        vm.lastPlayedChannelId = channel.id
                        onPlay(playlistId, channel.id, selectedGroup)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ChannelList(
    channels: List<ChannelItem>,
    groupKey: String,
    restoreChannelId: Long,
    onToggleFavorite: (ChannelItem) -> Unit,
    onPlay: (ChannelItem) -> Unit,
) {
    val listState = rememberLazyListState()
    val restoreIndex = remember(groupKey) { channels.indexOfFirst { it.id == restoreChannelId } }
    val restoreFocus = remember { FocusRequester() }

    // Au retour du lecteur : on replace la liste et le focus sur la chaîne regardée.
    LaunchedEffect(groupKey) {
        if (restoreIndex >= 0) {
            listState.scrollToItem((restoreIndex - 3).coerceAtLeast(0))
            delay(16)
            runCatching { restoreFocus.requestFocus() }
        } else {
            listState.scrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().focusRestorer(),
        contentPadding = PaddingValues(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(channels, key = { _, c -> c.id }) { index, channel ->
            ListItem(
                selected = false,
                onClick = { onPlay(channel) },
                onLongClick = { onToggleFavorite(channel) },
                modifier = if (index == restoreIndex) Modifier.focusRequester(restoreFocus) else Modifier,
                scale = ListItemDefaults.scale(focusedScale = 1f),
                leadingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            (channel.number ?: (index + 1)).toString(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.widthIn(min = 44.dp),
                        )
                        ChannelLogo(channel.logo, channel.name, size = 44.dp)
                    }
                },
                headlineContent = {
                    Text(channel.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                trailingContent = if (channel.favorite) {
                    { Icon(Icons.Filled.Star, contentDescription = null, tint = Brand, modifier = Modifier.size(20.dp)) }
                } else null,
            )
        }
    }
}
