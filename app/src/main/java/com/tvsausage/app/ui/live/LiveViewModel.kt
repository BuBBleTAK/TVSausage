package com.tvsausage.app.ui.live

import com.tvsausage.app.data.db.GroupKind
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tvsausage.app.AppContainer
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.data.db.GroupEntity
import com.tvsausage.app.data.db.PlaylistEntity
import com.tvsausage.app.data.db.ProgrammeEntity
import com.tvsausage.app.player.LiveController
import com.tvsausage.app.player.PlaybackStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

class LiveViewModel(container: AppContainer) : ViewModel() {

    private val repo = container.playlists
    private val appScope = container.scope
    private val epg = container.epg
    val controller: LiveController = container.liveController

    val playlistId: StateFlow<Long> = repo.activePlaylistId

    val playlists: StateFlow<List<PlaylistEntity>?> =
        repo.playlists.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val refreshing: StateFlow<Boolean> =
        combine(repo.refreshing, repo.activePlaylistId) { set, id -> id in set }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val epgLoading: StateFlow<Boolean> =
        combine(epg.loading, repo.activePlaylistId) { set, id -> id in set }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _selectedGroup = MutableStateFlow(repo.lastGroup)
    val selectedGroup: StateFlow<String> = _selectedGroup

    /** Chaîne qui a le focus dans la liste : son aperçu et son programme s'affichent à droite. */
    private val _focused = MutableStateFlow<ChannelItem?>(null)
    val focused: StateFlow<ChannelItem?> = _focused

    /** Id de la dernière chaîne lancée, pour redonner le focus au retour du lecteur. */
    var lastPlayedChannelId: Long = -1L

    /** Vrai pendant le passage en plein écran : l'aperçu ne doit pas couper le flux. */
    var handingOffToFullscreen = false

    /**
     * La liste reprend le focus seulement au premier lancement et au retour du
     * plein écran, jamais quand on change d'onglet.
     */
    private var focusRestorePending = true

    fun consumeFocusRestore(): Boolean {
        val pending = focusRestorePending
        focusRestorePending = false
        return pending
    }

    private var previewJob: Job? = null

