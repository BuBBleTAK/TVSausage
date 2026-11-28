@file:OptIn(UnstableApi::class)

package com.tvsausage.app.ui.vod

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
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
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.player.TvPlayer
import com.tvsausage.app.ui.components.ControlButton
import com.tvsausage.app.ui.components.ControlRow
import com.tvsausage.app.ui.components.PauseIcon
import com.tvsausage.app.ui.components.PlayerOptionsPanel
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

private fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

@Composable
fun VodPlayerScreen(kind: String, id: Long, episodeId: Long, startMs: Long) {
    val app = LocalContext.current.applicationContext as Application
    val vm: VodPlayerViewModel = viewModel { VodPlayerViewModel(app, kind, id, episodeId, startMs) }
    val title by vm.title.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val isPlaying by vm.isPlaying.collectAsStateWithLifecycle()
    val hasNext by vm.hasNext.collectAsStateWithLifecycle()

    var controlsVisible by remember { mutableStateOf(true) }
    var optionsVisible by remember { mutableStateOf(false) }
    var activity by remember { mutableIntStateOf(0) }
    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    val rootFocus = remember { FocusRequester() }

    fun show() { controlsVisible = true; activity++ }

    // Position rafraîchie deux fois par seconde (affichage de la barre de progression).
    LaunchedEffect(Unit) {
        while (true) {
            position = vm.positionMs
            duration = vm.durationMs
            delay(500)
        }
    }
    // Masquage automatique après 5 s sans touche, si la lecture est en cours.
    LaunchedEffect(activity, isPlaying, optionsVisible) {
        if (isPlaying && !optionsVisible) {
            delay(5_000)
            controlsVisible = false
        }
    }
    LaunchedEffect(controlsVisible, optionsVisible) {
        if (!controlsVisible && !optionsVisible) rootFocus.requestFocusSoon()
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) vm.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    BackHandler(enabled = optionsVisible || controlsVisible) {
        if (optionsVisible) optionsVisible = false else controlsVisible = false
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                activity++
                val code = event.key.nativeKeyCode
                when (code) {
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, AndroidKeyEvent.KEYCODE_MEDIA_PLAY,
                    AndroidKeyEvent.KEYCODE_MEDIA_PAUSE -> { vm.togglePause(); show(); return@onPreviewKeyEvent true }
                    AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> { vm.seekBy(-10_000); show(); return@onPreviewKeyEvent true }
                    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { vm.seekBy(30_000); show(); return@onPreviewKeyEvent true }
                }
                if (optionsVisible || controlsVisible) return@onPreviewKeyEvent false
                // Barre masquée : ◀▶ reculent / avancent directement, les autres touches l'affichent.
                when (code) {
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { vm.seekBy(-10_000); show(); true }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> { vm.seekBy(30_000); show(); true }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER, AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
                    AndroidKeyEvent.KEYCODE_DPAD_UP, AndroidKeyEvent.KEYCODE_DPAD_DOWN,
                    AndroidKeyEvent.KEYCODE_MENU, AndroidKeyEvent.KEYCODE_INFO -> { show(); true }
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
            update = { it.resizeMode = resizeMode },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        if (error) {
            Text(
                stringResource(R.string.player_error_final),
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0xAA000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            )
        }

        if (controlsVisible && !optionsVisible) {
            VodControls(
                title = title,
                position = position,
                duration = duration,
                isPlaying = isPlaying,
                hasNext = hasNext,
                onPlayPause = { vm.togglePause(); activity++ },
                onBack = { vm.seekBy(-10_000); activity++ },
                onForward = { vm.seekBy(30_000); activity++ },
                onOptions = { optionsVisible = true },
                onNext = { vm.next(); activity++ },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        if (optionsVisible) {
            PlayerOptionsPanel(
                player = vm.player,
                resizeMode = resizeMode,
                onResizeMode = { resizeMode = it },
                onClose = { optionsVisible = false; show() },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }
}

@Composable
private fun VodControls(
    title: String,
    position: Long,
    duration: Long,
    isPlaying: Boolean,
    hasNext: Boolean,
    onPlayPause: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onOptions: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier,
) {
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { playFocus.requestFocusSoon() }
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE000000))))
            .padding(horizontal = 48.dp, vertical = 28.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(formatTime(position), style = MaterialTheme.typography.labelLarge, color = Color.White)
            Spacer(Modifier.width(16.dp))
            ProgressLine(
                if (duration > 0) position.toFloat() / duration else 0f,
                Modifier.weight(1f),
            )
            Spacer(Modifier.width(16.dp))
            Text(
                if (duration > 0) formatTime(duration) else "--:--",
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFFBBBBC8),
            )
        }
        ControlRow(Modifier.padding(top = 16.dp)) {
            ControlButton(stringResource(R.string.player_seek_back), onBack)
            ControlButton(
                label = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                icon = if (isPlaying) PauseIcon else Icons.Filled.PlayArrow,
                onClick = onPlayPause,
                modifier = Modifier.focusRequester(playFocus),
            )
            ControlButton(stringResource(R.string.player_seek_forward), onForward)
            ControlButton(stringResource(R.string.player_options), onOptions, icon = Icons.Filled.Settings)
            if (hasNext) ControlButton(stringResource(R.string.player_next_episode), onNext)
        }
    }
}
