package com.tvsausage.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.ui.theme.Asphalt
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.Overline
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.SunsetPink
import com.tvsausage.app.ui.theme.SunsetVertical
import com.tvsausage.app.ui.theme.TextMuted
import com.tvsausage.app.ui.theme.sunsetFocus

/**
 * Bouton « pilule » de la DA : au focus, dégradé coucher de soleil et texte encre.
 * [primary] : fond asphalte cerclé de rose ; sinon simple contour sable.
 */
@Composable
fun PillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
    content: @Composable RowScope.() -> Unit,
) {
    Button(
        onClick = onClick,
        modifier = modifier.sunsetFocus().touchClick(enabled, onClick = onClick),
        enabled = enabled,
        shape = ButtonDefaults.shape(CircleShape),
        colors = ButtonDefaults.colors(
            containerColor = if (primary) Asphalt.copy(alpha = 0.85f) else Color.Transparent,
            contentColor = Sand,
            focusedContainerColor = Color.Transparent,
            focusedContentColor = NightInk,
            pressedContainerColor = Color.Transparent,
            pressedContentColor = NightInk,
            disabledContainerColor = Asphalt.copy(alpha = 0.4f),
            disabledContentColor = TextMuted,
        ),
        border = ButtonDefaults.border(
            border = Border(BorderStroke(1.5.dp, if (primary) SunsetPink else Sand.copy(alpha = 0.3f)), shape = CircleShape),
            focusedBorder = Border.None,
            pressedBorder = Border.None,
            disabledBorder = Border(BorderStroke(1.dp, Sand.copy(alpha = 0.12f)), shape = CircleShape),
        ),
        // Pas d'agrandissement : le dégradé est dessiné hors de la surface du bouton.
        scale = ButtonDefaults.scale(focusedScale = 1f),
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = PillButton(onClick, modifier, enabled, primary = true, content = content)

@Composable
fun SecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) = PillButton(onClick, modifier, enabled, primary = false, content = content)

/** En-tête de section : titre en Anton majuscules, compteur en surtitre doré. */
@Composable
fun SectionHeader(title: String, counter: String?, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.headlineSmall,
            color = Sand,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (counter != null) {
            Spacer(Modifier.width(12.dp))
            Text(counter, style = Overline)
        }
    }
}

/** Grand titre en Anton, rempli du dégradé coucher de soleil (« HEAT WAVE »). */
@Composable
fun SunsetTitle(text: String, style: TextStyle, modifier: Modifier = Modifier, maxLines: Int = 2) {
    Text(
        text.uppercase(),
        style = style.copy(brush = SunsetVertical),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
