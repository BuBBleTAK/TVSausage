package com.tvsausage.app.mobile

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.test.core.app.ApplicationProvider
import com.tvsausage.app.TvSausageApp
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.integration.FakeServer
import com.tvsausage.app.ui.mobile.MobileHome
import com.tvsausage.app.ui.mobile.MobileMovieDetails
import com.tvsausage.app.ui.mobile.MobileSearch
import com.tvsausage.app.ui.mobile.MobileSeriesDetails
import com.tvsausage.app.ui.mobile.MobileTheme
import com.tvsausage.app.ui.mobile.MobileVodPlayer
import com.tvsausage.app.ui.mobile.isTelevision
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit
import androidx.compose.ui.unit.dp

/**
 * Version mobile, à la taille d'un Pixel 8 Pro (448 × 997 dp, xxhdpi) ; lecteurs en paysage.
 * Les PNG vont dans app/build/screenshots/ (préfixe « m »).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w448dp-h997dp-port-xxhdpi")
class MobileScreenshotTest {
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

    private fun settle(ms: Long = 1500) {
        repeat((ms / 100).toInt()) {
            Thread.sleep(100)
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            compose.mainClock.advanceTimeBy(100)
        }
        compose.waitForIdle()
    }

    /** Attend (jusqu'à 5 s) qu'un texte apparaisse : les données arrivent de Room en tâche de fond. */
    private fun waitForText(text: String) {
        repeat(50) {
            if (compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()) return
            settle(100)
        }
    }

    private fun capture(name: String) {
        val root = compose.activity.window.decorView.rootView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(bitmap))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun home(tab: Int, onOpenMovie: (Long) -> Unit = {}) {
        compose.setContent {
            MobileTheme {
                MobileHome(
                    onAddPlaylist = {}, onOpenMovie = onOpenMovie, onOpenSeries = {},
                    onSearch = {}, initialTab = tab,
                )
            }
        }
    }

    private fun channelId(name: String) = runBlocking {
        app.container.playlists.channels(playlistId, GroupKey.ALL).first().first { it.name == name }.id
    }

    /** Ajout de playlist au doigt : le bouton « Xtream Codes » affiche les champs du compte. */
    @Test
    fun addPlaylistTypeButtonsRespondToTouch() {
        compose.setContent {
            MobileTheme { com.tvsausage.app.ui.playlist.AddPlaylistScreen(onDone = {}, horizontalPadding = 20.dp) }
        }
        settle()
        compose.onNode(hasText("Username")).assertDoesNotExist()
        compose.onNode(hasText("Xtream Codes")).performClick()
        settle(500)
        compose.onNode(hasText("Username")).assertExists()
        capture("m11-ajout-playlist")
    }

    /** Réglages au doigt : la confirmation de suppression apparaît (bouton TV rendu tactile). */
    @Test
    fun settingsButtonsRespondToTouch() {
        home(3)
        settle()
        waitForText("Delete")
        compose.onNode(hasText("Delete")).performClick()
        settle(500)
        compose.onNode(hasText("Delete")).assertDoesNotExist()
    }

    @Test
    fun phoneIsNotTelevision() {
        assertFalse(app.isTelevision())
    }

    /** Onglet TV : puces de groupes, chaînes avec programme en cours ; un appui lance la chaîne. */
    @Test
    fun liveTabPlaysTappedChannel() {
        home(0)
        settle()
        compose.onNode(hasText("Le 20h")).assertIsDisplayed()
        capture("m1-tv")
        // Un appui : la chaîne passe en aperçu en haut, la liste reste en dessous.
        compose.onNode(hasText("France 2")).performClick()
        settle(1000)
        val controller = app.container.liveController
        assertEquals("France 2", controller.channel.value?.name)
        compose.onNode(hasContentDescription("Portrait / landscape")).assertExists()
        capture("m1b-tv-apercu")
        // Une autre chaîne de la liste : l'aperçu change de chaîne.
        compose.onAllNodes(hasText("M6")).onFirst().performClick()
        settle(1000)
        assertEquals("M6", controller.channel.value?.name)
        // Retour : l'aperçu se ferme.
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle(800)
        assertEquals(null, controller.channel.value)
        compose.onNode(hasContentDescription("Portrait / landscape")).assertDoesNotExist()
    }

    /** Ajoute un doublon décalé du programme en cours de TF1, comme dans certains guides réels. */
    private fun insertOverlappingProgramme() = runBlocking {
        val dao = app.container.database.epgDao()
        val now = System.currentTimeMillis()
        val current = dao.observeWindow(playlistId, now - 1, now + 1).first().first { it.title == "Le 20h" }
        dao.insert(
            listOf(
                current.copy(id = 0, start = current.start + 10 * 60_000L, stop = current.stop + 10 * 60_000L, title = "Doublon chevauchant"),
            ),
        )
    }

    /** Mode « guide » sur téléphone : frise des programmes sous chaque chaîne. */
    @Test
    fun liveTabGuideMode() {
        insertOverlappingProgramme()
        app.container.playlists.setGuideMode(true)
        home(0)
        settle()
        compose.onAllNodes(hasText("Le Grand Bleu")).onFirst().assertExists()
        // Un seul programme par créneau : le doublon qui chevauche « Le 20h » est écarté.
        compose.onAllNodes(hasText("Doublon chevauchant")).assertCountEquals(0)
        capture("m13-tv-mode-guide")
        app.container.playlists.setGuideMode(false)
    }

    /** Catégories masquées au doigt. */
    @Test
    fun hideCategoryWithTouch() {
        compose.setContent { MobileTheme { com.tvsausage.app.ui.settings.CategoriesScreen(horizontalPadding = 16.dp, initialFocus = false) } }
        settle()
        compose.onNode(hasText("Movies")).performClick()
        settle(500)
        compose.onAllNodes(hasText("Comédie")).onFirst().performClick()
        settle(800)
        val hidden = runBlocking {
            app.container.playlists.hiddenGroups(playlistId, MediaKind.VOD).first()
        }
        assertEquals(setOf("Comédie"), hidden)
        capture("m14-categories-masquees")
    }

    @Test
    fun moviesTab() {
        var opened = -1L
        home(1, onOpenMovie = { opened = it })
        settle(2500)
        capture("m2-films")
        compose.onAllNodes(hasText("Inception (2010)")).onFirst().performClick()
        settle(300)
        assert(opened > 0) { "Aucune fiche ouverte" }
    }

    /** Appui long sur une affiche : le film rejoint le groupe « Favorites ». */
    @Test
    fun longPressAddsMovieToFavorites() {
        home(1)
        settle(2000)
        compose.onAllNodes(hasText("Dune")).onFirst().performTouchInput { longClick() }
        settle(800)
        compose.onNode(hasText("Favorites  1")).performClick()
        settle(800)
        compose.onAllNodes(hasText("Dune")).onFirst().assertIsDisplayed()
        compose.onNode(hasText("Matrix")).assertDoesNotExist()
        capture("m12-films-favoris")
    }

    @Test
    fun seriesTab() {
        home(2)
        settle(2500)
        compose.onAllNodes(hasText("Lupin")).onFirst().assertIsDisplayed()
        capture("m3-series")
    }

    /** Réglages au doigt : on touche directement « Grid » puis « Compact ». */
    @Test
    fun channelListToggleWithTouch() {
        val repo = app.container.playlists
        repo.setGuideMode(false)
        home(3)
        settle()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Grid"))
        settle(300)
        compose.onNode(hasText("Grid"), useUnmergedTree = true).performClick()
        settle(300)
        assertEquals(true, repo.guideMode.value)
        capture("m15-reglages-liste-grille")
        compose.onNode(hasText("Compact"), useUnmergedTree = true).performClick()
        settle(300)
        assertEquals(false, repo.guideMode.value)
    }

    @Test
    fun settingsTab() {
        home(3)
        settle()
        capture("m4-reglages")
    }

    @Test
    fun movieDetails() {
        val id = runBlocking {
            app.container.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }.id
        }
        var start = -1L
        compose.setContent { MobileTheme { MobileMovieDetails(id = id, onPlay = { start = it }, onBack = {}) } }
        settle(2000)
        compose.onNode(hasText("Christopher Nolan")).assertExists()
        capture("m5-fiche-film")
        compose.onNode(hasText("Play")).performClick()
        settle(300)
        assertEquals(0L, start)
        compose.onNode(hasContentDescription("Add to favorites")).performClick()
        settle(500)
        compose.onNode(hasContentDescription("Remove favorite")).assertExists()
    }

    @Test
    fun seriesDetails() {
        val id = runBlocking {
            app.container.media.seriesItems(playlistId, GroupKey.ALL).first().first { it.name == "Lupin" }.id
        }
        compose.setContent { MobileTheme { MobileSeriesDetails(id = id, onPlayEpisode = { _, _ -> }, onBack = {}) } }
        settle(2500)
        capture("m6-fiche-serie")
    }

    @Test
    fun search() {
        compose.setContent { MobileTheme { MobileSearch(kind = MediaKind.VOD, onOpen = {}, onBack = {}) } }
        settle()
        compose.onNode(hasSetTextAction()).performTextInput("asterix")
        settle(1200)
        compose.onAllNodes(hasText("Astérix : Mission Cléopâtre")).onFirst().assertExists()
        capture("m7-recherche")
    }

    /** Lecteur TV en paysage : commandes, puis panneau des chaînes. */
    @Test
    @Config(qualifiers = "w997dp-h448dp-land-xxhdpi")
    fun livePlayer() {
        // Paysage : la chaîne choisie passe directement en plein écran.
        home(0)
        settle()
        compose.onNode(hasText("TF1")).performClick()
        settle()
        compose.onNode(hasText("TF1")).assertIsDisplayed()
        capture("m8-lecteur-tv")
        compose.onNode(hasText("Channels")).performClick()
        settle(800)
        compose.onNode(hasText("France 2")).assertIsDisplayed()
        capture("m9-lecteur-tv-chaines")
        // Un appui hors du panneau le referme.
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(100f, 100f)) }
        settle(800)
        compose.onNode(hasText("France 2")).assertDoesNotExist()
        // Panneau Audio : ses lignes réagissent au doigt (la seule ligne referme le panneau).
        compose.onRoot().performTouchInput { click(androidx.compose.ui.geometry.Offset(100f, 100f)) }
        settle(500)
        compose.onNode(hasText("Audio")).performClick()
        settle(800)
        compose.onNode(hasText("No other track available")).performClick()
        settle(800)
        compose.onNode(hasText("No other track available")).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w997dp-h448dp-land-xxhdpi")
    fun vodPlayer() {
        val id = runBlocking {
            app.container.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }.id
        }
        compose.setContent { MobileTheme { MobileVodPlayer(kind = MediaKind.VOD, id = id, episodeId = -1, startMs = 0, onExit = {}) } }
        settle()
        compose.onNode(hasContentDescription("Back")).assertIsDisplayed()
        compose.onNode(hasContentDescription("Portrait / landscape")).assertIsDisplayed()
        capture("m10-lecteur-film")
    }
}
