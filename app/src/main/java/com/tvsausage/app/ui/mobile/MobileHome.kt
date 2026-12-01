package com.tvsausage.app.ui.mobile

import com.tvsausage.app.ui.components.rememberGuideWindow
import com.tvsausage.app.ui.components.GuideWindow
import com.tvsausage.app.ui.components.GuideTimeHeader
import com.tvsausage.app.ui.components.GuideTimeline
import com.tvsausage.app.ui.player.PlayerViewModel
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import android.app.Application
import com.tvsausage.app.ui.components.showFavoriteToast
import android.text.format.DateUtils
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.data.db.ProgrammeEntity
import com.tvsausage.app.ui.components.AppIcons
import com.tvsausage.app.ui.components.ChannelLogo
import com.tvsausage.app.ui.components.ProgressLine
import com.tvsausage.app.ui.components.SunsetTitle
import com.tvsausage.app.ui.components.progress
import com.tvsausage.app.ui.live.LiveViewModel
import com.tvsausage.app.ui.settings.SettingsScreen
import com.tvsausage.app.ui.theme.NeonCyan
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.SunsetPink
import com.tvsausage.app.ui.theme.TextMuted
import com.tvsausage.app.ui.vod.MediaViewModel
import kotlinx.coroutines.delay

private enum class Tab(val icon: ImageVector, val label: Int) {
    LIVE(AppIcons.Tv, R.string.tab_live),
    MOVIES(AppIcons.Movie, R.string.tab_movies),
    SERIES(AppIcons.Series, R.string.tab_series),
    SETTINGS(Icons.Filled.Settings, R.string.tab_settings),
}

/**
 * Accueil de la version mobile : logo et actions en haut, onglets en bas
 * (TV, Films, Séries, Réglages). L'onglet choisi est mémorisé, comme sur la TV.
 */
