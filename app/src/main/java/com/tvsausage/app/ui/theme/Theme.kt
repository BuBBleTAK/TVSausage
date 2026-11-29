package com.tvsausage.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme
import com.tvsausage.app.R

// ---- Direction artistique « Tropical Noir » ----

// Coucher de soleil
val SunYellow = Color(0xFFFFE27A)
val GoldenHour = Color(0xFFFFB347)
val CoralHeat = Color(0xFFFF6A3D)
val SunsetPink = Color(0xFFFF3D8B)
val DuskViolet = Color(0xFF6B2D8F)

// Néons et lagon
val NeonCyan = Color(0xFF3FE0FF)
val LagoonTeal = Color(0xFF00C2B8)

// Encre, surfaces et texte
val NightInk = Color(0xFF120A24)
val Asphalt = Color(0xFF2B2238)
val Sand = Color(0xFFF4E3C9)

/** Couleur principale de l'app (anciennement orange). */
val Brand = SunsetPink
val Background = NightInk
val SurfaceColor = Color(0xFF1D1333)
val SurfaceHigh = Asphalt
val TextMuted = Color(0xFFB9A8C6)
val TextSoft = Color(0xFFD9C9D9)

/** Panneau « verre » : encre à ~55–75 %, posé sur la vidéo ou l'image. */
val GlassInk = Color(0xB3120A24)
val GlassInkLight = Color(0x8C120A24)

val SunsetColors = listOf(SunYellow, GoldenHour, CoralHeat, SunsetPink)
val SunsetBrush: Brush = Brush.horizontalGradient(listOf(GoldenHour, CoralHeat, SunsetPink))
val SunsetVertical: Brush = Brush.verticalGradient(SunsetColors)

// ---- Typographie : Anton pour les titres, Inter pour le reste ----

val Anton = FontFamily(Font(R.font.anton_regular))
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private fun anton(size: Int, line: Double = 1.1) =
    TextStyle(fontFamily = Anton, fontWeight = FontWeight.Normal, fontSize = size.sp, lineHeight = (size * line).sp, letterSpacing = 0.01.em)

private fun inter(size: Int, weight: FontWeight, line: Double = 1.45, spacing: Double = 0.0) =
    TextStyle(fontFamily = Inter, fontWeight = weight, fontSize = size.sp, lineHeight = (size * line).sp, letterSpacing = spacing.em)

private val AppTypography = Typography(
    displayLarge = anton(56, 0.95),
    displayMedium = anton(44, 0.95),
    displaySmall = anton(36, 1.0),
    headlineLarge = anton(32),
    headlineMedium = anton(28),
    headlineSmall = anton(24),
    titleLarge = anton(22),
    titleMedium = anton(18, 1.2),
    titleSmall = inter(14, FontWeight.SemiBold),
    bodyLarge = inter(16, FontWeight.Normal, 1.6),
    bodyMedium = inter(14, FontWeight.Normal, 1.55),
    bodySmall = inter(12, FontWeight.Normal, 1.5),
    labelLarge = inter(14, FontWeight.SemiBold),
    labelMedium = inter(12, FontWeight.SemiBold),
    labelSmall = inter(11, FontWeight.SemiBold),
)

/** Surtitre : Inter 600, majuscules espacées, couleur Golden Hour (« GOLDEN HOUR · FRONT DE MER »). */
val Overline = TextStyle(
    fontFamily = Inter,
    fontWeight = FontWeight.SemiBold,
    fontSize = 11.sp,
    letterSpacing = 0.25.em,
    color = GoldenHour,
)

@Composable
fun TvSausageTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = SunsetPink,
            onPrimary = NightInk,
            secondary = NeonCyan,
            onSecondary = NightInk,
            tertiary = GoldenHour,
            background = NightInk,
            onBackground = Sand,
            surface = SurfaceColor,
            onSurface = Sand,
            surfaceVariant = Asphalt,
            onSurfaceVariant = TextMuted,
            inverseSurface = Sand,
            inverseOnSurface = NightInk,
            border = Asphalt,
            error = CoralHeat,
        ),
        typography = AppTypography,
    ) {
        // Couleur de texte par défaut : sans elle, un Text sans couleur explicite sort en noir.
        CompositionLocalProvider(LocalContentColor provides Sand) {
            Box(Modifier.fillMaxSize().nightBackground()) { content() }
        }
    }
}

/** Fond « nuit néon » : encre, dégradé violet vers le bas et deux halos rose et cyan très discrets. */
fun Modifier.nightBackground(): Modifier = this
    .background(NightInk)
    // Dégradés créés une seule fois par taille d'écran, pas à chaque image.
    .drawWithCache {
        val vertical = Brush.verticalGradient(listOf(NightInk, Color(0xFF1E0D3C)), startY = 0f, endY = size.height)
        val pink = Brush.radialGradient(
            listOf(SunsetPink.copy(alpha = 0.16f), Color.Transparent),
            center = Offset(size.width * 0.1f, size.height * 1.05f),
            radius = size.width * 0.45f,
        )
        val cyan = Brush.radialGradient(
            listOf(NeonCyan.copy(alpha = 0.08f), Color.Transparent),
            center = Offset(size.width * 0.95f, size.height * 0.95f),
            radius = size.width * 0.35f,
        )
        onDrawBehind {
            drawRect(vertical)
            drawRect(pink)
            drawRect(cyan)
        }
    }

/**
 * Sélection « pilule coucher de soleil » : dessine le dégradé derrière l'élément quand il
 * a le focus (le conteneur de l'élément doit alors être transparent).
 * Nœud de modificateur léger : un changement de focus ne fait que redessiner l'élément,
 * sans recomposition (important dans les longues listes).
 */
fun Modifier.sunsetFocus(radius: Dp = 999.dp): Modifier = this then SunsetFocusElement(radius)

private data class SunsetFocusElement(val radius: Dp) : ModifierNodeElement<SunsetFocusNode>() {
    override fun create() = SunsetFocusNode(radius)
    override fun update(node: SunsetFocusNode) {
        node.radius = radius
        node.invalidateDraw()
    }
}

private class SunsetFocusNode(var radius: Dp) : Modifier.Node(), FocusEventModifierNode, DrawModifierNode {
    private var focused = false

    override fun onFocusEvent(focusState: FocusState) {
        val now = focusState.isFocused || focusState.hasFocus
        if (now != focused) {
            focused = now
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        if (focused) {
            val r = radius.toPx().coerceAtMost(size.height / 2)
            drawRoundRect(SunsetBrush, cornerRadius = CornerRadius(r, r))
        }
        drawContent()
    }
}
