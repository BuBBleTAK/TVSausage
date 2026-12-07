package com.tvsausage.app.ui.vod

import com.tvsausage.app.ui.theme.Overline
import com.tvsausage.app.ui.theme.Sand
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import com.tvsausage.app.ui.theme.NeonCyan
import com.tvsausage.app.data.db.MediaKind
import androidx.compose.foundation.layout.size
import com.tvsausage.app.ui.components.SunsetTitle
import com.tvsausage.app.ui.components.PrimaryButton
import com.tvsausage.app.ui.components.SecondaryButton
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.tvsausage.app.AppContainer
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.EpisodeEntity
import com.tvsausage.app.data.db.SeriesEntity
import com.tvsausage.app.data.db.VodEntity
import com.tvsausage.app.data.db.WatchProgressEntity
import com.tvsausage.app.ui.components.ProgressLine
import com.tvsausage.app.ui.live.CenteredMessage
import com.tvsausage.app.ui.theme.Background
import com.tvsausage.app.ui.theme.Brand
import com.tvsausage.app.ui.theme.SurfaceHigh
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

// --- ViewModels ---------------------------------------------------------------------------------

class MovieDetailsViewModel(container: AppContainer, private val id: Long) : ViewModel() {
    private val media = container.media

    /** Film / série dans les favoris. */
    val favorite: StateFlow<Boolean> =
        media.isFavorite(MediaKind.VOD, id).stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun toggleFavorite() {
        viewModelScope.launch { media.toggleFavorite(MediaKind.VOD, id) }
    }
    val movie: StateFlow<VodEntity?> = media.movie(id).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val progress: StateFlow<WatchProgressEntity?> = movie.flatMapLatest { m ->
        if (m == null) flowOf(null) else media.progressFor(listOf(m.streamUrl)).map { it.firstOrNull() }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            runCatching { media.loadMovieInfo(id) }.onFailure { error.value = it.message ?: it.javaClass.simpleName }
        }
    }
}

class SeriesDetailsViewModel(container: AppContainer, private val id: Long) : ViewModel() {
    private val media = container.media

