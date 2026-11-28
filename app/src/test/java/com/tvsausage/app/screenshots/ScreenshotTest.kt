package com.tvsausage.app.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.ui.player.PlayerScreen
import com.tvsausage.app.ui.vod.VodPlayerScreen
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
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
    val compose = createAndroidComposeRule<ComponentActivity>()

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

    /**
     * captureToImage() bloque sous Robolectric : on dessine directement la fenêtre
     * de l'activité de test dans une image (rendu natif activé par @GraphicsMode).
     */
    private fun capture(name: String) {
        val root = compose.activity.window.decorView.rootView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Donne le focus à l'élément cliquable (carte, ligne) qui porte ce texte. */
    private fun focusable(text: String) {
        compose.onAllNodes(hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsActions.RequestFocus))
            .onFirst()
            .requestFocus()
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
        focusable("TF1")
        // OK sur la chaîne : lance l'aperçu (il ne démarre plus au simple survol).
        compose.onAllNodes(hasText("TF1") and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
            .onFirst()
            .performClick()
        settle(2500)
        capture("1-tv-en-direct")
    }

    @Test
    fun movies() {
        home(1)
        settle()
        focusable("Inception (2010)")
        settle(2500)
        capture("2-films")
    }

    @Test
    fun series() {
        home(2)
        settle()
        focusable("Lupin")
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

    /** Régression : passer d'un onglet à l'autre ne doit pas renvoyer le focus vers la liste. */
    @Test
    fun switchingTabsKeepsFocusOnTabs() {
        home(0)
        settle()
        focusable("TF1") // lance l'aperçu, comme quand on parcourt les chaînes
        settle(1500)
        focusable("Movies")
        settle(1500)
        compose.onNode(hasText("Movies") and isFocused()).assertExists()
        focusable("Series")
        settle(1500)
        compose.onNode(hasText("Series") and isFocused()).assertExists()
        focusable("Live TV")
        settle(1500)
        compose.onNode(hasText("Live TV") and isFocused()).assertExists()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun liveTvPlayerControls() {
        val tf1 = runBlocking {
            app.container.playlists.channels(playlistId, GroupKey.ALL).first().first { it.name == "TF1" }.id
        }
        compose.setContent {
            TvSausageTheme { PlayerScreen(playlistId = playlistId, channelId = tf1, group = GroupKey.ALL, onExit = {}) }
        }
        settle(1500)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(1000)
        compose.onNode(hasText("Pause") or hasText("Play")).assertExists()
        capture("6-lecteur-tv-commandes")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun moviePlayerControls() {
        val id = runBlocking {
            app.container.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }.id
        }
        compose.setContent {
            TvSausageTheme { VodPlayerScreen(kind = MediaKind.VOD, id = id, episodeId = -1, startMs = 0) }
        }
        settle(1500)
        // ▲ ouvre la barre de lecture (barre de progression + boutons).
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        settle(1000)
        compose.onNode(hasText("Subtitles")).assertExists()
        capture("7-lecteur-film")
    }

    /** Régression : ▲ depuis une affiche de droite revient sur l'onglet Films, pas sur Paramètres. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun upArrowReturnsToCurrentTab() {
        home(1)
        settle()
        focusable("Dune") // affiche la plus à droite de la première rangée
        settle(800)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        settle(800)
        compose.onNode(hasText("Movies") and isFocused()).assertExists()
    }
}
