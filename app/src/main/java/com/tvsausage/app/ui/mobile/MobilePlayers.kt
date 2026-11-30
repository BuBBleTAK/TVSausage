@file:OptIn(UnstableApi::class)

package com.tvsausage.app.ui.mobile

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material.icons.filled.Close
import com.tvsausage.app.ui.components.appLifecycle
import android.app.Application
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tvsausage.app.R
import com.tvsausage.app.player.PlaybackStatus
import com.tvsausage.app.ui.components.ChannelLogo
import com.tvsausage.app.ui.components.NowNext
import com.tvsausage.app.ui.components.PauseIcon
import com.tvsausage.app.ui.components.TrackPanel
import com.tvsausage.app.ui.player.PlayerViewModel
import com.tvsausage.app.ui.theme.GlassInk
import com.tvsausage.app.ui.theme.NeonCyan
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.SunsetBrush
import com.tvsausage.app.ui.theme.SunsetPink
import com.tvsausage.app.ui.theme.TextMuted
import com.tvsausage.app.ui.vod.VodPlayerViewModel
import com.tvsausage.app.ui.vod.formatTime
import kotlinx.coroutines.delay
import kotlin.math.abs

private enum class LivePanel { CHANNELS, AUDIO, SUBTITLES }

/**
 * Lecteur TV mobile en plein écran (paysage). Un appui affiche ou masque les commandes ; un
 * glissement vertical change de chaîne ; Retour ferme d'abord le panneau ouvert, puis repasse
 * en portrait ([onExit]). L'accueil gère l'orientation, la pause en arrière-plan et l'arrêt.
 */
@Composable
fun MobileLiveFullscreen(vm: PlayerViewModel, onToggleOrientation: () -> Unit, onExit: () -> Unit) {
    val channels by vm.channels.collectAsStateWithLifecycle()
    val index by vm.index.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val programmes by vm.programmes.collectAsStateWithLifecycle()
    val exo = vm.controller.player.exoPlayer
    val isPlaying = rememberIsPlaying(exo)

    var overlay by remember { mutableStateOf(true) }
    var panel by remember { mutableStateOf<LivePanel?>(null) }
    var activity by remember { mutableIntStateOf(0) }

    // Commandes masquées après 4 s sans action (pas pendant qu'un panneau est ouvert).
    LaunchedEffect(overlay, panel, activity) {
        if (overlay && panel == null) { delay(4_000); overlay = false }
    }
    LaunchedEffect(index) { if (index >= 0) { overlay = true; activity++ } }
    BackHandler { if (panel != null) panel = null else onExit() }

    val swipeThreshold = with(LocalDensity.current) { 72.dp.toPx() }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VideoSurface(exo)
        // Calque des gestes (au-dessus de la vidéo, sous les commandes).
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { if (panel != null) panel = null else overlay = !overlay })
                }
                .pointerInput(Unit) {
                    var total = 0f
                    detectVerticalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = { if (abs(total) > swipeThreshold) vm.zap(if (total < 0) +1 else -1) },
                        onVerticalDrag = { _, dy -> total += dy },
                    )
                },
        )
        // Chargement / erreur au centre, seulement commandes masquées (sinon il passe sous le bouton lecture).
        if (!overlay || panel != null) LiveStatus(status, Modifier.align(Alignment.Center))

        val current = channels.getOrNull(index)
        AnimatedVisibility(overlay && panel == null && current != null, enter = fadeIn(), exit = fadeOut()) {
            if (current == null) return@AnimatedVisibility
            Box(Modifier.fillMaxSize()) {
                TopShade {
                    IconButton(onClick = onExit) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = Sand)
                    }
                    ChannelLogo(current.logo, current.name, size = 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(current.name, style = MaterialTheme.typography.titleLarge, color = Sand, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (current.groupTitle.isNotEmpty()) {
                            Text(current.groupTitle, style = MaterialTheme.typography.labelMedium, color = TextMuted, maxLines = 1)
                        }
                    }
                    IconButton(onClick = { vm.toggleFavorite(current); activity++ }) {
                        Icon(
                            Icons.Filled.Star,
                            contentDescription = stringResource(if (current.favorite) R.string.player_unfavorite else R.string.player_favorite),
                            tint = if (current.favorite) NeonCyan else Sand.copy(alpha = 0.5f),
                        )
                    }
                    RotateButton(onToggleOrientation)
                }
                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundIcon(Icons.Filled.KeyboardArrowLeft, stringResource(R.string.channel_previous)) { vm.zap(-1); activity++ }
                    PlayPauseButton(isPlaying) { vm.controller.player.togglePause(); activity++ }
                    RoundIcon(Icons.Filled.KeyboardArrowRight, stringResource(R.string.channel_next)) { vm.zap(+1); activity++ }
                }
                BottomShade {
                    NowNext(programmes = programmes, descriptionLines = 1, showEmpty = false, modifier = Modifier.fillMaxWidth())
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinePillButton(stringResource(R.string.player_channels), { panel = LivePanel.CHANNELS }, icon = Icons.AutoMirrored.Filled.List)
                        OutlinePillButton(stringResource(R.string.player_audio), { panel = LivePanel.AUDIO })
                        OutlinePillButton(stringResource(R.string.player_subtitles), { panel = LivePanel.SUBTITLES })
                    }
                }
            }
        }

        when (panel) {
            LivePanel.CHANNELS -> MobileChannelPanel(
                vm = vm,
                currentIndex = index,
                onSelect = { vm.playChannel(it); panel = null },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
            LivePanel.AUDIO, LivePanel.SUBTITLES -> TrackPanel(
                player = vm.controller.player,
                trackType = if (panel == LivePanel.AUDIO) C.TRACK_TYPE_AUDIO else C.TRACK_TYPE_TEXT,
                onClose = { panel = null },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
            null -> Unit
        }
    }
}