@Composable
fun MobileHome(
    onAddPlaylist: () -> Unit,
    onCategories: () -> Unit = {},
    onOpenMovie: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onSearch: (kind: String) -> Unit,
    initialTab: Int? = null,
) {
    val container = LocalContext.current.appContainer
    val liveVm: LiveViewModel = viewModel { LiveViewModel(container) }
    val moviesVm: MediaViewModel = viewModel(key = "vod") { MediaViewModel(container, MediaKind.VOD) }
    val seriesVm: MediaViewModel = viewModel(key = "series") { MediaViewModel(container, MediaKind.SERIES) }
    var tabIndex by rememberSaveable { mutableIntStateOf((initialTab ?: container.playlists.lastSection).coerceIn(0, Tab.entries.size - 1)) }
    val tab = Tab.entries[tabIndex]

    // --- Chaîne regardée : aperçu en haut en portrait, plein écran en paysage.
    val app = LocalContext.current.applicationContext as Application
    val playlistId by liveVm.playlistId.collectAsStateWithLifecycle()
    var watchGroup by rememberSaveable { mutableStateOf<String?>(null) }
    var watchChannel by rememberSaveable { mutableLongStateOf(-1L) }
    var watchToken by remember { mutableIntStateOf(0) }
    val watchVm: PlayerViewModel? = watchGroup?.let { group ->
        viewModel(key = "mobile-live-$playlistId-$group") { PlayerViewModel(app, playlistId, group, watchChannel) }
    }
    val watching = watchVm != null && tab == Tab.LIVE
    val orientation = rememberPlayerOrientation()
    val landscape = isLandscape()

    fun watch(channelId: Long, group: String) {
        watchChannel = channelId
        watchGroup = group
        watchToken++
    }
    fun stopWatching() {
        liveVm.controller.stop()
        watchGroup = null
        orientation.release()
    }
    // Chaîne choisie dans un groupe déjà ouvert : le lecteur existe déjà, on change de chaîne.
    LaunchedEffect(watchToken) { if (watchToken > 0) watchVm?.playChannel(watchChannel) }

    if (watching) {
        PlaybackWindow(immersive = landscape)
        PauseWhenStopped(onStop = { liveVm.controller.pause() }, onRestart = { liveVm.controller.resume() })
        DisposableEffect(Unit) {
            // Image figée (décodeur matériel) : bascule automatique sur le décodeur logiciel.
            liveVm.controller.stallWatchdog = true
            onDispose { liveVm.controller.stallWatchdog = false }
        }
    }
    if (watching && landscape && watchVm != null) {
        // Paysage : plein écran ; Retour ou le bouton repassent en portrait (aperçu).
        MobileLiveFullscreen(
            vm = watchVm,
            onToggleOrientation = { orientation.force(false) },
            onExit = { orientation.force(false) },
        )
        return
    }
    // Portrait : Retour ferme d'abord l'aperçu.
    BackHandler(enabled = watching) { stopWatching() }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            // Pendant l'aperçu, la vidéo prend le haut de l'écran.
            if (!watching) MobileTopBar(
                vm = liveVm,
                onSearch = when (tab) {
                    Tab.MOVIES -> ({ onSearch(MediaKind.VOD) })
                    Tab.SERIES -> ({ onSearch(MediaKind.SERIES) })
                    else -> null
                },
            )
        },
        bottomBar = {
            NavigationBar(containerColor = NightInk.copy(alpha = 0.94f)) {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = t == tab,
                        onClick = {
                            if (t != Tab.LIVE && watchGroup != null) stopWatching()
                            tabIndex = t.ordinal
                            container.playlists.lastSection = t.ordinal
                        },
                        icon = { Icon(t.icon, contentDescription = null) },
                        label = { Text(stringResource(t.label), maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = NightInk,
                            selectedTextColor = SunsetPink,
                            indicatorColor = SunsetPink,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                Tab.LIVE -> MobileLiveTab(
                    vm = liveVm,
                    onPlay = { _, channelId, group -> watch(channelId, group) },
                    onAddPlaylist = onAddPlaylist,
                    preview = if (watching && watchVm != null) {
                        {
                            MobileLivePreview(
                                vm = watchVm,
                                onToggleOrientation = { orientation.force(true) },
                                onClose = ::stopWatching,
                            )
                        }
                    } else null,
                )
                Tab.MOVIES -> MobileMediaTab(moviesVm, onOpenMovie)
                Tab.SERIES -> MobileMediaTab(seriesVm, onOpenSeries)
                Tab.SETTINGS -> Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    SettingsScreen(onAddPlaylist = onAddPlaylist, onManageCategories = onCategories)
                }
            }
        }
    }
}

/** Barre du haut : logo, temps depuis la dernière actualisation, recherche et actualisation. */
@Composable
private fun MobileTopBar(vm: LiveViewModel, onSearch: (() -> Unit)?) {
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val epgLoading by vm.epgLoading.collectAsStateWithLifecycle()
    val refreshFailed by vm.refreshFailed.collectAsStateWithLifecycle()
    val playlistId by vm.playlistId.collectAsStateWithLifecycle()
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val lastRefresh = playlists?.firstOrNull { it.id == playlistId }?.lastRefresh ?: 0L
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }
    val status = when {
        refreshing -> stringResource(R.string.refreshing)
        epgLoading -> stringResource(R.string.epg_loading)
        refreshFailed -> stringResource(R.string.refresh_failed)
        lastRefresh > 0 -> DateUtils.getRelativeTimeSpanString(lastRefresh, now, DateUtils.MINUTE_IN_MILLIS).toString()
        else -> null
    }

    Row(
        Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.logo_mark), contentDescription = null, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Image(
                painterResource(R.drawable.logo_wordmark),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.height(20.dp),
            )
            if (status != null) {
                Text(
                    status,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (onSearch != null) {
            IconButton(onClick = onSearch) {
                Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search), tint = NeonCyan)
            }
        }
        if (refreshing) {
            Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(22.dp), color = SunsetPink, strokeWidth = 2.dp)
            }
        } else {
            IconButton(onClick = vm::refreshActive, enabled = playlistId != PlaylistRepository.NO_PLAYLIST) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.refresh), tint = Sand)
            }
        }
    }
}

// ---------------------------------------------------------------- TV en direct

