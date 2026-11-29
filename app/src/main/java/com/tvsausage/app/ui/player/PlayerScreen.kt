@file:OptIn(UnstableApi::class)

package com.tvsausage.app.ui.player

import android.app.Application
import android.graphics.Color as AndroidColor
import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
import android.view.LayoutInflater
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.media3.common.PlaybackException
import androidx.tv.material3.LocalContentColor
import com.tvsausage.app.ui.components.CompactRow
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.data.db.ProgrammeEntity
import com.tvsausage.app.player.PlaybackStatus
import com.tvsausage.app.ui.components.ChannelLogo
import com.tvsausage.app.ui.components.ControlButton
import com.tvsausage.app.ui.components.ControlRow
import com.tvsausage.app.ui.components.NowNext
import com.tvsausage.app.ui.components.PauseIcon
import com.tvsausage.app.ui.components.TrackPanel
import com.tvsausage.app.ui.components.requestFocusSoon
import com.tvsausage.app.ui.theme.Brand
import kotlinx.coroutines.delay

/** NONE : vidéo seule · CONTROLS : bandeau + boutons · CHANNELS : liste des chaînes. */
private enum class Overlay { NONE, CONTROLS, CHANNELS, TRACKS }

@Composable
fun PlayerScreen(playlistId: Long, channelId: Long, group: String, onExit: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val vm: PlayerViewModel = viewModel { PlayerViewModel(app, playlistId, group, channelId) }
    val channels by vm.channels.collectAsStateWithLifecycle()
    val index by vm.index.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val programmes by vm.programmes.collectAsStateWithLifecycle()
    val exo = vm.controller.player.exoPlayer

    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var trackType by remember { mutableIntStateOf(C.TRACK_TYPE_AUDIO) }
    var bannerVisible by remember { mutableStateOf(true) }
    // Incrémenté à chaque touche : relance le délai de masquage automatique.
    var activity by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(exo.isPlaying) }
    val rootFocus = remember { FocusRequester() }
    val context = LocalContext.current

    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) { isPlaying = playing }
        }
        exo.addListener(listener)
        onDispose { exo.removeListener(listener) }
    }

    // Bandeau d'infos au changement de chaîne, masqué après 4 s.
    LaunchedEffect(index) { if (index >= 0) { bannerVisible = true; activity++ } }
    LaunchedEffect(activity, overlay) {
        when (overlay) {
            Overlay.NONE -> { delay(4_000); bannerVisible = false }
            Overlay.CONTROLS -> { delay(7_000); overlay = Overlay.NONE; bannerVisible = false }
            else -> Unit
        }
    }
    // Sans panneau ouvert, le focus revient sur l'écran (qui reçoit alors les flèches et OK).
    LaunchedEffect(overlay) { if (overlay == Overlay.NONE) rootFocus.requestFocusSoon() }
    // L'incrustation ne tourne que tant que la liste des chaînes est affichée.
    LaunchedEffect(overlay) { if (overlay != Overlay.CHANNELS) vm.stopPip() }

    // Retour à l'accueil Android : on coupe le son ; au retour, on recale sur le direct.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var stopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> { stopped = true; vm.controller.pause(); vm.stopPip(); overlay = Overlay.NONE }
                Lifecycle.Event.ON_START -> if (stopped) { stopped = false; vm.controller.resume() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Un seul appui sur Retour : ferme ce qui est ouvert, sinon quitte le lecteur.
    fun onBack() {
        when {
            overlay != Overlay.NONE -> { overlay = Overlay.NONE; bannerVisible = false }
            bannerVisible -> bannerVisible = false
            else -> onExit()
        }
    }
    // Filet de sécurité si Retour arrive par un autre chemin (geste, etc.).
    BackHandler { onBack() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // onPreviewKeyEvent : vu avant les enfants, donc fiable même si le focus est ailleurs dans l'écran.
            .onPreviewKeyEvent { event ->
                // Retour capté ici, avant le système de focus de Compose : sinon le premier appui
                // ne sert qu'à « sortir » la sélection d'un groupe de boutons et il en faut deux.
                if (event.key.nativeKeyCode == AndroidKeyEvent.KEYCODE_BACK) {
                    if (event.type == KeyEventType.KeyUp) onBack()
                    return@onPreviewKeyEvent true
                }
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                activity++
                val code = event.key.nativeKeyCode
                when (code) {
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AndroidKeyEvent.KEYCODE_MEDIA_PLAY,
                    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> { vm.controller.player.togglePause(); return@onPreviewKeyEvent true }
                    AndroidKeyEvent.KEYCODE_CHANNEL_UP -> { vm.zap(+1); return@onPreviewKeyEvent true }
                    AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> { vm.zap(-1); return@onPreviewKeyEvent true }
                }
                when (overlay) {
                    Overlay.NONE -> when (code) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> { vm.zap(-1); true }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { vm.zap(+1); true }
                        AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { overlay = Overlay.CHANNELS; true }
                        AndroidKeyEvent.KEYCODE_DPAD_RIGHT, AndroidKeyEvent.KEYCODE_MENU,
                        AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER,
                        AndroidKeyEvent.KEYCODE_NUMPAD_ENTER, AndroidKeyEvent.KEYCODE_INFO -> {
                            overlay = Overlay.CONTROLS; bannerVisible = true; true
                        }
                        else -> false
                    }
                    // Dans la barre de commandes, ▲▼ continuent de zapper ; ◀▶ et OK pilotent les boutons.
                    Overlay.CONTROLS -> when (code) {
                        AndroidKeyEvent.KEYCODE_DPAD_UP -> { vm.zap(-1); true }
                        AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { vm.zap(+1); true }
                        else -> false
                    }
                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    // La vue vidéo ne doit jamais prendre le focus de la télécommande.
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    setShutterBackgroundColor(AndroidColor.BLACK)
                    setKeepContentOnPlayerReset(false)
                    player = exo
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        StatusIndicator(status, Modifier.align(Alignment.Center))

        val current = channels.getOrNull(index)
        if (current != null && (overlay == Overlay.CONTROLS || (overlay == Overlay.NONE && bannerVisible))) {
            InfoBanner(
                channel = current,
                position = index,
                programmes = programmes,
                modifier = Modifier.align(Alignment.BottomCenter),
                controls = if (overlay == Overlay.CONTROLS) {
                    {
                        LiveControls(
                            isPlaying = isPlaying,
                            favorite = current.favorite,
                            onPlayPause = { vm.controller.player.togglePause() },
                            onChannels = { overlay = Overlay.CHANNELS },
                            onAudio = { trackType = C.TRACK_TYPE_AUDIO; overlay = Overlay.TRACKS },
                            onSubtitles = { trackType = C.TRACK_TYPE_TEXT; overlay = Overlay.TRACKS },
                            onFavorite = { vm.toggleFavorite(current) },
                        )
                    }
                } else null,
            )
        }

        when (overlay) {
            Overlay.CHANNELS -> ChannelOverlay(
                vm = vm,
                channels = channels,
                currentIndex = index,
                onSelect = { vm.playChannel(it.id); overlay = Overlay.NONE; bannerVisible = true },
                onClose = { overlay = Overlay.NONE },
            )
            Overlay.TRACKS -> TrackPanel(
                player = vm.controller.player,
                trackType = trackType,
                // Un seul Retour : on revient directement à la vidéo.
                onClose = { overlay = Overlay.NONE; bannerVisible = false },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
            else -> Unit
        }
    }
}

@Composable
private fun LiveControls(
    isPlaying: Boolean,
    favorite: Boolean,
    onPlayPause: () -> Unit,
    onChannels: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onFavorite: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSoon() }
    ControlRow(Modifier.padding(top = 16.dp)) {
        ControlButton(
            label = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
            icon = if (isPlaying) PauseIcon else Icons.Filled.PlayArrow,
            onClick = onPlayPause,
            modifier = Modifier.focusRequester(first),
        )
        ControlButton(stringResource(R.string.player_channels), onChannels, icon = Icons.AutoMirrored.Filled.List)
        ControlButton(stringResource(R.string.player_audio), onAudio)
        ControlButton(stringResource(R.string.player_subtitles), onSubtitles)
        ControlButton(
            stringResource(if (favorite) R.string.player_unfavorite else R.string.player_favorite),
            onFavorite,
            icon = Icons.Filled.Star,
        )
    }
}

@Composable
private fun StatusIndicator(status: PlaybackStatus, modifier: Modifier) {
    val text = when (status) {
        PlaybackStatus.LOADING -> stringResource(R.string.loading)
        PlaybackStatus.RETRYING -> stringResource(R.string.player_error)
        PlaybackStatus.FAILED -> stringResource(R.string.player_error_final)
        PlaybackStatus.PLAYING, PlaybackStatus.IDLE -> return
    }
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = Color.White,
        modifier = modifier
            .background(Color(0xAA000000), RoundedCornerShape(8.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

@Composable
private fun InfoBanner(
    channel: ChannelItem,
    position: Int,
    programmes: List<ProgrammeEntity>,
    modifier: Modifier,
    controls: (@Composable () -> Unit)?,
) {
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE000000))))
            .padding(horizontal = 48.dp, vertical = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel.logo, channel.name, size = 56.dp)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        channel.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (channel.favorite) {
                        Spacer(Modifier.width(10.dp))
                        Icon(Icons.Filled.Star, contentDescription = null, tint = Brand, modifier = Modifier.size(20.dp))
                    }
                    if (channel.groupTitle.isNotEmpty()) {
                        Spacer(Modifier.width(16.dp))
                        Text(channel.groupTitle, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFBBBBC8))
                    }
                }
                NowNext(
                    programmes = programmes,
                    descriptionLines = 2,
                    showEmpty = false,
                    modifier = Modifier.padding(top = 6.dp).fillMaxWidth(0.75f),
                )
                if (controls != null) {
                    controls()
                } else {
                    Text(
                        stringResource(R.string.player_hint),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF8A8A99),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

/**
 * Liste des chaînes pendant la lecture : à droite, la liste compacte et transparente
 * avec le programme en cours ; à gauche, le résumé du programme de la chaîne
 * sélectionnée et son incrustation vidéo muette (le son reste celui de la chaîne en fond).
 */
@Composable
private fun ChannelOverlay(
    vm: PlayerViewModel,
    channels: List<ChannelItem>,
    currentIndex: Int,
    onSelect: (ChannelItem) -> Unit,
    onClose: () -> Unit,
) {
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val focused by vm.listFocused.collectAsStateWithLifecycle()
    val programmes by vm.listFocusedProgrammes.collectAsStateWithLifecycle()
    val pipState by vm.pipState.collectAsStateWithLifecycle()
    val currentId = channels.getOrNull(currentIndex)?.id

    Box(Modifier.fillMaxSize()) {
        focused?.let { channel ->
            ChannelPreviewPanel(
                vm = vm,
                channel = channel,
                isCurrent = channel.id == currentId,
                pipState = pipState,
                programmes = programmes,
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }
        ChannelListPanel(
            channels = channels,
            currentIndex = currentIndex,
            nowTitle = { c -> vm.channelKey(c)?.let { nowPlaying[it]?.title } },
            onFocused = vm::onListFocused,
            onSelect = onSelect,
            onToggleFavorite = vm::toggleFavorite,
            onClose = onClose,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

private val PanelBackground = Color(0x8C0B0B10)

@Composable
private fun ChannelListPanel(
    channels: List<ChannelItem>,
    currentIndex: Int,
    nowTitle: (ChannelItem) -> String?,
    onFocused: (ChannelItem) -> Unit,
    onSelect: (ChannelItem) -> Unit,
    onToggleFavorite: (ChannelItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        listState.scrollToItem((currentIndex - 5).coerceAtLeast(0))
        focus.requestFocusSoon()
    }
    Column(
        modifier
            // ▶ referme la liste (elle « repart » vers la droite).
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key.nativeKeyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT) {
                    onClose(); true
                } else false
            }
            .width(340.dp)
            .fillMaxHeight()
            .background(PanelBackground)
            .padding(horizontal = 10.dp, vertical = 18.dp),
    ) {
        Text(
            stringResource(R.string.player_channels),
            style = MaterialTheme.typography.titleSmall,
            color = Brand,
            modifier = Modifier.padding(start = 8.dp, bottom = 8.dp),
        )
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(1.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            itemsIndexed(channels, key = { _, c -> c.id }) { i, channel ->
                val title = nowTitle(channel)
                CompactRow(
                    onClick = { onSelect(channel) },
                    onLongClick = { onToggleFavorite(channel) },
                    selected = i == currentIndex,
                    height = 42.dp,
                    modifier = (if (i == currentIndex) Modifier.focusRequester(focus) else Modifier)
                        .onFocusChanged { if (it.isFocused) onFocused(channel) },
                ) {
                    ChannelLogo(channel.logo, channel.name, size = 26.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            channel.name,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (title != null) {
                            Text(
                                title,
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalContentColor.current.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (channel.favorite) {
                        Icon(Icons.Filled.Star, null, tint = Brand, modifier = Modifier.padding(start = 6.dp).size(14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelPreviewPanel(
    vm: PlayerViewModel,
    channel: ChannelItem,
    isCurrent: Boolean,
    pipState: PipState,
    programmes: List<ProgrammeEntity>,
    modifier: Modifier,
) {
    Column(
        modifier
            .width(400.dp)
            .fillMaxHeight()
            .background(PanelBackground)
            .padding(horizontal = 20.dp, vertical = 24.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center,
        ) {
            if (isCurrent) {
                ChannelLogo(channel.logo, channel.name, size = 56.dp)
                Text(
                    stringResource(R.string.pip_current_channel),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFBBBBC8),
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                )
            } else {
                PipVideo(vm, Modifier.fillMaxSize())
                if (pipState != PipState.READY) {
                    Text(
                        stringResource(if (pipState == PipState.FAILED) R.string.player_error_final else R.string.loading),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFBBBBC8),
                    )
                }
            }
        }
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel.logo, channel.name, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                channel.name,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        NowNext(
            programmes = programmes,
            descriptionLines = 7,
            modifier = Modifier.padding(top = 10.dp).fillMaxWidth(),
        )
    }
}

/** Désactivable pour les captures d'écran de test (Robolectric ne sait pas dessiner une TextureView). */
internal var pipVideoEnabled = true

/** Vidéo d'incrustation : TextureView, pour s'afficher au-dessus de la vidéo plein écran. */
@Composable
private fun PipVideo(vm: PlayerViewModel, modifier: Modifier) {
    if (!pipVideoEnabled) return
    val pipExo = vm.pip.exoPlayer
    DisposableEffect(pipExo) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() = vm.onPipState(PipState.READY)
            override fun onPlayerError(error: PlaybackException) = vm.onPipState(PipState.FAILED)
        }
        pipExo.addListener(listener)
        onDispose { pipExo.removeListener(listener) }
    }
    AndroidView(
        factory = { ctx ->
            (LayoutInflater.from(ctx).inflate(R.layout.pip_player_view, null) as PlayerView).apply {
                isFocusable = false
                isFocusableInTouchMode = false
                setKeepContentOnPlayerReset(false)
                player = pipExo
            }
        },
        onRelease = { it.player = null },
        modifier = modifier,
    )
}
