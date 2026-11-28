package com.tvsausage.app.data.m3u

import java.io.BufferedReader

data class M3uEntry(
    val name: String,
    val url: String,
    val group: String?,
    val logo: String?,
    val tvgId: String?,
    val number: Int?,
    val userAgent: String?,
    val referrer: String?,
)

/**
 * Parseur M3U/M3U8 « étendu » en streaming : il lit ligne par ligne et ne garde
 * jamais la playlist entière en mémoire, ce qui permet d'avaler des listes de
 * plusieurs dizaines de milliers de chaînes.
 */
class M3uParser(private val reader: BufferedReader) {

    /** URL de l'EPG déclarée dans l'en-tête (#EXTM3U url-tvg="…"), si présente. */
    var epgUrl: String? = null
        private set

    fun entries(): Sequence<M3uEntry> = sequence {
        var attrs: Map<String, String> = emptyMap()
        var title: String? = null
        var group: String? = null
        var userAgent: String? = null
        var referrer: String? = null

        fun reset() {
            attrs = emptyMap(); title = null; group = null; userAgent = null; referrer = null
        }

        while (true) {
            val raw = reader.readLine() ?: break
            val line = raw.trim().trimStart(BOM)
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    val header = parseAttributes(line)
                    epgUrl = (header["url-tvg"] ?: header["x-tvg-url"])
                        ?.split(',')?.firstOrNull()?.trim()?.ifEmpty { null }
                }
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    reset()
                    val (attributes, name) = parseExtInf(line)
                    attrs = attributes
                    title = name
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> group = line.substringAfter(':').trim()
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(':')
                    val key = opt.substringBefore('=').trim().lowercase()
                    val value = opt.substringAfter('=', "").trim()
                    when (key) {
                        "http-user-agent" -> userAgent = value
                        "http-referrer", "http-referer" -> referrer = value
                    }
                }
                line.startsWith("#") -> Unit
                else -> {
                    val name = title?.takeIf { it.isNotBlank() }
                        ?: attrs["tvg-name"]?.takeIf { it.isNotBlank() }
                        ?: line.substringAfterLast('/')
                    yield(
                        M3uEntry(
                            name = name,
                            url = line,
                            group = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: group,
                            logo = attrs["tvg-logo"]?.takeIf { it.isNotBlank() },
                            tvgId = attrs["tvg-id"]?.takeIf { it.isNotBlank() },
                            number = (attrs["tvg-chno"] ?: attrs["channel-number"])?.trim()?.toIntOrNull(),
                            userAgent = userAgent ?: attrs["http-user-agent"] ?: attrs["user-agent"],
                            referrer = referrer ?: attrs["http-referrer"] ?: attrs["http-referer"],
                        ),
                    )
                    reset()
                }
            }
        }
    }

    companion object {
        private val BOM = Char(0xFEFF)

        /** Sépare `#EXTINF:-1 attr="x" …,Nom` en attributs et nom, en ignorant les virgules entre guillemets. */
        internal fun parseExtInf(line: String): Pair<Map<String, String>, String> {
            var inQuotes = false
            var commaIndex = -1
            for (i in line.indices) {
                val c = line[i]
                if (c == '"') inQuotes = !inQuotes
                else if (c == ',' && !inQuotes) { commaIndex = i; break }
            }
            val head = if (commaIndex >= 0) line.substring(0, commaIndex) else line
            val name = if (commaIndex >= 0) line.substring(commaIndex + 1).trim() else ""
            return parseAttributes(head) to name
        }

        private val ATTR = Regex("""([A-Za-z0-9_-]+)\s*=\s*"([^"]*)"""")

        internal fun parseAttributes(text: String): Map<String, String> =
            ATTR.findAll(text).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
    }
}
