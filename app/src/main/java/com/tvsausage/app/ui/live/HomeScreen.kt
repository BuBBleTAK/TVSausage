package com.tvsausage.app.ui.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import android.text.format.DateUtils
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.clipToBounds
import com.tvsausage.app.ui.components.rememberGroupsState
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.DrawerValue
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.ModalNavigationDrawer
import androidx.tv.material3.NavigationDrawerItem
import androidx.tv.material3.NavigationDrawerScope
import androidx.tv.material3.Text
import androidx.tv.material3.NavigationDrawerItemDefaults
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import com.tvsausage.app.ui.theme.Asphalt
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.SunsetPink
import com.tvsausage.app.ui.theme.TextMuted
import com.tvsausage.app.ui.theme.sunsetFocus
import androidx.tv.material3.rememberDrawerState
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.ui.components.AppIcons
import com.tvsausage.app.ui.components.requestFocusSoon
import com.tvsausage.app.ui.settings.SettingsScreen
import com.tvsausage.app.ui.theme.Brand
import com.tvsausage.app.ui.vod.MediaBrowserScreen
import com.tvsausage.app.ui.vod.MediaViewModel

private enum class Section { LIVE, MOVIES, SERIES, SETTINGS }

/**
 * Accueil : rail de navigation à gauche (déplié quand il a le focus), puis la
 * section choisie (groupes repliables + contenu).
 */
