package com.tvsausage.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface VodDao {
    @Query("SELECT * FROM media_groups WHERE playlistId = :playlistId AND kind = 'VOD' ORDER BY sortIndex")
    fun observeGroups(playlistId: Long): Flow<List<MediaGroupEntity>>

    @Query(
        "SELECT id, name, poster AS image, rating, year FROM vod WHERE playlistId = :playlistId " +
            "AND groupTitle NOT IN (SELECT name FROM hidden_groups WHERE playlistId = :playlistId AND kind = 'VOD') " +
            "ORDER BY sortIndex",
    )
    fun observeAll(playlistId: Long): Flow<List<PosterItem>>

    @Query(
        "SELECT id, name, poster AS image, rating, year FROM vod " +
            "WHERE playlistId = :playlistId AND groupTitle = :group ORDER BY sortIndex",
    )
    fun observeGroup(playlistId: Long, group: String): Flow<List<PosterItem>>

    @Query(
        "SELECT id, name, poster AS image, rating, year FROM vod " +
            "WHERE playlistId = :playlistId AND addedAt IS NOT NULL " +
            "AND groupTitle NOT IN (SELECT name FROM hidden_groups WHERE playlistId = :playlistId AND kind = 'VOD') " +
            "ORDER BY addedAt DESC LIMIT 200",
    )
    fun observeRecent(playlistId: Long): Flow<List<PosterItem>>

    @Query(
        "SELECT v.id, v.name, v.poster AS image, v.rating, v.year FROM vod v " +
            "JOIN watch_progress w ON w.streamUrl = v.streamUrl " +
            "WHERE v.playlistId = :playlistId AND w.positionMs > 0 ORDER BY w.updatedAt DESC LIMIT 50",
    )
    fun observeInProgress(playlistId: Long): Flow<List<PosterItem>>

    /** Recherche par titre (insensible à la casse pour les lettres sans accent). */
    @Query(
        "SELECT id, name, poster AS image, rating, year FROM vod " +
            "WHERE playlistId = :playlistId AND name LIKE '%' || :query || '%' " +
            "AND groupTitle NOT IN (SELECT name FROM hidden_groups WHERE playlistId = :playlistId AND kind = 'VOD') " +
            "ORDER BY name LIMIT 300",
    )
    suspend fun search(playlistId: Long, query: String): List<PosterItem>

    @Query("SELECT * FROM vod WHERE id = :id")
    fun observe(id: Long): Flow<VodEntity?>

    @Query("SELECT * FROM vod WHERE id = :id")
    suspend fun get(id: Long): VodEntity?

    @Query(
        "UPDATE vod SET plot = :plot, genre = :genre, `cast` = :cast, director = :director, " +
            "durationSecs = :durationSecs, backdrop = :backdrop, poster = COALESCE(:poster, poster), " +
            "rating = COALESCE(:rating, rating), year = COALESCE(:year, year), infoLoaded = 1 WHERE id = :id",
    )
    suspend fun updateInfo(
        id: Long, plot: String?, genre: String?, cast: String?, director: String?,
        durationSecs: Int?, backdrop: String?, poster: String?, rating: Double?, year: Int?,
    )
}

@Dao
interface SeriesDao {
    @Query("SELECT * FROM media_groups WHERE playlistId = :playlistId AND kind = 'SERIES' ORDER BY sortIndex")
    fun observeGroups(playlistId: Long): Flow<List<MediaGroupEntity>>

    @Query(
        "SELECT id, name, cover AS image, rating, year FROM series WHERE playlistId = :playlistId " +
            "AND groupTitle NOT IN (SELECT name FROM hidden_groups WHERE playlistId = :playlistId AND kind = 'SERIES') " +
            "ORDER BY sortIndex",
    )
    fun observeAll(playlistId: Long): Flow<List<PosterItem>>

    @Query(
        "SELECT id, name, cover AS image, rating, year FROM series " +
            "WHERE playlistId = :playlistId AND groupTitle = :group ORDER BY sortIndex",
    )
    fun observeGroup(playlistId: Long, group: String): Flow<List<PosterItem>>

    @Query(
        "SELECT id, name, cover AS image, rating, year FROM series " +
            "WHERE playlistId = :playlistId AND lastModified IS NOT NULL " +
            "AND groupTitle NOT IN (SELECT name FROM hidden_groups WHERE playlistId = :playlistId AND kind = 'SERIES') " +
            "ORDER BY lastModified DESC LIMIT 200",
    )
    fun observeRecent(playlistId: Long): Flow<List<PosterItem>>

