package com.tvsausage.app.ui.mobile

import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.remember
import android.view.OrientationEventListener
import android.provider.Settings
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
 * Orientation des lecteurs du téléphone. Le bouton « portrait / paysage » force une orientation ;
 * dès que le téléphone est tenu dans ce sens (et si la rotation automatique est activée), on
 * rend la main au capteur : tourner le téléphone rebascule ensuite librement.
 */
class PlayerOrientation internal constructor(private val activity: Activity?) {
    private var forcedLandscape: Boolean? = null

    private val listener: OrientationEventListener? = activity?.let {
        object : OrientationEventListener(it) {
            override fun onOrientationChanged(degrees: Int) {
                val forced = forcedLandscape ?: return
                if (degrees == ORIENTATION_UNKNOWN) return
                val heldLandscape = degrees in 60..120 || degrees in 240..300
                val heldPortrait = degrees <= 25 || degrees >= 335
                if ((forced && heldLandscape) || (!forced && heldPortrait)) {
                    if (autoRotateEnabled()) release()
                }
            }
        }
    }

    /** Force le paysage ([landscape]) ou le portrait. */
    fun force(landscape: Boolean) {
        val act = activity ?: return
        forcedLandscape = landscape
        act.requestedOrientation =
            if (landscape) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        listener?.takeIf { it.canDetectOrientation() }?.enable()
    }

    /** Rend la main au capteur (et au réglage de rotation automatique). */
    fun release() {
        forcedLandscape = null
        listener?.disable()
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private fun autoRotateEnabled(): Boolean = activity?.let {
        Settings.System.getInt(it.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
    } ?: false
}

/** [PlayerOrientation] lié à l'écran : rendu au capteur quand l'écran disparaît. */
@Composable
fun rememberPlayerOrientation(startLandscape: Boolean = false): PlayerOrientation {
    val activity = LocalContext.current.findActivity()
    val orientation = remember(activity) { PlayerOrientation(activity) }
    DisposableEffect(orientation) {
        if (startLandscape) orientation.force(true)
        onDispose { orientation.release() }
    }
    return orientation
}

/** Vrai en paysage (d'après la configuration courante de l'écran). */
@Composable
fun isLandscape(): Boolean = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

/**
 * Pendant la lecture : écran maintenu allumé, et en [immersive] (paysage plein écran) barres
 * système masquées (elles réapparaissent d'un glissement). Tout est rétabli en sortie.
 */
@Composable
fun PlaybackWindow(immersive: Boolean) {
    val activity = LocalContext.current.findActivity() ?: return
    DisposableEffect(activity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    DisposableEffect(activity, immersive) {
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (immersive) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
