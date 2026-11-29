package com.tvsausage.app.ui.components

import androidx.compose.material.icons.materialIcon
import androidx.compose.material.icons.materialPath
import androidx.compose.ui.graphics.vector.ImageVector

/** Icônes maison (formes simples) pour le rail de navigation. */
object AppIcons {
    /** Écran sur pied. */
    val Tv: ImageVector = materialIcon(name = "TVSausage.Tv") {
        materialPath {
            moveTo(3f, 4f); horizontalLineTo(21f); verticalLineTo(16f); horizontalLineTo(3f); close()
            moveTo(8f, 18f); horizontalLineTo(16f); verticalLineTo(20f); horizontalLineTo(8f); close()
        }
    }

    /** Clap de cinéma. */
    val Movie: ImageVector = materialIcon(name = "TVSausage.Movie") {
        materialPath {
            moveTo(3f, 9f); horizontalLineTo(21f); verticalLineTo(20f); horizontalLineTo(3f); close()
            moveTo(3f, 4f); horizontalLineTo(18f); lineTo(20f, 7.5f); horizontalLineTo(3f); close()
        }
    }

    /** Pile d'épisodes. */
    val Series: ImageVector = materialIcon(name = "TVSausage.Series") {
        materialPath {
            moveTo(7f, 3f); horizontalLineTo(21f); verticalLineTo(15f); horizontalLineTo(7f); close()
            moveTo(3f, 7f); horizontalLineTo(5f); verticalLineTo(19f); horizontalLineTo(17f); verticalLineTo(21f)
            horizontalLineTo(3f); close()
        }
    }
}
