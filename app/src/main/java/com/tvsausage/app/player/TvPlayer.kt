package com.tvsausage.app.player

import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import android.os.SystemClock
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.ui.DefaultTrackNameProvider
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.tvsausage.app.BuildConfig
import okhttp3.OkHttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class TrackOption(
    val label: String?,
    val language: String?,
    val selected: Boolean,
    val group: Tracks.Group?,
    val trackIndex: Int,
    /** Nom lisible : « Français · Stéréo », « Anglais · 5.1 », « Français (SDH) »… */
    val displayName: String = listOfNotNull(label, language).distinct().joinToString(" · "),
)

/**
 * Lecteur ExoPlayer réglé pour la TV en direct : démarrage rapide (1 s de tampon
 * suffit pour lancer la lecture) et repli automatique sur un décodeur logiciel.
 */
@OptIn(UnstableApi::class)
class TvPlayer(context: Context, private val http: OkHttpClient, live: Boolean = true) {

    private val trackNames = DefaultTrackNameProvider(context.resources)

    /**
     * Décodeur vidéo logiciel en priorité. Certains décodeurs matériels (puces Tensor des
     * Pixel notamment) figent l'image des flux TV entrelacés (1080i) alors que le son continue :
     * le décodeur logiciel du système les lit correctement. Pris en compte au prochain démarrage
     * de flux (le choix du décodeur se fait à la préparation).
     */
    @Volatile
    var preferSoftwareVideo = false

    private val codecSelector = MediaCodecSelector { mimeType, secure, tunneling ->
        val infos = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
        if (preferSoftwareVideo && MimeTypes.isVideo(mimeType)) infos.sortedByDescending { it.softwareOnly } else infos
    }

    /** Heure (horloge système) de la dernière image vidéo affichée : sert à détecter une image figée. */
    @Volatile
    private var lastVideoFrameAt = 0L

    fun resetVideoWatch() { lastVideoFrameAt = SystemClock.elapsedRealtime() }

    fun msSinceLastVideoFrame(): Long = SystemClock.elapsedRealtime() - lastVideoFrameAt

    /** URL en cours, pour ne pas relancer un flux déjà lu (aperçu → plein écran). */
    var currentUrl: String? = null
        private set

    private val trackSelector = DefaultTrackSelector(context).apply {
        parameters = buildUponParameters()
            .setPreferredAudioLanguage(Locale.getDefault().language)
            .build()
    }

    private val extractors = DefaultExtractorsFactory()
        .setTsExtractorFlags(
            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
        )

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(
        context,
        DefaultRenderersFactory(context).setEnableDecoderFallback(true).setMediaCodecSelector(codecSelector),
    )
        .setTrackSelector(trackSelector)
        .setLoadControl(
            if (live) {
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(
                        /* minBufferMs = */ 15_000,
                        /* maxBufferMs = */ 50_000,
                        /* bufferForPlaybackMs = */ 1_000,
                        /* bufferForPlaybackAfterRebufferMs = */ 2_500,
                    )
                    .setPrioritizeTimeOverSizeThresholds(true)
                    .build()
            } else {
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(30_000, 120_000, 1_500, 3_000)
                    .build()
            },
        )
        .build()
        .apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            playWhenReady = true
        }

    private fun sourceFactory(userAgent: String?, referrer: String?): DefaultMediaSourceFactory {
        val dataSource = OkHttpDataSource.Factory(http)
            .setUserAgent(userAgent ?: DEFAULT_USER_AGENT)
            .setDefaultRequestProperties(if (referrer != null) mapOf("Referer" to referrer) else emptyMap())
        return DefaultMediaSourceFactory(dataSource, extractors)
    }

    private fun item(url: String, forceHls: Boolean, id: String? = null): MediaItem = MediaItem.Builder()
        .setUri(url)
        .apply { if (id != null) setMediaId(id) }
        .apply { if (forceHls || looksLikeHls(url)) setMimeType(MimeTypes.APPLICATION_M3U8) }
        .build()

    /** Incrémenté à chaque changement de pistes : les panneaux d'options relisent alors la liste. */
    private val _tracksVersion = MutableStateFlow(0)
    val tracksVersion: StateFlow<Int> = _tracksVersion.asStateFlow()

    init {
        // Appelé (sur le fil de lecture) pour chaque image sur le point d'être affichée.
        exoPlayer.setVideoFrameMetadataListener { _, _, _, _ -> lastVideoFrameAt = SystemClock.elapsedRealtime() }
        exoPlayer.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                _tracksVersion.value++
            }
        })
    }

    fun isTextDisabled(): Boolean =
        exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

    fun togglePause() {
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    fun play(url: String, userAgent: String?, referrer: String?, forceHls: Boolean) {
        currentUrl = url
        exoPlayer.setMediaSource(sourceFactory(userAgent, referrer).createMediaSource(item(url, forceHls)))
        exoPlayer.prepare()
        exoPlayer.play()
    }

    /** Lecture d'une liste (épisodes d'une série) : l'épisode suivant s'enchaîne tout seul. */
    fun playList(urls: List<String>, startIndex: Int, startPositionMs: Long) {
        val factory = sourceFactory(null, null)
        val sources = urls.map { factory.createMediaSource(item(it, forceHls = false, id = it)) }
        currentUrl = urls.getOrNull(startIndex)
        exoPlayer.setMediaSources(sources, startIndex, startPositionMs)
        exoPlayer.prepare()
        exoPlayer.play()
    }

    fun retry() {
        exoPlayer.seekToDefaultPosition()
        exoPlayer.prepare()
    }

    fun stop() {
        currentUrl = null
        exoPlayer.stop()
    }

    fun release() = exoPlayer.release()

    fun tracks(type: Int): List<TrackOption> {
        val result = mutableListOf<TrackOption>()
        exoPlayer.currentTracks.groups.filter { it.type == type }.forEach { group ->
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val format = group.getTrackFormat(i)
                result += TrackOption(
                    label = format.label,
                    language = format.language?.let { Locale.forLanguageTag(it).displayLanguage.ifBlank { it } },
                    selected = group.isTrackSelected(i),
                    group = group,
                    trackIndex = i,
                    displayName = trackNames.getTrackName(format),
                )
            }
        }
        return result
    }

    fun selectTrack(type: Int, option: TrackOption?) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (option?.group == null) {
            builder.setTrackTypeDisabled(type, true)
        } else {
            builder.setTrackTypeDisabled(type, false)
                .setOverrideForType(TrackSelectionOverride(option.group.mediaTrackGroup, option.trackIndex))
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    companion object {
        val DEFAULT_USER_AGENT = "TVSausage/${BuildConfig.VERSION_NAME} (Linux; Android)"

        private fun looksLikeHls(url: String): Boolean {
            val path = url.substringBefore('?').lowercase()
            return path.endsWith(".m3u8") || path.endsWith(".m3u")
        }
    }
}
