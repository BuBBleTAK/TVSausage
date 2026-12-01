package com.tvsausage.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.data.db.ProgrammeEntity
import com.tvsausage.app.ui.theme.GoldenHour
import com.tvsausage.app.ui.theme.SunsetPink
import com.tvsausage.app.ui.theme.TextMuted
import kotlinx.coroutines.delay

private const val HALF_HOUR = 30 * 60_000L

/** Fenêtre de la frise « guide » : de la demi-heure en cours jusqu'à [durationMs] plus tard. */
data class GuideWindow(val start: Long, val end: Long, val now: Long) {
    fun fraction(time: Long): Float = ((time - start).toFloat() / (end - start)).coerceIn(0f, 1f)
}

/** Heure courante, mise à jour chaque minute (frise « guide »). */
@Composable
fun rememberGuideWindow(durationMs: Long): GuideWindow {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L - now % 60_000L)
            now = System.currentTimeMillis()
        }
    }
    val start = now - now % HALF_HOUR
    return GuideWindow(start, start + durationMs, now)
}

/**
 * Frise des programmes d'une chaîne : un bloc par programme (largeur proportionnelle à sa
 * durée), le programme en cours avec sa progression, et un trait rose à l'heure actuelle.
 */
@Composable
fun GuideTimeline(
    programmes: List<ProgrammeEntity>,
    window: GuideWindow,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.labelSmall,
    emptyText: String? = null,
) {
    BoxWithConstraints(modifier) {
        val width = maxWidth
        val shown = programmes.filter { it.stop > window.start && it.start < window.end }
        if (shown.isEmpty() && emptyText != null) {
            Text(
                emptyText,
                style = textStyle,
                color = LocalContentColor.current.copy(alpha = 0.45f),
                maxLines = 1,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp),
            )
        }
        shown.forEach { p ->
            val x0 = width * window.fraction(p.start)
            val x1 = width * window.fraction(p.stop)
            val current = p.start <= window.now && p.stop > window.now
            val blockWidth = (x1 - x0 - 2.dp).coerceAtLeast(0.dp)
            Box(
                Modifier
                    .offset(x = x0)
                    .width(blockWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(LocalContentColor.current.copy(alpha = if (current) 0.16f else 0.07f)),
            ) {
                if (current) {
                    // Partie déjà diffusée du programme en cours, en dégradé coucher de soleil.
                    val elapsed = (width * window.fraction(window.now) - x0).coerceIn(0.dp, blockWidth)
                    Box(
                        Modifier
                            .width(elapsed)
                            .fillMaxHeight()
                            .background(Brush.horizontalGradient(listOf(GoldenHour.copy(alpha = 0.25f), SunsetPink.copy(alpha = 0.35f)))),
                    )
                }
                if (blockWidth > 18.dp) {
                    Text(
                        p.title,
                        style = textStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = LocalContentColor.current.copy(alpha = if (current) 1f else 0.7f),
                        modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = 6.dp),
                    )
                }
            }
        }
        // Heure actuelle.
        Box(
            Modifier
                .offset(x = width * window.fraction(window.now) - 1.dp)
                .width(2.dp)
                .fillMaxHeight()
                .background(SunsetPink),
        )
    }
}

/** Graduations de la frise : une heure toutes les demi-heures, alignées sur [GuideTimeline]. */
@Composable
fun GuideTimeHeader(window: GuideWindow, modifier: Modifier = Modifier, labelWidth: Dp = 48.dp) {
    val time = rememberTimeFormatter()
    BoxWithConstraints(modifier) {
        val width = maxWidth
        var t = window.start
        while (t < window.end) {
            val x = width * window.fraction(t)
            if (x + labelWidth <= width + 1.dp) {
                Text(
                    time(t),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    maxLines = 1,
                    modifier = Modifier.offset(x = x).width(labelWidth),
                )
            }
            t += HALF_HOUR
        }
        Box(
            Modifier
                .offset(x = width * window.fraction(window.now) - 1.dp)
                .width(2.dp)
                .fillMaxSize()
                .background(SunsetPink.copy(alpha = 0.6f)),
        )
    }
}
