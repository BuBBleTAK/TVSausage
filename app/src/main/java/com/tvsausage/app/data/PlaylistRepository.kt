package com.tvsausage.app.data

import kotlinx.coroutines.flow.map
import com.tvsausage.app.data.db.HiddenGroupEntity
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.tvsausage.app.data.db.AppDatabase
import com.tvsausage.app.data.db.ChannelEntity
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.data.db.EpisodeEntity
import com.tvsausage.app.data.db.FavoriteEntity
import com.tvsausage.app.data.db.GroupEntity
import com.tvsausage.app.data.db.MediaGroupEntity
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.data.db.PlaylistEntity
import com.tvsausage.app.data.db.PlaylistType
import com.tvsausage.app.data.db.SeriesEntity
import com.tvsausage.app.data.db.VodEntity
import com.tvsausage.app.data.epg.EpgRepository
import com.tvsausage.app.data.m3u.EntryKind
import com.tvsausage.app.data.m3u.M3uClassifier
import com.tvsausage.app.data.m3u.M3uParser
import com.tvsausage.app.data.xtream.XtreamClient
import com.tvsausage.app.data.xtream.XtreamClient.Companion.yearFrom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.zip.GZIPInputStream

/** Clés de groupe spéciales : pas de vrais groupes de la playlist. */
object GroupKey {
    const val ALL = "::all"
    const val FAVORITES = "::fav"
    const val RECENT = "::recent"
    const val CONTINUE = "::continue"
}

