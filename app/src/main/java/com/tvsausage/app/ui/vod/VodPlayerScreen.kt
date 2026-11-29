@file:OptIn(UnstableApi::class)

package com.tvsausage.app.ui.vod

import com.tvsausage.app.ui.components.appLifecycle
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.TextMuted
import com.tvsausage.app.ui.theme.GlassInk
import com.tvsausage.app.ui.theme.GlassInkLight
import com.tvsausage.app.ui.theme.NightInk
import android.app.Application
import android.graphics.Color as AndroidColor
import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.player.TvPlayer
import com.tvsausage.app.ui.components.ControlButton
import com.tvsausage.app.ui.components.ControlRow
import com.tvsausage.app.ui.components.PauseIcon
import com.tvsausage.app.ui.components.SeekBar
import com.tvsausage.app.ui.components.TrackPanel
import com.tvsausage.app.ui.components.ProgressLine
import com.tvsausage.app.ui.components.requestFocusSoon
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Lecture d'un film ou d'une série. Pour une série, toute la liste des épisodes
 * est mise en file : l'épisode suivant démarre automatiquement.
 */
class VodPlayerViewModel(
    app: Application,
    kind: String,
    id: Long,
    episodeId: Long,
    startMs: Long,
) : ViewModel() {
    private val media = app.appContainer.media
    val player = TvPlayer(app, app.appContainer.http, live = false)
    private val exo get() = player.exoPlayer

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title

    private val _error = MutableStateFlow(false)
    val error: StateFlow<Boolean> = _error

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _hasNext = MutableStateFlow(false)
    val hasNext: StateFlow<Boolean> = _hasNext

    private var titles: Map<String, String> = emptyMap()

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItem?.mediaId?.let { _title.value = titles[it].orEmpty() }
            _hasNext.value = exo.hasNextMediaItem()
        }

        override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
            // Épisode terminé et suivant lancé automatiquement : le précédent est marqué « vu ».
            if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                val url = old.mediaItem?.mediaId ?: return
                val end = old.positionMs.coerceAtLeast(1)
                viewModelScope.launch { media.saveProgress(url, end, end) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _error.value = true
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (isPlaying) _error.value = false
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            _hasNext.value = exo.hasNextMediaItem()
        }
    }

    init {
        exo.addListener(listener)
        viewModelScope.launch {
            if (kind == MediaKind.VOD) {
                val movie = media.movie(id).filterNotNull().first()
                titles = mapOf(movie.streamUrl to movie.name)
                _title.value = movie.name
                player.playList(listOf(movie.streamUrl), 0, startMs)
            } else {
                val series = media.series(id).filterNotNull().first()
                val episodes = media.episodeList(id)
                val start = episodes.indexOfFirst { it.id == episodeId }.coerceAtLeast(0)
                titles = episodes.associate {
                    it.streamUrl to "${series.name} · S${it.season}E${it.episode} · ${it.title}"
                }
                _title.value = titles[episodes.getOrNull(start)?.streamUrl].orEmpty()
                player.playList(episodes.map { it.streamUrl }, start, startMs)
            }
        }
        // Sauvegarde régulière de la position, pour reprendre même après une coupure.
        viewModelScope.launch {
            while (isActive) {
                delay(10_000)
                saveNow()
            }
        }
    }

    val positionMs: Long get() = exo.currentPosition.coerceAtLeast(0)
    val durationMs: Long get() = exo.duration.takeIf { it > 0 } ?: 0

    fun togglePause() = player.togglePause()

    fun seekBy(deltaMs: Long) {
        val target = (exo.currentPosition + deltaMs).coerceAtLeast(0)
        val max = durationMs.takeIf { it > 0 }?.minus(1_000) ?: target
        exo.seekTo(target.coerceAtMost(max))
    }

    /** Position absolue (barre de progression tactile de la version mobile). */
    fun seekTo(positionMs: Long) {
        val max = durationMs.takeIf { it > 0 }?.minus(1_000) ?: positionMs
        exo.seekTo(positionMs.coerceIn(0, max.coerceAtLeast(0)))
    }

    fun next() {
        viewModelScope.launch { saveNow() }
        if (exo.hasNextMediaItem()) exo.seekToNextMediaItem()
    }

    private suspend fun saveNow() {
        val url = exo.currentMediaItem?.mediaId ?: return
        if (exo.duration <= 0) return
        media.saveProgress(url, exo.currentPosition, exo.duration)
    }

    fun pause() {
        exo.pause()
        viewModelScope.launch { saveNow() }
    }

    override fun onCleared() {
        // Dernière sauvegarde avant de libérer le lecteur (rapide : une seule écriture).
        runBlocking { saveNow() }
        exo.removeListener(listener)
        player.release()
    }
}

