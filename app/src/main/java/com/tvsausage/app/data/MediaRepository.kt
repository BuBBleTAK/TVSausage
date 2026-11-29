package com.tvsausage.app.data

import androidx.room.withTransaction
import com.tvsausage.app.data.db.AppDatabase
import com.tvsausage.app.data.db.EpisodeEntity
import com.tvsausage.app.data.db.MediaFavoriteEntity
import com.tvsausage.app.data.db.MediaGroupEntity
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.data.db.PlaylistType
import com.tvsausage.app.data.db.PosterItem
import com.tvsausage.app.data.db.SeriesEntity
import com.tvsausage.app.data.db.VodEntity
import com.tvsausage.app.data.db.WatchProgressEntity
import com.tvsausage.app.data.xtream.XtreamClient
import com.tvsausage.app.data.search.TextNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

class MediaRepository(private val db: AppDatabase, private val http: OkHttpClient) {
    private val vodDao = db.vodDao()
    private val seriesDao = db.seriesDao()
    private val progressDao = db.progressDao()
    private val playlistDao = db.playlistDao()
    private val favoriteDao = db.mediaFavoriteDao()

    // --- Films -----------------------------------------------------------------------------

    fun vodGroups(playlistId: Long): Flow<List<MediaGroupEntity>> = vodDao.observeGroups(playlistId)

    fun vodItems(playlistId: Long, group: String): Flow<List<PosterItem>> = when (group) {
        GroupKey.ALL -> vodDao.observeAll(playlistId)
        GroupKey.RECENT -> vodDao.observeRecent(playlistId)
        GroupKey.CONTINUE -> vodDao.observeInProgress(playlistId)
        GroupKey.FAVORITES -> favoriteDao.observeVodFavorites(playlistId)
        else -> vodDao.observeGroup(playlistId, group)
    }

    fun movie(id: Long): Flow<VodEntity?> = vodDao.observe(id)

    /** Charge le résumé, le casting, etc. au premier affichage de la fiche (Xtream uniquement). */
    suspend fun loadMovieInfo(id: Long) = withContext(Dispatchers.IO) {
        val movie = vodDao.get(id) ?: return@withContext
        if (movie.infoLoaded || movie.remoteId == null) return@withContext
        val client = client(movie.playlistId) ?: return@withContext
        val info = client.vodInfo(movie.remoteId)
        vodDao.updateInfo(
            id = id, plot = info.plot, genre = info.genre, cast = info.cast, director = info.director,
            durationSecs = info.durationSecs, backdrop = info.backdrop, poster = movie.poster ?: info.poster,
            rating = info.rating, year = info.year,
        )
    }

    // --- Favoris (films et séries) ---------------------------------------------------------

    fun favoriteCount(playlistId: Long, kind: String): Flow<Int> = favoriteDao.observeCount(playlistId, kind)

    fun isFavorite(kind: String, id: Long): Flow<Boolean> =
        if (kind == MediaKind.VOD) favoriteDao.observeVodFavorite(id) else favoriteDao.observeSeriesFavorite(id)

    /** Ajoute ou retire un film / une série des favoris ; renvoie le nouvel état. */
    suspend fun toggleFavorite(kind: String, id: Long): Boolean = withContext(Dispatchers.IO) {
        val (playlistId, key) = if (kind == MediaKind.VOD) {
            val movie = vodDao.get(id) ?: return@withContext false
            movie.playlistId to movie.streamUrl
        } else {
            val series = seriesDao.get(id) ?: return@withContext false
            series.playlistId to series.seriesKey
        }
        if (favoriteDao.isFavorite(playlistId, kind, key)) {
            favoriteDao.remove(playlistId, kind, key)
            false
        } else {
            favoriteDao.add(MediaFavoriteEntity(playlistId, kind, key, System.currentTimeMillis()))
            true
        }
    }

    suspend fun deleteFavorites(playlistId: Long) = favoriteDao.deleteAll(playlistId)

    // --- Séries ----------------------------------------------------------------------------

    fun seriesGroups(playlistId: Long): Flow<List<MediaGroupEntity>> = seriesDao.observeGroups(playlistId)

    fun seriesItems(playlistId: Long, group: String): Flow<List<PosterItem>> = when (group) {
        GroupKey.ALL -> seriesDao.observeAll(playlistId)
        GroupKey.RECENT -> seriesDao.observeRecent(playlistId)
        GroupKey.CONTINUE -> seriesDao.observeInProgress(playlistId)
        GroupKey.FAVORITES -> favoriteDao.observeSeriesFavorites(playlistId)
        else -> seriesDao.observeGroup(playlistId, group)
    }

