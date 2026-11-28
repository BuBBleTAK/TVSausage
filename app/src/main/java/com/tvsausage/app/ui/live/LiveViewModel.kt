package com.tvsausage.app.ui.live

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.data.db.GroupEntity
import com.tvsausage.app.data.db.PlaylistEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class GroupRow(val key: String, val name: String?, val count: Int)

class LiveViewModel(private val repo: PlaylistRepository) : ViewModel() {

    val playlistId: StateFlow<Long> = repo.activePlaylistId

    val playlists: StateFlow<List<PlaylistEntity>?> =
        repo.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val refreshing: StateFlow<Boolean> =
        combine(repo.refreshing, repo.activePlaylistId) { set, id -> id in set }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _selectedGroup = MutableStateFlow(repo.lastGroup)
    val selectedGroup: StateFlow<String> = _selectedGroup

    /** Id de la dernière chaîne lancée, pour redonner le focus au retour du lecteur. */
    var lastPlayedChannelId: Long = -1L

    @OptIn(ExperimentalCoroutinesApi::class)
    val groups: StateFlow<List<GroupRow>> = repo.activePlaylistId.flatMapLatest { id ->
        if (id == PlaylistRepository.NO_PLAYLIST) flowOf(emptyList())
        else combine(repo.groups(id), repo.favoriteCount(id)) { groups: List<GroupEntity>, favs: Int ->
            buildList {
                add(GroupRow(GroupKey.ALL, null, groups.sumOf { it.channelCount }))
                add(GroupRow(GroupKey.FAVORITES, null, favs))
                groups.forEach { add(GroupRow(it.name, it.name, it.channelCount)) }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val channels: StateFlow<List<ChannelItem>?> =
        combine(repo.activePlaylistId, _selectedGroup) { id, group -> id to group }
            .flatMapLatest { (id, group) ->
                if (id == PlaylistRepository.NO_PLAYLIST) flowOf(emptyList())
                else repo.channels(id, group).map<List<ChannelItem>, List<ChannelItem>?> { it }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        // Changement de playlist active : on revient sur « Toutes les chaînes ».
        viewModelScope.launch {
            var previous = repo.activePlaylistId.value
            repo.activePlaylistId.collect { id ->
                if (id != previous) {
                    previous = id
                    _selectedGroup.value = GroupKey.ALL
                }
            }
        }
    }

    fun selectGroup(key: String) {
        if (_selectedGroup.value == key) return
        _selectedGroup.value = key
        repo.lastGroup = key
    }

    fun toggleFavorite(channel: ChannelItem) {
        val id = playlistId.value
        viewModelScope.launch { repo.toggleFavorite(id, channel) }
    }

    fun addDemoPlaylist(onError: (Throwable) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.addM3u(PlaylistRepository.DEMO_NAME, PlaylistRepository.DEMO_URL, null) }
                .onFailure(onError)
        }
    }
}
