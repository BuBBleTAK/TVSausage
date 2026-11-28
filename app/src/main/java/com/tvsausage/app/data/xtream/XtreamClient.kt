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

    companion object {
        fun normalizeServer(server: String): String {
            var s = server.trim()
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            val url = s.toHttpUrl()
            val port = if (url.port == HttpUrl.defaultPort(url.scheme)) "" else ":${url.port}"
            return "${url.scheme}://${url.host}$port"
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