    /** Film / série dans les favoris. */
    val favorite: StateFlow<Boolean> =
        media.isFavorite(MediaKind.SERIES, id).stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun toggleFavorite() {
        viewModelScope.launch { media.toggleFavorite(MediaKind.SERIES, id) }
    }
    val series: StateFlow<SeriesEntity?> = media.series(id).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val episodes: StateFlow<List<EpisodeEntity>?> =
        media.episodes(id).map<List<EpisodeEntity>, List<EpisodeEntity>?> { it }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val progress: StateFlow<Map<String, WatchProgressEntity>> = episodes.flatMapLatest { list ->
        if (list.isNullOrEmpty()) flowOf(emptyMap())
        else media.progressFor(list.map { it.streamUrl }).map { p -> p.associateBy { it.streamUrl } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val loading = MutableStateFlow(true)
    val error = MutableStateFlow<String?>(null)

    init {
        viewModelScope.launch {
            runCatching { media.loadSeriesInfo(id) }.onFailure { error.value = it.message ?: it.javaClass.simpleName }
            loading.value = false
        }
    }
}

internal fun formatPosition(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

// --- Écrans ----------------------------------------------------------------------------------

@Composable
fun MovieDetailsScreen(id: Long, onPlay: (startMs: Long) -> Unit) {
    val container = LocalContext.current.appContainer
    val vm: MovieDetailsViewModel = viewModel(key = "movie-$id") { MovieDetailsViewModel(container, id) }
    val movie by vm.movie.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val favorite by vm.favorite.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }

    val m = movie ?: return CenteredMessage(stringResource(R.string.loading))
    LaunchedEffect(Unit) { delay(16); runCatching { focus.requestFocus() } }

    Box(Modifier.fillMaxSize().background(Background)) {
        Backdrop(m.backdrop ?: m.poster)
        Row(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 48.dp)) {
            Poster(m.poster, m.name)
            Spacer(Modifier.width(40.dp))
            // Défilante : avec un titre sur deux lignes et un long résumé, les boutons restent
            // accessibles (la sélection fait défiler jusqu'à eux).
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                SunsetTitle(m.name, MaterialTheme.typography.displayMedium)
                MetaText(metaLine(m.year, m.durationSecs, m.rating, m.genre))
                Plot(
                    plot = m.plot,
                    pending = !m.infoLoaded && m.remoteId != null && error == null,
                    maxLines = 6,
                    exitDown = focus,
                )
                Credits(m.director, m.cast)
                error?.let {
                    Text(
                        stringResource(R.string.details_error, it),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                Spacer(Modifier.height(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    val resume = progress?.positionMs?.takeIf { it > 0 }
                    if (resume != null) {
                        PrimaryButton(onClick = { onPlay(resume) }, modifier = Modifier.focusRequester(focus)) {
                            Text(stringResource(R.string.resume_from, formatPosition(resume)))
                        }
                        SecondaryButton(onClick = { onPlay(0) }) { Text(stringResource(R.string.play_from_start)) }
                    } else {
                        PrimaryButton(onClick = { onPlay(0) }, modifier = Modifier.focusRequester(focus)) {
                            Text(stringResource(R.string.play))
                        }
                    }
                    FavoriteButton(favorite, vm::toggleFavorite)
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SeriesDetailsScreen(id: Long, onPlayEpisode: (episodeId: Long, startMs: Long) -> Unit) {
    val container = LocalContext.current.appContainer
    val vm: SeriesDetailsViewModel = viewModel(key = "series-$id") { SeriesDetailsViewModel(container, id) }
    val series by vm.series.collectAsStateWithLifecycle()
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val favorite by vm.favorite.collectAsStateWithLifecycle()

    val s = series ?: return CenteredMessage(stringResource(R.string.loading))
    val seasons = remember(episodes) { episodes.orEmpty().map { it.season }.distinct().sorted() }
    var season by rememberSaveable { mutableStateOf(-1) }
    // Saison par défaut : celle du dernier épisode commencé, sinon la première.
    LaunchedEffect(seasons, progress) {
        if (season !in seasons && seasons.isNotEmpty()) {
            val lastWatched = episodes.orEmpty()
                .filter { progress[it.streamUrl] != null }
                .maxByOrNull { progress.getValue(it.streamUrl).updatedAt }
            season = lastWatched?.season ?: seasons.first()
        }
    }
    val seasonEpisodes = remember(episodes, season) { episodes.orEmpty().filter { it.season == season } }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(seasons.isNotEmpty()) {
        if (seasons.isNotEmpty()) { delay(16); runCatching { firstFocus.requestFocus() } }
    }

    Box(Modifier.fillMaxSize().background(Background)) {
        Backdrop(s.backdrop ?: s.cover)
        Row(Modifier.fillMaxSize().padding(horizontal = 56.dp, vertical = 40.dp)) {
            Column(Modifier.width(420.dp).verticalScroll(rememberScrollState())) {
                Poster(s.cover, s.name, width = 160)
                Spacer(Modifier.height(16.dp))
                SunsetTitle(s.name, MaterialTheme.typography.headlineLarge)
                MetaText(metaLine(s.year, null, s.rating, s.genre))
                Plot(plot = s.plot, pending = loading && s.plot == null, maxLines = 6)
                Credits(s.director, s.cast)
                FavoriteButton(favorite, vm::toggleFavorite, Modifier.padding(top = 16.dp))
            }
            Spacer(Modifier.width(40.dp))
            Column(Modifier.weight(1f)) {
                when {
                    episodes == null || (loading && episodes.isNullOrEmpty()) ->
                        CenteredMessage(stringResource(R.string.loading_details))
                    episodes.isNullOrEmpty() ->
                        CenteredMessage(error?.let { stringResource(R.string.details_error, it) } ?: stringResource(R.string.no_items))
                    else -> {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            contentPadding = PaddingValues(vertical = 4.dp),
                            modifier = Modifier.focusRestorer(),
                        ) {
                            items(seasons) { n ->
                                val selected = n == season
                                val mod = if (n == seasons.first()) Modifier.focusRequester(firstFocus) else Modifier
                                if (selected) {
                                    PrimaryButton(onClick = { season = n }, modifier = mod) { Text(stringResource(R.string.season_n, n)) }
                                } else {
                                    SecondaryButton(
                                        onClick = { season = n },
                                        modifier = mod.onFocusChanged { if (it.isFocused) season = n },
                                    ) { Text(stringResource(R.string.season_n, n)) }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 24.dp),
                            modifier = Modifier.focusRestorer(),
                        ) {
                            items(seasonEpisodes, key = { it.id }) { ep ->
                                EpisodeRow(ep, progress[ep.streamUrl]) {
                                    onPlayEpisode(ep.id, progress[ep.streamUrl]?.positionMs ?: 0)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// --- Morceaux communs ----------------------------------------------------------------------------

@Composable
private fun Poster(url: String?, name: String, width: Int = 220) {
    Box(
        Modifier
            .width(width.dp)
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
        if (!url.isNullOrBlank()) {
            AsyncImage(url, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun MetaText(text: String) {
    if (text.isEmpty()) return
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp),
    )
}

/**
 * Résumé limité à [maxLines] lignes. S'il est plus long, il devient sélectionnable (▲ depuis
 * les boutons) : ▲▼ font alors défiler le texte complet ; arrivé en bas, ▼ redescend aux boutons.
 */
@Composable
private fun Plot(plot: String?, pending: Boolean, maxLines: Int = 6, exitDown: FocusRequester? = null) {
    val text = plot ?: stringResource(if (pending) R.string.loading_details else R.string.details_no_plot)
    // Un cran sous bodyLarge (16 sp) : plus de texte visible sans défiler.
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 24.sp)
    val density = LocalDensity.current
    val maxHeight = with(density) { (style.lineHeight * maxLines).toDp() }
    val step = with(density) { (style.lineHeight * 3).toPx() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    val overflow = scroll.maxValue > 0

    Column(Modifier.padding(top = 16.dp).fillMaxWidth(0.95f)) {
        Box(
            Modifier
                .border(2.dp, if (focused) Sand.copy(alpha = 0.45f) else Color.Transparent, RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    if (!focused || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (event.key.nativeKeyCode) {
                        android.view.KeyEvent.KEYCODE_DPAD_DOWN ->
                            if (scroll.value < scroll.maxValue) { scope.launch { scroll.animateScrollBy(step) }; true }
                            // Fin du résumé : retour au bouton principal (Lecture / Reprendre).
                            else exitDown?.let { runCatching { it.requestFocus() }.isSuccess } ?: false
                        android.view.KeyEvent.KEYCODE_DPAD_UP ->
                            if (scroll.value > 0) { scope.launch { scroll.animateScrollBy(-step) }; true } else false
                        else -> false
                    }
                }
                .focusable(enabled = overflow)
                .heightIn(max = maxHeight)
                .verticalScroll(scroll, enabled = false),
        ) {
            Text(
                text,
                style = style,
                color = if (plot == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (overflow) {
            Text(
                stringResource(if (focused) R.string.plot_scroll_hint else R.string.plot_more_hint).uppercase(),
                style = Overline,
                modifier = Modifier.padding(start = 10.dp, top = 6.dp),
            )
        }
    }
}

@Composable
private fun Credits(director: String?, cast: String?) {
    director?.let { Credit(stringResource(R.string.details_director), it) }
    cast?.let { Credit(stringResource(R.string.details_cast), it) }
}

@Composable
private fun Credit(label: String, value: String) {
    Row(Modifier.padding(top = 10.dp)) {
        Text("$label  ", style = MaterialTheme.typography.labelLarge, color = Brand)
        Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EpisodeRow(episode: EpisodeEntity, progress: WatchProgressEntity?, onClick: () -> Unit) {
    ListItem(
        selected = false,
        onClick = onClick,
        scale = ListItemDefaults.scale(focusedScale = 1f),
        leadingContent = {
            Column(Modifier.width(176.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(SurfaceHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("E${episode.episode}", style = MaterialTheme.typography.titleMedium)
                    if (!episode.image.isNullOrBlank()) {
                        AsyncImage(episode.image, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                if (progress != null && progress.durationMs > 0 && progress.positionMs > 0) {
                    ProgressLine(
                        progress.positionMs.toFloat() / progress.durationMs,
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            }
        },
        headlineContent = {
            Text(
                "${episode.episode}. ${episode.title}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall,
            )
        },
        supportingContent = {
            Column {
                episode.durationSecs?.let {
                    Text(stringResource(R.string.minutes_short, it / 60), style = MaterialTheme.typography.labelSmall)
                }
                episode.plot?.let { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        },
    )
}

/** « Ajouter aux favoris » / « Retirer des favoris », avec une étoile. */
@Composable
private fun FavoriteButton(favorite: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    SecondaryButton(onClick = onToggle, modifier = modifier) {
        Icon(
            Icons.Filled.Star,
            contentDescription = null,
            tint = if (favorite) NeonCyan else LocalContentColor.current,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (favorite) R.string.player_unfavorite else R.string.player_favorite))
    }
}
