package com.tvsausage.app.data

import com.tvsausage.app.data.epg.XmltvParser
import com.tvsausage.app.data.epg.XmltvProgramme
import com.tvsausage.app.data.epg.epgKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.util.Calendar
import java.util.TimeZone

class XmltvParserTest {
    @Test
    fun parsesTimesWithOffsets() {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear(); set(2024, Calendar.NOVEMBER, 28, 19, 30, 0)
        }
        assertEquals(cal.timeInMillis, XmltvParser.parseTime("20241128203000 +0100"))
        assertEquals(cal.timeInMillis, XmltvParser.parseTime("20241128193000"))
        assertEquals(cal.timeInMillis, XmltvParser.parseTime("20241128143000 -0500"))
        assertNull(XmltvParser.parseTime("garbage"))
    }

    @Test
    fun parsesOnlyKnownChannels() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <tv>
              <channel id="tf1.fr"><display-name>TF1</display-name></channel>
              <programme start="20241128200000 +0100" stop="20241128210000 +0100" channel="TF1.fr@HD">
                <title lang="fr">Journal &amp; météo</title>
                <title lang="en">News</title>
                <desc lang="fr">Les infos du soir.</desc>
                <category>News</category>
              </programme>
              <programme start="20241128200000 +0100" stop="20241128210000 +0100" channel="other.fr">
                <title>Ignored</title><desc>nested <b>tags</b> skipped</desc>
              </programme>
              <programme start="20241128210000 +0100" stop="20241128223000 +0100" channel="tf1.fr">
                <title>Film</title>
              </programme>
            </tv>"""
        val parser = KXmlParser().apply { setInput(xml.reader()) }
        val keys = setOf("tf1.fr")
        val out = mutableListOf<XmltvProgramme>()
        XmltvParser(parser).parse(acceptChannel = { epgKey(it) in keys }) { out += it }
        assertEquals(2, out.size)
        assertEquals("Journal & météo", out[0].title)
        assertEquals("Les infos du soir.", out[0].description)
        assertEquals(3_600_000L, out[0].stop - out[0].start)
        assertEquals("Film", out[1].title)
        assertNull(out[1].description)
    }
}