@Composable
fun HomeScreen(
    onPlay: (playlistId: Long, channelId: Long, group: String) -> Unit,
    onAddPlaylist: () -> Unit,
    onOpenMovie: (id: Long) -> Unit,
    onOpenSeries: (id: Long) -> Unit,
    onSearch: (kind: String) -> Unit = {},
    initialTab: Int? = null,
) {
    val container = LocalContext.current.appContainer
    val liveVm: LiveViewModel = viewModel { LiveViewModel(container) }
    val moviesVm: MediaViewModel = viewModel(key = "vod") { MediaViewModel(container, MediaKind.VOD) }
    val seriesVm: MediaViewModel = viewModel(key = "series") { MediaViewModel(container, MediaKind.SERIES) }
    val refreshing by liveVm.refreshing.collectAsStateWithLifecycle()
    val epgLoading by liveVm.epgLoading.collectAsStateWithLifecycle()
    val refreshFailed by liveVm.refreshFailed.collectAsStateWithLifecycle()
    val playlistId by liveVm.playlistId.collectAsStateWithLifecycle()
    val playlists by liveVm.playlists.collectAsStateWithLifecycle()
    val lastRefresh = playlists?.firstOrNull { it.id == playlistId }?.lastRefresh ?: 0L
    // Horloge à la minute, pour que « il y a 5 minutes » reste juste.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            now = System.currentTimeMillis()
        }
    }

    var sectionIndex by rememberSaveable { mutableIntStateOf(initialTab ?: container.playlists.lastSection) }
    val section = Section.entries[sectionIndex]
    var drawerHasFocus by remember { mutableStateOf(false) }
    // Incrémenté quand on choisit une section dans le rail : le focus part alors sur son premier élément.
    var sectionPicked by remember { mutableIntStateOf(0) }
    val drawerFocus = remember { FocusRequester() }
    val groupsFocus = remember { FocusRequester() }
    val groupsState = rememberGroupsState(groupsFocus)
    // Premier élément du contenu (chaîne, film, série) de la section affichée.
    val contentFocus = remember { FocusRequester() }

    // Dans le contenu, le rail est entièrement masqué ; il réapparaît (replié) dans les
    // groupes, et se déplie quand il prend le focus.
    val railVisible = drawerHasFocus || !groupsState.contentFocused

    LaunchedEffect(sectionPicked) {
        if (sectionPicked == 0 || section == Section.SETTINGS) return@LaunchedEffect
        // La liste se charge en tâche de fond : on réessaie jusqu'à ce que le premier élément existe.
        repeat(40) {
            withFrameNanos { }
            runCatching { contentFocus.requestFocus() }
            withFrameNanos { }
            if (groupsState.contentFocused) return@LaunchedEffect
            delay(50)
        }
        // Section vide : on se rabat sur les groupes.
        runCatching { groupsFocus.requestFocus() }
    }

    // Rail déplié dès qu'il a le focus. Géré ici plutôt que laissé au seul NavigationDrawer :
    // au premier lancement, le focus initial y arrivait sans que le rail se déplie.
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    LaunchedEffect(drawerHasFocus) {
        drawerState.setValue(if (drawerHasFocus) DrawerValue.Open else DrawerValue.Closed)
    }
    // Au lancement de l'app (pas au retour d'un lecteur), on part du rail, sur la section en cours.
    var startupFocusDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (startupFocusDone) return@LaunchedEffect
        startupFocusDone = true
        drawerFocus.requestFocusSoon()
        if (drawerHasFocus) drawerState.setValue(DrawerValue.Open)
    }

    // Retour : contenu → groupes → rail → Android quitte l'app.
    BackHandler(enabled = !drawerHasFocus) {
        if (groupsState.contentFocused) groupsState.open() else runCatching { drawerFocus.requestFocus() }
    }

    // Rail superposé au contenu (et non poussant le contenu) : en se dépliant, il ne force
    // plus le recalcul de tout l'écran à chaque image de l'animation.
    ModalNavigationDrawer(
        modifier = Modifier.fillMaxSize(),
        drawerState = drawerState,
        scrimBrush = Brush.horizontalGradient(listOf(NightInk.copy(alpha = 0.92f), NightInk.copy(alpha = 0.55f))),
        drawerContent = { value ->
            Column(
                Modifier
                    .fillMaxHeight()
                    // Rail masqué (largeur nulle) quand on parcourt le contenu.
                    .then(if (railVisible) Modifier.padding(horizontal = 10.dp, vertical = 20.dp) else Modifier.width(0.dp))
                    .clipToBounds()
                    .testTag("rail")
                    .onFocusChanged { drawerHasFocus = it.hasFocus },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // Logo en haut à gauche : le repère seul quand le rail est replié, avec le nom quand il est déplié.
                Row(
                    Modifier.padding(start = 6.dp, bottom = 22.dp).height(44.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(painterResource(R.drawable.logo_mark), contentDescription = null, modifier = Modifier.size(44.dp))
                    if (value == DrawerValue.Open) {
                        Spacer(Modifier.width(10.dp))
                        Image(
                            painterResource(R.drawable.logo_wordmark),
                            contentDescription = stringResource(R.string.app_name),
                            modifier = Modifier.height(22.dp),
                        )
                    }
                }
                fun pick(target: Section) {
                    sectionIndex = target.ordinal
                    container.playlists.lastSection = target.ordinal
                    sectionPicked++
                }
                RailItem(
                    selected = section == Section.LIVE, icon = AppIcons.Tv, label = stringResource(R.string.tab_live),
                    onClick = { pick(Section.LIVE) },
                    modifier = if (section == Section.LIVE) Modifier.focusRequester(drawerFocus) else Modifier,
                )
                RailItem(
                    selected = section == Section.MOVIES, icon = AppIcons.Movie, label = stringResource(R.string.tab_movies),
                    onClick = { pick(Section.MOVIES) },
                    modifier = if (section == Section.MOVIES) Modifier.focusRequester(drawerFocus) else Modifier,
                )
                RailItem(
                    selected = section == Section.SERIES, icon = AppIcons.Series, label = stringResource(R.string.tab_series),
                    onClick = { pick(Section.SERIES) },
                    modifier = if (section == Section.SERIES) Modifier.focusRequester(drawerFocus) else Modifier,
                )
                Spacer(Modifier.weight(1f))
                RailItem(
                    selected = false,
                    icon = Icons.Filled.Refresh,
                    label = stringResource(R.string.refresh),
                    enabled = playlistId != PlaylistRepository.NO_PLAYLIST && !refreshing,
                    onClick = liveVm::refreshActive,
                )
                // État de l'actualisation, sous le bouton (dans le bouton, il était tronqué).
                val refreshState = when {
                    refreshing -> stringResource(R.string.refreshing)
                    epgLoading -> stringResource(R.string.epg_loading)
                    refreshFailed -> stringResource(R.string.refresh_failed)
                    lastRefresh > 0 -> DateUtils.getRelativeTimeSpanString(
                        lastRefresh, now, DateUtils.MINUTE_IN_MILLIS,
                    ).toString()
                    else -> null
                }
                if (value == DrawerValue.Open && refreshState != null) {
                    Text(
                        refreshState,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 54.dp, end = 12.dp).width(160.dp),
                    )
                }
                RailItem(
                    selected = section == Section.SETTINGS, icon = Icons.Filled.Settings,
                    label = stringResource(R.string.tab_settings),
                    onClick = { pick(Section.SETTINGS) },
                    modifier = if (section == Section.SETTINGS) Modifier.focusRequester(drawerFocus) else Modifier,
                )
            }
        },
    ) {
        // Le rail superposé ne réserve pas sa place : on décale le contenu de la largeur du rail replié
        // (rien quand le rail est masqué, dans le contenu).
        val railSpace = if (railVisible) NavigationDrawerItemDefaults.CollapsedDrawerItemWidth + 20.dp else 0.dp
        Box(Modifier.fillMaxSize().padding(start = railSpace)) {
            when (section) {
                Section.LIVE -> LiveScreen(
                    vm = liveVm, onPlay = onPlay, onAddPlaylist = onAddPlaylist,
                    groupsState = groupsState, contentFocus = contentFocus,
                )
                Section.MOVIES -> MediaBrowserScreen(
                    vm = moviesVm, onOpen = onOpenMovie, groupsState = groupsState, contentFocus = contentFocus,
                    onSearch = { onSearch(MediaKind.VOD) },
                )
                Section.SERIES -> MediaBrowserScreen(
                    vm = seriesVm, onOpen = onOpenSeries, groupsState = groupsState, contentFocus = contentFocus,
                    onSearch = { onSearch(MediaKind.SERIES) },
                )
                Section.SETTINGS -> Box(Modifier.padding(horizontal = 32.dp, vertical = 24.dp)) {
                    SettingsScreen(onAddPlaylist = onAddPlaylist)
                }
            }
        }
    }
}

@Composable
private fun NavigationDrawerScope.RailItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    enabled: Boolean = true,
) {
    NavigationDrawerItem(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        // Focus : pilule coucher de soleil ; section active : fond asphalte et icône rose.
        modifier = modifier.sunsetFocus(),
        shape = NavigationDrawerItemDefaults.shape(CircleShape),
        colors = NavigationDrawerItemDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Sand,
            inactiveContentColor = TextMuted,
            focusedContainerColor = Color.Transparent,
            focusedContentColor = NightInk,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = NightInk,
            selectedContainerColor = Asphalt,
            selectedContentColor = SunsetPink,
            focusedSelectedContainerColor = Color.Transparent,
            focusedSelectedContentColor = NightInk,
            pressedSelectedContainerColor = Color.Transparent,
            pressedSelectedContentColor = NightInk,
        ),
        leadingContent = { Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp)) },
        supportingContent = supporting?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    ) {
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun CenteredMessage(text: String) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(0.dp))
    }
}