/**
 * Aperçu TV en portrait, en haut de l'onglet TV : vidéo 16:9 (un appui affiche les commandes,
 * un double appui passe en plein écran), puis la chaîne et son programme en cours.
 */
@Composable
fun MobileLivePreview(
    vm: PlayerViewModel,
    onToggleOrientation: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val channels by vm.channels.collectAsStateWithLifecycle()
    val index by vm.index.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val programmes by vm.programmes.collectAsStateWithLifecycle()
    val playing by vm.controller.channel.collectAsStateWithLifecycle()
    val exo = vm.controller.player.exoPlayer
    val isPlaying = rememberIsPlaying(exo)
    var overlay by remember { mutableStateOf(true) }
    var activity by remember { mutableIntStateOf(0) }
    LaunchedEffect(overlay, activity) { if (overlay) { delay(3_000); overlay = false } }
    LaunchedEffect(playing?.id) { overlay = true; activity++ }
    val current = playing ?: channels.getOrNull(index)

    Column(modifier) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)) {
            VideoSurface(exo)
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(onTap = { overlay = !overlay }, onDoubleTap = { onToggleOrientation() })
                    },
            )
            if (!overlay) LiveStatus(status, Modifier.align(Alignment.Center))
            androidx.compose.animation.AnimatedVisibility(visible = overlay, enter = fadeIn(), exit = fadeOut()) {
                Box(Modifier.fillMaxSize().background(NightInk.copy(alpha = 0.45f))) {
                    IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopStart)) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.player_close), tint = Sand)
                    }
                    RotateButton(onToggleOrientation, Modifier.align(Alignment.TopEnd))
                    Row(
                        Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoundIcon(Icons.Filled.KeyboardArrowLeft, stringResource(R.string.channel_previous)) { vm.zap(-1); activity++ }
                        PlayPauseButton(isPlaying) { vm.controller.player.togglePause(); activity++ }
                        RoundIcon(Icons.Filled.KeyboardArrowRight, stringResource(R.string.channel_next)) { vm.zap(+1); activity++ }
                    }
                }
            }
        }
        if (current != null) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChannelLogo(current.logo, current.name, size = 32.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    current.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = Sand,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { vm.toggleFavorite(current) }) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = stringResource(if (current.favorite) R.string.player_unfavorite else R.string.player_favorite),
                        tint = if (current.favorite) NeonCyan else Sand.copy(alpha = 0.5f),
                    )
                }
            }
            NowNext(
                programmes = programmes,
                descriptionLines = 1,
                showEmpty = false,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
        }
    }
}

/** Bouton portrait ⇄ paysage. */
@Composable
internal fun RotateButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(RotateScreenIcon, contentDescription = stringResource(R.string.player_rotate), tint = Sand)
    }
}

