package com.tvsausage.app.ui.components

import android.content.Context
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.TrackSelectionDialogBuilder
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.player.TvPlayer
import com.tvsausage.app.ui.theme.Brand
import androidx.compose.runtime.withFrameNanos
import android.view.KeyEvent as AndroidKeyEvent

/** Icône « pause » (absente du jeu d'icônes de base). */
val PauseIcon: ImageVector = materialIcon(name = "Filled.Pause") {
    materialPath {
        moveTo(6f, 19f); horizontalLineToRelative(4f); verticalLineTo(5f); horizontalLineTo(6f); close()
        moveTo(14f, 5f); verticalLineToRelative(14f); horizontalLineToRelative(4f); verticalLineTo(5f); close()
    }
}

/** Demande le focus après une frame : juste à la composition, la demande échoue souvent en silence. */
suspend fun FocusRequester.requestFocusSoon() {
    withFrameNanos { }
    runCatching { requestFocus() }
}

/**
 * Choix de la piste audio ou des sous-titres avec les fenêtres standard de Media3
 * (noms de langue, « Aucun » pour couper les sous-titres).
 */
@OptIn(UnstableApi::class)
fun showTrackDialog(context: Context, player: TvPlayer, trackType: Int) {
    val title = context.getString(
        if (trackType == C.TRACK_TYPE_AUDIO) R.string.player_audio else R.string.player_subtitles,
    )
    TrackSelectionDialogBuilder(context, title, player.exoPlayer, trackType)
        .setShowDisableOption(trackType == C.TRACK_TYPE_TEXT)
        .setAllowAdaptiveSelections(false)
        .build()
        .show()
}

/** Bouton compact de barre de lecture : icône et/ou libellé. */
@Composable
fun ControlButton(
    label: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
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

/** Ligne de boutons en bas d'écran. */
@Composable
fun ControlRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

/**
 * Barre de progression navigable : quand elle a le focus, ◀▶ reculent / avancent
 * de 10 s ; en maintenant la touche, le pas grandit (jusqu'à 2 min).
 */
@Composable
fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    onSeekBy: (Long) -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() },
) {
    var focused by remember { mutableStateOf(false) }
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(
        modifier
            .height(28.dp)
            .focusRequester(focusRequester)
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val repeat = event.nativeKeyEvent.repeatCount
                val step = (10_000L * (1 + repeat / 3)).coerceAtMost(120_000L)
                when (event.key.nativeKeyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { onSeekBy(-step); true }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> { onSeekBy(step); true }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val barHeight = if (focused) 8.dp else 4.dp
        ProgressLine(
            fraction,
            Modifier.fillMaxWidth().height(barHeight),
            color = if (focused) Color.White else Brand,
        )
        if (focused) {
            val thumb = 18.dp
            Box(
                Modifier
                    .offset(x = (maxWidth - thumb) * fraction)
                    .size(thumb)
                    .background(Brand, CircleShape),
            )
        }
    }
}
