package com.tvsausage.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object PlaylistType {
    const val M3U = "M3U"
    const val XTREAM = "XTREAM"
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    /** URL M3U, ou URL du serveur Xtream (sans chemin). */
    val url: String,
    val username: String? = null,
    val password: String? = null,
    val epgUrl: String? = null,
    val lastRefresh: Long = 0,
    val channelCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val epgLastRefresh: Long = 0,
    @ColumnInfo(defaultValue = "0") val vodCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val seriesCount: Int = 0,
)

@Entity(
    tableName = "channels",
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("playlistId", "sortIndex"),
        Index("playlistId", "groupTitle", "sortIndex"),
    ],
)
data class ChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val sortIndex: Int,
    val name: String,
    val groupTitle: String,
    val logo: String?,
    val streamUrl: String,
    val tvgId: String?,
    val number: Int?,
    val userAgent: String? = null,
    val referrer: String? = null,
)

@Entity(
    tableName = "channel_groups",
    primaryKeys = ["playlistId", "name"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class GroupEntity(
    val playlistId: Long,
    val name: String,
    val sortIndex: Int,
    val channelCount: Int,
)

/** Les favoris survivent aux rafraîchissements : ils sont rattachés à l'URL du flux. */
@Entity(tableName = "favorites", primaryKeys = ["playlistId", "streamUrl"])
data class FavoriteEntity(
    val playlistId: Long,
    val streamUrl: String,
    val addedAt: Long,
)

/** Projection légère pour les listes et le zapping. */
data class ChannelItem(
    val id: Long,
    val name: String,
    val logo: String?,
    val streamUrl: String,
    val number: Int?,
    val sortIndex: Int,
    val groupTitle: String,
    val tvgId: String?,
    val userAgent: String?,
    val referrer: String?,
    val favorite: Boolean,
)
