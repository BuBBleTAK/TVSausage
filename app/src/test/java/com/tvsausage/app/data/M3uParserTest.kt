package com.tvsausage.app.data

import com.tvsausage.app.data.m3u.M3uParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uParserTest {

    private fun parse(text: String): Pair<M3uParser, List<com.tvsausage.app.data.m3u.M3uEntry>> {
        val parser = M3uParser(text.reader().buffered())
        return parser to parser.entries().toList()
    }

    @Test
    fun parsesAttributesGroupsAndHeader() {
        val (parser, entries) = parse(
            """
            #EXTM3U url-tvg="http://epg.example/guide.xml.gz"
            #EXTINF:-1 tvg-id="tf1.fr" tvg-name="TF1" tvg-logo="http://logo/tf1.png" group-title="Généralistes" tvg-chno="1",TF1 HD
            http://stream.example/tf1.m3u8
            #EXTINF:-1 tvg-id="" group-title="Info, Actu",BFM, la chaîne
            #EXTVLCOPT:http-user-agent=Mozilla/5.0
            #EXTVLCOPT:http-referrer=http://ref.example/
            http://stream.example/bfm.ts
            #EXTINF:-1 http-user-agent="UA attr" http-referrer="http://r/",Attr UA
            http://stream.example/ua.ts
            """.trimIndent(),
        )
        assertEquals("http://epg.example/guide.xml.gz", parser.epgUrl)
        assertEquals(3, entries.size)
        assertEquals("UA attr", entries[2].userAgent)
        assertEquals("http://r/", entries[2].referrer)

        val tf1 = entries[0]
        assertEquals("TF1 HD", tf1.name)
        assertEquals("Généralistes", tf1.group)
        assertEquals("tf1.fr", tf1.tvgId)
        assertEquals("http://logo/tf1.png", tf1.logo)
        assertEquals(1, tf1.number)

        val bfm = entries[1]
        assertEquals("BFM, la chaîne", bfm.name)
        assertEquals("Info, Actu", bfm.group)
        assertNull(bfm.tvgId)
        assertEquals("Mozilla/5.0", bfm.userAgent)
        assertEquals("http://ref.example/", bfm.referrer)
    }

    @Test
    fun handlesExtgrpBomAndMissingName() {
        val (_, entries) = parse(
            "\uFEFF#EXTM3U\r\n#EXTINF:-1 tvg-name=\"Arte\",\r\n#EXTGRP:Culture\r\nhttp://s/arte\r\nhttp://s/bare/stream.ts\r\n",
        )
        assertEquals(2, entries.size)
        assertEquals("Arte", entries[0].name)
        assertEquals("Culture", entries[0].group)
        assertEquals("stream.ts", entries[1].name)
        assertNull(entries[1].group)
    }

    @Test
    fun streamsLargePlaylists() {
        val sb = StringBuilder("#EXTM3U\n")
        repeat(50_000) { sb.append("#EXTINF:-1 group-title=\"G${it % 20}\",Ch $it\nhttp://s/$it.ts\n") }
        val (_, entries) = parse(sb.toString())
        assertEquals(50_000, entries.size)
        assertEquals("Ch 49999", entries.last().name)
    }
}
