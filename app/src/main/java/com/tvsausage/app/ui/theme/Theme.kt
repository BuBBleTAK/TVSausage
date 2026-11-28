package com.tvsausage.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

val Brand = Color(0xFFE8673C)
val Background = Color(0xFF101014)
val SurfaceColor = Color(0xFF1B1B22)
val SurfaceHigh = Color(0xFF26262F)
val TextMuted = Color(0xFFA6A6B4)

@Composable
fun TvSausageTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Brand,
            onPrimary = Color.White,
            secondary = Brand,
            background = Background,
            onBackground = Color.White,
            surface = SurfaceColor,
            onSurface = Color.White,
            surfaceVariant = SurfaceHigh,
            onSurfaceVariant = TextMuted,
            inverseSurface = Color.White,
            inverseOnSurface = Color.Black,
            error = Color(0xFFFF6B6B),
        ),
    ) {
        // Couleur de texte par défaut : sans elle, un Text sans couleur explicite sort en noir.
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Box(Modifier.fillMaxSize().background(Background)) { content() }
        }
    }
}
