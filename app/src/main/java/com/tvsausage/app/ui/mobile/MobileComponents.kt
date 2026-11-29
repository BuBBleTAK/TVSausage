package com.tvsausage.app.ui.mobile

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.tvsausage.app.data.db.PosterItem
import com.tvsausage.app.ui.theme.Asphalt
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.SunsetBrush
import com.tvsausage.app.ui.theme.SunsetPink
import com.tvsausage.app.ui.theme.TextMuted
import com.tvsausage.app.ui.vod.RatingBadge

/** Groupe affiché en puce (« Tous les films », « Science-fiction »…). */
data class ChipEntry(val key: String, val label: String, val count: Int? = null)

/** Bouton principal : pilule en dégradé coucher de soleil, texte encre. */
@Composable
fun SunsetButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier
            .clip(CircleShape)
            .background(if (enabled) SunsetBrush else androidx.compose.ui.graphics.SolidColor(Asphalt))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        val color = if (enabled) NightInk else TextMuted
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
    }
}

/** Bouton secondaire : pilule cerclée de sable. */
@Composable
fun OutlinePillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Row(
        modifier
            .clip(CircleShape)
            .border(BorderStroke(1.5.dp, Sand.copy(alpha = 0.35f)), CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Sand, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = Sand, maxLines = 1)
    }
}

/** Rangée de puces défilante pour choisir un groupe ; la puce choisie reste visible. */
@Composable
fun GroupChips(
    entries: List<ChipEntry>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberLazyListState()
    val selectedIndex = entries.indexOfFirst { it.key == selectedKey }
    LaunchedEffect(entries.size) {
        if (selectedIndex > 0) state.scrollToItem((selectedIndex - 1).coerceAtLeast(0))
    }
    LazyRow(
        state = state,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(entries, key = { it.key }) { entry ->
            val selected = entry.key == selectedKey
            FilterChip(
                selected = selected,
                onClick = { onSelect(entry.key) },
                label = {
                    Text(
                        if (entry.count != null) "${entry.label}  ${entry.count}" else entry.label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                    )
                },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    containerColor = Color.Transparent,
                    labelColor = Sand,
                    selectedContainerColor = SunsetPink,
                    selectedLabelColor = NightInk,
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selected,
                    borderColor = Sand.copy(alpha = 0.25f),
                    selectedBorderColor = Color.Transparent,
                ),
            )
        }
    }
}

/** Affiche de film ou de série, touchable. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun MobilePoster(item: PosterItem, onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null) {
    Column(modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(14.dp))
                .background(Asphalt),
        ) {
            // Titre derrière l'affiche : repli si l'image manque.
            Text(
                item.name,
                style = MaterialTheme.typography.labelMedium,
                color = TextMuted,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(8.dp),
            )
            if (!item.image.isNullOrBlank()) {
                AsyncImage(
                    model = item.image,
                    contentDescription = item.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            item.rating?.let { RatingBadge(it, Modifier.align(Alignment.BottomStart).padding(6.dp)) }
        }
        Text(
            item.name,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp, start = 2.dp, end = 2.dp),
        )
    }
}

/** Message centré (chargement, liste vide…). */
@Composable
fun MobileMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = TextMuted, textAlign = TextAlign.Center)
    }
}
