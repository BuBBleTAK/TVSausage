package com.tvsausage.app.ui.mobile

import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.border
import com.tvsausage.app.ui.theme.NeonCyan
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.EpisodeEntity
import com.tvsausage.app.data.db.WatchProgressEntity
import com.tvsausage.app.ui.components.ProgressLine
import com.tvsausage.app.ui.components.SunsetTitle
import com.tvsausage.app.ui.theme.Asphalt
import com.tvsausage.app.ui.theme.GlassInk
import com.tvsausage.app.ui.theme.GoldenHour
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.TextMuted
import com.tvsausage.app.ui.theme.TextSoft
import com.tvsausage.app.ui.vod.MovieDetailsViewModel
import com.tvsausage.app.ui.vod.SeriesDetailsViewModel
import com.tvsausage.app.ui.vod.formatPosition
import com.tvsausage.app.ui.vod.metaLine

/** Fiche film : image d'en-tête, affiche, titre, boutons de lecture, résumé et générique. */
@Composable
fun MobileMovieDetails(id: Long, onPlay: (startMs: Long) -> Unit, onBack: () -> Unit) {
    val container = LocalContext.current.appContainer
    val vm: MovieDetailsViewModel = viewModel(key = "movie-$id") { MovieDetailsViewModel(container, id) }
    val movie by vm.movie.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val favorite by vm.favorite.collectAsStateWithLifecycle()
    val m = movie ?: return MobileMessage(stringResource(R.string.loading))

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { DetailsHeader(m.backdrop ?: m.poster, onBack) }
        item {
            TitleBlock(
                poster = m.poster,
                title = m.name,
                meta = metaLine(m.year, m.durationSecs, m.rating, m.genre),
            )
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val resume = progress?.positionMs?.takeIf { it > 0 }
                if (resume != null) {
                    SunsetButton(
                        stringResource(R.string.resume_from, formatPosition(resume)),
                        onClick = { onPlay(resume) },
                        icon = Icons.Filled.PlayArrow,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinePillButton(stringResource(R.string.play_from_start), onClick = { onPlay(0) }, icon = Icons.Filled.Refresh)
                } else {
                    SunsetButton(
                        stringResource(R.string.play),
                        onClick = { onPlay(0) },
                        icon = Icons.Filled.PlayArrow,
                        modifier = Modifier.weight(1f),
                    )
                }
                FavoriteIconButton(favorite, vm::toggleFavorite)
            }
        }
        item { PlotAndCredits(m.plot, m.director, m.cast) }
    }
}

/** Fiche série : en-tête, saisons en puces, liste des épisodes avec progression. */
@Composable
fun MobileSeriesDetails(id: Long, onPlayEpisode: (episodeId: Long, startMs: Long) -> Unit, onBack: () -> Unit) {
    val container = LocalContext.current.appContainer
    val vm: SeriesDetailsViewModel = viewModel(key = "series-$id") { SeriesDetailsViewModel(container, id) }
    val series by vm.series.collectAsStateWithLifecycle()
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val progress by vm.progress.collectAsStateWithLifecycle()
    val loading by vm.loading.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val favorite by vm.favorite.collectAsStateWithLifecycle()
    val s = series ?: return MobileMessage(stringResource(R.string.loading))

    val seasons = remember(episodes) { episodes.orEmpty().map { it.season }.distinct().sorted() }
    var season by rememberSaveable { mutableIntStateOf(-1) }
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

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        item { DetailsHeader(s.backdrop ?: s.cover, onBack) }
        item { TitleBlock(poster = s.cover, title = s.name, meta = metaLine(s.year, null, s.rating, s.genre)) }
        item {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                OutlinePillButton(
                    stringResource(if (favorite) R.string.player_unfavorite else R.string.player_favorite),
                    onClick = vm::toggleFavorite,
                    icon = Icons.Filled.Star,
                )
            }
        }
        item { PlotAndCredits(s.plot, s.director, s.cast) }
        when {
            episodes == null || (loading && episodes.isNullOrEmpty()) ->
                item { MobileMessage(stringResource(R.string.loading_details), Modifier.height(120.dp)) }
            episodes.isNullOrEmpty() -> item {
                MobileMessage(
                    error?.let { stringResource(R.string.details_error, it) } ?: stringResource(R.string.no_items),
                    Modifier.height(120.dp),
                )
            }
            else -> {
                item {
                    GroupChips(
                        entries = seasons.map { ChipEntry(it.toString(), stringResource(R.string.season_n, it)) },
                        selectedKey = season.toString(),
                        onSelect = { season = it.toInt() },
                        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
                    )
                }
                items(seasonEpisodes, key = { it.id }) { ep ->
                    MobileEpisodeRow(ep, progress[ep.streamUrl]) {
                        onPlayEpisode(ep.id, progress[ep.streamUrl]?.positionMs ?: 0)
                    }
                }
            }
        }
    }
}