@Composable
private fun MobileLiveTab(
    vm: LiveViewModel,
    onPlay: (playlistId: Long, channelId: Long, group: String) -> Unit,
    onAddPlaylist: () -> Unit,
    preview: (@Composable () -> Unit)? = null,
) {
    val playlistId by vm.playlistId.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val selectedGroup by vm.selectedGroup.collectAsStateWithLifecycle()
    val channels by vm.channels.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val playing by vm.controller.channel.collectAsStateWithLifecycle()
    val guideOn by vm.guideMode.collectAsStateWithLifecycle()
    val guideData by vm.guide.collectAsStateWithLifecycle()
    val guideWindow = rememberGuideWindow(MOBILE_GUIDE_SPAN_MS)

    if (playlistId == PlaylistRepository.NO_PLAYLIST) {
        MobileWelcome(vm, onAddPlaylist)
        return
    }

    val allLabel = stringResource(R.string.group_all)
    val favLabel = stringResource(R.string.group_favorites)
    val otherLabel = stringResource(R.string.group_uncategorized)
    val entries = groups.map { g ->
        val label = when (g.key) {
            GroupKey.ALL -> allLabel
            GroupKey.FAVORITES -> favLabel
            else -> g.name?.ifEmpty { null } ?: otherLabel
        }
        ChipEntry(g.key, label, g.count)
    }

    Column(Modifier.fillMaxSize()) {
        // Chaîne en cours en haut ; la liste en dessous reste utilisable pour changer de chaîne.
        preview?.invoke()
        GroupChips(entries, selectedGroup, vm::selectGroup, Modifier.padding(vertical = 8.dp))
        val list = channels
        when {
            list == null -> MobileMessage(stringResource(R.string.loading))
            list.isEmpty() -> MobileMessage(
                stringResource(if (selectedGroup == GroupKey.FAVORITES) R.string.hint_favorite else R.string.no_channels),
            )
            else -> {
                val listState = rememberLazyListState()
                LaunchedEffect(selectedGroup) { listState.scrollToItem(0) }
                if (guideOn) MobileGuideHeader(guideWindow)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(list, key = { it.id }) { channel ->
                        MobileChannelRow(
                            channel = channel,
                            now = vm.channelKey(channel)?.let { nowPlaying[it] },
                            onClick = {
                                vm.lastPlayedChannelId = channel.id
                                onPlay(playlistId, channel.id, selectedGroup)
                            },
                            onLongClick = {
                                vm.toggleFavorite(channel)
                                showFavoriteToast(context, !channel.favorite)
                            },
                            highlighted = preview != null && playing?.id == channel.id,
                            guide = if (guideOn) vm.channelKey(channel)?.let { guideData[it] }.orEmpty() else null,
                            guideWindow = guideWindow,
                        )
                    }
                }
            }
        }
    }
}

