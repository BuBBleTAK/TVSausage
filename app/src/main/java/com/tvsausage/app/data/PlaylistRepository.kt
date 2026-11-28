package com.tvsausage.app.data

import android.content.SharedPreferences
import androidx.core.content.edit
import com.tvsausage.app.data.db.AppDatabase
import com.tvsausage.app.data.db.ChannelEntity
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.data.db.FavoriteEntity
import com.tvsausage.app.data.db.GroupEntity
import com.tvsausage.app.data.db.PlaylistEntity
import com.tvsausage.app.data.db.PlaylistType
import com.tvsausage.app.data.m3u.M3uParser
import com.tvsausage.app.data.xtream.XtreamClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.zip.GZIPInputStream

/** Clé de groupe spéciale : pas un vrai groupe de la playlist. */
object GroupKey {
    const val ALL = "::all"
    const val FAVORITES = "::fav"
}

class PlaylistRepository(
    private val db: AppDatabase,
    private val http: OkHttpClient,
    private val prefs: SharedPreferences,
) {
    private val playlistDao = db.playlistDao()
    private val channelDao = db.channelDao()
    private val refreshDao = db.refreshDao()

    private val _activePlaylistId = MutableStateFlow(prefs.getLong(KEY_ACTIVE, NO_PLAYLIST))
    val activePlaylistId: StateFlow<Long> = _activePlaylistId.asStateFlow()

    private val _refreshing = MutableStateFlow<Set<Long>>(emptySet())
    val refreshing: StateFlow<Set<Long>> = _refreshing.asStateFlow()

    val playlists: Flow<List<PlaylistEntity>> = playlistDao.observeAll()

    var lastGroup: String
        get() = prefs.getString(KEY_LAST_GROUP, GroupKey.ALL) ?: GroupKey.ALL
        set(value) = prefs.edit { putString(KEY_LAST_GROUP, value) }

    fun setActive(id: Long) {
        prefs.edit { putLong(KEY_ACTIVE, id); putString(KEY_LAST_GROUP, GroupKey.ALL) }
        _activePlaylistId.value = id
    }

    fun groups(playlistId: Long): Flow<List<GroupEntity>> = channelDao.observeGroups(playlistId)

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
        playlistDao.delete(id)
        if (_activePlaylistId.value == id) {
            setActive(playlistDao.getAll().firstOrNull()?.id ?: NO_PLAYLIST)
        }
    }

    /** Rafraîchit les playlists qui n'ont pas été mises à jour depuis [maxAgeMs]. */
    suspend fun refreshStale(maxAgeMs: Long) {
        val now = System.currentTimeMillis()
        playlistDao.getAll().filter { now - it.lastRefresh > maxAgeMs }.forEach {
            runCatching { refresh(it.id) }
        }
    }

    /**
     * Retélécharge la playlist. Tout se passe dans une seule transaction : en cas
     * d'erreur réseau en cours de route, l'ancienne liste de chaînes est conservée.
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
    }

    private fun refreshM3u(playlist: PlaylistEntity) {
        val request = Request.Builder().url(playlist.url).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            var input = response.body!!.byteStream()
            if (playlist.url.substringBefore('?').endsWith(".gz", ignoreCase = true)) input = GZIPInputStream(input)
            val parser = M3uParser(input.bufferedReader(Charsets.UTF_8))
            val writer = ChannelWriter(playlist.id)
            db.runInTransaction {
                writer.begin()
                for (entry in parser.entries()) {
                    writer.add(
                        group = entry.group.orEmpty(),
                        name = entry.name,
                        logo = entry.logo,
                        url = entry.url,
                        tvgId = entry.tvgId,
                        number = entry.number,
                        userAgent = entry.userAgent,
                        referrer = entry.referrer,
                    )
                }
                writer.finish(groupOrder = emptyList(), epgUrl = parser.epgUrl)
            }
        }
    }

    private fun refreshXtream(playlist: PlaylistEntity) {
        val client = XtreamClient(http, playlist.url, playlist.username.orEmpty(), playlist.password.orEmpty())
        val categories = client.liveCategories()
        val names = categories.associate { it.id to it.name }
        val writer = ChannelWriter(playlist.id)
        db.runInTransaction {
            writer.begin()
            client.forEachLiveStream { s ->
                writer.add(
                    group = s.categoryId?.let(names::get).orEmpty(),
                    name = s.name,
                    logo = s.icon,
                    url = client.liveStreamUrl(s.streamId),
                    tvgId = s.epgChannelId,
                    number = s.num,
                    userAgent = null,
                    referrer = null,
                )
            }
            writer.finish(groupOrder = categories.map { it.name }, epgUrl = null)
        }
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
            // Ordre des groupes : celui du fournisseur s'il existe, sinon l'ordre d'apparition.
            val ordered = (groupOrder.filter { it in groupCounts } + groupCounts.keys).distinct()
            refreshDao.insertGroups(
                ordered.mapIndexed { i, name -> GroupEntity(playlistId, name, i, groupCounts.getValue(name)) },
            )
            refreshDao.markRefreshed(playlistId, System.currentTimeMillis(), index, epgUrl)
        }
    }

    companion object {
        const val NO_PLAYLIST = -1L
        private const val KEY_ACTIVE = "active_playlist"
        private const val KEY_LAST_GROUP = "last_group"
        private const val BATCH_SIZE = 1000
        const val DEMO_NAME = "iptv-org France"
        const val DEMO_URL = "https://iptv-org.github.io/iptv/countries/fr.m3u"
    }
}
