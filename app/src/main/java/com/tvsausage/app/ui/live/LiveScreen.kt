package com.tvsausage.app.ui.live

import android.graphics.Color as AndroidColor
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import com.tvsausage.app.player.PlaybackStatus
import com.tvsausage.app.ui.components.NowNext
import com.tvsausage.app.ui.components.requestFocusSoon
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Button
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.ui.components.ChannelLogo
import com.tvsausage.app.ui.components.CompactRow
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
    LaunchedEffect(Unit) { if (vm.consumeFocusRestore()) focus.requestFocusSoon() }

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
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()

    // Retour du plein écran → on se recale (avant de composer la liste, pour le focus) ;
    // sortie de l'écran TV → on coupe l'aperçu.
    remember { vm.onReturnFromFullscreen(); true }
    DisposableEffect(Unit) { onDispose { vm.stopPreview() } }
    // Retour à l'accueil Android : on coupe l'aperçu ; au retour, il reprend sur le direct.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        // ON_START arrive aussi à l'abonnement : on ne relance que si on avait vraiment mis en pause.
        var stopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> { stopped = true; vm.controller.pause() }
                Lifecycle.Event.ON_START -> if (stopped) { stopped = false; vm.controller.resume() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Row(Modifier.fillMaxSize()) {
        // Colonne des groupes : le simple fait de passer dessus change la liste des chaînes.
        LazyColumn(
            modifier = Modifier.width(200.dp).fillMaxHeight().focusRestorer(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            itemsIndexed(groups, key = { _, g -> g.key }) { _, group ->
                val name = when (group.key) {
                    GroupKey.ALL -> stringResource(R.string.group_all)
                    GroupKey.FAVORITES -> stringResource(R.string.group_favorites)
                    else -> group.name?.ifEmpty { null } ?: stringResource(R.string.group_uncategorized)
                }
                CompactRow(
                    selected = group.key == selectedGroup,
                    onClick = { vm.selectGroup(group.key) },
                    modifier = Modifier.onFocusChanged { if (it.isFocused) vm.selectGroup(group.key) },
                ) {
                    if (group.key == GroupKey.FAVORITES) {
                        Icon(Icons.Filled.Star, contentDescription = null, tint = Brand, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        name,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        group.count.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.width(16.dp))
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
                    shouldRestoreFocus = vm::consumeFocusRestore,
                    nowTitle = { c -> vm.channelKey(c)?.let { nowPlaying[it]?.title } },
                    onFocused = vm::onChannelFocused,
                    onToggleFavorite = vm::toggleFavorite,
                    onClick = { channel ->
                        if (vm.onChannelClicked(channel)) onPlay(playlistId, channel.id, selectedGroup)
                    },
                )
            }
        }
        Spacer(Modifier.width(20.dp))
        PreviewPanel(vm, Modifier.weight(0.9f).fillMaxHeight())
    }
}

/** Aperçu vidéo de la chaîne survolée, avec le programme en cours, son résumé et la suite. */
@OptIn(UnstableApi::class)
@Composable
private fun PreviewPanel(vm: LiveViewModel, modifier: Modifier) {
    val focused by vm.focused.collectAsStateWithLifecycle()
    val playing by vm.controller.channel.collectAsStateWithLifecycle()
    val status by vm.controller.status.collectAsStateWithLifecycle()
    val programmes by vm.focusedProgrammes.collectAsStateWithLifecycle()
    val epgLoading by vm.epgLoading.collectAsStateWithLifecycle()

    Column(modifier.padding(vertical = 8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        setShutterBackgroundColor(AndroidColor.BLACK)
                        setKeepContentOnPlayerReset(false)
                        player = vm.controller.player.exoPlayer
                    }
                },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize(),
            )
            val label = when {
                playing == null -> stringResource(R.string.preview_hint)
                status == PlaybackStatus.LOADING -> stringResource(R.string.loading)
                status == PlaybackStatus.RETRYING -> stringResource(R.string.player_error)
                status == PlaybackStatus.FAILED -> stringResource(R.string.player_error_final)
                else -> null
            }
            if (label != null) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier.padding(16.dp),
                )
            }
            // Nom de la chaîne en aperçu, en haut à gauche de la vidéo.
            playing?.let {
                Text(
                    it.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .background(Color(0xAA000000), RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        val channel = focused
        if (channel != null) {
            Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(channel.logo, channel.name, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Text(
                    channel.name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            NowNext(
                programmes = programmes,
                descriptionLines = 6,
                modifier = Modifier.padding(top = 12.dp).fillMaxWidth(),
            )
            Text(
                stringResource(if (playing?.id == channel.id) R.string.preview_ok_fullscreen else R.string.preview_ok_preview),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
        if (epgLoading) {
            Spacer(Modifier.weight(1f))
            Text(
                stringResource(R.string.epg_loading),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ChannelList(
    channels: List<ChannelItem>,
    groupKey: String,
    restoreChannelId: Long,
    shouldRestoreFocus: () -> Boolean,
    nowTitle: (ChannelItem) -> String?,
    onFocused: (ChannelItem) -> Unit,
    onToggleFavorite: (ChannelItem) -> Unit,
    onClick: (ChannelItem) -> Unit,
) {
    val listState = rememberLazyListState()
    val restoreIndex = remember(groupKey) {
        channels.indexOfFirst { it.id == restoreChannelId }.coerceAtLeast(0)
    }
    val restoreFocus = remember { FocusRequester() }

    // Le focus n'est repris qu'au retour du lecteur (ou au premier lancement), jamais
    // quand on navigue dans les onglets : sinon la sélection redescendrait toute seule.
    LaunchedEffect(groupKey) {
        if (shouldRestoreFocus()) {
            listState.scrollToItem((restoreIndex - 5).coerceAtLeast(0))
            restoreFocus.requestFocusSoon()
        } else {
            listState.scrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().focusRestorer(),
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        itemsIndexed(channels, key = { _, c -> c.id }) { index, channel ->
            val now = nowTitle(channel)
            CompactRow(
                onClick = { onClick(channel) },
                onLongClick = { onToggleFavorite(channel) },
                modifier = (if (index == restoreIndex) Modifier.focusRequester(restoreFocus) else Modifier)
                    .onFocusChanged { if (it.isFocused) onFocused(channel) },
            ) {
                Text(
                    (channel.number ?: (index + 1)).toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(34.dp),
                )
                ChannelLogo(channel.logo, channel.name, size = 22.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    channel.name,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (now != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        now,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.8f),
                    )
                }
                if (channel.favorite) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Star, contentDescription = null, tint = Brand, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
