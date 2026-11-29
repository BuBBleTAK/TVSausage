package com.tvsausage.app.data

import com.tvsausage.app.data.m3u.EntryKind
import com.tvsausage.app.data.m3u.M3uClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uClassifierTest {
    @Test
    fun classifiesByUrlAndName() {
        assertEquals(EntryKind.LIVE, M3uClassifier.classify("http://h/live/u/p/1.ts", "TF1"))
        assertEquals(EntryKind.LIVE, M3uClassifier.classify("https://cdn/x/playlist.m3u8", "France 2"))
        assertEquals(EntryKind.LIVE, M3uClassifier.classify("http://h:8080/u/p/123", "M6"))
        assertEquals(EntryKind.MOVIE, M3uClassifier.classify("http://h/movie/u/p/55.mkv", "Inception (2010)"))
        assertEquals(EntryKind.MOVIE, M3uClassifier.classify("http://h/files/film.mp4?token=1", "Film"))
        assertEquals(EntryKind.EPISODE, M3uClassifier.classify("http://h/series/u/p/9.mp4", "Dark S01 E02"))
        assertEquals(EntryKind.EPISODE, M3uClassifier.classify("http://h/v/dark.mkv", "Dark S02E05"))
    }

    @Test
    fun parsesEpisodeNames() {
        val a = M3uClassifier.parseEpisode("Breaking Bad S03E07")!!
        assertEquals("Breaking Bad", a.seriesName); assertEquals(3, a.season); assertEquals(7, a.episode)
        val b = M3uClassifier.parseEpisode("FR - The Office (US) - s1 e12")!!
        assertEquals("FR - The Office (US)", b.seriesName); assertEquals(1, b.season); assertEquals(12, b.episode)
        val c = M3uClassifier.parseEpisode("Lupin 2x03")!!
        assertEquals("Lupin", c.seriesName); assertEquals(2, c.season); assertEquals(3, c.episode)
        assertNull(M3uClassifier.parseEpisode("Inception (2010)"))
        assertEquals(M3uClassifier.seriesKey("Breaking.Bad"), M3uClassifier.seriesKey("BREAKING BAD"))
    }
}
