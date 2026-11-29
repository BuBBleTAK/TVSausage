package com.tvsausage.app.data.search

import java.text.Normalizer

/**
 * Forme de comparaison d'un titre : minuscules, sans accents ni ligatures, espaces
 * simplifiés. « Astérix : Mission Cléopâtre » → « asterix mission cleopatre ».
 */
object TextNormalizer {
    private val MARKS = Regex("\\p{Mn}+")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{N}]+")

    fun normalize(text: String): String {
        val lower = text.lowercase()
            .replace("œ", "oe").replace("æ", "ae").replace("ß", "ss")
        val noAccents = MARKS.replace(Normalizer.normalize(lower, Normalizer.Form.NFD), "")
        return NON_ALNUM.replace(noAccents, " ").trim()
    }
}
