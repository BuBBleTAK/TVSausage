package com.tvsausage.app.data.m3u

enum class EntryKind { LIVE, MOVIE, EPISODE }

data class EpisodeRef(val seriesName: String, val season: Int, val episode: Int)

/**
 * Une playlist M3U mélange souvent TV, films et épisodes. On les sépare d'après
 * l'URL (chemins /movie/ et /series/ des serveurs Xtream, extensions vidéo) et
 * d'après le nom (« S01E02 », « 1x02 »).
 */
object M3uClassifier {
    private val VIDEO_EXTENSIONS = setOf("mp4", "mkv", "avi", "mov", "m4v", "wmv", "flv", "webm", "mpg", "mpeg", "3gp")

    private val SXXEYY = Regex("""^(.*?)[\s._\-|:(\[]*\bS(\d{1,2})[\s._-]*E(\d{1,3})\b""", RegexOption.IGNORE_CASE)
    private val NXNN = Regex("""^(.*?)[\s._\-|:(\[]*\b(\d{1,2})x(\d{1,3})\b""", RegexOption.IGNORE_CASE)

    fun classify(url: String, name: String): EntryKind {
        val path = url.substringBefore('?').lowercase()
        val ext = path.substringAfterLast('/').substringAfterLast('.', "")
        return when {
            "/series/" in path -> EntryKind.EPISODE
            "/movie/" in path || "/movies/" in path -> EntryKind.MOVIE
            ext in VIDEO_EXTENSIONS -> if (parseEpisode(name) != null) EntryKind.EPISODE else EntryKind.MOVIE
            else -> EntryKind.LIVE
        }
    }

    fun parseEpisode(name: String): EpisodeRef? {
        val m = SXXEYY.find(name) ?: NXNN.find(name) ?: return null
        val series = m.groupValues[1].trim().trimEnd('-', '|', ':', '.', '(', '[').trim()
        if (series.isEmpty()) return null
        return EpisodeRef(series, m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }

    /** Clé de regroupement : « Breaking Bad », « breaking.bad » et « BREAKING BAD » donnent la même série. */
    fun seriesKey(name: String): String =
        name.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
}
