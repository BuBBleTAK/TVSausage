package com.tvsausage.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY id")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY id")
    suspend fun getAll(): List<PlaylistEntity>

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun get(id: Long): PlaylistEntity?

    @Insert
    suspend fun insert(playlist: PlaylistEntity): Long

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE playlists SET epgLastRefresh = :time WHERE id = :id")
    suspend fun markEpgRefreshed(id: Long, time: Long)
}

private const val CHANNEL_ITEM_COLUMNS = """
    c.id, c.name, c.logo, c.streamUrl, c.number, c.sortIndex, c.groupTitle, c.tvgId, c.userAgent, c.referrer,
    (f.streamUrl IS NOT NULL) AS favorite
"""

@Dao
interface ChannelDao {
    @Query("SELECT * FROM channel_groups WHERE playlistId = :playlistId ORDER BY sortIndex")
    fun observeGroups(playlistId: Long): Flow<List<GroupEntity>>

    @Query(
        "SELECT $CHANNEL_ITEM_COLUMNS FROM channels c " +
            "LEFT JOIN favorites f ON f.playlistId = c.playlistId AND f.streamUrl = c.streamUrl " +
            "WHERE c.playlistId = :playlistId " +
            "AND c.groupTitle NOT IN (SELECT name FROM hidden_groups WHERE playlistId = :playlistId AND kind = 'LIVE') " +
            "ORDER BY c.sortIndex",
    )
    fun observeAll(playlistId: Long): Flow<List<ChannelItem>>

    @Query(
        "SELECT $CHANNEL_ITEM_COLUMNS FROM channels c " +
            "LEFT JOIN favorites f ON f.playlistId = c.playlistId AND f.streamUrl = c.streamUrl " +
            "WHERE c.playlistId = :playlistId AND c.groupTitle = :group ORDER BY c.sortIndex",
    )
    fun observeGroup(playlistId: Long, group: String): Flow<List<ChannelItem>>

    @Query(
        "SELECT $CHANNEL_ITEM_COLUMNS FROM channels c " +
            "JOIN favorites f ON f.playlistId = c.playlistId AND f.streamUrl = c.streamUrl " +
            "WHERE c.playlistId = :playlistId ORDER BY f.addedAt",
    )
    fun observeFavorites(playlistId: Long): Flow<List<ChannelItem>>

    @Query("SELECT COUNT(*) FROM favorites WHERE playlistId = :playlistId")
    fun observeFavoriteCount(playlistId: Long): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavorite(favorite: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE playlistId = :playlistId AND streamUrl = :streamUrl")
    suspend fun removeFavorite(playlistId: Long, streamUrl: String)

    @Query("DELETE FROM favorites WHERE playlistId = :playlistId")
    suspend fun deleteFavorites(playlistId: Long)
}

/** Requêtes bloquantes utilisées dans une seule transaction pendant un rafraîchissement. */
@Dao
interface RefreshDao {
    @Insert
    fun insertChannels(channels: List<ChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertGroups(groups: List<GroupEntity>)

    @Query("DELETE FROM channels WHERE playlistId = :playlistId")
    fun deleteChannels(playlistId: Long)

    @Query("DELETE FROM channel_groups WHERE playlistId = :playlistId")
    fun deleteGroups(playlistId: Long)

    @Query("UPDATE playlists SET lastRefresh = :time, channelCount = :count, epgUrl = COALESCE(epgUrl, :epgUrl) WHERE id = :id")
    fun markRefreshed(id: Long, time: Long, count: Int, epgUrl: String?)

    @Query("UPDATE playlists SET vodCount = :vod, seriesCount = :series WHERE id = :id")
    fun markMediaCounts(id: Long, vod: Int, series: Int)
}
