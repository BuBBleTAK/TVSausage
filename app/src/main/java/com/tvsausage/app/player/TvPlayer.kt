package com.tvsausage.app.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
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
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.tvsausage.app.BuildConfig
import okhttp3.OkHttpClient
import java.util.Locale

data class TrackOption(
    val label: String?,
    val language: String?,
    val selected: Boolean,
    val group: Tracks.Group?,
    val trackIndex: Int,
)

/**
 * Lecteur ExoPlayer réglé pour la TV en direct : démarrage rapide (1 s de tampon
 * suffit pour lancer la lecture) et repli automatique sur un décodeur logiciel.
 */
@OptIn(UnstableApi::class)
class TvPlayer(context: Context, private val http: OkHttpClient) {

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
        DefaultRenderersFactory(context).setEnableDecoderFallback(true),
    )
        .setTrackSelector(trackSelector)
        .setLoadControl(
            DefaultLoadControl.Builder()
                .setBufferDurationsMs(
                    /* minBufferMs = */ 15_000,
                    /* maxBufferMs = */ 50_000,
                    /* bufferForPlaybackMs = */ 1_000,
                    /* bufferForPlaybackAfterRebufferMs = */ 2_500,
                )
                .setPrioritizeTimeOverSizeThresholds(true)
                .build(),
        )
        .build()
        .apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            playWhenReady = true
        }

    fun play(url: String, userAgent: String?, referrer: String?, forceHls: Boolean) {
        val dataSource = OkHttpDataSource.Factory(http)
            .setUserAgent(userAgent ?: DEFAULT_USER_AGENT)
            .setDefaultRequestProperties(if (referrer != null) mapOf("Referer" to referrer) else emptyMap())
        val item = MediaItem.Builder()
            .setUri(url)
            .apply { if (forceHls || looksLikeHls(url)) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .build()
        val source = DefaultMediaSourceFactory(dataSource, extractors).createMediaSource(item)
        exoPlayer.setMediaSource(source)
        exoPlayer.prepare()
        exoPlayer.play()
    }

    fun retry() {
        exoPlayer.seekToDefaultPosition()
        exoPlayer.prepare()
    }

    fun stop() = exoPlayer.stop()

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
