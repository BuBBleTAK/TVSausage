package com.tvsausage.app.ui.player

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.data.db.ProgrammeEntity
import com.tvsausage.app.player.LiveController
import com.tvsausage.app.player.PlaybackStatus
import com.tvsausage.app.player.TrackOption
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PlayerViewModel(
    app: Application,
    private val playlistId: Long,
    private val group: String,
    initialChannelId: Long,
) : ViewModel() {

    private val container = app.appContainer
    private val repo = container.playlists
    private val epg = container.epg
    val controller: LiveController = container.liveController

    private val _channels = MutableStateFlow<List<ChannelItem>>(emptyList())
    val channels: StateFlow<List<ChannelItem>> = _channels.asStateFlow()

    /** Position de la chaîne en cours dans la liste du groupe. */
    val index: StateFlow<Int> = combine(_channels, controller.channel) { list, current ->
        if (current == null) -1 else list.indexOfFirst { it.id == current.id }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, -1)

    val status: StateFlow<PlaybackStatus> = controller.status
    val tracksVersion: StateFlow<Int> = controller.tracksVersion

    /** Programme en cours et suivant de la chaîne affichée. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val programmes: StateFlow<List<ProgrammeEntity>> = controller.channel.flatMapLatest { channel ->
        val key = channel?.let(epg::channelKey)
        if (key == null) flowOf(emptyList()) else epg.upcoming(playlistId, key, limit = 2)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // --- Liste des chaînes du lecteur : programme en cours et résumé de la chaîne sélectionnée ---

    /** Programme en cours de chaque chaîne (clé EPG → programme), pour la liste. */
    val nowPlaying: StateFlow<Map<String, ProgrammeEntity>> =
        epg.nowPlaying(playlistId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun channelKey(channel: ChannelItem): String? = epg.channelKey(channel)

    /** Chaîne sélectionnée dans la liste (panneau de résumé). */
    private val _listFocused = MutableStateFlow<ChannelItem?>(null)
    val listFocused: StateFlow<ChannelItem?> = _listFocused.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val listFocusedProgrammes: StateFlow<List<ProgrammeEntity>> = _listFocused.flatMapLatest { channel ->
        val key = channel?.let(epg::channelKey)
        if (key == null) flowOf(emptyList()) else epg.upcoming(playlistId, key, limit = 2)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var epgJob: Job? = null

    /** Sélection dans la liste : résumé tout de suite, guide court chargé après un court arrêt. */
    fun onListFocused(channel: ChannelItem) {
        if (_listFocused.value?.id == channel.id) return
        _listFocused.value = channel
        epgJob?.cancel()
        epgJob = viewModelScope.launch {
            delay(EPG_DELAY_MS)
            epg.ensureShortEpg(playlistId, channel)
        }
    }

    fun clearListFocus() {
        epgJob?.cancel()
        _listFocused.value = null
    }

    init {
        viewModelScope.launch {
            val list = repo.channels(playlistId, group).first()
            _channels.value = list
            val start = list.firstOrNull { it.id == initialChannelId } ?: list.firstOrNull()
            if (start != null) controller.play(start)
        }
        viewModelScope.launch {
            controller.channel.collect { c -> if (c != null) launch { epg.ensureShortEpg(playlistId, c) } }
        }
    }

    /** Zapping : l'affichage change tout de suite, la lecture démarre quand l'utilisateur s'arrête. */
    fun zap(delta: Int) {
        val list = _channels.value
        if (list.isEmpty()) return
        val next = Math.floorMod(index.value + delta, list.size)
        controller.play(list[next], delayMs = ZAP_DEBOUNCE_MS)
    }

    fun playChannel(channelId: Long) {
        _channels.value.firstOrNull { it.id == channelId }?.let { controller.play(it) }
    }

    fun tracks(type: Int): List<TrackOption> = controller.tracks(type)

    fun selectTrack(type: Int, option: TrackOption?) = controller.selectTrack(type, option)

    fun isTextDisabled(): Boolean = controller.isTextDisabled()

    fun toggleFavorite(channel: ChannelItem) {
        viewModelScope.launch {
            repo.toggleFavorite(playlistId, channel)
            val updated = channel.copy(favorite = !channel.favorite)
            _channels.value = _channels.value.map { if (it.id == channel.id) updated else it }
            controller.updateChannel(updated)
        }
    }

    companion object {
        private const val ZAP_DEBOUNCE_MS = 350L
        private const val EPG_DELAY_MS = 400L
    }
}
