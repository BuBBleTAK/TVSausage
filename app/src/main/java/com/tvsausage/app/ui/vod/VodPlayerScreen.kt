package com.tvsausage.app.ui.vod

import android.app.Application
import android.graphics.Color as AndroidColor
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import androidx.media3.ui.PlayerView
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.player.TvPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Lecture d'un film ou d'une série. Pour une série, toute la saison suivante
 * est mise en file : l'épisode suivant démarre automatiquement.
 */
@OptIn(UnstableApi::class)
class VodPlayerViewModel(
    app: Application,
    kind: String,
    id: Long,
    episodeId: Long,
    startMs: Long,
) : ViewModel() {
    private val media = app.appContainer.media
    val player = TvPlayer(app, app.appContainer.http, live = false)

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title

    private val _error = MutableStateFlow(false)
    val error: StateFlow<Boolean> = _error

    private var titles: Map<String, String> = emptyMap()

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItem?.mediaId?.let { _title.value = titles[it].orEmpty() }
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
            if (isPlaying) _error.value = false
        }
    }

    init {
        player.exoPlayer.addListener(listener)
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

    private suspend fun saveNow() {
        val exo = player.exoPlayer
        val url = exo.currentMediaItem?.mediaId ?: return
        if (exo.duration <= 0) return
        media.saveProgress(url, exo.currentPosition, exo.duration)
    }

    fun pause() {
        player.exoPlayer.pause()
        viewModelScope.launch { saveNow() }
    }

    override fun onCleared() {
        // Dernière sauvegarde avant de libérer le lecteur (rapide : une seule écriture).
        runBlocking { saveNow() }
        player.exoPlayer.removeListener(listener)
        player.release()
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VodPlayerScreen(kind: String, id: Long, episodeId: Long, startMs: Long) {
    val app = LocalContext.current.applicationContext as Application
    val vm: VodPlayerViewModel = viewModel { VodPlayerViewModel(app, kind, id, episodeId, startMs) }
    val title by vm.title.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var controlsVisible by remember { mutableStateOf(true) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) vm.pause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = vm.player.exoPlayer
                    useController = true
                    controllerShowTimeoutMs = 3_500
                    setShowSubtitleButton(true)
                    setShowNextButton(true)
                    setShowPreviousButton(true)
                    setShutterBackgroundColor(AndroidColor.BLACK)
                    keepScreenOn = true
                    isFocusable = true
                    isFocusableInTouchMode = true
                    // Le titre s'affiche avec les contrôles.
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { visibility ->
                            controlsVisible = visibility == android.view.View.VISIBLE
                        },
                    )
                    post { requestFocus(); showController() }
                }
            },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )
        if (title.isNotEmpty() && controlsVisible) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(32.dp)
                    .background(Color(0x88000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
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
    }
}
