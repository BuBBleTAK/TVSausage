package com.tvsausage.app.integration

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Faux fournisseur Xtream + M3U + XMLTV + images, pour tester sans réseau. */
class FakeServer {
    val server = MockWebServer()
    val requests = mutableListOf<String>()

    fun start(): FakeServer {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.requestUrl!!
                requests += url.toString()
                val path = url.encodedPath
                return when {
                    path == "/player_api.php" -> json(api(url.queryParameter("action"), url.queryParameter("vod_id"), url.queryParameter("series_id")))
                    path == "/xmltv.php" || path == "/epg.xml" -> MockResponse().setBody(xmltv())
                    path == "/list.m3u" -> MockResponse().setBody(m3u())
                    path.startsWith("/img/") -> image(path)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        return this
    }

    fun shutdown() = server.shutdown()

    val base: String get() = server.url("/").toString().removeSuffix("/")

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun img(name: String) = "$base/img/$name.png"

    private fun api(action: String?, vodId: String?, seriesId: String?): String = when (action) {
        null -> """{"user_info":{"auth":1,"status":"Active"},"server_info":{}}"""
        "get_live_categories" -> """[{"category_id":"1","category_name":"France"},{"category_id":"2","category_name":"Sport"}]"""
        "get_live_streams" -> """[
            {"num":1,"name":"TF1","stream_id":101,"stream_icon":"${img("tf1")}","epg_channel_id":"TF1.fr","category_id":"1"},
            {"num":2,"name":"France 2","stream_id":102,"stream_icon":"","epg_channel_id":"france2.fr","category_id":"1"},
            {"num":3,"name":"M6","stream_id":103,"stream_icon":"","epg_channel_id":"m6.fr","category_id":"1"},
            {"num":10,"name":"beIN Sports 1","stream_id":110,"stream_icon":"","epg_channel_id":null,"category_id":"2"}
        ]"""
        "get_vod_categories" -> """[{"category_id":"5","category_name":"Science-fiction"},{"category_id":"6","category_name":"Comédie"}]"""
        "get_vod_streams" -> """[
            {"stream_id":501,"name":"Inception (2010)","stream_icon":"${img("inception")}","rating":"8.4","added":"1700000000","category_id":"5","container_extension":"mkv"},
            {"stream_id":502,"name":"Interstellar","stream_icon":"${img("interstellar")}","rating":8.6,"added":"1700100000","category_id":"5","container_extension":"mp4"},
            {"stream_id":503,"name":"Le Dîner de cons","stream_icon":"${img("diner")}","rating":"7.6","added":"1600000000","category_id":"6","container_extension":"mp4"},
            {"stream_id":504,"name":"Astérix : Mission Cléopâtre","stream_icon":"${img("asterix")}","rating":"7.0","added":"1650000000","category_id":"6","container_extension":"mp4"},
            {"stream_id":505,"name":"Dune","stream_icon":"${img("dune")}","rating":"8.0","added":"1710000000","category_id":"5","container_extension":"mkv"},
            {"stream_id":506,"name":"Matrix","stream_icon":"${img("matrix")}","rating":"8.7","added":"1500000000","category_id":"5","container_extension":"mkv"}
        ]"""
        "get_vod_info" -> """{"info":{"plot":"Dom Cobb est un voleur expérimenté dans l'art périlleux de l'extraction : sa spécialité consiste à s'approprier les secrets les plus précieux d'un individu, enfouis au plus profond de son subconscient, pendant qu'il rêve.","genre":"Science-fiction, Action","cast":"Leonardo DiCaprio, Marion Cotillard, Elliot Page","director":"Christopher Nolan","duration_secs":8880,"backdrop_path":["${img("backdrop")}"],"releasedate":"2010-07-21"},"movie_data":{"stream_id":$vodId}}"""
        "get_series_categories" -> """[{"category_id":"8","category_name":"Séries FR"}]"""
        "get_series" -> """[
            {"series_id":"801","name":"Lupin","cover":"${img("lupin")}","plot":"Inspiré par les aventures d'Arsène Lupin, le gentleman cambrioleur Assane Diop veut venger son père, victime d'une injustice.","cast":"Omar Sy","genre":"Drame, Policier","releaseDate":"2021-01-08","rating":"7.5","backdrop_path":["${img("backdrop")}"],"last_modified":"1700000000","category_id":"8"},
            {"series_id":"802","name":"Dix pour cent","cover":"${img("dix")}","plot":"Une agence de stars.","genre":"Comédie","releaseDate":"2015","rating":"8.1","last_modified":"1600000000","category_id":"8"}
        ]"""
        "get_series_info" -> """{"info":{"name":"Lupin","plot":"Inspiré par les aventures d'Arsène Lupin, le gentleman cambrioleur Assane Diop veut venger son père.","cast":"Omar Sy, Ludivine Sagnier","director":"Louis Leterrier","backdrop_path":["${img("backdrop")}"]},
            "episodes":{"1":[
              {"id":"9001","episode_num":1,"title":"Chapitre 1","container_extension":"mp4","season":1,"info":{"plot":"Assane prépare le vol du collier de la Reine au Louvre.","duration_secs":2820,"movie_image":"${img("ep1")}"}},
              {"id":"9002","episode_num":2,"title":"Chapitre 2","container_extension":"mp4","season":1,"info":{"plot":"Assane se fait passer pour un détenu.","duration_secs":2700}}],
             "2":[{"id":"9101","episode_num":1,"title":"Chapitre 6","container_extension":"mp4","season":2,"info":{"plot":"Raoul a disparu.","duration_secs":2900}}]}}"""
        "get_short_epg" -> """{"epg_listings":[]}"""
        else -> "[]"
    }

    private fun xmltv(): String {
        val fmt = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }
        val hour = 3_600_000L
        // Calé sur l'instant présent (à la minute) : « Le 20h » est en cours quelle que soit l'heure du test.
        val start = System.currentTimeMillis() / 60_000 * 60_000 - hour / 2
        fun t(ms: Long) = fmt.format(Date(ms))
        fun prog(ch: String, s: Long, e: Long, title: String, desc: String) =
            """<programme start="${t(s)}" stop="${t(e)}" channel="$ch"><title lang="fr">$title</title><desc lang="fr">$desc</desc></programme>"""
        return """<?xml version="1.0" encoding="UTF-8"?><tv>
            ${prog("TF1.fr", start, start + hour, "Le 20h", "Toute l'actualité nationale et internationale, présentée en direct.")}
            ${prog("TF1.fr", start + hour, start + 3 * hour, "Le Grand Bleu", "Deux plongeurs rivaux repoussent leurs limites dans les eaux de la Méditerranée.")}
            ${prog("france2.fr", start, start + 2 * hour, "Envoyé spécial", "Magazine d'information et de reportages.")}
            ${prog("m6.fr", start - hour, start + hour, "Top Chef", "Les candidats affrontent une épreuve autour du chocolat.")}
            ${prog("unknown.fr", start, start + hour, "Ignoré", "Chaîne absente de la playlist.")}
            </tv>"""
    }