internal fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
fun VodPlayerScreen(kind: String, id: Long, episodeId: Long, startMs: Long, onExit: () -> Unit = {}) {
    val app = LocalContext.current.applicationContext as Application
    val context = LocalContext.current
    val vm: VodPlayerViewModel = viewModel { VodPlayerViewModel(app, kind, id, episodeId, startMs) }
    val title by vm.title.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val isPlaying by vm.isPlaying.collectAsStateWithLifecycle()
    val hasNext by vm.hasNext.collectAsStateWithLifecycle()

    var controlsVisible by remember { mutableStateOf(false) }
    // Panneau audio / sous-titres ouvert (type de piste), ou null.
    var trackPanel by remember { mutableStateOf<Int?>(null) }
    // ▼ ouvre la barre avec la sélection sur Pause ; ▲ sur la barre de progression.
    var focusPlayButton by remember { mutableStateOf(false) }
    var activity by remember { mutableIntStateOf(0) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    // Bulle « −10 s / +10 s » affichée brièvement après un saut, sans ouvrir la barre.
    var seekLabel by remember { mutableStateOf<String?>(null) }
    var seekToken by remember { mutableIntStateOf(0) }
    val rootFocus = remember { FocusRequester() }

    fun seek(delta: Long) {
        vm.seekBy(delta)
        position = vm.positionMs
        seekLabel = if (delta < 0) "− ${-delta / 1000} s" else "+ ${delta / 1000} s"
        seekToken++
    }

    // Position rafraîchie deux fois par seconde (barre et bulle de progression).
    LaunchedEffect(Unit) {
        while (true) {
            position = vm.positionMs
            duration = vm.durationMs
            delay(500)
        }
    }
    LaunchedEffect(seekToken) {
        if (seekLabel != null) { delay(1_500); seekLabel = null }
    }
    // Masquage automatique après 5 s sans touche, si la lecture est en cours.
    LaunchedEffect(activity, isPlaying, controlsVisible, trackPanel) {
        if (controlsVisible && isPlaying && trackPanel == null) {
            delay(5_000)
            controlsVisible = false
        }
    }
    LaunchedEffect(controlsVisible, trackPanel) {
        if (!controlsVisible && trackPanel == null) rootFocus.requestFocusSoon()
    }

    val lifecycle = appLifecycle()
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) vm.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    // Un seul appui sur Retour : ferme le panneau ou la barre, sinon quitte le lecteur.
    fun onBack() {
        when {
            trackPanel != null -> { trackPanel = null; controlsVisible = false }
            controlsVisible -> controlsVisible = false
            else -> onExit()
        }
    }
    // Filet de sécurité si Retour arrive par un autre chemin (geste, etc.).
    BackHandler { onBack() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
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
                    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> { vm.togglePause(); return@onPreviewKeyEvent true }
                    AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> { seek(-10_000); return@onPreviewKeyEvent true }
                    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seek(10_000); return@onPreviewKeyEvent true }
                }
                // Barre ouverte : les touches pilotent la barre de progression et les boutons.
                if (controlsVisible || trackPanel != null) return@onPreviewKeyEvent false
                when (code) {
                    // ◀▶ : recul / avance de 10 s, sans ouvrir la barre.
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { seek(-10_000); true }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> { seek(10_000); true }
                    // OK : pause / lecture.
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER -> { vm.togglePause(); true }
                    // ▲ : ouvre la barre de lecture.
                    AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_MENU,
                    AndroidKeyEvent.KEYCODE_INFO -> { focusPlayButton = false; controlsVisible = true; true }
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { focusPlayButton = true; controlsVisible = true; true }
                    else -> false
                }
            }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = vm.player.exoPlayer
                    useController = false
                    keepScreenOn = true
                    // La vue vidéo ne doit jamais prendre le focus de la télécommande.
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    setShutterBackgroundColor(AndroidColor.BLACK)
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        if (error) {
            Badge(stringResource(R.string.player_error_final), Modifier.align(Alignment.Center))
        } else if (!isPlaying && !controlsVisible && duration > 0) {
            // En pause, barre fermée : icône au centre pour qu'on sache où on en est.
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(88.dp)
                    .background(GlassInk, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(PauseIcon, contentDescription = null, tint = Sand, modifier = Modifier.size(44.dp))
            }
        }

        seekLabel?.let { label ->
            if (!controlsVisible) {
                SeekBubble(
                    label = label,
                    position = position,
                    duration = duration,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 40.dp),
                )
            }
        }

        if (controlsVisible && trackPanel == null) {
            VodControls(
                title = title,
                position = position,
                duration = duration,
                isPlaying = isPlaying,
                hasNext = hasNext,
                onSeekBy = { delta -> vm.seekBy(delta); position = vm.positionMs; activity++ },
                onPlayPause = { vm.togglePause(); activity++ },
                onAudio = { trackPanel = C.TRACK_TYPE_AUDIO },
                onSubtitles = { trackPanel = C.TRACK_TYPE_TEXT },
                onNext = { vm.next(); activity++ },
                focusPlayButton = focusPlayButton,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        trackPanel?.let { type ->
            TrackPanel(
                player = vm.player,
                trackType = type,
                // Un seul Retour : on revient directement à la vidéo.
                onClose = { trackPanel = null; controlsVisible = false },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = Sand,
        modifier = modifier
            .background(GlassInk, RoundedCornerShape(8.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

@Composable
private fun SeekBubble(label: String, position: Long, duration: Long, modifier: Modifier) {
    Column(
        modifier
            .width(320.dp)
            .background(GlassInk, RoundedCornerShape(10.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, color = Sand)
        Text(
            "${formatTime(position)} / ${if (duration > 0) formatTime(duration) else "--:--"}",
            style = MaterialTheme.typography.labelMedium,
            color = TextMuted,
            modifier = Modifier.padding(top = 2.dp),
        )
        ProgressLine(
            if (duration > 0) position.toFloat() / duration else 0f,
            Modifier.fillMaxWidth().padding(top = 8.dp),
        )
    }
}

@Composable
private fun VodControls(
    title: String,
    position: Long,
    duration: Long,
    isPlaying: Boolean,
    hasNext: Boolean,
    onSeekBy: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
    onNext: () -> Unit,
    focusPlayButton: Boolean,
    modifier: Modifier,
) {
    val seekFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { (if (focusPlayButton) playFocus else seekFocus).requestFocusSoon() }
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, NightInk.copy(alpha = 0.93f))))
            .padding(horizontal = 48.dp, vertical = 28.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = Sand,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Barre de progression : ◀▶ pour se déplacer quand elle est sélectionnée.
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime(position), style = MaterialTheme.typography.labelLarge, color = Sand)
            Spacer(Modifier.width(16.dp))
            SeekBar(
                positionMs = position,
                durationMs = duration,
                onSeekBy = onSeekBy,
                focusRequester = seekFocus,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                if (duration > 0) formatTime(duration) else "--:--",
                style = MaterialTheme.typography.labelLarge,
                color = TextMuted,
            )
        }
        ControlRow(Modifier.padding(top = 16.dp)) {
            ControlButton(
                label = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                icon = if (isPlaying) PauseIcon else Icons.Filled.PlayArrow,
                onClick = onPlayPause,
                modifier = Modifier.focusRequester(playFocus),
            )
            ControlButton(stringResource(R.string.player_audio), onAudio)
            ControlButton(stringResource(R.string.player_subtitles), onSubtitles)
            if (hasNext) ControlButton(stringResource(R.string.player_next_episode), onNext)
        }
        Text(
            stringResource(R.string.vod_hint),
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}