    fun series(id: Long): Flow<SeriesEntity?> = seriesDao.observe(id)

    fun episodes(seriesId: Long): Flow<List<EpisodeEntity>> = seriesDao.observeEpisodes(seriesId)

    suspend fun episodeList(seriesId: Long): List<EpisodeEntity> = seriesDao.getEpisodes(seriesId)

    /** Récupère saisons et épisodes d'une série Xtream (mis en cache ; [force] pour rafraîchir). */
    suspend fun loadSeriesInfo(id: Long, force: Boolean = false) = withContext(Dispatchers.IO) {
        val series = seriesDao.get(id) ?: return@withContext
        if (series.episodesLoaded && !force) return@withContext
        val client = client(series.playlistId) ?: return@withContext
        val info = client.seriesInfo(series.seriesKey)
        val episodes = info.episodes.map {
            EpisodeEntity(
                seriesId = id, season = it.season, episode = it.episode,
                title = it.title.ifEmpty { "S%02dE%02d".format(it.season, it.episode) },
                streamUrl = client.episodeUrl(it.id, it.extension), plot = it.plot, image = it.image,
                durationSecs = it.durationSecs,
            )
        }
        db.withTransaction {
            seriesDao.deleteEpisodes(id)
            if (episodes.isNotEmpty()) seriesDao.insertEpisodes(episodes)
            seriesDao.updateInfo(id, info.plot, info.genre, info.cast, info.director, info.backdrop, info.cover)
        }
    }

    // --- Recherche ----------------------------------------------------------------------

    /** Titres d'une playlist avec leur forme normalisée, gardés en mémoire jusqu'à la prochaine actualisation. */
    private class SearchIndex(val key: String, val items: List<PosterItem>, val names: List<String>)

    @Volatile
    private var searchIndex: SearchIndex? = null

    /**
     * Recherche par titre, insensible à la casse et aux accents (« asterix » trouve
     * « Astérix »). Les titres qui commencent par la recherche passent en premier.
     */
    suspend fun search(kind: String, playlistId: Long, query: String): List<PosterItem> = withContext(Dispatchers.Default) {
        val q = TextNormalizer.normalize(query)
        if (q.isEmpty()) return@withContext emptyList()
        val refreshedAt = playlistDao.get(playlistId)?.lastRefresh ?: 0L
        val key = "$kind/$playlistId/$refreshedAt"
        val index = searchIndex?.takeIf { it.key == key } ?: run {
            val all = if (kind == com.tvsausage.app.data.db.MediaKind.VOD) vodDao.observeAll(playlistId).first()
            else seriesDao.observeAll(playlistId).first()
            SearchIndex(key, all, all.map { TextNormalizer.normalize(it.name) }).also { searchIndex = it }
        }
        val starts = ArrayList<PosterItem>()
        val contains = ArrayList<PosterItem>()
        index.names.forEachIndexed { i, name ->
            when {
                name.startsWith(q) -> starts += index.items[i]
                name.contains(q) -> contains += index.items[i]
            }
        }
        (starts.sortedBy { it.name.lowercase() } + contains.sortedBy { it.name.lowercase() }).take(300)
    }

    // --- Reprise de lecture ------------------------------------------------------------------

    suspend fun progress(url: String): WatchProgressEntity? = progressDao.get(url)

    fun progressFor(urls: List<String>): Flow<List<WatchProgressEntity>> = progressDao.observe(urls)

    suspend fun saveProgress(url: String, positionMs: Long, durationMs: Long) {
        // Presque fini (moins de 3 % ou 2 min restantes) : considéré comme vu, on repartira du début.
        val remaining = durationMs - positionMs
        if (durationMs > 0 && (remaining < 120_000 || remaining < durationMs * 0.03)) {
            progressDao.save(WatchProgressEntity(url, 0, durationMs, System.currentTimeMillis()))
        } else if (positionMs > 10_000) {
            progressDao.save(WatchProgressEntity(url, positionMs, durationMs, System.currentTimeMillis()))
        }
    }

    private suspend fun client(playlistId: Long): XtreamClient? {
        val p = playlistDao.get(playlistId) ?: return null
        if (p.type != PlaylistType.XTREAM) return null
        return XtreamClient(http, p.url, p.username.orEmpty(), p.password.orEmpty())
    }
}