class PlaylistRepository(
    private val db: AppDatabase,
    private val http: OkHttpClient,
    private val prefs: SharedPreferences,
    private val epg: EpgRepository,
    private val scope: CoroutineScope,
) {
    private val playlistDao = db.playlistDao()
    private val channelDao = db.channelDao()
    private val hiddenGroupDao = db.hiddenGroupDao()
    private val refreshDao = db.refreshDao()
    private val mediaDao = db.mediaRefreshDao()

    private val _activePlaylistId = MutableStateFlow(prefs.getLong(KEY_ACTIVE, NO_PLAYLIST))
    val activePlaylistId: StateFlow<Long> = _activePlaylistId.asStateFlow()

    private val _refreshing = MutableStateFlow<Set<Long>>(emptySet())
    val refreshing: StateFlow<Set<Long>> = _refreshing.asStateFlow()

    val playlists: Flow<List<PlaylistEntity>> = playlistDao.observeAll()

    var lastGroup: String
        get() = prefs.getString(KEY_LAST_GROUP, GroupKey.ALL) ?: GroupKey.ALL
        set(value) = prefs.edit { putString(KEY_LAST_GROUP, value) }

    suspend fun get(id: Long): PlaylistEntity? = playlistDao.get(id)

    /** Dernier groupe ouvert dans Films ([MediaKind.VOD]) ou Séries, conservé après fermeture de l'app. */
    fun lastGroupFor(section: String): String =
        prefs.getString("$KEY_LAST_GROUP.$section", GroupKey.ALL) ?: GroupKey.ALL

    fun saveLastGroup(section: String, key: String) = prefs.edit { putString("$KEY_LAST_GROUP.$section", key) }

    /** Dernière section ouverte (TV, Films, Séries, Paramètres). */
    var lastSection: Int
        get() = prefs.getInt(KEY_LAST_SECTION, 0)
        set(value) = prefs.edit { putInt(KEY_LAST_SECTION, value) }

    fun setActive(id: Long) {
        prefs.edit {
            putLong(KEY_ACTIVE, id)
            // Nouvelle playlist : ses groupes sont différents, on repart de « Tout ».
            putString(KEY_LAST_GROUP, GroupKey.ALL)
            putString("$KEY_LAST_GROUP.VOD", GroupKey.ALL)
            putString("$KEY_LAST_GROUP.SERIES", GroupKey.ALL)
        }
        _activePlaylistId.value = id
    }

    fun groups(playlistId: Long): Flow<List<GroupEntity>> = channelDao.observeGroups(playlistId)

    // --- Catégories masquées (TV, films, séries) -------------------------------------------

    /** Noms des catégories masquées de [kind] ([GroupKind.LIVE], [MediaKind.VOD] ou [MediaKind.SERIES]). */
    fun hiddenGroups(playlistId: Long, kind: String): Flow<Set<String>> =
        hiddenGroupDao.observe(playlistId, kind).map { it.toSet() }

    suspend fun setGroupHidden(playlistId: Long, kind: String, name: String, hidden: Boolean) {
        if (hidden) hiddenGroupDao.add(HiddenGroupEntity(playlistId, kind, name))
        else hiddenGroupDao.remove(playlistId, kind, name)
    }

    // --- Affichage de la liste des chaînes -------------------------------------------------

    private val _guideMode = MutableStateFlow(prefs.getBoolean(KEY_GUIDE_MODE, false))

    /** Vrai : chaque chaîne affiche une frise de ses programmes (en cours et suivants). */
    val guideMode: StateFlow<Boolean> = _guideMode.asStateFlow()

    fun setGuideMode(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_GUIDE_MODE, enabled) }
        _guideMode.value = enabled
    }

    private val _posterWall = MutableStateFlow(prefs.getBoolean(KEY_POSTER_WALL, false))

    /** Vrai : films et séries sans grand aperçu en haut, plusieurs rangées d'affiches (TV). */
    val posterWall: StateFlow<Boolean> = _posterWall.asStateFlow()

    fun setPosterWall(enabled: Boolean) {
        prefs.edit { putBoolean(KEY_POSTER_WALL, enabled) }
        _posterWall.value = enabled
    }

    fun favoriteCount(playlistId: Long): Flow<Int> = channelDao.observeFavoriteCount(playlistId)

    fun channels(playlistId: Long, group: String): Flow<List<ChannelItem>> = when (group) {
        GroupKey.ALL -> channelDao.observeAll(playlistId)
        GroupKey.FAVORITES -> channelDao.observeFavorites(playlistId)
        else -> channelDao.observeGroup(playlistId, group)
    }

    suspend fun toggleFavorite(playlistId: Long, channel: ChannelItem) {
        if (channel.favorite) channelDao.removeFavorite(playlistId, channel.streamUrl)
        else channelDao.addFavorite(FavoriteEntity(playlistId, channel.streamUrl, System.currentTimeMillis()))
    }

    suspend fun addM3u(name: String, url: String, epgUrl: String?): Long {
        val id = playlistDao.insert(
            PlaylistEntity(name = name, type = PlaylistType.M3U, url = url.trim(), epgUrl = epgUrl?.trim()?.ifEmpty { null }),
        )
        return finishAdd(id)
    }

    suspend fun addXtream(name: String, server: String, username: String, password: String): Long {
        val client = XtreamClient(http, server, username.trim(), password.trim())
        withContext(Dispatchers.IO) { client.authenticate() }
        val id = playlistDao.insert(
            PlaylistEntity(
                name = name,
                type = PlaylistType.XTREAM,
                url = client.baseUrl,
                username = username.trim(),
                password = password.trim(),
                epgUrl = "${client.baseUrl}/xmltv.php?username=${username.trim()}&password=${password.trim()}",
            ),
        )
        return finishAdd(id)
    }

    private suspend fun finishAdd(id: Long): Long {
        try {
            refresh(id)
        } catch (e: Exception) {
            playlistDao.delete(id)
            throw e
        }
        setActive(id)
        return id
    }

    suspend fun delete(id: Long) {
        channelDao.deleteFavorites(id)
        hiddenGroupDao.deleteAll(id)
        db.mediaFavoriteDao().deleteAll(id)
        playlistDao.delete(id)
        if (_activePlaylistId.value == id) {
            setActive(playlistDao.getAll().firstOrNull()?.id ?: NO_PLAYLIST)
        }
    }

    /** Rafraîchit les playlists (et leur EPG) qui n'ont pas été mises à jour depuis [maxAgeMs]. */
    suspend fun refreshStale(playlistMaxAgeMs: Long, epgMaxAgeMs: Long) {
        val now = System.currentTimeMillis()
        playlistDao.getAll().forEach {
            if (it.id in _refreshing.value) return@forEach
            if (now - it.lastRefresh > playlistMaxAgeMs) runCatching { refresh(it.id) }
            else epg.refreshIfStale(it.id, epgMaxAgeMs)
        }
    }

    /**
     * Retélécharge la playlist : TV, films et séries. Chaque partie s'écrit dans sa
     * propre transaction ; en cas d'erreur réseau, l'ancienne version est conservée.
     * L'EPG est ensuite mise à jour en arrière-plan.
     */
    suspend fun refresh(id: Long) = withContext(Dispatchers.IO) {
        val playlist = playlistDao.get(id) ?: return@withContext
        _refreshing.update { it + id }
        try {
            when (playlist.type) {
                PlaylistType.M3U -> refreshM3u(playlist)
                PlaylistType.XTREAM -> refreshXtream(playlist)
            }
        } finally {
            _refreshing.update { it - id }
        }
        scope.launch { runCatching { epg.refresh(id) }.onFailure { Log.w(TAG, "EPG refresh failed", it) } }
    }

    private fun refreshM3u(playlist: PlaylistEntity) {
        val request = Request.Builder().url(playlist.url).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            var input = response.body!!.byteStream()
            if (playlist.url.substringBefore('?').endsWith(".gz", ignoreCase = true)) input = GZIPInputStream(input)
            val parser = M3uParser(input.bufferedReader(Charsets.UTF_8))
            val channels = ChannelWriter(playlist.id)
            val movies = VodWriter(playlist.id)
            val series = M3uSeriesWriter(playlist.id)
            db.runInTransaction {
                channels.begin()
                movies.begin()
                series.begin()
                for (e in parser.entries()) {
                    when (M3uClassifier.classify(e.url, e.name)) {
                        EntryKind.LIVE -> channels.add(
                            group = e.group.orEmpty(), name = e.name, logo = e.logo, url = e.url,
                            tvgId = e.tvgId, number = e.number, userAgent = e.userAgent, referrer = e.referrer,
                        )
                        EntryKind.MOVIE -> movies.add(
                            VodEntity(
                                playlistId = playlist.id, sortIndex = 0, remoteId = null, name = e.name,
                                groupTitle = e.group.orEmpty(), poster = e.logo, streamUrl = e.url,
                                rating = null, year = yearFrom(e.name), addedAt = null,
                            ),
                        )
                        EntryKind.EPISODE -> series.add(e.name, e.group.orEmpty(), e.logo, e.url)
                    }
                }
                channels.finish(groupOrder = emptyList(), epgUrl = parser.epgUrl)
                movies.finish(groupOrder = emptyList())
                series.finish()
                refreshDao.markMediaCounts(playlist.id, movies.count, series.count)
            }
        }
    }

    private fun refreshXtream(playlist: PlaylistEntity) {
        val client = XtreamClient(http, playlist.url, playlist.username.orEmpty(), playlist.password.orEmpty())

        val liveCategories = client.liveCategories()
        val liveNames = liveCategories.associate { it.id to it.name }
        val channels = ChannelWriter(playlist.id)
        db.runInTransaction {
            channels.begin()
            client.forEachLiveStream { s ->
                channels.add(
                    group = s.categoryId?.let(liveNames::get).orEmpty(), name = s.name, logo = s.icon,
                    url = client.liveStreamUrl(s.streamId), tvgId = s.epgChannelId, number = s.num,
                    userAgent = null, referrer = null,
                )
            }
            channels.finish(groupOrder = liveCategories.map { it.name }, epgUrl = null)
        }

        // Certains fournisseurs n'ont pas de VOD : une erreur ici ne doit pas bloquer la TV.
        var vodCount = 0
        var seriesCount = 0
        runCatching {
            val categories = client.vodCategories()
            val names = categories.associate { it.id to it.name }
            val movies = VodWriter(playlist.id)
            db.runInTransaction {
                movies.begin()
                client.forEachVod { v ->
                    movies.add(
                        VodEntity(
                            playlistId = playlist.id, sortIndex = 0, remoteId = v.streamId, name = v.name,
                            groupTitle = v.categoryId?.let(names::get).orEmpty(), poster = v.icon,
                            streamUrl = client.movieUrl(v.streamId, v.extension), rating = v.rating,
                            year = v.year, addedAt = v.added,
                        ),
                    )
                }
                movies.finish(groupOrder = categories.map { it.name })
            }
            vodCount = movies.count
        }.onFailure { Log.w(TAG, "VOD refresh failed", it) }

        runCatching {
            val categories = client.seriesCategories()
            val names = categories.associate { it.id to it.name }
            val writer = XtreamSeriesWriter(playlist.id)
            db.runInTransaction {
                writer.begin()
                client.forEachSeries { s ->
                    writer.add(
                        SeriesEntity(
                            playlistId = playlist.id, sortIndex = 0, seriesKey = s.seriesId, name = s.name,
                            groupTitle = s.categoryId?.let(names::get).orEmpty(), cover = s.cover, plot = s.plot,
                            genre = s.genre, cast = s.cast, director = s.director, rating = s.rating,
                            year = s.year, backdrop = s.backdrop, lastModified = s.lastModified,
                        ),
                    )
                }
                writer.finish(groupOrder = categories.map { it.name })
            }
            seriesCount = writer.count
        }.onFailure { Log.w(TAG, "Series refresh failed", it) }

        refreshDao.markMediaCounts(playlist.id, vodCount, seriesCount)
    }

    /** Écrit les chaînes par paquets pour garder une mémoire basse et des insertions rapides. */
    private inner class ChannelWriter(private val playlistId: Long) {
        private val batch = ArrayList<ChannelEntity>(BATCH_SIZE)
        private val groupCounts = LinkedHashMap<String, Int>()
        private var index = 0

        fun begin() {
            refreshDao.deleteChannels(playlistId)
            refreshDao.deleteGroups(playlistId)
        }

        fun add(
            group: String, name: String, logo: String?, url: String,
            tvgId: String?, number: Int?, userAgent: String?, referrer: String?,
        ) {
            groupCounts[group] = (groupCounts[group] ?: 0) + 1
            batch += ChannelEntity(
                playlistId = playlistId, sortIndex = index++, name = name, groupTitle = group,
                logo = logo, streamUrl = url, tvgId = tvgId, number = number,
                userAgent = userAgent, referrer = referrer,
            )
            if (batch.size >= BATCH_SIZE) flush()
        }

        private fun flush() {
            if (batch.isEmpty()) return
            refreshDao.insertChannels(batch.toList())
            batch.clear()
        }

        fun finish(groupOrder: List<String>, epgUrl: String?) {
            flush()
            refreshDao.insertGroups(
                orderGroups(groupOrder, groupCounts).mapIndexed { i, name ->
                    GroupEntity(playlistId, name, i, groupCounts.getValue(name))
                },
            )
            refreshDao.markRefreshed(playlistId, System.currentTimeMillis(), index, epgUrl)
        }
    }

    private inner class VodWriter(private val playlistId: Long) {
        private val batch = ArrayList<VodEntity>(BATCH_SIZE)
        private val groupCounts = LinkedHashMap<String, Int>()
        var count = 0
            private set

        fun begin() {
            mediaDao.deleteVod(playlistId)
            mediaDao.deleteGroups(playlistId, MediaKind.VOD)
        }

        fun add(item: VodEntity) {
            groupCounts[item.groupTitle] = (groupCounts[item.groupTitle] ?: 0) + 1
            batch += item.copy(sortIndex = count++)
            if (batch.size >= BATCH_SIZE) flush()
        }

        private fun flush() {
            if (batch.isEmpty()) return
            mediaDao.insertVod(batch.toList())
            batch.clear()
        }

        fun finish(groupOrder: List<String>) {
            flush()
            mediaDao.insertGroups(
                orderGroups(groupOrder, groupCounts).mapIndexed { i, name ->
                    MediaGroupEntity(playlistId, MediaKind.VOD, name, i, groupCounts.getValue(name))
                },
            )
        }
    }

    private inner class XtreamSeriesWriter(private val playlistId: Long) {
        private val batch = ArrayList<SeriesEntity>(BATCH_SIZE)
        private val groupCounts = LinkedHashMap<String, Int>()
        var count = 0
            private set

        fun begin() {
            mediaDao.deleteSeries(playlistId)
            mediaDao.deleteGroups(playlistId, MediaKind.SERIES)
        }

        fun add(item: SeriesEntity) {
            groupCounts[item.groupTitle] = (groupCounts[item.groupTitle] ?: 0) + 1
            batch += item.copy(sortIndex = count++)
            if (batch.size >= BATCH_SIZE) flush()
        }

        private fun flush() {
            if (batch.isEmpty()) return
            mediaDao.insertSeries(batch.toList())
            batch.clear()
        }

        fun finish(groupOrder: List<String>) {
            flush()
            mediaDao.insertGroups(
                orderGroups(groupOrder, groupCounts).mapIndexed { i, name ->
                    MediaGroupEntity(playlistId, MediaKind.SERIES, name, i, groupCounts.getValue(name))
                },
            )
        }
    }

    /** Dans une M3U, les séries n'existent qu'à travers leurs épisodes : on les regroupe par nom. */
    private inner class M3uSeriesWriter(private val playlistId: Long) {
        private inner class Pending(val name: String, val group: String, val cover: String?) {
            val episodes = ArrayList<EpisodeEntity>()
        }

        private val series = LinkedHashMap<String, Pending>()
        val count get() = series.size

        fun begin() {
            mediaDao.deleteSeries(playlistId)
            mediaDao.deleteGroups(playlistId, MediaKind.SERIES)
        }

        fun add(title: String, group: String, logo: String?, url: String) {
            val ref = M3uClassifier.parseEpisode(title)
            val seriesName = ref?.seriesName ?: group.ifEmpty { title }
            val key = M3uClassifier.seriesKey(seriesName)
            val pending = series.getOrPut(key) { Pending(seriesName, group, logo) }
            pending.episodes += EpisodeEntity(
                seriesId = 0, season = ref?.season ?: 1, episode = ref?.episode ?: (pending.episodes.size + 1),
                title = title, streamUrl = url, plot = null, image = logo, durationSecs = null,
            )
        }

        fun finish() {
            val groupCounts = LinkedHashMap<String, Int>()
            val entries = series.entries.toList()
            entries.chunked(BATCH_SIZE).forEachIndexed { chunkIndex, chunk ->
                val ids = mediaDao.insertSeries(
                    chunk.mapIndexed { i, (key, p) ->
                        groupCounts[p.group] = (groupCounts[p.group] ?: 0) + 1
                        SeriesEntity(
                            playlistId = playlistId, sortIndex = chunkIndex * BATCH_SIZE + i, seriesKey = key,
                            name = p.name, groupTitle = p.group, cover = p.cover, plot = null, genre = null,
                            cast = null, director = null, rating = null, year = yearFrom(p.name), backdrop = null,
                            lastModified = null, episodesLoaded = true,
                        )
                    },
                )
                val episodes = chunk.flatMapIndexed { i, (_, p) -> p.episodes.map { it.copy(seriesId = ids[i]) } }
                episodes.chunked(BATCH_SIZE).forEach(mediaDao::insertEpisodes)
            }
            mediaDao.insertGroups(
                groupCounts.keys.mapIndexed { i, name ->
                    MediaGroupEntity(playlistId, MediaKind.SERIES, name, i, groupCounts.getValue(name))
                },
            )
        }
    }

    companion object {
        const val NO_PLAYLIST = -1L
        private const val TAG = "PlaylistRepository"
        private const val KEY_ACTIVE = "active_playlist"
        private const val KEY_LAST_GROUP = "last_group"
        private const val KEY_LAST_SECTION = "last_section"
        private const val KEY_GUIDE_MODE = "guide_mode"
        private const val KEY_POSTER_WALL = "poster_wall"
        private const val BATCH_SIZE = 1000
        const val DEMO_NAME = "iptv-org France"
        const val DEMO_URL = "https://iptv-org.github.io/iptv/countries/fr.m3u"

        /** Ordre du fournisseur s'il existe, puis les groupes restants dans l'ordre d'apparition. */
        private fun orderGroups(providerOrder: List<String>, counts: Map<String, Int>): List<String> =
            (providerOrder.filter { it in counts } + counts.keys).distinct()
    }
}