/** Chaîne : logo, nom, programme en cours et sa progression. Appui long : favori. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MobileChannelRow(
    channel: ChannelItem,
    now: ProgrammeEntity?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    guide: List<ProgrammeEntity>? = null,
    guideWindow: GuideWindow? = null,
) {
    if (guide != null && guideWindow != null) {
        MobileGuideRow(channel, guide, guideWindow, onClick, onLongClick, modifier, highlighted)
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .then(if (highlighted) Modifier.padding(0.dp) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(channel.logo, channel.name, size = 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                channel.name,
                style = MaterialTheme.typography.titleSmall,
                color = if (highlighted) SunsetPink else Sand,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (now != null) {
                Text(
                    now.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                ProgressLine(now.progress(), Modifier.fillMaxWidth().padding(top = 5.dp).height(3.dp))
            }
        }
        if (channel.favorite) {
            Spacer(Modifier.width(10.dp))
            Icon(Icons.Filled.Star, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun MobileWelcome(vm: LiveViewModel, onAddPlaylist: () -> Unit) {
    var demoLoading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.logo_mark), contentDescription = null, modifier = Modifier.size(96.dp))
        Spacer(Modifier.height(16.dp))
        SunsetTitle(stringResource(R.string.welcome_title), MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.welcome_text),
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        SunsetButton(stringResource(R.string.add_playlist), onAddPlaylist, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        OutlinePillButton(
            text = if (demoLoading) stringResource(R.string.refreshing) else stringResource(R.string.add_demo_playlist),
            onClick = {
                if (demoLoading) return@OutlinePillButton
                demoLoading = true
                error = null
                vm.addDemoPlaylist { e -> demoLoading = false; error = e.message ?: e.javaClass.simpleName }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.error_load_failed, it), color = MaterialTheme.colorScheme.error)
        }
    }
}

// ---------------------------------------------------------------- Films / séries

@Composable
private fun MobileMediaTab(vm: MediaViewModel, onOpen: (Long) -> Unit) {
    val playlistId by vm.playlistId.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val selected by vm.selectedGroup.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()

    if (playlistId == PlaylistRepository.NO_PLAYLIST) {
        MobileMessage(stringResource(R.string.welcome_text))
        return
    }
    if (groups.isEmpty()) {
        MobileMessage(stringResource(if (vm.kind == MediaKind.VOD) R.string.no_vod else R.string.no_series))
        return
    }
    val allLabel = stringResource(if (vm.kind == MediaKind.VOD) R.string.group_all_movies else R.string.group_all_series)
    val recentLabel = stringResource(R.string.group_recent)
    val continueLabel = stringResource(R.string.group_continue)
    val favLabel = stringResource(R.string.group_favorites)
    val otherLabel = stringResource(R.string.group_uncategorized)
    val context = LocalContext.current
    val entries = groups.map { g ->
        val label = when (g.key) {
            GroupKey.ALL -> allLabel
            GroupKey.RECENT -> recentLabel
            GroupKey.CONTINUE -> continueLabel
            GroupKey.FAVORITES -> favLabel
            else -> g.name?.ifEmpty { null } ?: otherLabel
        }
        ChipEntry(g.key, label, g.count)
    }

    Column(Modifier.fillMaxSize()) {
        GroupChips(entries, selected, vm::selectGroup, Modifier.padding(vertical = 8.dp))
        val list = items
        when {
            list == null -> MobileMessage(stringResource(R.string.loading))
            list.isEmpty() -> MobileMessage(stringResource(R.string.no_items))
            else -> {
                val gridState = rememberLazyGridState()
                LaunchedEffect(selected) { gridState.scrollToItem(0) }
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(list, key = { it.id }) { item ->
                        MobilePoster(
                            item,
                            onClick = { vm.onOpen(item.id); onOpen(item.id) },
                            // Appui long : favori.
                            onLongClick = { vm.toggleFavorite(item.id) { added -> showFavoriteToast(context, added) } },
                        )
                    }
                }
            }
        }
    }
}

private val MOBILE_GUIDE_NAME_WIDTH = 96.dp

/** Ligne du mode « guide » : logo, nom sur deux lignes (colonne réduite), frise des programmes. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MobileGuideRow(
    channel: ChannelItem,
    programmes: List<ProgrammeEntity>,
    window: GuideWindow,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier,
    highlighted: Boolean,
) {
    Row(
        modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(channel.logo, channel.name, size = 32.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            channel.name,
            style = MaterialTheme.typography.labelMedium,
            color = if (highlighted) SunsetPink else Sand,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(MOBILE_GUIDE_NAME_WIDTH),
        )
        Spacer(Modifier.width(10.dp))
        GuideTimeline(
            programmes = programmes,
            window = window,
            emptyText = stringResource(R.string.epg_none),
            modifier = Modifier.weight(1f).height(40.dp),
        )
    }
}

/** Graduations au-dessus de la liste, alignées sur la frise des lignes. */
@Composable
private fun MobileGuideHeader(window: GuideWindow) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Spacer(Modifier.width(32.dp + 10.dp + MOBILE_GUIDE_NAME_WIDTH + 10.dp))
        GuideTimeHeader(window, Modifier.weight(1f).height(16.dp), labelWidth = 40.dp)
    }
}

/** Durée couverte par la frise sur téléphone (2 h 30, dont la demi-heure précédente). */
private const val MOBILE_GUIDE_SPAN_MS = 5 * 30 * 60_000L
