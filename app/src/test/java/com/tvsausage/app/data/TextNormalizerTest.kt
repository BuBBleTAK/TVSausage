package com.tvsausage.app.data

import com.tvsausage.app.data.search.TextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Test

class TextNormalizerTest {
    @Test
    fun removesAccentsCaseAndPunctuation() {
        assertEquals("asterix mission cleopatre", TextNormalizer.normalize("Astérix : Mission Cléopâtre"))
        assertEquals("le diner de cons", TextNormalizer.normalize("Le Dîner de cons"))
        assertEquals("coeur de pirate", TextNormalizer.normalize("Cœur de pirate"))
        assertEquals("ete 85", TextNormalizer.normalize("  ÉTÉ   85 "))
    }
}
