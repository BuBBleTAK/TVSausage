package com.tvsausage.app.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput

/**
 * Les composants « TV » (boutons, lignes de liste) ne réagissent qu'à la télécommande.
 * Ce modificateur leur ajoute l'appui au doigt (et l'appui long) pour la version mobile,
 * sans rien changer au focus ni à la touche OK sur la TV.
 */
fun Modifier.touchClick(
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val click by rememberUpdatedState(onClick)
    val longClick by rememberUpdatedState(onLongClick)
    if (!enabled) return@composed this
    pointerInput(onLongClick != null) {
        detectTapGestures(
            onTap = { click() },
            onLongPress = if (onLongClick != null) ({ longClick?.invoke() }) else null,
        )
    }
}
