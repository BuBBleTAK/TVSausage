package com.tvsausage.app.ui.player

import android.app.Application
import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.ParserException
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.player.TrackOption
import com.tvsausage.app.player.TvPlayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class PlaybackStatus { LOADING, PLAYING, RETRYING, FAILED }

class PlayerViewModel(
    app: Application,
    private val playlistId: Long,
    private val group: String,
    initialChannelId: Long,
) : ViewModel() {

    private val repo = app.appContainer.playlists
    val player = TvPlayer(app, app.appContainer.http)

    private val _channels = MutableStateFlow<List<ChannelItem>>(emptyList())
    val channels: StateFlow<List<ChannelItem>> = _channels.asStateFlow()

    private val _index = MutableStateFlow(-1)
    val index: StateFlow<Int> = _index.asStateFlow()

    private val _status = MutableStateFlow(PlaybackStatus.LOADING)
    val status: StateFlow<PlaybackStatus> = _status.asStateFlow()

    /** Incrémenté à chaque changement de pistes : l'écran d'options relit alors la liste. */
    private val _tracksVersion = MutableStateFlow(0)
    val tracksVersion: StateFlow<Int> = _tracksVersion.asStateFlow()

    private var playJob: Job? = null
    private var retryCount = 0
    private var forceHls = false

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_READY -> { _status.value = PlaybackStatus.PLAYING; retryCount = 0 }
                Player.STATE_BUFFERING -> if (_status.value != PlaybackStatus.RETRYING) _status.value = PlaybackStatus.LOADING
                // Un flux « en direct » qui se termine est presque toujours une coupure : on relance.
                Player.STATE_ENDED -> scheduleRetry()
                else -> Unit
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            _tracksVersion.value++
        }

        override fun onPlayerError(error: PlaybackException) = handleError(error)
    }

    init {
        player.exoPlayer.addListener(listener)
        viewModelScope.launch {
            val list = repo.channels(playlistId, group).first()
            _channels.value = list
            val start = list.indexOfFirst { it.id == initialChannelId }.coerceAtLeast(0)
            if (list.isNotEmpty()) playIndex(start, immediate = true)
        }
    }

    val currentChannel: ChannelItem? get() = _channels.value.getOrNull(_index.value)

    /** Zapping : l'affichage change tout de suite, la lecture démarre quand l'utilisateur s'arrête. */
    fun zap(delta: Int) {
        val list = _channels.value
        if (list.isEmpty()) return
        val next = Math.floorMod(_index.value + delta, list.size)
        playIndex(next, immediate = false)
    }

    fun playChannel(channelId: Long) {
        val i = _channels.value.indexOfFirst { it.id == channelId }
        if (i >= 0 && i != _index.value) playIndex(i, immediate = true)
    }

    private fun playIndex(i: Int, immediate: Boolean) {
        _index.value = i
        _status.value = PlaybackStatus.LOADING
        retryCount = 0
        forceHls = false
        playJob?.cancel()
        playJob = viewModelScope.launch {
            if (!immediate) {
                player.stop()
                delay(ZAP_DEBOUNCE_MS)
            }
            startCurrent()
        }
    }

    private fun startCurrent() {
        val channel = currentChannel ?: return
        player.play(channel.streamUrl, channel.userAgent, channel.referrer, forceHls)
    }

    @OptIn(UnstableApi::class)
    private fun handleError(error: PlaybackException) {
        when {
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> player.retry()
            // URL sans extension qui renvoie en fait du HLS : on réessaie en forçant HLS.
            !forceHls && (error.cause is UnrecognizedInputFormatException ||
                error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                (error.cause is ParserException && error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)) -> {
                forceHls = true
                startCurrent()
            }
            else -> scheduleRetry()
        }
    }

    private fun scheduleRetry() {
        if (retryCount >= MAX_RETRIES) {
            _status.value = PlaybackStatus.FAILED
            return
        }
        retryCount++
        _status.value = PlaybackStatus.RETRYING
        playJob?.cancel()
        playJob = viewModelScope.launch {
            delay(RETRY_DELAY_MS * retryCount)
            startCurrent()
        }
    }

    fun tracks(type: Int): List<TrackOption> = player.tracks(type)

    fun selectTrack(type: Int, option: TrackOption?) = player.selectTrack(type, option)

    fun isTextDisabled(): Boolean =
        player.exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

    fun toggleFavorite(channel: ChannelItem) {
        viewModelScope.launch {
            repo.toggleFavorite(playlistId, channel)
            _channels.value = _channels.value.map {
                if (it.id == channel.id) it.copy(favorite = !it.favorite) else it
            }
        }
    }

    override fun onCleared() {
        player.exoPlayer.removeListener(listener)
        player.release()
    }

    companion object {
        private const val ZAP_DEBOUNCE_MS = 350L
        private const val RETRY_DELAY_MS = 1_500L
        private const val MAX_RETRIES = 4
    }
}
