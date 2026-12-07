package com.tvsausage.app.ui.settings

import com.tvsausage.app.ui.components.PrimaryButton
import com.tvsausage.app.ui.components.SecondaryButton
import android.text.format.DateUtils
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.tvsausage.app.ui.theme.Asphalt
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.SunsetBrush
import com.tvsausage.app.ui.theme.SunsetPink
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import com.tvsausage.app.ui.mobile.isTelevision
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tvsausage.app.ui.components.touchClick
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.BuildConfig
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.PlaylistEntity
import com.tvsausage.app.ui.theme.Brand
import com.tvsausage.app.ui.theme.SurfaceColor
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onAddPlaylist: () -> Unit, onManageCategories: () -> Unit = {}) {
    val repo = LocalContext.current.appContainer.playlists
    val playlists by repo.playlists.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeId by repo.activePlaylistId.collectAsStateWithLifecycle()
    val refreshing by repo.refreshing.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { SectionTitle(stringResource(R.string.settings_playlists)) }
        items(playlists, key = { it.id }) { playlist ->
            PlaylistCard(
                playlist = playlist,
                active = playlist.id == activeId,
                refreshing = playlist.id in refreshing,
                onSetActive = { repo.setActive(playlist.id) },
                onRefresh = { scope.launch { runCatching { repo.refresh(playlist.id) } } },
                onDelete = { scope.launch { repo.delete(playlist.id) } },
            )
        }
        item {
            PrimaryButton(onClick = onAddPlaylist) { Text(stringResource(R.string.add_playlist)) }
        }

        item { SectionTitle(stringResource(R.string.settings_display)) }
        item { ChannelListOptions() }
        item {
            SecondaryButton(onClick = onManageCategories) { Text(stringResource(R.string.settings_hidden_categories)) }
        }

        item { SectionTitle(stringResource(R.string.settings_language)) }
        item { LanguageOptions() }

        item {
            Text(
                stringResource(R.string.settings_about, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 24.dp),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, color = Brand, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun PlaylistCard(
    playlist: PlaylistEntity,
    active: Boolean,
    refreshing: Boolean,
    onSetActive: () -> Unit,
    onRefresh: () -> Unit,
    onDelete: () -> Unit,
) {
    var confirmDelete by remember(playlist.id) { mutableStateOf(false) }
    val info = when {
        refreshing -> stringResource(R.string.refreshing)
        playlist.lastRefresh == 0L -> stringResource(R.string.settings_never_updated)
        else -> stringResource(
            R.string.settings_media_counts,
            playlist.channelCount,
            playlist.vodCount,
            playlist.seriesCount,
            DateUtils.getRelativeTimeSpanString(playlist.lastRefresh).toString().lowercase(),
        )
    }
    Column(
        Modifier
            .fillMaxWidth()
            .background(SurfaceColor, RoundedCornerShape(12.dp))
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(playlist.name, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.width(12.dp))
            Text(
                "${playlist.type}${if (active) " · " + stringResource(R.string.settings_active) else ""}",
                style = MaterialTheme.typography.labelMedium,
                color = if (active) Brand else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!active) {
                PrimaryButton(onClick = onSetActive) { Text(stringResource(R.string.settings_set_active)) }
            }
            SecondaryButton(onClick = onRefresh, enabled = !refreshing) { Text(stringResource(R.string.settings_refresh)) }
            SecondaryButton(onClick = { if (confirmDelete) onDelete() else confirmDelete = true }) {
                Text(
                    if (confirmDelete) stringResource(R.string.settings_delete_confirm)
                    else stringResource(R.string.settings_delete),
                )
            }
        }
    }
}

/** Liste des chaînes : affichage actuel (compact) ou « guide » avec la frise des programmes. */
@Composable
private fun ChannelListOptions() {
    val context = LocalContext.current
    val repo = context.appContainer.playlists
    val guide by repo.guideMode.collectAsStateWithLifecycle()
    val wall by repo.posterWall.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ToggleRow(
            label = stringResource(R.string.settings_channel_list),
            options = listOf(stringResource(R.string.settings_channels_compact), stringResource(R.string.settings_channels_guide)),
            selected = if (guide) 1 else 0,
            onSelect = { repo.setGuideMode(it == 1) },
        )
        // Le grand aperçu des films et séries n'existe que sur TV.
        if (context.isTelevision()) {
            ToggleRow(
                label = stringResource(R.string.settings_media_layout),
                options = listOf(stringResource(R.string.settings_media_preview), stringResource(R.string.settings_media_wall)),
                selected = if (wall) 1 else 0,
                onSelect = { repo.setPosterWall(it == 1) },
            )
        }
    }
}

@Composable
private fun ToggleRow(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.widthIn(min = 180.dp))
        Spacer(Modifier.width(16.dp))
        SegmentedToggle(options = options, selected = selected, onSelect = onSelect)
    }
}

/**
 * Petit interrupteur à deux positions : OK bascule, ◀ ▶ choisissent, et au doigt on touche
 * directement l'option voulue.
 */
@Composable
private fun SegmentedToggle(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Row(
        Modifier
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val target = when (e.key) {
                    Key.DirectionLeft -> selected - 1
                    Key.DirectionRight -> selected + 1
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> (selected + 1) % options.size
                    else -> return@onPreviewKeyEvent false
                }
                if (target !in options.indices || target == selected) return@onPreviewKeyEvent false
                onSelect(target)
                true
            }
            .focusable()
            .semantics(mergeDescendants = true) {}
            .clip(CircleShape)
            .background(Asphalt.copy(alpha = 0.85f))
            .border(1.5.dp, if (focused) SunsetPink else Sand.copy(alpha = 0.25f), CircleShape)
            .padding(3.dp),
    ) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) NightInk else Sand.copy(alpha = 0.75f),
                modifier = Modifier
                    .clip(CircleShape)
                    .then(if (active) Modifier.background(SunsetBrush) else Modifier)
                    .touchClick { onSelect(index) }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun LanguageOptions() {
    val current = AppCompatDelegate.getApplicationLocales().toLanguageTags()
    val options = listOf(
        "" to stringResource(R.string.language_system),
        "fr" to stringResource(R.string.language_fr),
        "en" to stringResource(R.string.language_en),
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEach { (tag, label) ->
            ListItem(
                selected = current.substringBefore('-') == tag,
                onClick = { AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) },
                scale = ListItemDefaults.scale(focusedScale = 1f),
                headlineContent = { Text(label) },
                modifier = Modifier.width(420.dp).touchClick {
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                },
            )
        }
    }
}
