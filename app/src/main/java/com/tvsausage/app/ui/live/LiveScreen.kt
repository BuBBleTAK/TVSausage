package com.tvsausage.app.ui.live

import androidx.compose.foundation.layout.RowScope
import com.tvsausage.app.data.db.ProgrammeEntity
import com.tvsausage.app.ui.components.rememberGuideWindow
import com.tvsausage.app.ui.components.GuideWindow
import com.tvsausage.app.ui.components.GuideTimeHeader
import com.tvsausage.app.ui.components.GuideTimeline
import com.tvsausage.app.ui.components.appLifecycle
import com.tvsausage.app.ui.components.SectionHeader
import com.tvsausage.app.ui.components.SunsetTitle
import com.tvsausage.app.ui.theme.GlassInk
import com.tvsausage.app.ui.theme.NeonCyan
import com.tvsausage.app.ui.theme.Sand
import androidx.tv.material3.LocalContentColor
import androidx.compose.foundation.border
import com.tvsausage.app.ui.components.PrimaryButton
import com.tvsausage.app.ui.components.SecondaryButton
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
import android.view.ViewGroup
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import com.tvsausage.app.ui.components.GroupEntry
import com.tvsausage.app.ui.components.GroupsColumn
import com.tvsausage.app.ui.components.GroupsState
import com.tvsausage.app.ui.components.leftOpensGroups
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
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
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.ui.components.ChannelLogo
import com.tvsausage.app.ui.player.LocalSharedVideo
import com.tvsausage.app.ui.player.sharedVideoSlot
import com.tvsausage.app.ui.components.CompactRow
import com.tvsausage.app.ui.theme.Brand
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LiveScreen(
    vm: LiveViewModel,
    onPlay: (playlistId: Long, channelId: Long, group: String) -> Unit,
    onAddPlaylist: () -> Unit,
    groupsState: GroupsState,
    contentFocus: FocusRequester,
) {
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val playlistId by vm.playlistId.collectAsStateWithLifecycle()

    when {
        playlists == null -> CenteredMessage(stringResource(R.string.loading))
        playlists!!.isEmpty() || playlistId == PlaylistRepository.NO_PLAYLIST ->
            WelcomeScreen(vm = vm, onAddPlaylist = onAddPlaylist)
        else -> ChannelBrowser(
            vm = vm, playlistId = playlistId, onPlay = onPlay, groupsState = groupsState, contentFocus = contentFocus,
        )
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
        SunsetTitle(stringResource(R.string.welcome_title), MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(12.dp))
        Text(
            stringResource(R.string.welcome_text),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(32.dp))
        PrimaryButton(onClick = onAddPlaylist, modifier = Modifier.focusRequester(focus)) {
            Text(stringResource(R.string.add_playlist))
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(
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

@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ChannelBrowser(
    vm: LiveViewModel,
    playlistId: Long,
    onPlay: (playlistId: Long, channelId: Long, group: String) -> Unit,
    groupsState: GroupsState,
    contentFocus: FocusRequester,
) {
    val groups by vm.groups.collectAsStateWithLifecycle()
    val selectedGroup by vm.selectedGroup.collectAsStateWithLifecycle()
    val channels by vm.channels.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()
    // OK sur un groupe : la sélection passe sur la première chaîne.
    val firstItemFocus = contentFocus
    val scope = rememberCoroutineScope()

    // Retour du plein écran → on se recale (avant de composer la liste, pour le focus) ;
    // sortie de l'écran TV → on coupe l'aperçu.
    remember { vm.onReturnFromFullscreen(); true }
    DisposableEffect(Unit) { onDispose { vm.stopPreview() } }
    // Retour à l'accueil Android : on coupe l'aperçu ; au retour, il reprend sur le direct.
    val lifecycle = appLifecycle()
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

    val allLabel = stringResource(R.string.group_all)
    val favLabel = stringResource(R.string.group_favorites)
    val otherLabel = stringResource(R.string.group_uncategorized)
    val entries = groups.map { group ->
        val label = when (group.key) {
            GroupKey.ALL -> allLabel
            GroupKey.FAVORITES -> favLabel
            else -> group.name?.ifEmpty { null } ?: otherLabel
        }
        GroupEntry(group.key, label, group.count, starred = group.key == GroupKey.FAVORITES)
    }
    val selectedLabel = entries.firstOrNull { it.key == selectedGroup }?.label.orEmpty()

    Row(Modifier.fillMaxSize()) {
        GroupsColumn(
            groups = entries,
            selectedKey = selectedGroup,
            onSelect = vm::selectGroup,
            state = groupsState,
            onConfirm = { scope.launch { firstItemFocus.requestFocusSoon() } },
        )
        Column(Modifier.weight(1f).fillMaxHeight()) {
            // En haut : programme de la chaîne survolée à gauche, aperçu vidéo à droite.
            Row(Modifier.fillMaxWidth().height(250.dp).padding(start = 40.dp, end = 32.dp, top = 24.dp)) {
                ChannelInfo(vm, focused, Modifier.weight(1f).fillMaxHeight())
                Spacer(Modifier.width(24.dp))
                PreviewVideo(vm, Modifier.fillMaxHeight().aspectRatio(16f / 9f))
            }
            val list = channels
            SectionHeader(
                title = selectedLabel,
                counter = list?.takeIf { it.isNotEmpty() }?.let { l ->
                    val index = l.indexOfFirst { it.id == focused?.id }
                    "${if (index >= 0) index + 1 else "–"} / ${l.size}"
                },
                modifier = Modifier.fillMaxWidth().padding(start = 40.dp, end = 32.dp, top = 14.dp, bottom = 4.dp),
            )
            val guideOn by vm.guideMode.collectAsStateWithLifecycle()
            val guideData by vm.guide.collectAsStateWithLifecycle()
            val guideWindow = rememberGuideWindow(GUIDE_SPAN_MS)
            if (guideOn && !list.isNullOrEmpty()) {
                GuideHeader(guideWindow, Modifier.fillMaxWidth().padding(start = 30.dp, end = 22.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(start = 30.dp, end = 22.dp)) {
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
                        onFullscreenPreview = {
                            vm.fullscreenFromPreview()?.let { (id, group) -> onPlay(playlistId, id, group); true } ?: false
                        },
                        groupsState = groupsState,
                        firstItemFocus = firstItemFocus,
                        guide = if (guideOn) { c -> vm.channelKey(c)?.let { guideData[it] }.orEmpty() } else null,
                        guideWindow = guideWindow,
                    )
                }
            }
        }
    }
}

/** Chaîne survolée : logo, nom, programme en cours (horaires, progression, résumé) et suivant. */
@Composable
private fun ChannelInfo(vm: LiveViewModel, channel: ChannelItem?, modifier: Modifier) {
    val programmes by vm.focusedProgrammes.collectAsStateWithLifecycle()
    val playing by vm.controller.channel.collectAsStateWithLifecycle()
    val epgLoading by vm.epgLoading.collectAsStateWithLifecycle()
    Column(modifier) {
        if (channel == null) {
            Text(
                stringResource(R.string.preview_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel.logo, channel.name, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                channel.name,
                style = MaterialTheme.typography.headlineSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        NowNext(
            programmes = programmes,
            descriptionLines = 4,
            modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
        )
        Spacer(Modifier.weight(1f))
        Text(
            when {
                epgLoading -> stringResource(R.string.epg_loading)
                playing?.id == channel.id -> stringResource(R.string.preview_ok_fullscreen)
                else -> stringResource(R.string.preview_ok_preview)
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Aperçu vidéo de la chaîne lancée avec OK (il ne suit pas le survol). */
@OptIn(UnstableApi::class)
@Composable
private fun PreviewVideo(vm: LiveViewModel, modifier: Modifier) {
    val playing by vm.controller.channel.collectAsStateWithLifecycle()
    val status by vm.controller.status.collectAsStateWithLifecycle()
    // Vidéo partagée avec le plein écran (même surface : pas de coupure à l'aller ni au retour).
    val shared = LocalSharedVideo.current
    val videoSlot = Modifier.sharedVideoSlot(cornerRadius = 16.dp)
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .then(if (shared != null) videoSlot else Modifier.background(Color.Black))
            .border(1.5.dp, NeonCyan.copy(alpha = 0.55f), RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (shared == null) AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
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
                color = Sand,
                modifier = Modifier.padding(16.dp),
            )
        }
        playing?.let {
            Text(
                it.name,
                style = MaterialTheme.typography.labelMedium,
                color = Sand,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .background(GlassInk, RoundedCornerShape(999.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@kotlin.OptIn(ExperimentalComposeUiApi::class)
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
    groupsState: GroupsState,
    firstItemFocus: FocusRequester,
    onFullscreenPreview: () -> Boolean,
    guide: ((ChannelItem) -> List<ProgrammeEntity>)? = null,
    guideWindow: GuideWindow? = null,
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
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged { groupsState.contentFocused = it.hasFocus }
            .focusRestorer(),
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        itemsIndexed(channels, key = { _, c -> c.id }) { index, channel ->
            val now = nowTitle(channel)
            CompactRow(
                onClick = { onClick(channel) },
                onLongClick = { onToggleFavorite(channel) },
                modifier = (if (index == restoreIndex) Modifier.focusRequester(restoreFocus) else Modifier)
                    .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                    // ◀ depuis une chaîne : retour dans les groupes (qui se redéploient).
                    .leftOpensGroups(groupsState)
                    // ▶ : plein écran sur la chaîne en aperçu.
                    .onPreviewKeyEvent { event ->
                        event.type == KeyEventType.KeyDown &&
                            event.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_RIGHT &&
                            onFullscreenPreview()
                    }
                    .onFocusChanged { if (it.isFocused) onFocused(channel) },
                height = if (guide != null) GUIDE_ROW_HEIGHT else 32.dp,
            ) {
                if (guide != null && guideWindow != null) {
                    GuideChannelRow(channel, guide(channel), guideWindow)
                    return@CompactRow
                }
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
                        color = LocalContentColor.current.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.8f),
                    )
                }
                if (channel.favorite) {
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.Filled.Star, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

private val GUIDE_ROW_HEIGHT = 40.dp
private val GUIDE_NAME_WIDTH = 200.dp

/** Ligne du mode « guide » : logo, nom (colonne réduite), frise des programmes, favori. */
@Composable
private fun RowScope.GuideChannelRow(channel: ChannelItem, programmes: List<ProgrammeEntity>, window: GuideWindow) {
    ChannelLogo(channel.logo, channel.name, size = 22.dp)
    Spacer(Modifier.width(8.dp))
    Text(
        channel.name,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.width(GUIDE_NAME_WIDTH),
    )
    Spacer(Modifier.width(12.dp))
    GuideTimeline(
        programmes = programmes,
        window = window,
        emptyText = stringResource(R.string.epg_none),
        modifier = Modifier.weight(1f).fillMaxHeight().padding(vertical = 5.dp),
    )
    Box(Modifier.width(22.dp), contentAlignment = Alignment.CenterEnd) {
        if (channel.favorite) Icon(Icons.Filled.Star, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(14.dp))
    }
}

/** Graduations au-dessus de la liste, alignées sur la frise des lignes. */
@Composable
private fun GuideHeader(window: GuideWindow, modifier: Modifier = Modifier) {
    Row(modifier.padding(horizontal = 10.dp)) {
        Spacer(Modifier.width(22.dp + 8.dp + GUIDE_NAME_WIDTH + 12.dp))
        GuideTimeHeader(window, Modifier.weight(1f).height(18.dp))
        Spacer(Modifier.width(22.dp))
    }
}

/** Durée couverte par la frise sur TV (3 h 30, dont la demi-heure précédente). */
private const val GUIDE_SPAN_MS = 7 * 30 * 60_000L
