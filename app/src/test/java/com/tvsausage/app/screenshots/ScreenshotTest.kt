package com.tvsausage.app.screenshots

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.tvsausage.app.TvSausageApp
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.integration.FakeServer
import com.tvsausage.app.ui.live.HomeScreen
import com.tvsausage.app.ui.theme.TvSausageTheme
import com.tvsausage.app.ui.vod.MovieDetailsScreen
import com.tvsausage.app.ui.vod.SeriesDetailsScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * Captures d'écran des principaux écrans, à la taille d'une Shield (1080p, xhdpi),
 * avec un faux fournisseur Xtream. Les PNG vont dans app/build/screenshots/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var server: FakeServer
    private val app get() = ApplicationProvider.getApplicationContext<TvSausageApp>()
    private var playlistId = 0L

    @Before
    fun setUp() = runBlocking {
        server = FakeServer().start()
        val c = app.container
        playlistId = c.playlists.addXtream("Démo", server.base, "user", "pass")
        c.epg.refresh(playlistId)
        val inception = c.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }
        c.media.loadMovieInfo(inception.id)
    }

    @After
    fun tearDown() = server.shutdown()

    /** Laisse le temps aux images (Coil) et aux requêtes Room d'arriver. */
    private fun settle(ms: Long = 1500) {
        repeat((ms / 100).toInt()) {
            Thread.sleep(100)
            ShadowLooper.idleMainLooper()
            compose.mainClock.advanceTimeBy(100)
        }
        compose.waitForIdle()
    }

    private fun capture(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun home(tab: Int) {
        compose.setContent {
            TvSausageTheme {
                HomeScreen(onPlay = { _, _, _ -> }, onAddPlaylist = {}, onOpenMovie = {}, onOpenSeries = {}, initialTab = tab)
            }
        }
    }

    @Test
    fun liveTv() {
        home(0)
        settle()
        compose.onNodeWithText("TF1").requestFocus()
        settle(2500)
        capture("1-tv-en-direct")
    }

    @Test
    fun movies() {
        home(1)
        settle()
        compose.onAllNodesWithText("Inception (2010)", useUnmergedTree = true).onFirst().requestFocus()
        settle(2500)
        capture("2-films")
    }

    @Test
    fun series() {
        home(2)
        settle()
        compose.onAllNodesWithText("Lupin", useUnmergedTree = true).onFirst().requestFocus()
        settle(2000)
        capture("3-series")
    }

    @Test
    fun movieDetails() {
        val id = runBlocking {
            app.container.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }.id
        }
        compose.setContent { TvSausageTheme { MovieDetailsScreen(id = id, onPlay = {}) } }
        settle(2500)
        capture("4-fiche-film")
    }

    @Test
    fun seriesDetails() {
        val id = runBlocking {
            app.container.media.seriesItems(playlistId, GroupKey.ALL).first().first { it.name == "Lupin" }.id
        }
        compose.setContent { TvSausageTheme { SeriesDetailsScreen(id = id, onPlayEpisode = { _, _ -> }) } }
        settle(3000)
        capture("5-fiche-serie")
    }
}