/** Image d'en-tête 16:9 fondue vers le bas, avec le bouton retour par-dessus. */
@Composable
private fun DetailsHeader(image: String?, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f)) {
        if (!image.isNullOrBlank()) {
            AsyncImage(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(0f to NightInk.copy(alpha = 0.55f), 0.35f to Color.Transparent, 1f to NightInk)),
        )
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(8.dp)
                .background(GlassInk, CircleShape),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back), tint = Sand)
        }
    }
}

/** Affiche (qui chevauche l'en-tête), titre en dégradé et ligne d'infos. */
@Composable
private fun TitleBlock(poster: String?, title: String, meta: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(
            Modifier
                .offset(y = (-40).dp)
                .width(104.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(Asphalt),
        ) {
            if (!poster.isNullOrBlank()) {
                AsyncImage(poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(bottom = 40.dp)) {
            SunsetTitle(title, MaterialTheme.typography.headlineMedium, maxLines = 3)
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    style = MaterialTheme.typography.labelMedium,
                    color = TextMuted,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun PlotAndCredits(plot: String?, director: String?, cast: String?) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        plot?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = TextSoft)
        }
        director?.let { Credit(stringResource(R.string.details_director), it) }
        cast?.let { Credit(stringResource(R.string.details_cast), it) }
    }
}

@Composable
private fun Credit(label: String, value: String) {
    Row(Modifier.padding(top = 8.dp)) {
        Text("${label.uppercase()}  ", style = MaterialTheme.typography.labelMedium, color = GoldenHour)
        Text(value, style = MaterialTheme.typography.labelMedium, color = Sand)
    }
}

@Composable
private fun MobileEpisodeRow(episode: EpisodeEntity, progress: WatchProgressEntity?, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.width(132.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Asphalt),
                contentAlignment = Alignment.Center,
            ) {
                Text("E${episode.episode}", style = MaterialTheme.typography.titleMedium, color = TextMuted)
                if (!episode.image.isNullOrBlank()) {
                    AsyncImage(episode.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Sand,
                    modifier = Modifier.size(28.dp).background(GlassInk, CircleShape).padding(4.dp),
                )
            }
            if (progress != null && progress.durationMs > 0 && progress.positionMs > 0) {
                ProgressLine(progress.positionMs.toFloat() / progress.durationMs, Modifier.fillMaxWidth().padding(top = 4.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                "${episode.episode}. ${episode.title}",
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            episode.durationSecs?.let {
                Text(stringResource(R.string.minutes_short, it / 60), style = MaterialTheme.typography.labelSmall, color = TextMuted)
            }
            episode.plot?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Étoile ronde : cyan quand l'élément est dans les favoris. */
@Composable
private fun FavoriteIconButton(favorite: Boolean, onToggle: () -> Unit) {
    IconButton(
        onClick = onToggle,
        modifier = Modifier.border(1.5.dp, Sand.copy(alpha = 0.35f), CircleShape),
    ) {
        Icon(
            Icons.Filled.Star,
            contentDescription = stringResource(if (favorite) R.string.player_unfavorite else R.string.player_favorite),
            tint = if (favorite) NeonCyan else Sand.copy(alpha = 0.6f),
        )
    }
}
