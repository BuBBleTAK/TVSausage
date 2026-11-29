package com.tvsausage.app.data.xtream

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeToSequence
import okhttp3.HttpUrl
import okio.ByteString.Companion.decodeBase64
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InputStream

data class XtreamCategory(val id: String, val name: String)

data class XtreamLiveStream(
    val streamId: String,
    val name: String,
    val icon: String?,
    val epgChannelId: String?,
    val categoryId: String?,
    val num: Int?,
)

data class XtreamVod(
    val streamId: String,
    val name: String,
    val icon: String?,
    val categoryId: String?,
    val rating: Double?,
    val year: Int?,
    val added: Long?,
    val extension: String,
)

data class XtreamSeries(
    val seriesId: String,
    val name: String,
    val cover: String?,
    val categoryId: String?,
    val plot: String?,
    val genre: String?,
    val cast: String?,
    val director: String?,
    val rating: Double?,
    val year: Int?,
    val backdrop: String?,
    val lastModified: Long?,
)

data class XtreamVodInfo(
    val plot: String?,
    val genre: String?,
    val cast: String?,
    val director: String?,
    val durationSecs: Int?,
    val backdrop: String?,
    val poster: String?,
    val rating: Double?,
    val year: Int?,
)

data class XtreamEpisode(
    val id: String,
    val season: Int,
    val episode: Int,
    val title: String,
    val extension: String,
    val plot: String?,
    val image: String?,
    val durationSecs: Int?,
)

data class XtreamSeriesInfo(
    val plot: String?,
    val genre: String?,
    val cast: String?,
    val director: String?,
    val backdrop: String?,
    val cover: String?,
    val episodes: List<XtreamEpisode>,
)

data class XtreamEpgEntry(val title: String, val description: String?, val start: Long, val stop: Long)

class XtreamException(message: String) : IOException(message)

/**
 * Client de l'API Xtream Codes (player_api.php). Les réponses sont décodées en
 * streaming : une liste de 30 000 chaînes ne passe jamais entièrement en mémoire.
 */