/** Liste des chaînes du groupe, sur le côté droit : programme en cours, appui long = favori. */
@Composable
private fun MobileChannelPanel(vm: PlayerViewModel, currentIndex: Int, onSelect: (Long) -> Unit, modifier: Modifier) {
    val channels by vm.channels.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val state = rememberLazyListState()
    LaunchedEffect(Unit) { state.scrollToItem((currentIndex - 2).coerceAtLeast(0)) }
    Column(modifier.width(360.dp).fillMaxHeight().background(GlassInk)) {
        Text(
            stringResource(R.string.player_channels).uppercase(),
            style = MaterialTheme.typography.titleMedium,
            color = SunsetPink,
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
        )
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(channels, key = { _, c -> c.id }) { i, channel ->
                MobileChannelRow(
                    channel = channel,
                    now = vm.channelKey(channel)?.let { nowPlaying[it] },
                    onClick = { onSelect(channel.id) },
                    onLongClick = { vm.toggleFavorite(channel) },
                    highlighted = i == currentIndex,
                )
            }
        }
    }
}

@Composable
private fun LiveStatus(status: PlaybackStatus, modifier: Modifier) {
    val text = when (status) {
        PlaybackStatus.LOADING -> stringResource(R.string.loading)
        PlaybackStatus.RETRYING -> stringResource(R.string.player_error)
        PlaybackStatus.FAILED -> stringResource(R.string.player_error_final)
        PlaybackStatus.PLAYING, PlaybackStatus.IDLE -> return
    }
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = Sand,
        modifier = modifier.background(GlassInk, RoundedCornerShape(12.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

// ---------------------------------------------------------------- Films et séries

/**
 * Lecteur de films et d'épisodes mobile : un appui affiche les commandes, un double appui
 * à gauche ou à droite recule ou avance de 10 s, la barre se fait glisser au doigt.
 */
@Composable
fun MobileVodPlayer(kind: String, id: Long, episodeId: Long, startMs: Long, onExit: () -> Unit) {
    // Démarre en paysage ; le bouton (ou la rotation du téléphone) permet de passer en portrait.
    val orientation = rememberPlayerOrientation(startLandscape = true)
    val landscape = isLandscape()
    PlaybackWindow(immersive = landscape)
    val app = LocalContext.current.applicationContext as Application
    val vm: VodPlayerViewModel = viewModel { VodPlayerViewModel(app, kind, id, episodeId, startMs) }
    val title by vm.title.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val isPlaying by vm.isPlaying.collectAsStateWithLifecycle()
    val hasNext by vm.hasNext.collectAsStateWithLifecycle()

    var overlay by remember { mutableStateOf(true) }
    var trackType by remember { mutableStateOf<Int?>(null) }
    var activity by remember { mutableIntStateOf(0) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableFloatStateOf(0f) }
    var seekLabel by remember { mutableStateOf<String?>(null) }
    var seekToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(overlay, trackType, activity, dragging, isPlaying) {
        // Masquage automatique pendant la lecture uniquement (en pause, les commandes restent).
        if (overlay && trackType == null && !dragging && isPlaying) { delay(4_000); overlay = false }
    }
    LaunchedEffect(overlay) {
        while (overlay) {
            position = vm.positionMs
            duration = vm.durationMs
            delay(500)
        }
    }
    LaunchedEffect(seekToken) { if (seekLabel != null) { delay(700); seekLabel = null } }
    PauseWhenStopped(onStop = { vm.pause() }, onRestart = {})
    BackHandler(enabled = trackType != null) { trackType = null }

    fun seek(deltaMs: Long) {
        vm.seekBy(deltaMs)
        seekLabel = if (deltaMs < 0) "− ${-deltaMs / 1000} s" else "+ ${deltaMs / 1000} s"
        seekToken++
        activity++
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VideoSurface(vm.player.exoPlayer)
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { if (trackType != null) trackType = null else overlay = !overlay },
                        onDoubleTap = { offset ->
                            when {
                                offset.x < size.width / 3f -> seek(-10_000)
                                offset.x > size.width * 2f / 3f -> seek(10_000)
                                else -> { vm.togglePause(); overlay = true }
                            }
                        },
                    )
                },
        )
        if (error) {
            Text(
                stringResource(R.string.player_error_final),
                style = MaterialTheme.typography.titleMedium,
                color = Sand,
                modifier = Modifier.align(Alignment.Center).background(GlassInk, RoundedCornerShape(12.dp)).padding(20.dp),
            )
        }
        seekLabel?.let {
            Text(
                it,
                style = MaterialTheme.typography.headlineSmall,
                color = Sand,
                modifier = Modifier.align(Alignment.Center).background(GlassInk, CircleShape).padding(horizontal = 24.dp, vertical = 12.dp),
            )
        }

        AnimatedVisibility(overlay && trackType == null, enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize()) {
                TopShade {
                    IconButton(onClick = onExit) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = Sand)
                    }
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        color = Sand,
                        maxLines = if (landscape) 1 else 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 4.dp),
                    )
                    RotateButton({ orientation.force(!landscape); activity++ })
                }
                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(40.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RoundText("−10") { seek(-10_000) }
                    PlayPauseButton(isPlaying) { vm.togglePause(); activity++ }
                    RoundText("+10") { seek(10_000) }
                }
                BottomShade {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val shown = if (dragging) (dragValue * duration).toLong() else position
                        Text(formatTime(shown), style = MaterialTheme.typography.labelLarge, color = Sand)
                        Slider(
                            value = if (dragging) dragValue else if (duration > 0) position.toFloat() / duration else 0f,
                            onValueChange = { dragging = true; dragValue = it },
                            onValueChangeFinished = {
                                vm.seekTo((dragValue * duration).toLong())
                                position = (dragValue * duration).toLong()
                                dragging = false
                                activity++
                            },
                            enabled = duration > 0,
                            colors = SliderDefaults.colors(
                                thumbColor = SunsetPink,
                                activeTrackColor = SunsetPink,
                                inactiveTrackColor = Sand.copy(alpha = 0.2f),
                            ),
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        )
                        Text(formatTime(duration), style = MaterialTheme.typography.labelLarge, color = TextMuted)
                    }
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinePillButton(stringResource(R.string.player_audio), { trackType = C.TRACK_TYPE_AUDIO })
                        OutlinePillButton(stringResource(R.string.player_subtitles), { trackType = C.TRACK_TYPE_TEXT })
                        if (hasNext) {
                            OutlinePillButton(stringResource(R.string.player_next_episode), { vm.next(); activity++ }, icon = Icons.Filled.PlayArrow)
                        }
                    }
                }
            }
        }

        trackType?.let { type ->
            TrackPanel(
                player = vm.player,
                trackType = type,
                onClose = { trackType = null },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

// ---------------------------------------------------------------- Éléments communs

@Composable
internal fun VideoSurface(exo: ExoPlayer) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                isFocusable = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(AndroidColor.BLACK)
                setKeepContentOnPlayerReset(false)
                player = exo
            }
        },
        onRelease = { it.player = null },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal fun rememberIsPlaying(exo: ExoPlayer): Boolean {
    var playing by remember { mutableStateOf(exo.isPlaying) }
    DisposableEffect(exo) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        exo.addListener(listener)
        onDispose { exo.removeListener(listener) }
    }
    return playing
}

