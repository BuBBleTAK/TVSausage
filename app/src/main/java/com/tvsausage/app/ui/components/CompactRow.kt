package com.tvsausage.app.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.SurfaceHigh
import com.tvsausage.app.ui.theme.sunsetFocus

/**
 * Ligne de liste très compacte (≈ 32 dp) pour la télécommande : pilule en dégradé
 * coucher de soleil quand elle a le focus, fond asphalte quand elle est sélectionnée.
 */
@Composable
fun CompactRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    height: Dp = 32.dp,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.fillMaxWidth().height(height).sunsetFocus(radius = 10.dp)
            .touchClick(onLongClick = onLongClick, onClick = onClick),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) SurfaceHigh else Color.Transparent,
            contentColor = Sand,
            // Focus : pilule en dégradé coucher de soleil (dessinée par sunsetFocus), texte encre.
            focusedContainerColor = Color.Transparent,
            focusedContentColor = NightInk,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = NightInk,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