    @Query(
        "SELECT s.id, s.name, s.cover AS image, s.rating, s.year FROM series s " +
            "JOIN episodes e ON e.seriesId = s.id JOIN watch_progress w ON w.streamUrl = e.streamUrl " +
            "WHERE s.playlistId = :playlistId AND w.positionMs > 0 " +
            "GROUP BY s.id ORDER BY MAX(w.updatedAt) DESC LIMIT 50",
    )
    fun observeInProgress(playlistId: Long): Flow<List<PosterItem>>

    @Query(
        "SELECT id, name, cover AS image, rating, year FROM series " +
            "WHERE playlistId = :playlistId AND name LIKE '%' || :query || '%' " +
            "AND groupTitle NOT IN (SELECT name FROM hidden_groups WHERE playlistId = :playlistId AND kind = 'SERIES') " +
            "ORDER BY name LIMIT 300",
    )
    suspend fun search(playlistId: Long, query: String): List<PosterItem>

    @Query("SELECT * FROM series WHERE id = :id")
    fun observe(id: Long): Flow<SeriesEntity?>

    @Query("SELECT * FROM series WHERE id = :id")
    suspend fun get(id: Long): SeriesEntity?

    @Query("SELECT * FROM episodes WHERE seriesId = :seriesId ORDER BY season, episode")
    fun observeEpisodes(seriesId: Long): Flow<List<EpisodeEntity>>

    @Query("SELECT * FROM episodes WHERE seriesId = :seriesId ORDER BY season, episode")
    suspend fun getEpisodes(seriesId: Long): List<EpisodeEntity>

    @Query("DELETE FROM episodes WHERE seriesId = :seriesId")
    suspend fun deleteEpisodes(seriesId: Long)

    @Insert
    suspend fun insertEpisodes(episodes: List<EpisodeEntity>)

    @Query(
        "UPDATE series SET plot = COALESCE(:plot, plot), genre = COALESCE(:genre, genre), " +
            "`cast` = COALESCE(:cast, `cast`), director = COALESCE(:director, director), " +
            "backdrop = COALESCE(:backdrop, backdrop), cover = COALESCE(:cover, cover), episodesLoaded = 1 WHERE id = :id",
    )
    suspend fun updateInfo(
        id: Long, plot: String?, genre: String?, cast: String?, director: String?, backdrop: String?, cover: String?,
    )
}

@Dao
interface EpgDao {
    @Query(
        "SELECT * FROM programmes WHERE playlistId = :playlistId AND channelKey = :channelKey " +
            "AND stop > :from ORDER BY start LIMIT :limit",
    )
    fun observeUpcoming(playlistId: Long, channelKey: String, from: Long, limit: Int): Flow<List<ProgrammeEntity>>

    /** Programmes de toutes les chaînes qui chevauchent [from, to[ : pour l'affichage « guide ». */
    @Query(
        "SELECT * FROM programmes WHERE playlistId = :playlistId AND stop > :from AND start < :to " +
            "ORDER BY channelKey, start",
    )
    fun observeWindow(playlistId: Long, from: Long, to: Long): Flow<List<ProgrammeEntity>>

    /** Programme en cours de toutes les chaînes : pour afficher le titre dans la liste. */
    @Query("SELECT * FROM programmes WHERE playlistId = :playlistId AND start <= :now AND stop > :now")
    fun observeNow(playlistId: Long, now: Long): Flow<List<ProgrammeEntity>>

    @Query("SELECT COUNT(*) FROM programmes WHERE playlistId = :playlistId AND channelKey = :channelKey AND stop > :now")
    suspend fun countUpcoming(playlistId: Long, channelKey: String, now: Long): Int

    @Insert
    suspend fun insert(programmes: List<ProgrammeEntity>)

    @Query("DELETE FROM programmes WHERE playlistId = :playlistId AND channelKey = :channelKey")
    suspend fun deleteChannel(playlistId: Long, channelKey: String)
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM watch_progress WHERE streamUrl = :url")
    suspend fun get(url: String): WatchProgressEntity?

    @Query("SELECT * FROM watch_progress WHERE streamUrl IN (:urls)")
    fun observe(urls: List<String>): Flow<List<WatchProgressEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(progress: WatchProgressEntity)

