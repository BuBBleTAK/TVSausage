package com.tvsausage.app.ui.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvsausage.app.AppContainer
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.data.db.PosterItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MediaGroupRow(val key: String, val name: String?, val count: Int?)

/** Ce qu'on affiche en tête de grille pour l'affiche qui a le focus. */
data class MediaSummary(
    val name: String,
    val year: Int?,
    val rating: Double?,
    val genre: String?,
    val plot: String?,
    val backdrop: String?,
    val durationSecs: Int?,
    val cast: String? = null,
    val director: String? = null,
    val poster: String? = null,
)

/** Navigation dans les films ([MediaKind.VOD]) ou les séries ([MediaKind.SERIES]). */
class MediaViewModel(container: AppContainer, val kind: String) : ViewModel() {
    private val media = container.media
    private val playlists = container.playlists

    val playlistId: StateFlow<Long> = playlists.activePlaylistId

    private val _selectedGroup = MutableStateFlow(playlists.lastGroupFor(kind))
    val selectedGroup: StateFlow<String> = _selectedGroup

    private val _focusedId = MutableStateFlow<Long?>(null)
    val focusedId: StateFlow<Long?> = _focusedId

    /** Id du dernier élément ouvert, pour redonner le focus au retour de la fiche. */
    var lastOpenedId: Long = -1L

    private var focusRestorePending = false

    fun onOpen(id: Long) {
        lastOpenedId = id
        focusRestorePending = true
    }

    /** Vrai une seule fois, au retour de la fiche : on ne vole jamais le focus des onglets. */
    fun consumeFocusRestore(): Boolean {
        val pending = focusRestorePending
        focusRestorePending = false
        return pending
    }

    private var infoJob: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    val groups: StateFlow<List<MediaGroupRow>> = playlistId.flatMapLatest { id ->
        if (id == PlaylistRepository.NO_PLAYLIST) return@flatMapLatest flowOf(emptyList())
        val source = if (kind == MediaKind.VOD) media.vodGroups(id) else media.seriesGroups(id)
        combine(source, media.favoriteCount(id, kind), playlists.hiddenGroups(id, kind)) { all, favorites, hidden ->
            // Catégories masquées : ni dans la liste, ni dans le total de « Tout ».
            val groups = all.filter { it.name !in hidden }
            if (all.isEmpty()) emptyList()
            else buildList {
                add(MediaGroupRow(GroupKey.ALL, null, groups.sumOf { it.itemCount }))
                add(MediaGroupRow(GroupKey.FAVORITES, null, favorites))
                add(MediaGroupRow(GroupKey.CONTINUE, null, null))
                add(MediaGroupRow(GroupKey.RECENT, null, null))
                groups.forEach { add(MediaGroupRow(it.name, it.name, it.itemCount)) }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val items: StateFlow<List<PosterItem>?> =
        combine(playlistId, _selectedGroup) { id, g -> id to g }
            .flatMapLatest { (id, group) ->
                if (id == PlaylistRepository.NO_PLAYLIST) flowOf(emptyList())
                else {
                    val flow: Flow<List<PosterItem>> =
                        if (kind == MediaKind.VOD) media.vodItems(id, group) else media.seriesItems(id, group)
                    flow.map<List<PosterItem>, List<PosterItem>?> { it }
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val focused: StateFlow<MediaSummary?> = _focusedId.flatMapLatest { id ->
        when {
            id == null -> flowOf(null)
            kind == MediaKind.VOD -> media.movie(id).map { m ->
                m?.let {
                    MediaSummary(
                        it.name, it.year, it.rating, it.genre, it.plot, it.backdrop, it.durationSecs,
                        cast = it.cast, director = it.director, poster = it.poster,
                    )
                }
            }
            else -> media.series(id).map { s ->
                s?.let {
                    MediaSummary(
                        it.name, it.year, it.rating, it.genre, it.plot, it.backdrop, null,
                        cast = it.cast, director = it.director, poster = it.cover,
                    )
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            var previous = playlistId.value
            playlistId.collect { if (it != previous) { previous = it; _selectedGroup.value = GroupKey.ALL } }
        }
        // Groupe mémorisé disparu (playlist mise à jour) : retour sur « Tout ».
        viewModelScope.launch {
            groups.collect { list ->
                if (list.isNotEmpty() && list.none { it.key == _selectedGroup.value }) selectGroup(GroupKey.ALL)
            }
        }
    }

    fun selectGroup(key: String) {
        if (_selectedGroup.value == key) return
        _selectedGroup.value = key
        playlists.saveLastGroup(kind, key)
    }

    /**
     * Focus sur une affiche : on affiche ce qu'on a, puis on va chercher le résumé
     * (Xtream) après un court délai pour ne pas interroger le serveur à chaque pas.
     */
    /** Appui long sur une affiche : ajoute ou retire des favoris ; [onResult] reçoit le nouvel état. */
    fun toggleFavorite(id: Long, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch { onResult(media.toggleFavorite(kind, id)) }
    }

    fun onFocused(id: Long) {
        if (_focusedId.value == id) return
        _focusedId.value = id
        infoJob?.cancel()
        if (kind == MediaKind.VOD) {
            infoJob = viewModelScope.launch {
                delay(INFO_DELAY_MS)
                runCatching { media.loadMovieInfo(id) }
            }
        }
    }

    companion object {
        private const val INFO_DELAY_MS = 700L
    }
}