    @OptIn(ExperimentalCoroutinesApi::class)
    val groups: StateFlow<List<GroupRow>> = repo.activePlaylistId.flatMapLatest { id ->
        if (id == PlaylistRepository.NO_PLAYLIST) flowOf(emptyList())
        else combine(repo.groups(id), repo.favoriteCount(id), repo.hiddenGroups(id, GroupKind.LIVE)) {
                all: List<GroupEntity>, favs: Int, hidden: Set<String> ->
            // Catégories masquées : ni dans la liste, ni dans le total de « Toutes les chaînes ».
            val groups = all.filter { it.name !in hidden }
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

    /** Titre du programme en cours pour chaque chaîne (clé EPG → programme). */
    @OptIn(ExperimentalCoroutinesApi::class)
    val nowPlaying: StateFlow<Map<String, ProgrammeEntity>> = repo.activePlaylistId.flatMapLatest { id ->
        if (id == PlaylistRepository.NO_PLAYLIST) flowOf(emptyMap()) else epg.nowPlaying(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    @OptIn(ExperimentalCoroutinesApi::class)
    val focusedProgrammes: StateFlow<List<ProgrammeEntity>> =
        combine(repo.activePlaylistId, _focused) { id, c -> id to c }
            .flatMapLatest { (id, channel) ->
                val key = channel?.let(epg::channelKey)
                if (key == null) flowOf(emptyList()) else epg.upcoming(id, key, limit = 3)
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        // Groupe mémorisé disparu (playlist mise à jour) : retour sur « Toutes les chaînes ».
        viewModelScope.launch {
            groups.collect { list ->
                if (list.isNotEmpty() && list.none { it.key == _selectedGroup.value }) selectGroup(GroupKey.ALL)
            }
        }
        // Changement de playlist active : on revient sur « Toutes les chaînes ».
        viewModelScope.launch {
            var previous = repo.activePlaylistId.value
            repo.activePlaylistId.collect { id ->
                if (id != previous) {
                    previous = id
                    _selectedGroup.value = GroupKey.ALL
                    _focused.value = null
                    controller.stop()
                }
            }
        }
    }

    fun channelKey(channel: ChannelItem): String? = epg.channelKey(channel)

    /** Affichage « guide » : frise des programmes de chaque chaîne (réglage). */
    val guideMode: StateFlow<Boolean> = repo.guideMode

    /** Programmes de chaque chaîne autour de maintenant, seulement en affichage « guide ». */
    @OptIn(ExperimentalCoroutinesApi::class)
    val guide: StateFlow<Map<String, List<ProgrammeEntity>>> =
        combine(repo.activePlaylistId, repo.guideMode) { id, on -> id to on }
            .flatMapLatest { (id, on) ->
                if (!on || id == PlaylistRepository.NO_PLAYLIST) flowOf(emptyMap())
                else epg.window(id, beforeMs = GUIDE_BEFORE_MS, afterMs = GUIDE_AFTER_MS)
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    fun selectGroup(key: String) {
        if (_selectedGroup.value == key) return
        _selectedGroup.value = key
        repo.lastGroup = key
    }

    /**
     * Focus sur une chaîne : seules les infos (programme, résumé) suivent. L'aperçu
     * vidéo ne change pas tant qu'on n'appuie pas sur OK.
     */
    fun onChannelFocused(channel: ChannelItem) {
        if (_focused.value?.id == channel.id) return
        _focused.value = channel
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            delay(EPG_FETCH_DELAY_MS)
            epg.ensureShortEpg(playlistId.value, channel)
        }
    }

    /**
     * OK sur une chaîne : la lance en aperçu ; si elle y est déjà, renvoie vrai pour
     * passer en plein écran (sans relancer le flux).
     */
    fun onChannelClicked(channel: ChannelItem): Boolean {
        val current = controller.channel.value
        if (current?.id == channel.id && controller.status.value != PlaybackStatus.FAILED) {
            lastPlayedChannelId = channel.id
            handingOffToFullscreen = true
            return true
        }
        controller.play(channel)
        return false
    }

    /**
     * ▶ dans la liste : plein écran sur la chaîne en aperçu, où que soit la sélection.
     * Renvoie (chaîne, groupe à zapper) ou null s'il n'y a pas d'aperçu en cours.
     */
    fun fullscreenFromPreview(): Pair<Long, String>? {
        val current = controller.channel.value ?: return null
        if (controller.status.value == PlaybackStatus.FAILED) return null
        // Aperçu lancé depuis un autre groupe : on zappe alors dans « Toutes les chaînes ».
        val inGroup = channels.value?.any { it.id == current.id } == true
        lastPlayedChannelId = current.id
        handingOffToFullscreen = true
        return current.id to (if (inGroup) _selectedGroup.value else GroupKey.ALL)
    }

    /** Retour du plein écran : la liste se recale sur la chaîne regardée (on a pu zapper). */
    fun onReturnFromFullscreen() {
        if (!handingOffToFullscreen) return
        handingOffToFullscreen = false
        focusRestorePending = true
        controller.channel.value?.let {
            lastPlayedChannelId = it.id
            _focused.value = it
        }
    }

    fun stopPreview() {
        previewJob?.cancel()
        if (!handingOffToFullscreen) controller.stop()
    }

    fun toggleFavorite(channel: ChannelItem) {
        val id = playlistId.value
        viewModelScope.launch { repo.toggleFavorite(id, channel) }
    }

    private val _refreshFailed = MutableStateFlow(false)
    val refreshFailed: StateFlow<Boolean> = _refreshFailed

    /**
     * Bouton « Actualiser » de la barre du haut : playlist, films, séries puis guide TV.
     * Lancé dans la portée de l'app pour continuer même si on change d'écran.
     */
    fun refreshActive() {
        val id = playlistId.value
        if (id == PlaylistRepository.NO_PLAYLIST) return
        _refreshFailed.value = false
        appScope.launch {
            runCatching { repo.refresh(id) }.onFailure { _refreshFailed.value = true }
        }
    }

    fun addDemoPlaylist(onError: (Throwable) -> Unit) {
        viewModelScope.launch {
            runCatching { repo.addM3u(PlaylistRepository.DEMO_NAME, PlaylistRepository.DEMO_URL, null) }
                .onFailure(onError)
        }
    }

    companion object {
        /** Fenêtre de la frise « guide » : un peu avant maintenant, et les heures qui suivent. */
        const val GUIDE_BEFORE_MS = 60 * 60_000L
        const val GUIDE_AFTER_MS = 4 * 3_600_000L
        private const val EPG_FETCH_DELAY_MS = 400L
    }
}
