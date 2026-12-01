package com.tvsausage.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object MediaKind {
    const val VOD = "VOD"
    const val SERIES = "SERIES"
}

/** Catégories des films et des séries (les groupes TV restent dans `channel_groups`). */
@Entity(
    tableName = "media_groups",
    primaryKeys = ["playlistId", "kind", "name"],
    foreignKeys = [
        ForeignKey(PlaylistEntity::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE),
    ],
)
data class MediaGroupEntity(
    val playlistId: Long,
    val kind: String,
    val name: String,
    val sortIndex: Int,
    val itemCount: Int,
)

@Entity(
    tableName = "vod",
    foreignKeys = [
        ForeignKey(PlaylistEntity::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [
        Index("playlistId", "sortIndex"),
        Index("playlistId", "groupTitle", "sortIndex"),
        Index("playlistId", "addedAt"),
    ],
)
data class VodEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val sortIndex: Int,
    /** Identifiant Xtream (`stream_id`), nul pour une playlist M3U. */
    val remoteId: String?,
    val name: String,
    val groupTitle: String,
    val poster: String?,
    val streamUrl: String,
    val rating: Double?,
    val year: Int?,
    val addedAt: Long?,
    // Champs remplis à l'ouverture de la fiche (get_vod_info), puis mis en cache.
    val plot: String? = null,
    val genre: String? = null,
    val cast: String? = null,
    val director: String? = null,
    val durationSecs: Int? = null,
    val backdrop: String? = null,
    val infoLoaded: Boolean = false,
)

@Entity(
    tableName = "series",
    foreignKeys = [
        ForeignKey(PlaylistEntity::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [
        Index("playlistId", "sortIndex"),
        Index("playlistId", "groupTitle", "sortIndex"),
        Index("playlistId", "seriesKey"),
    ],
)
data class SeriesEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val sortIndex: Int,
    /** `series_id` Xtream, ou nom normalisé de la série pour une playlist M3U. */
    val seriesKey: String,
    val name: String,
    val groupTitle: String,
    val cover: String?,
    val plot: String?,
    val genre: String?,
    val cast: String?,
    val director: String?,
    val rating: Double?,
    val year: Int?,
    val backdrop: String?,
    val lastModified: Long?,
    val episodesLoaded: Boolean = false,
)

@Entity(
    tableName = "episodes",
    foreignKeys = [
        ForeignKey(SeriesEntity::class, ["id"], ["seriesId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("seriesId", "season", "episode")],
)
data class EpisodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val seriesId: Long,
    val season: Int,
    val episode: Int,
    val title: String,
    val streamUrl: String,
    val plot: String?,
    val image: String?,
    val durationSecs: Int?,
)

/** Programme TV issu de l'EPG (XMLTV ou Xtream). `channelKey` = tvg-id normalisé. */
@Entity(
    tableName = "programmes",
    foreignKeys = [
        ForeignKey(PlaylistEntity::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("playlistId", "channelKey", "start"), Index("playlistId", "stop")],
)
data class ProgrammeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val channelKey: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?,
)

/** Position de lecture d'un film ou d'un épisode, pour « reprendre ». */
@Entity(tableName = "watch_progress", primaryKeys = ["streamUrl"])
data class WatchProgressEntity(
    val streamUrl: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long,
)

/** Projection légère pour les grilles d'affiches. */
data class PosterItem(
    val id: Long,
    val name: String,
    val image: String?,
    val rating: Double?,
    val year: Int?,
)

/**
 * Film ou série favori. Comme pour les chaînes, il est rattaché à une clé stable
 * (URL du film, identifiant de la série) et non à l'id de la ligne : il survit aux
 * rafraîchissements de la playlist.
 */
@Entity(tableName = "media_favorites", primaryKeys = ["playlistId", "kind", "itemKey"])
data class MediaFavoriteEntity(
    val playlistId: Long,
    val kind: String,
    val itemKey: String,
    val addedAt: Long,
)

/** Section d'une catégorie masquée : TV ([LIVE]), films ([MediaKind.VOD]) ou séries ([MediaKind.SERIES]). */
object GroupKind {
    const val LIVE = "LIVE"
}

/**
 * Catégorie masquée par l'utilisateur, rattachée à son nom (stable d'une actualisation à
 * l'autre). Son contenu disparaît aussi de « Tout », des ajouts récents et de la recherche.
 */
@Entity(tableName = "hidden_groups", primaryKeys = ["playlistId", "kind", "name"])
data class HiddenGroupEntity(
    val playlistId: Long,
    val kind: String,
    val name: String,
)
