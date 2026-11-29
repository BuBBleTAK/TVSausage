package com.tvsausage.app.ui.components

import android.content.Context
import android.widget.Toast
import com.tvsausage.app.R

/** Confirmation discrète après un appui long sur une affiche ou une chaîne. */
fun showFavoriteToast(context: Context, added: Boolean) {
    Toast.makeText(
        context,
        if (added) R.string.favorite_added else R.string.favorite_removed,
        Toast.LENGTH_SHORT,
    ).show()
}
