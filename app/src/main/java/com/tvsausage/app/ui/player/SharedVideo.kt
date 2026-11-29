@file:OptIn(UnstableApi::class)

package com.tvsausage.app.ui.player

import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlin.math.roundToInt

/**
 * Surface vidéo unique de la TV, partagée par l'aperçu de la liste et le plein écran.
 *
 * Changer de surface force le décodeur à redémarrer (systématiquement sur la Shield) : en
 * direct, l'image ne revient qu'à la prochaine image clé, d'où une coupure. Ici la même
 * surface est simplement déplacée et redimensionnée vers l'emplacement demandé par l'écran
 * affiché ; sans emplacement, elle est rangée hors de l'écran, sans être détruite.
 */
class SharedVideoState {
    /**
     * Emplacements déclarés par les écrans, dans l'ordre d'arrivée : la vidéo va au dernier
     * arrivé. Un écran qui se ferme (et peut encore être mis en page une dernière fois) ne
     * reprend donc jamais la vidéo à celui qui vient de s'ouvrir.
     */
    internal val slots = mutableStateListOf<VideoSlot>()

    internal val active: VideoSlot? get() = slots.lastOrNull()
}

internal class VideoSlot(val cornerRadius: Dp) {
    var bounds by mutableStateOf<Rect?>(null)
}

/** Fournie par la navigation TV ; nulle ailleurs (les écrans gardent alors leur propre vidéo). */
val LocalSharedVideo = staticCompositionLocalOf<SharedVideoState?> { null }

/**
 * Hôte de la surface : à placer sous le contenu des écrans (les écrans laissent
 * l'emplacement vidéo transparent et dessinent leurs bandeaux par-dessus).
 */
@Composable
fun SharedVideoHost(state: SharedVideoState, player: ExoPlayer) {
    val active = state.active
    val bounds = active?.bounds
    // Dernière taille connue : conservée quand la surface est rangée, pour ne pas la recréer.
    val lastSize = remember { mutableStateOf(IntOffset(320, 180)) }
    if (bounds != null) lastSize.value = IntOffset(bounds.width.roundToInt(), bounds.height.roundToInt())
    val size = lastSize.value
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setBackgroundColor(AndroidColor.BLACK)
                setShutterBackgroundColor(AndroidColor.BLACK)
                setKeepContentOnPlayerReset(false)
                this.player = player
            }
        },
        onRelease = { it.player = null },
        modifier = Modifier
            .layout { measurable, _ ->
                val placeable = measurable.measure(Constraints.fixed(size.x.coerceAtLeast(1), size.y.coerceAtLeast(1)))
                layout(placeable.width, placeable.height) {
                    if (bounds != null) {
                        placeable.place(bounds.left.roundToInt(), bounds.top.roundToInt())
                    } else {
                        placeable.place(-PARKED_OFFSET, 0)
                    }
                }
            }
            .clip(RoundedCornerShape(active?.cornerRadius ?: 0.dp)),
    )
}

/**
 * Emplacement de la vidéo partagée : la surface vient se placer sous cet élément
 * (qui doit rester transparent). Sans hôte, ne fait rien.
 */
@Composable
fun Modifier.sharedVideoSlot(cornerRadius: Dp = 0.dp): Modifier {
    val state = LocalSharedVideo.current ?: return this
    val slot = remember(cornerRadius) { VideoSlot(cornerRadius) }
    DisposableEffect(state, slot) {
        state.slots.add(slot)
        onDispose { state.slots.remove(slot) }
    }
    return this.onGloballyPositioned { coordinates ->
        val rect = coordinates.boundsInRoot()
        if (slot.bounds != rect) slot.bounds = rect
    }
}

private const val PARKED_OFFSET = 100_000
