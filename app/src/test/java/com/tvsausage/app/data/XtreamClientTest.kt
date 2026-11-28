package com.tvsausage.app.data

import com.tvsausage.app.data.xtream.XtreamClient
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class XtreamClientTest {

    @Test
    fun normalizesServerUrls() {
        assertEquals("http://host.tv:8080", XtreamClient.normalizeServer("host.tv:8080"))
        assertEquals("http://host.tv:8080", XtreamClient.normalizeServer(" http://host.tv:8080/player_api.php "))
        assertEquals("https://host.tv", XtreamClient.normalizeServer("https://host.tv:443/"))
    }

    @Test
    fun parsesStreamsWithMixedTypes() {
        val a = XtreamClient.parseLiveStream(
            Json.parseToJsonElement(
                """{"num":3,"name":" France 2 ","stream_id":1234,"stream_icon":"","epg_channel_id":null,"category_id":"7"}""",
            ),
        )!!
        assertEquals("1234", a.streamId)
        assertEquals("France 2", a.name)
        assertEquals(3, a.num)
        assertNull(a.icon)
        assertNull(a.epgChannelId)
        assertEquals("7", a.categoryId)

        val b = XtreamClient.parseLiveStream(Json.parseToJsonElement("""{"num":"12","stream_id":"9"}"""))!!
        assertEquals(12, b.num)
        assertEquals("9", b.name)
    }
}

class XtreamMediaParsingTest {
    private fun json(s: String) = kotlinx.serialization.json.Json.parseToJsonElement(s)

    @Test
    fun parsesVodAndSeriesLists() {
        val vod = XtreamClient.parseVod(
            json("""{"stream_id":42,"name":"Inception (2010)","stream_icon":"http://i/p.jpg","rating":"8.4","added":"1700000000","category_id":"3","container_extension":"mkv"}"""),
        )!!
        assertEquals("42", vod.streamId)
        assertEquals(2010, vod.year)
        assertEquals(8.4, vod.rating!!, 0.001)
        assertEquals(1_700_000_000_000L, vod.added)
        assertEquals("mkv", vod.extension)

        val series = XtreamClient.parseSeries(
            json("""{"series_id":"7","name":"Dark","cover":"c.jpg","plot":"Time travel.","releaseDate":"2017-12-01","rating":0,"backdrop_path":["b1.jpg","b2.jpg"],"last_modified":"1600000000"}"""),
        )!!
        assertEquals("Dark", series.name)
        assertEquals(2017, series.year)
        assertNull(series.rating)
        assertEquals("b1.jpg", series.backdrop)
        assertEquals("Time travel.", series.plot)
    }

    @Test
    fun parsesDetails() {
        val info = XtreamClient.parseVodInfo(
            json("""{"info":{"plot":"A thief…","genre":"Sci-Fi","cast":"Leo","director":"Nolan","duration":"02:28:00","backdrop_path":["bd.jpg"],"releasedate":"2010-07-16"},"movie_data":{}}"""),
        )
        assertEquals("A thief…", info.plot)
        assertEquals(8880, info.durationSecs)
        assertEquals("bd.jpg", info.backdrop)
        assertEquals(2010, info.year)
        // Réponse vide « info: [] » : pas de plantage.
        assertNull(XtreamClient.parseVodInfo(json("""{"info":[],"movie_data":{}}""")).plot)

        val s = XtreamClient.parseSeriesInfo(
            json("""{"info":{"plot":"P"},"episodes":{"2":[{"id":"20","episode_num":1,"title":"Two","container_extension":"mp4","season":2,"info":{"duration_secs":3000}}],"1":[{"id":"11","episode_num":2,"title":"B","season":1,"info":[]},{"id":"10","episode_num":"1","title":"A","season":1}]}}"""),
        )
        assertEquals(listOf("10", "11", "20"), s.episodes.map { it.id })
        assertEquals(3000, s.episodes.last().durationSecs)
        val list = XtreamClient.parseSeriesInfo(json("""{"episodes":[[{"id":"1","episode_num":1,"season":1}]]}"""))
        assertEquals(1, list.episodes.size)
    }

    @Test
    fun decodesShortEpg() {
        val title = java.util.Base64.getEncoder().encodeToString("Le 20h".toByteArray())
        val entries = XtreamClient.parseShortEpg(
            json("""{"epg_listings":[{"title":"$title","description":"","start_timestamp":"1700000000","stop_timestamp":"1700001800"}]}"""),
        )
        assertEquals(1, entries.size)
        assertEquals("Le 20h", entries[0].title)
        assertNull(entries[0].description)
        assertEquals(1_800_000L, entries[0].stop - entries[0].start)
    }
}
