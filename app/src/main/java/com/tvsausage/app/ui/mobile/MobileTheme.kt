package com.tvsausage.app.ui.mobile

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.WindowManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.tvsausage.app.ui.theme.Asphalt
import com.tvsausage.app.ui.theme.CoralHeat
import com.tvsausage.app.ui.theme.GoldenHour
import com.tvsausage.app.ui.theme.NeonCyan
import com.tvsausage.app.ui.theme.NightInk
import com.tvsausage.app.ui.theme.Sand
import com.tvsausage.app.ui.theme.SunsetPink
import com.tvsausage.app.ui.theme.SurfaceColor
import com.tvsausage.app.ui.theme.TextMuted
import com.tvsausage.app.ui.theme.TvSausageTheme
import androidx.tv.material3.MaterialTheme as TvMaterialTheme

/** Vrai sur une TV (Shield…) : interface télécommande ; faux sur téléphone : interface tactile. */
fun Context.isTelevision(): Boolean {
    val uiMode = (getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
    return uiMode == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}

fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Thème de la version mobile : même direction artistique que la TV (couleurs, Anton/Inter),
 * appliquée aux composants tactiles Material 3.
 */
@Composable
fun MobileTheme(content: @Composable () -> Unit) {
    TvSausageTheme {
        val t = TvMaterialTheme.typography
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = SunsetPink,
                onPrimary = NightInk,
                secondary = NeonCyan,
                onSecondary = NightInk,
                tertiary = GoldenHour,
                onTertiary = NightInk,
                background = NightInk,
                onBackground = Sand,
                surface = SurfaceColor,
                onSurface = Sand,
                surfaceVariant = Asphalt,
                onSurfaceVariant = TextMuted,
                surfaceContainer = SurfaceColor,
                surfaceContainerHigh = Asphalt,
                surfaceContainerHighest = Asphalt,
                outline = Sand.copy(alpha = 0.3f),
                outlineVariant = Sand.copy(alpha = 0.12f),
                error = CoralHeat,
            ),
            typography = Typography(
                displayLarge = t.displayLarge, displayMedium = t.displayMedium, displaySmall = t.displaySmall,
                headlineLarge = t.headlineLarge, headlineMedium = t.headlineMedium, headlineSmall = t.headlineSmall,
                titleLarge = t.titleLarge, titleMedium = t.titleMedium, titleSmall = t.titleSmall,
                bodyLarge = t.bodyLarge, bodyMedium = t.bodyMedium, bodySmall = t.bodySmall,
                labelLarge = t.labelLarge, labelMedium = t.labelMedium, labelSmall = t.labelSmall,
            ),
        ) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Sand) { content() }
        }
    }
}

/**
 * Lecteur plein écran : paysage (selon le capteur), barres système masquées (elles
 * réapparaissent d'un glissement) et écran maintenu allumé. Tout est rétabli en sortie.
 */
@Composable
fun LandscapeFullscreen() {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val previousOrientation = activity.requestedOrientation
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            activity.requestedOrientation = previousOrientation
            controller.show(WindowInsetsCompat.Type.systemBars())
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
