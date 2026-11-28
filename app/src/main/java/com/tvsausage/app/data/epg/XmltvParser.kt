package com.tvsausage.app.data.epg

import org.xmlpull.v1.XmlPullParser

data class XmltvProgramme(
    val channel: String,
    val start: Long,
    val stop: Long,
    val title: String,
    val description: String?,
)

/** Normalise un identifiant de chaîne EPG (« TF1.fr@HD » → « tf1.fr ») des deux côtés. */
fun epgKey(id: String): String = id.trim().lowercase().substringBefore('@')

/**
 * Lecture XMLTV en streaming (pull parser) : un guide de plusieurs centaines de Mo
 * passe sans être chargé en mémoire. Les programmes des chaînes inconnues sont
 * ignorés sans lire leur contenu.
 */
class XmltvParser(private val parser: XmlPullParser) {

    fun parse(acceptChannel: (String) -> Boolean, onProgramme: (XmltvProgramme) -> Unit) {
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "programme") {
                readProgramme(acceptChannel)?.let(onProgramme)
            }
            event = parser.next()
        }
    }

    private fun readProgramme(acceptChannel: (String) -> Boolean): XmltvProgramme? {
        val channel = parser.getAttributeValue(null, "channel")
        val start = parseTime(parser.getAttributeValue(null, "start"))
        val stop = parseTime(parser.getAttributeValue(null, "stop"))
        if (channel == null || start == null || stop == null || !acceptChannel(channel)) {
            skip()
            return null
        }
        var title: String? = null
        var desc: String? = null
        val depth = parser.depth
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_TAG && parser.depth == depth) break
            if (event == XmlPullParser.END_DOCUMENT) break
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    // On garde le premier titre / la première description (souvent la langue principale).
                    "title" -> { val t = readText(); if (title == null) title = t }
                    "desc" -> { val d = readText(); if (desc == null) desc = d }
                }
            }
        }
        val t = title?.trim()?.ifEmpty { null } ?: return null
        return XmltvProgramme(channel, start, stop, t, desc?.trim()?.ifEmpty { null })
    }

    private fun readText(): String {
        val sb = StringBuilder()
        val depth = parser.depth
        while (true) {
            val event = parser.next()
            when {
                event == XmlPullParser.TEXT -> sb.append(parser.text)
                event == XmlPullParser.END_TAG && parser.depth == depth -> return sb.toString()
                event == XmlPullParser.END_DOCUMENT -> return sb.toString()
            }
        }
    }

    private fun skip() {
        val depth = parser.depth
        while (true) {
            val event = parser.next()
            if (event == XmlPullParser.END_DOCUMENT) return
            if (event == XmlPullParser.END_TAG && parser.depth == depth) return
        }
    }

    companion object {
        /** « 20241128203000 +0100 » → millisecondes UTC. Fuseau absent = UTC. */
        fun parseTime(value: String?): Long? {
            val v = value?.trim() ?: return null
            if (v.length < 12) return null
            fun num(from: Int, len: Int): Int? = v.substring(from, from + len).toIntOrNull()
            val year = num(0, 4) ?: return null
            val month = num(4, 2) ?: return null
            val day = num(6, 2) ?: return null
            val hour = num(8, 2) ?: return null
            val minute = num(10, 2) ?: return null
            val second = if (v.length >= 14) num(12, 2) ?: 0 else 0
            var offsetMinutes = 0
            val tz = v.substring(minOf(14, v.length)).trim()
            if (tz.length >= 5 && (tz[0] == '+' || tz[0] == '-')) {
                val h = tz.substring(1, 3).toIntOrNull() ?: 0
                val m = tz.substring(3, 5).toIntOrNull() ?: 0
                offsetMinutes = (h * 60 + m) * if (tz[0] == '-') -1 else 1
            }
            val days = daysFromCivil(year, month, day)
            val seconds = days * 86_400L + hour * 3600 + minute * 60 + second - offsetMinutes * 60L
            return seconds * 1000
        }

        /** Nombre de jours depuis le 1970-01-01 (algorithme de H. Hinnant), sans java.time (API 24). */
        private fun daysFromCivil(y0: Int, m: Int, d: Int): Long {
            val y = if (m <= 2) y0 - 1 else y0
            val era = (if (y >= 0) y else y - 399) / 400
            val yoe = y - era * 400
            val doy = (153 * (if (m > 2) m - 3 else m + 9) + 2) / 5 + d - 1
            val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
            return era * 146_097L + doe - 719_468L
        }
    }
}
