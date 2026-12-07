package com.tvsausage.app.ui.vod

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import com.tvsausage.app.ui.components.showFavoriteToast
import com.tvsausage.app.ui.components.SectionHeader
import com.tvsausage.app.ui.components.SunsetTitle
import com.tvsausage.app.ui.theme.GlassInk
import com.tvsausage.app.ui.theme.NeonCyan
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.GoldenHour
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.Border
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.data.db.PosterItem
import com.tvsausage.app.ui.components.GroupEntry
import com.tvsausage.app.ui.components.GroupsColumn
import com.tvsausage.app.ui.components.GroupsState
import com.tvsausage.app.ui.components.leftOpensGroups
import com.tvsausage.app.ui.components.requestFocusSoon
import com.tvsausage.app.ui.live.CenteredMessage
import com.tvsausage.app.ui.theme.Background
import java.util.Locale

/**
 * Films ou séries : groupes repliables à gauche, grand aperçu de l'élément survolé
 * en haut (image de fond, résumé, casting), affiches en rangées en dessous.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MediaBrowserScreen(
    vm: MediaViewModel,
    onOpen: (id: Long) -> Unit,
    groupsState: GroupsState,
    contentFocus: FocusRequester,
    onSearch: () -> Unit = {},
) {
    val playlistId by vm.playlistId.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val selected by vm.selectedGroup.collectAsStateWithLifecycle()
    val items by vm.items.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()
    val focusedId by vm.focusedId.collectAsStateWithLifecycle()
    // OK sur un groupe : la sélection passe sur la première affiche.
    val firstItemFocus = contentFocus
    // ▲ depuis la première rangée d'affiches : la loupe (en haut à droite, hors de l'axe vertical).
    val searchFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Mur d'affiches (réglage) : pas de grand aperçu, plusieurs rangées d'affiches.
    val posterWall by context.appContainer.playlists.posterWall.collectAsStateWithLifecycle()

    if (playlistId == PlaylistRepository.NO_PLAYLIST) {
        CenteredMessage(stringResource(R.string.welcome_text))
        return
    }
    if (groups.isEmpty()) {
        CenteredMessage(stringResource(if (vm.kind == MediaKind.VOD) R.string.no_vod else R.string.no_series))
        return
    }

    val allLabel = stringResource(if (vm.kind == MediaKind.VOD) R.string.group_all_movies else R.string.group_all_series)
    val recentLabel = stringResource(R.string.group_recent)
    val continueLabel = stringResource(R.string.group_continue)
    val favLabel = stringResource(R.string.group_favorites)
    val otherLabel = stringResource(R.string.group_uncategorized)
    val entries = groups.map { group ->
        val label = when (group.key) {
            GroupKey.ALL -> allLabel
            GroupKey.RECENT -> recentLabel
            GroupKey.CONTINUE -> continueLabel
            GroupKey.FAVORITES -> favLabel
            else -> group.name?.ifEmpty { null } ?: otherLabel
        }
        GroupEntry(group.key, label, group.count, starred = group.key == GroupKey.FAVORITES)
    }
    val selectedLabel = entries.firstOrNull { it.key == selected }?.label.orEmpty()

    Row(Modifier.fillMaxSize()) {
        GroupsColumn(
            groups = entries,
            selectedKey = selected,
            onSelect = vm::selectGroup,
            state = groupsState,
            onConfirm = { scope.launch { firstItemFocus.requestFocusSoon() } },
        )
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (!posterWall) HeroBackdrop(focused?.backdrop ?: focused?.poster)
            // Loupe en haut à droite : recherche par titre.
            IconButton(
                onClick = onSearch,
                colors = IconButtonDefaults.colors(
                    containerColor = GlassInk,
                    contentColor = NeonCyan,
                    focusedContainerColor = NeonCyan,
                    focusedContentColor = NightInk,
                ),
                border = IconButtonDefaults.border(
                    border = Border(BorderStroke(1.5.dp, NeonCyan.copy(alpha = 0.7f)), shape = CircleShape),
                    focusedBorder = Border.None,
                ),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 24.dp, end = 32.dp)
                    .focusRequester(searchFocus),
            ) {
                Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search))
            }
            Column(Modifier.fillMaxSize()) {
                if (!posterWall) {
                    HeroInfo(focused, Modifier.fillMaxWidth(0.62f).height(262.dp).padding(start = 40.dp, top = 28.dp))
                }
                val list = items
                SectionHeader(
                    title = selectedLabel,
                    counter = list?.takeIf { it.isNotEmpty() }?.let { l ->
                        val index = l.indexOfFirst { it.id == focusedId }
                        "${if (index >= 0) index + 1 else "–"} / ${l.size}"
                    },
                    // En mur d'affiches, l'en-tête monte en haut, à gauche de la loupe.
                    modifier = Modifier.fillMaxWidth().padding(
                        start = 40.dp,
                        end = if (posterWall) 104.dp else 32.dp,
                        top = if (posterWall) 26.dp else 0.dp,
                        bottom = if (posterWall) 0.dp else 6.dp,
                    ),
                )
                when {
                    list == null -> CenteredMessage(stringResource(R.string.loading))
                    list.isEmpty() -> CenteredMessage(stringResource(R.string.no_items))
                    else -> PosterGrid(
                        items = list,
                        groupKey = selected,
                        restoreId = vm.lastOpenedId,
                        shouldRestoreFocus = vm::consumeFocusRestore,
                        onFocused = vm::onFocused,
                        onOpen = { id -> vm.onOpen(id); onOpen(id) },
                        groupsState = groupsState,
                        firstItemFocus = firstItemFocus,
                        searchFocus = searchFocus,
                        onLongPress = { id -> vm.toggleFavorite(id) { added -> showFavoriteToast(context, added) } },
                        wallRows = if (posterWall) WALL_ROWS else 0,
                    )
                }
            }
        }
    }
}

/** Image de fond du haut de l'écran, fondue vers la gauche et vers le bas. */
@Composable
private fun HeroBackdrop(url: String?) {
    if (url.isNullOrBlank()) return
    Box(Modifier.fillMaxWidth().height(330.dp)) {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopEnd,
            modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.72f).fillMaxHeight(),
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.horizontalGradient(
                    0f to Background, 0.3f to Background, 0.62f to Background.copy(alpha = 0.55f), 1f to Color.Transparent,
                ),
            ),
        )
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(0.55f to Color.Transparent, 1f to Background),
            ),
        )
    }
}

