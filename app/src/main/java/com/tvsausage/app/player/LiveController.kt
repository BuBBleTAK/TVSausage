package com.tvsausage.app.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import com.tvsausage.app.data.db.ChannelItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class PlaybackStatus { IDLE, LOADING, PLAYING, RETRYING, FAILED }

/**
 * Pilote le lecteur TV partagé : l'aperçu de la liste et le plein écran passent
 * par lui, ce qui permet d'ouvrir le plein écran sans relancer le flux. Il gère
 * les relances (coupure, retard sur le direct) et le repli HLS.
 */
@OptIn(UnstableApi::class)
class LiveController(val player: TvPlayer) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _channel = MutableStateFlow<ChannelItem?>(null)
    val channel: StateFlow<ChannelItem?> = _channel.asStateFlow()

    private val _status = MutableStateFlow(PlaybackStatus.IDLE)
    val status: StateFlow<PlaybackStatus> = _status.asStateFlow()

    /** Incrémenté à chaque changement de pistes : l'écran d'options relit alors la liste. */
    private val _tracksVersion = MutableStateFlow(0)
    val tracksVersion: StateFlow<Int> = _tracksVersion.asStateFlow()

    private var playJob: Job? = null
    private var watchdogJob: Job? = null
    private var stallRestarts = 0

    /**
     * Surveillance de l'image (activée par le lecteur plein écran du téléphone) : si la vidéo
     * reste figée alors que la lecture avance, on rebascule sur le décodeur logiciel et on relance.
     */
    var stallWatchdog: Boolean = false
        set(value) {
            field = value
            watchdogJob?.cancel()
            if (value) watchdogJob = scope.launch { watchStalls() }
        }

    private suspend fun watchStalls() {
        player.resetVideoWatch()
        while (true) {
            delay(1_000)
            val exo = player.exoPlayer
            val watching = _status.value == PlaybackStatus.PLAYING && exo.isPlaying && exo.videoFormat != null
            if (!watching) { player.resetVideoWatch(); continue }
            if (player.msSinceLastVideoFrame() < STALL_MS) continue
            player.resetVideoWatch()
            if (stallRestarts >= MAX_STALL_RESTARTS) continue
            stallRestarts++
            // Premier gel : décodeur logiciel pour la suite de la session ; ensuite, simple relance.
            player.preferSoftwareVideo = true
            restartStream()
        }
    }

    private fun restartStream() {
        if (_channel.value == null) return
        playJob?.cancel()
        player.stop()
        _status.value = PlaybackStatus.LOADING
        start()
    }
    private var retryCount = 0
    private var forceHls = false

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            when (state) {
                Player.STATE_READY -> { _status.value = PlaybackStatus.PLAYING; retryCount = 0 }
                Player.STATE_BUFFERING -> if (_status.value != PlaybackStatus.RETRYING) _status.value = PlaybackStatus.LOADING
                // Un flux « en direct » qui se termine est presque toujours une coupure : on relance.
                Player.STATE_ENDED -> if (_channel.value != null) scheduleRetry()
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
    }

    /**
     * Lance [channel]. Si c'est déjà la chaîne en cours, rien n'est relancé. Avec
     * [delayMs], l'affichage change tout de suite mais la lecture attend (zapping).
     */
    fun play(channel: ChannelItem, delayMs: Long = 0) {
        val alreadyPlaying = player.currentUrl == channel.streamUrl && _status.value != PlaybackStatus.FAILED
        _channel.value = channel
        if (alreadyPlaying) {
            playJob?.cancel()
            if (!player.exoPlayer.isPlaying) player.exoPlayer.play()
            return
        }
        _status.value = PlaybackStatus.LOADING
        retryCount = 0
        stallRestarts = 0
        forceHls = false
        playJob?.cancel()
        playJob = scope.launch {
            if (delayMs > 0) {
                player.stop()
                delay(delayMs)
            }
            start()
        }
    }

    fun stop() {
        playJob?.cancel()
        _channel.value = null
        _status.value = PlaybackStatus.IDLE
        player.stop()
    }

    fun pause() = player.exoPlayer.pause()

    /** Au retour dans l'app : on se recale sur le direct. */
    fun resume() {
        if (_channel.value == null) return
        player.retry()
        player.exoPlayer.play()
    }

    /** Met à jour la chaîne affichée sans relancer (ex. favori ajouté). */
    fun updateChannel(channel: ChannelItem) {
        if (_channel.value?.id == channel.id) _channel.value = channel
    }

    private fun start() {
        val channel = _channel.value ?: return
        player.play(channel.streamUrl, channel.userAgent, channel.referrer, forceHls)
    }

    private fun handleError(error: PlaybackException) {
        when {
            error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> player.retry()
            // URL sans extension qui renvoie en fait du HLS : on réessaie en forçant HLS.
            !forceHls && (
                error.cause is UnrecognizedInputFormatException ||
                    error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED ||
                    (error.cause is ParserException && error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)
                ) -> {
                forceHls = true
                start()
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
        playJob = scope.launch {
            delay(RETRY_DELAY_MS * retryCount)
            start()
        }
    }

    fun tracks(type: Int): List<TrackOption> = player.tracks(type)

    fun selectTrack(type: Int, option: TrackOption?) = player.selectTrack(type, option)

    fun isTextDisabled(): Boolean =
        player.exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

    companion object {
        private const val RETRY_DELAY_MS = 1_500L
        private const val MAX_RETRIES = 4
        private const val STALL_MS = 3_000L
        private const val MAX_STALL_RESTARTS = 2
    }
}
