package com.tvsausage.app.ui.vod

import kotlinx.coroutines.launch
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.remember
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.SunsetPink
import com.tvsausage.app.ui.theme.GoldenHour
import com.tvsausage.app.ui.theme.CoralHeat
import androidx.tv.material3.Border
import androidx.tv.material3.Glow
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.tvsausage.app.R
import com.tvsausage.app.data.db.PosterItem
import com.tvsausage.app.ui.theme.SurfaceHigh
import java.util.Locale

/** « 2019 · 2 h 12 · ★ 7.4 · Action, Drame » */
@Composable
fun metaLine(year: Int?, durationSecs: Int?, rating: Double?, genre: String?): String {
    val minutes = durationSecs?.div(60)?.takeIf { it > 0 }
    val duration = minutes?.let {
        if (it >= 60) "%d h %02d".format(it / 60, it % 60) else stringResource(R.string.minutes_short, it)
    }
    return listOfNotNull(
        year?.toString(),
        duration,
        rating?.let { "★ " + String.format(Locale.US, "%.1f", it) },
        genre,
    ).joinToString("  ·  ")
}

@Composable
fun PosterCard(item: PosterItem, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    // À la sélection, on fait défiler jusqu'au bloc entier (affiche + titre, plus une marge) :
    // la grille, d'elle-même, ne montrait que l'affiche et laissait le titre sous le bord.
    val bringIntoView = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Column(modifier.bringIntoViewRequester(bringIntoView)) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            shape = CardDefaults.shape(RoundedCornerShape(16.dp)),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            // Focus : liseré rose et halo coloré (jamais d'ombre noire).
            border = CardDefaults.border(
                focusedBorder = Border(BorderStroke(3.dp, SunsetPink), shape = RoundedCornerShape(16.dp)),
            ),
            glow = CardDefaults.glow(focusedGlow = Glow(elevationColor = SunsetPink.copy(alpha = 0.6f), elevation = 18.dp)),
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .onFocusChanged { state ->
                    if (state.isFocused) {
                        scope.launch {
                            bringIntoView.bringIntoView()
                        }
                    }
                },
        ) {
            Box(Modifier.fillMaxSize().background(SurfaceHigh)) {
                // Le titre reste visible derrière l'affiche : il sert de repli si l'image manque.
                Text(
                    item.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(10.dp),
                )
                if (!item.image.isNullOrBlank()) {
                    AsyncImage(
                        model = item.image,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                // Note en pastille, en bas à gauche de l'affiche.
                item.rating?.let { RatingBadge(it, Modifier.align(Alignment.BottomStart).padding(8.dp)) }
            }
        }
        Text(
            item.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            // Marge sous le titre : elle fait partie du bloc ramené à l'écran à la sélection.
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp, bottom = 10.dp),
        )
    }
}

/** Image de fond (backdrop) assombrie pour que le texte reste lisible par-dessus. */
@Composable
fun BoxScope.Backdrop(url: String?) {
    if (url.isNullOrBlank()) return
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.matchParentSize(),
        alpha = 0.45f,
    )
    Box(
        Modifier
            .matchParentSize()
            .background(Brush.horizontalGradient(listOf(NightInk.copy(alpha = 0.95f), NightInk.copy(alpha = 0.6f), NightInk.copy(alpha = 0.2f)))),
    )
    Box(
        Modifier
            .matchParentSize()
            .background(Brush.verticalGradient(listOf(Color.Transparent, NightInk), startY = 300f)),
    )
}

/** Note en pastille corail, texte encre. */
@Composable
fun RatingBadge(rating: Double, modifier: Modifier = Modifier) {
    Text(
        String.format(Locale.US, "%.1f", rating),
        style = MaterialTheme.typography.labelMedium,
        color = NightInk,
        modifier = modifier
            .background(Brush.horizontalGradient(listOf(GoldenHour, CoralHeat)), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 1.dp),
    )
}