@Composable
private fun HeroInfo(summary: MediaSummary?, modifier: Modifier) {
    Column(modifier) {
        if (summary == null) return@Column
        SunsetTitle(summary.name, MaterialTheme.typography.displaySmall, maxLines = 1)
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            summary.rating?.let {
                RatingBadge(it)
                Spacer(Modifier.width(12.dp))
            }
            Text(
                metaLine(summary.year, summary.durationSecs, null, summary.genre),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        summary.cast?.let { CreditLine(stringResource(R.string.details_cast), it) }
        summary.director?.let { CreditLine(stringResource(R.string.details_director), it) }
        summary.plot?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun CreditLine(label: String, value: String) {
    Row(Modifier.padding(top = 4.dp)) {
        Text(
            "${label.uppercase()}  ",
            style = MaterialTheme.typography.labelMedium,
            color = GoldenHour,
        )
        Text(value, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun PosterGrid(
    items: List<PosterItem>,
    groupKey: String,
    restoreId: Long,
    shouldRestoreFocus: () -> Boolean,
    onFocused: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    groupsState: GroupsState,
    firstItemFocus: FocusRequester,
    searchFocus: FocusRequester,
    onLongPress: (Long) -> Unit = {},
    wallRows: Int = 0,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    // Hauteur du titre sous l'affiche (deux lignes + marges, voir PosterCard), pour le calcul
    // de la taille des affiches du mur.
    val titleArea = with(density) { (MaterialTheme.typography.labelMedium.lineHeight * 2).toDp() } +
        POSTER_TITLE_TOP + POSTER_TITLE_BOTTOM
    // Mur d'affiches : largeur calculée pour que [wallRows] rangées entières tiennent en hauteur.
    val wallPosterWidth = if (wallRows > 0) {
        val rowHeight = (maxHeight - GRID_TOP - WALL_BOTTOM - GRID_ROW_GAP * (wallRows - 1)) / wallRows
        ((rowHeight - titleArea) * (2f / 3f)).coerceIn(56.dp, 140.dp)
    } else null
    val gridState = rememberLazyGridState()
    // Nombre de colonnes affichées : ◀ sur la première colonne ramène dans les groupes.
    // Plus grande valeur vue : quand seule la dernière rangée (incomplète) est affichée, le
    // nombre de colonnes visibles serait trop petit.
    val visibleColumns by remember {
        derivedStateOf { (gridState.layoutInfo.visibleItemsInfo.maxOfOrNull { it.column } ?: 0) + 1 }
    }
    var columns by remember(groupKey) { mutableIntStateOf(1) }
    if (visibleColumns > columns) columns = visibleColumns
    val restoreIndex = remember(groupKey) { items.indexOfFirst { it.id == restoreId } }
    val restoreFocus = remember { FocusRequester() }
    // ▲▼ gérés ici : la recherche de focus automatique de la grille, quand la rangée visée
    // n'est pas encore affichée, sélectionne son premier élément au lieu de celui du dessous.
    val itemFocus = remember(groupKey) { mutableMapOf<Int, FocusRequester>() }
    val scope = rememberCoroutineScope()

    // Un seul déplacement en attente à la fois : les appuis répétés pendant qu'une rangée
    // s'affiche sont ignorés (sinon ils s'empilent).
    var moving by remember { mutableStateOf(false) }

    /**
     * Défilement rangée par rangée : la rangée de l'affiche sélectionnée vient s'aligner en haut
     * de la zone des affiches (entière, titres compris, sans morceau de la rangée du dessus).
     * Remplace le défilement « pivot » qu'Android TV applique par défaut, qui laissait la rangée
     * du dessus à moitié visible et ramenait la grille en arrière.
     */
    val topPadding = with(density) { GRID_TOP.toPx() }
    val rowGap = with(density) { GRID_ROW_GAP.toPx() }
    val rowAlignedSpec = remember(topPadding, rowGap, wallRows) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val top = offset - topPadding
                if (wallRows == 0) return top
                // Mur d'affiches : on ne défile que si la rangée (titre compris) sort de l'écran,
                // d'une rangée exactement (hauteur réelle des cellules), pour garder des rangées entières.
                val cell = gridState.layoutInfo.visibleItemsInfo.firstOrNull()?.size?.height?.toFloat() ?: size
                val pitch = cell + rowGap
                return when {
                    top < 0f -> top
                    offset + cell > containerSize -> offset - (topPadding + (wallRows - 1) * pitch)
                    else -> 0f
                }
            }
        }
    }

    /** Sélectionne l'affiche [target] ; si sa rangée n'est pas encore composée, on l'affiche d'abord. */
    fun focusItem(target: Int, down: Boolean) {
        itemFocus[target]?.let { if (runCatching { it.requestFocus() }.isSuccess) return }
        if (moving) return
        moving = true
        scope.launch {
            try {
                val row = target / columns
                // En mur d'affiches, en descendant, la nouvelle rangée arrive en bas de l'écran.
                val firstRow = if (wallRows > 0 && down) (row - wallRows + 1).coerceAtLeast(0) else row
                gridState.scrollToItem(firstRow * columns)
                repeat(3) {
                    withFrameNanos { }
                    itemFocus[target]?.let { it.requestFocus(); return@launch }
                }
            } finally {
                moving = false
            }
        }
    }

    LaunchedEffect(groupKey) {
        if (restoreIndex >= 0 && shouldRestoreFocus()) {
            gridState.scrollToItem(restoreIndex)
            restoreFocus.requestFocusSoon()
        } else {
            gridState.scrollToItem(0)
        }
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides rowAlignedSpec) {
        LazyVerticalGrid(
            state = gridState,
            columns = wallPosterWidth?.let { GridCells.FixedSize(it) } ?: GridCells.Adaptive(minSize = 112.dp),
            contentPadding = PaddingValues(
                start = 40.dp,
                end = 32.dp,
                top = GRID_TOP,
                bottom = if (wallRows > 0) WALL_BOTTOM else 32.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            // 6 dp + la marge de 10 dp sous chaque titre (voir PosterCard).
            verticalArrangement = Arrangement.spacedBy(GRID_ROW_GAP),
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { groupsState.contentFocused = it.hasFocus }
                .focusRestorer(),
        ) {
            itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                val requester = remember { FocusRequester() }
                DisposableEffect(index, requester) {
                    itemFocus[index] = requester
                    onDispose { if (itemFocus[index] === requester) itemFocus.remove(index) }
                }
                PosterCard(
                    item = item,
                    onClick = { onOpen(item.id) },
                    onLongClick = { onLongPress(item.id) },
                    modifier = Modifier.focusRequester(requester)
                        .then(if (index == restoreIndex) Modifier.focusRequester(restoreFocus) else Modifier)
                        .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                        .leftOpensGroups(groupsState, enabled = index % columns == 0)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            val code = event.key.nativeKeyCode
                            val vertical = code == android.view.KeyEvent.KEYCODE_DPAD_UP ||
                                code == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                            if (vertical && moving) return@onPreviewKeyEvent true
                            when (code) {
                                android.view.KeyEvent.KEYCODE_DPAD_UP ->
                                    if (index < columns) runCatching { searchFocus.requestFocus() }.isSuccess
                                    else { focusItem(index - columns, down = false); true }
                                android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                    val lastRow = (items.size - 1) / columns
                                    if (index / columns >= lastRow) true // dernière rangée : on reste
                                    else { focusItem((index + columns).coerceAtMost(items.size - 1), down = true); true }
                                }
                                else -> false
                            }
                        }
                        .onFocusChanged { if (it.hasFocus) onFocused(item.id) },
                )
            }
        }
    }
}

/** Nombre de rangées d'affiches entières affichées en mode « mur d'affiches ». */
private const val WALL_ROWS = 3
private val GRID_TOP = 6.dp
private val GRID_ROW_GAP = 6.dp
private val WALL_BOTTOM = 8.dp
