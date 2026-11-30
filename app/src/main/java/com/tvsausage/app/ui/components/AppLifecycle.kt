package com.tvsausage.app.ui.components

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * Cycle de vie de l'app (l'activité), et non de l'écran affiché. Celui d'un écran de la
 * navigation passe aussi par « arrêté » quand on le quitte (Retour) : s'en servir pour
 * mettre la lecture en pause coupait l'aperçu au retour du plein écran.
 */
@Composable
fun appLifecycle(): Lifecycle {
    val activity = LocalContext.current.findLifecycleOwner()
    return activity?.lifecycle ?: LocalLifecycleOwner.current.lifecycle
}

private tailrec fun Context.findLifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.findLifecycleOwner()
    else -> null
}
