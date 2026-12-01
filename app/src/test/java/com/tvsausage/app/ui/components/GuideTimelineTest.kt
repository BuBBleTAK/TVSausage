package com.tvsausage.app.ui.components

import com.tvsausage.app.data.db.ProgrammeEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class GuideTimelineTest {
    private val min = 60_000L
    private fun p(start: Long, stop: Long, title: String) =
        ProgrammeEntity(playlistId = 1, channelKey = "tf1", start = start * min, stop = stop * min, title = title, description = null)

    @Test
    fun keepsOneProgrammePerSlot() {
        val programmes = listOf(
            p(60, 120, "Film"),
            p(0, 60, "JT"),
            p(0, 60, "JT (doublon)"),
            p(5, 70, "Décalé"),
            p(119, 150, "Météo"), // chevauche d'une minute : toléré
            p(150, 150, "Vide"),
        )
        assertEquals(listOf("JT", "Film", "Météo"), dedupeProgrammes(programmes).map { it.title })
    }
}
