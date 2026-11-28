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
