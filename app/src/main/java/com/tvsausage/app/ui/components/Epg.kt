package com.tvsausage.app.ui.components

import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.SunsetBrush
import com.tvsausage.app.ui.theme.TextSoft
import com.tvsausage.app.ui.theme.Overline
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.data.db.ProgrammeEntity
import java.util.Date

@Composable
fun rememberTimeFormatter(): (Long) -> String {
    val context = LocalContext.current
    return remember(context) {
        val format = DateFormat.getTimeFormat(context)
        val f: (Long) -> String = { format.format(Date(it)) }
        f
    }
}

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color? = null) {
    Box(
        modifier
            .height(4.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(Sand.copy(alpha = 0.14f)),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(999.dp))
                .then(if (color != null) Modifier.background(color) else Modifier.background(SunsetBrush)),
        )
    }
}

fun ProgrammeEntity.progress(now: Long = System.currentTimeMillis()): Float =
    if (stop <= start) 0f else ((now - start).toFloat() / (stop - start)).coerceIn(0f, 1f)

/** Programme en cours (titre, horaires, progression, résumé) puis le suivant. */
@Composable
fun NowNext(
    programmes: List<ProgrammeEntity>,
    modifier: Modifier = Modifier,
    descriptionLines: Int = 3,
    showEmpty: Boolean = true,
) {
    val time = rememberTimeFormatter()
    val now = System.currentTimeMillis()
    val current = programmes.firstOrNull { it.start <= now && it.stop > now }
    val next = programmes.firstOrNull { it.start >= (current?.stop ?: now) }

    Column(modifier) {
        if (current == null) {
            if (showEmpty) {
                Text(
                    stringResource(R.string.epg_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.epg_now).uppercase(),
                    style = Overline,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${time(current.start)} – ${time(current.stop)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                current.title,
                style = MaterialTheme.typography.titleMedium,
                color = Sand,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            ProgressLine(current.progress(now), Modifier.fillMaxWidth().padding(vertical = 6.dp))
            current.description?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSoft,
                    maxLines = descriptionLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (next != null) {
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.epg_next),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "${time(next.start)}  ${next.title}",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSoft,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
