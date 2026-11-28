package com.tvsausage.app.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.DenseListItem
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.player.TrackOption
import com.tvsausage.app.player.TvPlayer
import com.tvsausage.app.ui.theme.Brand
import kotlinx.coroutines.android.awaitFrame

/** Icône « pause » (absente du jeu d'icônes de base). */
val PauseIcon: ImageVector = materialIcon(name = "Filled.Pause") {
    materialPath {
        moveTo(6f, 19f); horizontalLineToRelative(4f); verticalLineTo(5f); horizontalLineTo(6f); close()
        moveTo(14f, 5f); verticalLineToRelative(14f); horizontalLineToRelative(4f); verticalLineTo(5f); close()
    }
}

@OptIn(UnstableApi::class)
val ASPECT_MODES = listOf(
    AspectRatioFrameLayout.RESIZE_MODE_FIT to R.string.aspect_fit,
    AspectRatioFrameLayout.RESIZE_MODE_FILL to R.string.aspect_fill,
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM to R.string.aspect_zoom,
)

/** Demande le focus après une frame : juste à la composition, la demande échoue souvent en silence. */
suspend fun FocusRequester.requestFocusSoon() {
    awaitFrame()
    runCatching { requestFocus() }
}

/** Bouton compact de barre de lecture : icône et/ou libellé. */
@Composable
fun ControlButton(
    label: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        scale = ButtonDefaults.scale(focusedScale = 1.05f),
    ) {
        if (icon != null) Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
        if (icon != null && label != null) Spacer(Modifier.width(8.dp))
        if (label != null) Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

/** Panneau latéral semi-transparent ; la flèche [closeKey] le referme. */
@Composable
fun OverlayPanel(modifier: Modifier, closeKey: Int, onClose: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key.nativeKeyCode == closeKey) {
                    onClose(); true
                } else false
            }
            .width(400.dp)
            .fillMaxHeight()
            .background(Color(0xE6101014))
            .padding(vertical = 24.dp, horizontal = 16.dp),
    ) { content() }
}

/** Options de lecture : format d'image, piste audio, sous-titres. */
@Composable
fun PlayerOptionsPanel(
    player: TvPlayer,
    resizeMode: Int,
    onResizeMode: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val tracksVersion by player.tracksVersion.collectAsStateWithLifecycle()
    var selectionVersion by remember { mutableIntStateOf(0) }
    val audio = remember(tracksVersion, selectionVersion) { player.tracks(C.TRACK_TYPE_AUDIO) }
    val text = remember(tracksVersion, selectionVersion) { player.tracks(C.TRACK_TYPE_TEXT) }
    val textOff = remember(tracksVersion, selectionVersion) { player.isTextDisabled() || text.none { it.selected } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocusSoon() }

    @Composable
    fun Header(title: String) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = Brand,
            modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 2.dp),
        )
    }

    @Composable
    fun Option(label: String, selected: Boolean, first: Boolean = false, onClick: () -> Unit) {
        DenseListItem(
            selected = selected,
            onClick = onClick,
            modifier = if (first) Modifier.focusRequester(focus) else Modifier,
            scale = ListItemDefaults.scale(focusedScale = 1f),
            headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
    }

    fun TrackOption.display(i: Int, fallback: String): String =
        listOfNotNull(label, language).distinct().joinToString(" · ").ifEmpty { fallback.format(i + 1) }

    val trackFallback = stringResource(R.string.player_track_default)
    val offLabel = stringResource(R.string.player_tracks_none)

    OverlayPanel(modifier, AndroidKeyEvent.KEYCODE_DPAD_LEFT, onClose) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item { Header(stringResource(R.string.player_aspect)) }
            ASPECT_MODES.forEachIndexed { i, (mode, label) ->
                item {
                    Option(stringResource(label), selected = mode == resizeMode, first = i == 0) { onResizeMode(mode) }
                }
            }
            if (audio.size > 1) {
                item { Header(stringResource(R.string.player_audio)) }
                audio.forEachIndexed { i, option ->
                    item {
                        Option(option.display(i, trackFallback), option.selected) {
                            player.selectTrack(C.TRACK_TYPE_AUDIO, option); selectionVersion++
                        }
                    }
                }
            }
            if (text.isNotEmpty()) {
                item { Header(stringResource(R.string.player_subtitles)) }
                item {
                    Option(offLabel, textOff) { player.selectTrack(C.TRACK_TYPE_TEXT, null); selectionVersion++ }
                }
                text.forEachIndexed { i, option ->
                    item {
                        Option(option.display(i, trackFallback), !textOff && option.selected) {
                            player.selectTrack(C.TRACK_TYPE_TEXT, option); selectionVersion++
                        }
                    }
                }
            }
        }
    }
}

/** Ligne de boutons centrée en bas d'écran. */
@Composable
fun ControlRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}