    private fun m3u(): String = """#EXTM3U url-tvg="$base/epg.xml"
        #EXTINF:-1 tvg-id="TF1.fr" tvg-logo="${img("tf1")}" group-title="TNT",TF1
        $base/live/a.ts
        #EXTINF:-1 tvg-id="m6.fr" group-title="TNT",M6
        $base/live/b.m3u8
        #EXTINF:-1 tvg-logo="${img("inception")}" group-title="Films",Inception (2010)
        $base/movie/u/p/1.mkv
        #EXTINF:-1 tvg-logo="${img("lupin")}" group-title="Séries",Lupin S01 E01
        $base/series/u/p/11.mp4
        #EXTINF:-1 group-title="Séries",Lupin S01 E02
        $base/series/u/p/12.mp4
        #EXTINF:-1 group-title="Séries",Dark S02E05
        $base/v/dark205.mkv
        """.trimIndent()

    /** Petite image colorée, différente pour chaque nom. */
    private fun image(path: String): MockResponse {
        val name = path.substringAfterLast('/').substringBefore('.')
        val hue = (name.hashCode() and 0xffff) % 360
        val wide = name == "backdrop" || name.startsWith("ep")
        val bmp = Bitmap.createBitmap(if (wide) 320 else 200, if (wide) 180 else 300, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.55f, 0.55f)))
        val paint = Paint().apply { color = Color.WHITE; textSize = 28f; isAntiAlias = true }
        c.drawText(name.uppercase(), 16f, bmp.height - 24f, paint)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        return MockResponse().setHeader("Content-Type", "image/png").setBody(Buffer().write(out.toByteArray()))
    }
}