class XtreamClient(
    private val http: OkHttpClient,
    server: String,
    private val username: String,
    private val password: String,
) {
    val baseUrl: String = normalizeServer(server)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun apiUrl(action: String?): HttpUrl =
        "$baseUrl/player_api.php".toHttpUrl().newBuilder()
            .addQueryParameter("username", username)
            .addQueryParameter("password", password)
            .apply { if (action != null) addQueryParameter("action", action) }
            .build()

    private fun <T> get(url: HttpUrl, block: (InputStream) -> T): T {
        val request = Request.Builder().url(url).build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw XtreamException("HTTP ${response.code}")
            return block(response.body!!.byteStream())
        }
    }

    /** Vérifie les identifiants. Lève une [XtreamException] s'ils sont refusés. */
    fun authenticate() {
        val root = get(apiUrl(null)) { json.parseToJsonElement(it.bufferedReader().readText()) }
        val userInfo = (root as? JsonObject)?.get("user_info") as? JsonObject
            ?: throw XtreamException("Invalid server response")
        if (userInfo.int("auth") == 0) throw XtreamException("Authentication refused")
        val status = userInfo.str("status")
        if (status != null && !status.equals("Active", ignoreCase = true)) {
            throw XtreamException("Account status: $status")
        }
    }

    fun liveCategories(): List<XtreamCategory> = get(apiUrl("get_live_categories")) { stream ->
        val root = json.parseToJsonElement(stream.bufferedReader().readText())
        (root as? JsonArray).orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.str("category_id") ?: return@mapNotNull null
            XtreamCategory(id, obj.str("category_name") ?: id)
        }
    }

    /** Appelle [onStream] pour chaque chaîne, au fil du téléchargement. */
    @OptIn(ExperimentalSerializationApi::class)
    fun forEachLiveStream(onStream: (XtreamLiveStream) -> Unit) = get(apiUrl("get_live_streams")) { stream ->
        json.decodeToSequence(stream, JsonElement.serializer(), DecodeSequenceMode.ARRAY_WRAPPED)
            .forEach { el ->
                parseLiveStream(el)?.let(onStream)
            }
    }

    fun liveStreamUrl(streamId: String): String = "$baseUrl/live/$username/$password/$streamId.ts"

    fun movieUrl(streamId: String, ext: String) = "$baseUrl/movie/$username/$password/$streamId.$ext"

    fun episodeUrl(episodeId: String, ext: String) = "$baseUrl/series/$username/$password/$episodeId.$ext"

    private fun categories(action: String): List<XtreamCategory> = get(apiUrl(action)) { stream ->
        val root = json.parseToJsonElement(stream.bufferedReader().readText())
        (root as? JsonArray).orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.str("category_id") ?: return@mapNotNull null
            XtreamCategory(id, obj.str("category_name") ?: id)
        }
    }

    fun vodCategories() = categories("get_vod_categories")

    fun seriesCategories() = categories("get_series_categories")

    @OptIn(ExperimentalSerializationApi::class)
    private fun forEachInArray(action: String, block: (JsonElement) -> Unit) = get(apiUrl(action)) { stream ->
        json.decodeToSequence(stream, JsonElement.serializer(), DecodeSequenceMode.ARRAY_WRAPPED).forEach(block)
    }

    fun forEachVod(onItem: (XtreamVod) -> Unit) = forEachInArray("get_vod_streams") { el ->
        parseVod(el)?.let(onItem)
    }

    fun forEachSeries(onItem: (XtreamSeries) -> Unit) = forEachInArray("get_series") { el ->
        parseSeries(el)?.let(onItem)
    }

    fun vodInfo(streamId: String): XtreamVodInfo {
        val url = apiUrl("get_vod_info").newBuilder().addQueryParameter("vod_id", streamId).build()
        val root = get(url) { json.parseToJsonElement(it.bufferedReader().readText()) }
        return parseVodInfo(root)
    }

    fun seriesInfo(seriesId: String): XtreamSeriesInfo {
        val url = apiUrl("get_series_info").newBuilder().addQueryParameter("series_id", seriesId).build()
        val root = get(url) { json.parseToJsonElement(it.bufferedReader().readText()) }
        return parseSeriesInfo(root)
    }

    /** EPG courte d'une chaîne, utilisée quand le XMLTV ne la couvre pas. */
    fun shortEpg(streamId: String, limit: Int = 6): List<XtreamEpgEntry> {
        val url = apiUrl("get_short_epg").newBuilder()
            .addQueryParameter("stream_id", streamId)
            .addQueryParameter("limit", limit.toString())
            .build()
        val root = get(url) { json.parseToJsonElement(it.bufferedReader().readText()) }
        return parseShortEpg(root)
    }

    companion object {
        fun normalizeServer(server: String): String {
            var s = server.trim()
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            val url = s.toHttpUrl()
            val port = if (url.port == HttpUrl.defaultPort(url.scheme)) "" else ":${url.port}"
            return "${url.scheme}://${url.host}$port"
        }

        internal fun parseVod(el: JsonElement): XtreamVod? {
            val obj = el as? JsonObject ?: return null
            val id = obj.str("stream_id") ?: return null
            val name = obj.str("name")?.trim().orEmpty().ifEmpty { id }
            return XtreamVod(
                streamId = id,
                name = name,
                icon = obj.str("stream_icon")?.ifBlank { null },
                categoryId = obj.str("category_id"),
                rating = obj.double("rating")?.takeIf { it > 0 },
                year = obj.int("year") ?: yearFrom(obj.str("releasedate")) ?: yearFrom(name),
                added = obj.str("added")?.toLongOrNull()?.times(1000),
                extension = obj.str("container_extension")?.ifBlank { null } ?: "mp4",
            )
        }

        internal fun parseSeries(el: JsonElement): XtreamSeries? {
            val obj = el as? JsonObject ?: return null
            val id = obj.str("series_id") ?: return null
            val name = obj.str("name")?.trim().orEmpty().ifEmpty { id }
            return XtreamSeries(
                seriesId = id,
                name = name,
                cover = obj.str("cover")?.ifBlank { null },
                categoryId = obj.str("category_id"),
                plot = obj.str("plot")?.ifBlank { null },
                genre = obj.str("genre")?.ifBlank { null },
                cast = obj.str("cast")?.ifBlank { null },
                director = obj.str("director")?.ifBlank { null },
                rating = obj.double("rating")?.takeIf { it > 0 },
                year = yearFrom(obj.str("releaseDate") ?: obj.str("release_date")) ?: yearFrom(name),
                backdrop = obj.firstString("backdrop_path"),
                lastModified = obj.str("last_modified")?.toLongOrNull()?.times(1000),
            )
        }

        internal fun parseVodInfo(root: JsonElement): XtreamVodInfo {
            // Certains serveurs renvoient « info: [] » quand ils n'ont rien.
            val info = (root as? JsonObject)?.get("info") as? JsonObject ?: JsonObject(emptyMap())
            return XtreamVodInfo(
                plot = (info.str("plot") ?: info.str("description"))?.ifBlank { null },
                genre = info.str("genre")?.ifBlank { null },
                cast = (info.str("cast") ?: info.str("actors"))?.ifBlank { null },
                director = info.str("director")?.ifBlank { null },
                durationSecs = info.int("duration_secs")?.takeIf { it > 0 } ?: durationFrom(info.str("duration")),
                backdrop = info.firstString("backdrop_path"),
                poster = (info.str("movie_image") ?: info.str("cover_big"))?.ifBlank { null },
                rating = info.double("rating")?.takeIf { it > 0 },
                year = yearFrom(info.str("releasedate") ?: info.str("release_date")),
            )
        }

        internal fun parseSeriesInfo(root: JsonElement): XtreamSeriesInfo {
            val obj = root as? JsonObject ?: JsonObject(emptyMap())
            val info = obj["info"] as? JsonObject ?: JsonObject(emptyMap())
            // « episodes » est un objet { "1": [...], "2": [...] } ou, selon les serveurs, une liste de listes.
            val groups: List<JsonElement> = when (val e = obj["episodes"]) {
                is JsonObject -> e.values.toList()
                is JsonArray -> e.toList()
                else -> emptyList()
            }
            val episodes = groups.flatMap { g ->
                (g as? JsonArray).orEmpty().mapNotNull { ep ->
                    val o = ep as? JsonObject ?: return@mapNotNull null
                    val id = o.str("id") ?: return@mapNotNull null
                    val epInfo = o["info"] as? JsonObject ?: JsonObject(emptyMap())
                    XtreamEpisode(
                        id = id,
                        season = o.int("season") ?: 1,
                        episode = o.int("episode_num") ?: 0,
                        title = o.str("title")?.trim().orEmpty(),
                        extension = o.str("container_extension")?.ifBlank { null } ?: "mp4",
                        plot = epInfo.str("plot")?.ifBlank { null },
                        image = epInfo.str("movie_image")?.ifBlank { null },
                        durationSecs = epInfo.int("duration_secs")?.takeIf { it > 0 } ?: durationFrom(epInfo.str("duration")),
                    )
                }
            }.sortedWith(compareBy({ it.season }, { it.episode }))
            return XtreamSeriesInfo(
                plot = info.str("plot")?.ifBlank { null },
                genre = info.str("genre")?.ifBlank { null },
                cast = info.str("cast")?.ifBlank { null },
                director = info.str("director")?.ifBlank { null },
                backdrop = info.firstString("backdrop_path"),
                cover = info.str("cover")?.ifBlank { null },
                episodes = episodes,
            )
        }

        internal fun parseShortEpg(root: JsonElement): List<XtreamEpgEntry> {
            val list = ((root as? JsonObject)?.get("epg_listings") as? JsonArray).orEmpty()
            return list.mapNotNull { el ->
                val o = el as? JsonObject ?: return@mapNotNull null
                val start = o.str("start_timestamp")?.toLongOrNull() ?: return@mapNotNull null
                val stop = (o.str("stop_timestamp") ?: o.str("end_timestamp"))?.toLongOrNull() ?: return@mapNotNull null
                XtreamEpgEntry(
                    title = decodeBase64(o.str("title")).ifBlank { return@mapNotNull null },
                    description = decodeBase64(o.str("description")).ifBlank { null },
                    start = start * 1000,
                    stop = stop * 1000,
                )
            }
        }

        private fun decodeBase64(value: String?): String {
            if (value.isNullOrEmpty()) return ""
            // Okio : fonctionne dès Android 7 (java.util.Base64 exige Android 8).
            return (value.decodeBase64()?.utf8() ?: value).trim()
        }

        private val YEAR = Regex("""\b(19[0-9]{2}|20[0-9]{2})\b""")

        internal fun yearFrom(text: String?): Int? = text?.let { YEAR.find(it)?.value?.toIntOrNull() }

        /** « 01:52:10 » → secondes. */
        internal fun durationFrom(text: String?): Int? {
            val parts = text?.split(':')?.map { it.trim().toIntOrNull() ?: return null } ?: return null
            return when (parts.size) {
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                2 -> parts[0] * 60 + parts[1]
                else -> null
            }?.takeIf { it > 0 }
        }

        internal fun parseLiveStream(el: JsonElement): XtreamLiveStream? {
            val obj = el as? JsonObject ?: return null
            val id = obj.str("stream_id") ?: return null
            return XtreamLiveStream(
                streamId = id,
                name = obj.str("name")?.trim().orEmpty().ifEmpty { id },
                icon = obj.str("stream_icon")?.ifBlank { null },
                epgChannelId = obj.str("epg_channel_id")?.ifBlank { null },
                categoryId = obj.str("category_id"),
                num = obj.int("num"),
            )
        }
    }
}

/** Les serveurs Xtream renvoient indifféremment des nombres ou des chaînes. */
internal fun JsonObject.str(key: String): String? {
    val p = this[key] as? JsonPrimitive ?: return null
    if (p is JsonNull) return null
    return p.content
}

internal fun JsonObject.int(key: String): Int? = str(key)?.trim()?.toDoubleOrNull()?.toInt()

internal fun JsonObject.double(key: String): Double? = str(key)?.trim()?.replace(',', '.')?.toDoubleOrNull()

/** Champ texte ou premier élément d'une liste de textes (ex. backdrop_path). */
internal fun JsonObject.firstString(key: String): String? = when (val v = this[key]) {
    is JsonArray -> (v.firstOrNull() as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
    is JsonPrimitive -> if (v is JsonNull) null else v.content
    else -> null
}?.ifBlank { null }