    @Query("DELETE FROM watch_progress WHERE streamUrl = :url")
    suspend fun clear(url: String)
}

/** Écritures bloquantes, exécutées dans une transaction pendant un rafraîchissement. */
@Dao
interface MediaRefreshDao {
    @Insert
    fun insertVod(items: List<VodEntity>)

    @Insert
    fun insertSeries(items: List<SeriesEntity>): List<Long>

    @Insert
    fun insertEpisodes(items: List<EpisodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertGroups(groups: List<MediaGroupEntity>)

    @Query("DELETE FROM vod WHERE playlistId = :playlistId")
    fun deleteVod(playlistId: Long)

    @Query("DELETE FROM series WHERE playlistId = :playlistId")
    fun deleteSeries(playlistId: Long)

    @Query("DELETE FROM media_groups WHERE playlistId = :playlistId AND kind = :kind")
    fun deleteGroups(playlistId: Long, kind: String)

    @Insert
    fun insertProgrammes(items: List<ProgrammeEntity>)

    @Query("DELETE FROM programmes WHERE playlistId = :playlistId")
    fun deleteProgrammes(playlistId: Long)

    @Query("SELECT DISTINCT tvgId FROM channels WHERE playlistId = :playlistId AND tvgId IS NOT NULL")
    fun channelTvgIds(playlistId: Long): List<String>
}

/** Films et séries favoris. */
@Dao
interface MediaFavoriteDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun add(favorite: MediaFavoriteEntity)

    @Query("DELETE FROM media_favorites WHERE playlistId = :playlistId AND kind = :kind AND itemKey = :itemKey")
    suspend fun remove(playlistId: Long, kind: String, itemKey: String)

    @Query("SELECT EXISTS(SELECT 1 FROM media_favorites WHERE playlistId = :playlistId AND kind = :kind AND itemKey = :itemKey)")
    suspend fun isFavorite(playlistId: Long, kind: String, itemKey: String): Boolean

    @Query("SELECT COUNT(*) FROM media_favorites WHERE playlistId = :playlistId AND kind = :kind")
    fun observeCount(playlistId: Long, kind: String): Flow<Int>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM vod v JOIN media_favorites f ON f.playlistId = v.playlistId " +
            "AND f.kind = 'VOD' AND f.itemKey = v.streamUrl WHERE v.id = :id)",
    )
    fun observeVodFavorite(id: Long): Flow<Boolean>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM series s JOIN media_favorites f ON f.playlistId = s.playlistId " +
            "AND f.kind = 'SERIES' AND f.itemKey = s.seriesKey WHERE s.id = :id)",
    )
    fun observeSeriesFavorite(id: Long): Flow<Boolean>

    /** Films favoris, du plus récemment ajouté au plus ancien. */
    @Query(
        "SELECT v.id, v.name, v.poster AS image, v.rating, v.year FROM vod v " +
            "JOIN media_favorites f ON f.playlistId = v.playlistId AND f.kind = 'VOD' AND f.itemKey = v.streamUrl " +
            "WHERE v.playlistId = :playlistId ORDER BY f.addedAt DESC",
    )
    fun observeVodFavorites(playlistId: Long): Flow<List<PosterItem>>

    @Query(
        "SELECT s.id, s.name, s.cover AS image, s.rating, s.year FROM series s " +
            "JOIN media_favorites f ON f.playlistId = s.playlistId AND f.kind = 'SERIES' AND f.itemKey = s.seriesKey " +
            "WHERE s.playlistId = :playlistId ORDER BY f.addedAt DESC",
    )
    fun observeSeriesFavorites(playlistId: Long): Flow<List<PosterItem>>

    @Query("DELETE FROM media_favorites WHERE playlistId = :playlistId")
    suspend fun deleteAll(playlistId: Long)
}

/** Catégories masquées. */
@Dao
interface HiddenGroupDao {
    @Query("SELECT name FROM hidden_groups WHERE playlistId = :playlistId AND kind = :kind")
    fun observe(playlistId: Long, kind: String): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(group: HiddenGroupEntity)

    @Query("DELETE FROM hidden_groups WHERE playlistId = :playlistId AND kind = :kind AND name = :name")
    suspend fun remove(playlistId: Long, kind: String, name: String)

    @Query("DELETE FROM hidden_groups WHERE playlistId = :playlistId")
    suspend fun deleteAll(playlistId: Long)
}
