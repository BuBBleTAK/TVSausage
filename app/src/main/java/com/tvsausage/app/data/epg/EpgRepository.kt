package com.tvsausage.app.data.epg

import android.util.Xml
import com.tvsausage.app.data.db.AppDatabase
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.data.db.PlaylistType
import com.tvsausage.app.data.db.ProgrammeEntity
import com.tvsausage.app.data.xtream.XtreamClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.GZIPInputStream

class EpgRepository(
    private val db: AppDatabase,
    private val http: OkHttpClient,
    private val cacheDir: File,
) {
    private val epgDao = db.epgDao()
    private val refreshDao = db.mediaRefreshDao()
    private val playlistDao = db.playlistDao()
    private val mutex = Mutex()

    private val _loading = MutableStateFlow<Set<Long>>(emptySet())
    val loading: StateFlow<Set<Long>> = _loading.asStateFlow()

    /** Clé EPG d'une chaîne : tvg-id normalisé, ou id de flux Xtream à défaut. */
    fun channelKey(channel: ChannelItem): String? =
        channel.tvgId?.takeIf { it.isNotBlank() }?.let(::epgKey) ?: xtreamStreamId(channel.streamUrl)?.let { "xs:$it" }

    /** Programme en cours et suivants d'une chaîne, mis à jour chaque minute. */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun upcoming(playlistId: Long, channelKey: String, limit: Int = 4): Flow<List<ProgrammeEntity>> =
        minuteTicker().flatMapLatest { now -> epgDao.observeUpcoming(playlistId, channelKey, now, limit) }

    /**
     * Programmes de chaque chaîne (clé EPG → programmes) entre maintenant − [beforeMs] et
     * maintenant + [afterMs], mis à jour chaque minute : frise de l'affichage « guide ».
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun window(playlistId: Long, beforeMs: Long, afterMs: Long): Flow<Map<String, List<ProgrammeEntity>>> =
        minuteTicker().flatMapLatest { now ->
            epgDao.observeWindow(playlistId, now - beforeMs, now + afterMs).map { list -> list.groupBy { it.channelKey } }
        }

    /** Programme en cours de chaque chaîne (clé EPG → programme). */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun nowPlaying(playlistId: Long): Flow<Map<String, ProgrammeEntity>> =
        minuteTicker().flatMapLatest { now ->
            epgDao.observeNow(playlistId, now).map { list -> list.associateBy { it.channelKey } }
        }

    private fun minuteTicker(): Flow<Long> = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(now)
            delay(60_000 - now % 60_000)
        }
    }

    suspend fun refreshIfStale(playlistId: Long, maxAgeMs: Long) {
        val p = playlistDao.get(playlistId) ?: return
        if (System.currentTimeMillis() - p.epgLastRefresh > maxAgeMs) runCatching { refresh(playlistId) }
    }

    /** Télécharge le guide XMLTV de la playlist et remplace ses programmes. */
    suspend fun refresh(playlistId: Long) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val playlist = playlistDao.get(playlistId) ?: return@withLock
            val url = playlist.epgUrl ?: return@withLock
            val keys = refreshDao.channelTvgIds(playlistId).mapTo(HashSet(), ::epgKey)
            if (keys.isEmpty()) return@withLock
            _loading.update { it + playlistId }
            val tmp = File(cacheDir, "epg-$playlistId.tmp")
            try {
                download(url, tmp)
                val now = System.currentTimeMillis()
                val from = now - 2 * HOUR
                val until = now + 3 * DAY
                openMaybeGzip(tmp).use { input ->
                    val pull = Xml.newPullParser().apply { setInput(input, null) }
                    val batch = ArrayList<ProgrammeEntity>(BATCH)
                    db.runInTransaction {
                        refreshDao.deleteProgrammes(playlistId)
                        XmltvParser(pull).parse(acceptChannel = { epgKey(it) in keys }) { p ->
                            if (p.stop < from || p.start > until) return@parse
                            batch += ProgrammeEntity(
                                playlistId = playlistId, channelKey = epgKey(p.channel),
                                start = p.start, stop = p.stop, title = p.title, description = p.description,
                            )
                            if (batch.size >= BATCH) { refreshDao.insertProgrammes(batch.toList()); batch.clear() }
                        }
                        if (batch.isNotEmpty()) refreshDao.insertProgrammes(batch)
                    }
                }
                playlistDao.markEpgRefreshed(playlistId, System.currentTimeMillis())
            } finally {
                tmp.delete()
                _loading.update { it - playlistId }
            }
        }
    }

    /**
     * Pour une chaîne Xtream que le XMLTV ne couvre pas, on demande l'EPG courte
     * au serveur (quelques programmes) et on la met en cache.
     */
    suspend fun ensureShortEpg(playlistId: Long, channel: ChannelItem) = withContext(Dispatchers.IO) {
        val key = channelKey(channel) ?: return@withContext
        val now = System.currentTimeMillis()
        if (epgDao.countUpcoming(playlistId, key, now) > 0) return@withContext
        val playlist = playlistDao.get(playlistId) ?: return@withContext
        if (playlist.type != PlaylistType.XTREAM) return@withContext
        val streamId = xtreamStreamId(channel.streamUrl) ?: return@withContext
        val client = XtreamClient(http, playlist.url, playlist.username.orEmpty(), playlist.password.orEmpty())
        val entries = runCatching { client.shortEpg(streamId) }.getOrNull().orEmpty()
        if (entries.isEmpty()) return@withContext
        epgDao.deleteChannel(playlistId, key)
        epgDao.insert(
            entries.map {
                ProgrammeEntity(
                    playlistId = playlistId, channelKey = key, start = it.start, stop = it.stop,
                    title = it.title, description = it.description,
                )
            },
        )
    }

    private fun download(url: String, target: File) {
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("EPG HTTP ${response.code}")
            target.outputStream().use { out -> response.body!!.byteStream().copyTo(out, 64 * 1024) }
        }
    }

    /** Détecte le gzip par sa signature : beaucoup de guides sont servis compressés sans l'annoncer. */
    private fun openMaybeGzip(file: File): InputStream {
        val input = BufferedInputStream(file.inputStream(), 64 * 1024)
        input.mark(2)
        val b1 = input.read()
        val b2 = input.read()
        input.reset()
        return if (b1 == 0x1f && b2 == 0x8b) BufferedInputStream(GZIPInputStream(input, 64 * 1024), 64 * 1024) else input
    }

    companion object {
        private const val BATCH = 2000
        private const val HOUR = 3_600_000L
        private const val DAY = 24 * HOUR
        private val XTREAM_LIVE = Regex("""/live/[^/]+/[^/]+/(\d+)(\.\w+)?$""")

        fun xtreamStreamId(url: String): String? = XTREAM_LIVE.find(url.substringBefore('?'))?.groupValues?.get(1)
    }
}