/** Mise en pause quand l'app passe en arrière-plan. */
@Composable
internal fun PauseWhenStopped(onStop: () -> Unit, onRestart: () -> Unit) {
    val lifecycle = appLifecycle()
    DisposableEffect(lifecycle) {
        var stopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> { stopped = true; onStop() }
                Lifecycle.Event.ON_START -> if (stopped) { stopped = false; onRestart() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun BoxScope.TopShade(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(NightInk.copy(alpha = 0.85f), Color.Transparent)))
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun BoxScope.BottomShade(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, NightInk.copy(alpha = 0.92f))))
            .padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 16.dp),
        content = content,
    )
}

@Composable
private fun PlayPauseButton(isPlaying: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(72.dp)
            .background(SunsetBrush, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (isPlaying) PauseIcon else Icons.Filled.PlayArrow,
            contentDescription = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
            tint = NightInk,
            modifier = Modifier.size(38.dp),
        )
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp)
            .background(GlassInk, CircleShape)
            .border(1.5.dp, Sand.copy(alpha = 0.3f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = Sand, modifier = Modifier.size(32.dp))
    }
}

@Composable
private fun RoundText(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp)
            .background(GlassInk, CircleShape)
            .border(1.5.dp, Sand.copy(alpha = 0.3f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = Sand)
    }
}
