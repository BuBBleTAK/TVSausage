package com.tvsausage.app.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import com.tvsausage.app.ui.vod.SearchScreen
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
import org.junit.Assert.assertEquals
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
        // Comme une vraie Android TV (Shield) : Compose y adopte son défilement « pivot » propre
        // à la TV ; sans cela, les tests ne voyaient pas certains défauts de défilement.
        org.robolectric.Shadows.shadowOf(app.packageManager)
            .setSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK, true)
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

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun liveTv() {
        home(0)
        settle()
        focusable("TF1")
        settle(300)
        // OK sur la chaîne : lance l'aperçu (il ne démarre plus au simple survol).
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(2500)
        capture("1-tv-en-direct")
    }

    /**
     * Aperçu → plein écran → Retour : la chaîne regardée continue en aperçu, sans que le
     * flux soit arrêté ni relancé.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun backFromFullscreenKeepsPreviewPlaying() {
        app.container.playlists.lastSection = 0
        compose.setContent { TvSausageTheme { com.tvsausage.app.ui.AppNavigation() } }
        settle()
        focusable("France 2")
        settle(300)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) } // aperçu
        settle(1000)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) } // plein écran
        settle(1000)
        val controller = app.container.liveController
        val exo = controller.player.exoPlayer
        val url = controller.player.currentUrl
        assert(url != null) { "Aucun flux en plein écran" }
        assert(exo.playWhenReady) { "Lecture mise en pause en passant en plein écran" }
        val prepares = mutableListOf<Int>()
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { prepares += state }
        }
        exo.addListener(listener)
        val viewInFullscreen = playerViews()
        assertEquals("Une seule vue vidéo", 1, viewInFullscreen.size)
        backKey()
        backKey()
        settle(1500)
        exo.removeListener(listener)
        // Même surface vidéo qu'en plein écran : le décodeur n'a pas à redémarrer.
        assertEquals(viewInFullscreen, playerViews())
        // Et elle est bien à la place de l'aperçu (en haut à droite), pas rangée hors de l'écran.
        val video = playerViews().single()
        val pos = IntArray(2).also { video.getLocationInWindow(it) }
        val screen = compose.activity.window.decorView
        assert(pos[0] > screen.width / 2 && pos[1] >= 0 && pos[1] < screen.height / 2) {
            "Vidéo hors de l'aperçu : x=${pos[0]} y=${pos[1]} ${video.width}x${video.height}"
        }
        assert(video.width in 1 until screen.width) { "Taille de la vidéo : ${video.width}x${video.height}" }
        assertEquals("France 2", controller.channel.value?.name)
        assertEquals(url, controller.player.currentUrl)
        // La lecture continue : pas de mise en pause en quittant le plein écran.
        assert(exo.playWhenReady) { "Lecture mise en pause au retour du plein écran" }
        assert(androidx.media3.common.Player.STATE_IDLE !in prepares) { "Flux arrêté au retour : $prepares" }
        capture("1c-retour-plein-ecran")
    }

    /** Aucune partie de l'affiche ni du titre [name] n'est visible (rangée sortie de l'écran). */
    private fun assertRowHidden(name: String, tolerancePx: Float = 0.5f) {
        compose.onAllNodes(hasText(name)).fetchSemanticsNodes().forEach {
            assert(it.boundsInRoot.height <= tolerancePx) { "« $name » encore visible : ${it.boundsInRoot}" }
        }
    }

    private fun playerViews(): List<android.view.View> {
        val found = mutableListOf<android.view.View>()
        fun walk(v: android.view.View) {
            if (v is androidx.media3.ui.PlayerView) found += v
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(compose.activity.window.decorView)
        return found
    }

    /** ▼ / ▲ dans la grille d'affiches : on reste dans la même colonne. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(qualifiers = "w600dp-h540dp-land-television-xhdpi")
    fun posterGridKeepsColumnOnDownAndUp() {
        home(1)
        settle()
        focusable("Interstellar")
        settle(500)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        settle(1000)
        compose.onNode(hasText("Matrix") and isFocused()).assertExists()
        // Le titre sous l'affiche sélectionnée est entièrement à l'écran.
        val screenBottom = compose.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        compose.onAllNodes(hasText("Matrix")).fetchSemanticsNodes().forEach {
            // Position non rognée : les limites « boundsInRoot » sont coupées au bord visible.
            val bottom = it.positionInRoot.y + it.size.height
            assert(bottom <= screenBottom + 1f) { "Titre sous le bord de l'écran : bas=$bottom / écran=$screenBottom" }
        }
        assertRowHidden("Interstellar")
        capture("2d-films-rangee-suivante")
        // ◀ puis ▶ dans la même rangée : rien ne bouge, la rangée du dessus reste masquée.
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        settle(600)
        compose.onNode(hasText("Dune") and isFocused()).assertExists()
        assertRowHidden("Interstellar")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        settle(600)
        compose.onNode(hasText("Matrix") and isFocused()).assertExists()
        assertRowHidden("Interstellar")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        settle(1000)
        compose.onNode(hasText("Interstellar") and isFocused()).assertExists()
        // Appuis répétés sans attendre : la sélection s'arrête sur la dernière rangée, sans s'emballer.
        repeat(6) { compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
        settle(1500)
        compose.onNode(hasText("Matrix") and isFocused()).assertExists()
    }

    /** Mur d'affiches : pas d'aperçu, 7 affiches par rangée, ▼ défile d'une rangée à la fois. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun posterWallShowsSevenPerRow() {
        val now = System.currentTimeMillis() / 1000
        runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            app.container.database.mediaRefreshDao().insertVod(
                List(40) { i ->
                    com.tvsausage.app.data.db.VodEntity(
                        playlistId = playlistId,
                        sortIndex = 100 + i,
                        remoteId = null,
                        name = wallName(i),
                        groupTitle = "Science-fiction",
                        poster = null,
                        streamUrl = "http://example.invalid/wall/$i",
                        rating = 6.0 + i % 4,
                        year = 2024,
                        addedAt = now + 1000 - i,
                    )
                },
            )
        }
        app.container.playlists.setPosterWall(true)
        try {
            home(1)
            settle(1500)
            focusable(wallName(0))
            settle(800)
            capture("2e-films-mur-affiches")
            // 7 affiches par rangée : les 6 films de démo puis « Mur 00 » sur la première,
            // « Mur 01 » ouvre la deuxième.
            val y = { i: Int -> compose.onAllNodes(hasText(wallName(i))).fetchSemanticsNodes().maxOf { it.positionInRoot.y } }
            assertEquals(y(0), compose.onAllNodes(hasText("Matrix")).fetchSemanticsNodes().maxOf { it.positionInRoot.y })
            assert(y(1) > y(0)) { "« Mur 01 » devrait ouvrir la deuxième rangée" }
            assertEquals(2, fullyVisibleRows())
            // ▼▼ : la troisième rangée (qui dépassait en bas) remonte d'une rangée exactement.
            repeat(2) {
                compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
                settle(600)
            }
            capture("2f-films-mur-affiches-rangee-3")
            compose.onNode(hasText(wallName(14)) and isFocused()).assertExists()
            assertEquals(2, fullyVisibleRows())
            // Tolérance : quelques pixels vides sous la dernière ligne du titre.
            assertRowHidden(wallName(0), tolerancePx = 6f)
        } finally {
            app.container.playlists.setPosterWall(false)
        }
    }

    private fun wallName(i: Int) =
        if (i % 3 == 0) "Mur %02d : un titre assez long pour tenir sur deux lignes".format(i) else "Mur %02d".format(i)

    /** Rangées d'affiches entièrement à l'écran (affiche et titre en dessous, sans rognure). */
    private fun fullyVisibleRows(): Int {
        val screenBottom = compose.onRoot().fetchSemanticsNode().boundsInRoot.bottom
        fun whole(n: androidx.compose.ui.semantics.SemanticsNode): Boolean {
            val top = n.positionInRoot.y
            return top >= 0f && top + n.size.height <= screenBottom + 1f && n.boundsInRoot.height >= n.size.height - 1f
        }
        return (0 until 40).mapNotNull { i ->
            // Deux nœuds par film : l'affiche (titre de repli fusionné) et le titre en dessous.
            val nodes = compose.onAllNodes(hasText(wallName(i))).fetchSemanticsNodes()
            if (nodes.size < 2 || !nodes.all(::whole)) null else nodes.maxOf { it.positionInRoot.y }.toInt() / 10
        }.distinct().size
    }

    /** Fiche avec un long titre et un long résumé : les boutons restent entiers et visibles. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun longPlotKeepsButtonsVisible() {
        val id = runBlocking {
            app.container.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }.id
        }
        val longPlot = List(30) { "Une phrase de résumé assez longue pour remplir plusieurs lignes." }.joinToString(" ")
        app.container.database.openHelper.writableDatabase.execSQL(
            "UPDATE vod SET name = ?, plot = ? WHERE id = ?",
            arrayOf("Un titre de film vraiment très long qui tient sur deux lignes au moins (FR) FHD 2025", longPlot, id),
        )
        compose.setContent { TvSausageTheme { MovieDetailsScreen(id = id, onPlay = {}) } }
        settle(2500)
        capture("4b-fiche-film-long-resume")
        val play = compose.onNode(hasText("Play")).fetchSemanticsNode().boundsInRoot
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        val heightDp = play.height / compose.density.density
        assert(heightDp >= 36f && play.bottom <= screen.bottom) { "Bouton Lecture tronqué ou hors écran : $heightDp dp, $play" }
        // Le résumé ne défile jamais : il n'est pas sélectionnable, ▲ depuis Lecture ne fait rien.
        compose.onAllNodes(hasText(longPlot) and SemanticsMatcher.keyIsDefined(SemanticsActions.RequestFocus))
            .assertCountEquals(0)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        settle(600)
        compose.onNode(hasText("Play") and isFocused()).assertExists()
    }

    /** Résumé réaliste (≈ 600 caractères, titre long) : affiché en entier, sans « … » ni défilement. */
    @Test
    fun realPlotFitsWithoutScrolling() {
        val id = runBlocking {
            app.container.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }.id
        }
        val plot = "L'ascension fulgurante de Matt Hagen, de gamin des rues de Gotham à star hollywoodienne, est " +
            "brutalement interrompue lorsqu'un baron du crime le laisse atrocement défiguré. Abandonné de tous et " +
            "n'ayant plus rien à perdre, Matt se tourne vers un traitement expérimental qui lui rend miraculeusement " +
            "son apparence... mais altère profondément sa perception de la réalité. Il sombre alors dans une spirale " +
            "destructrice, prêt à tout pour se venger de ceux qui l'ont trahi, quitte à perdre ce qui lui reste d'humanité."
        app.container.database.openHelper.writableDatabase.execSQL(
            "UPDATE vod SET name = ?, plot = ?, `cast` = ? WHERE id = ?",
            arrayOf(
                "Clayface (MULTI) FHD 2026",
                plot,
                "Tom Rhys Harries, Naomi Ackie, Eddie Marsan, Max Minghella, David Dencik, Francesca Corney, Ruby Sear, Wil Coban",
                id,
            ),
        )
        compose.setContent { TvSausageTheme { MovieDetailsScreen(id = id, onPlay = {}) } }
        settle(2500)
        capture("4c-fiche-film-resume-entier")
        val node = compose.onNode(hasText(plot)).fetchSemanticsNode()
        val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assert(layouts.isNotEmpty() && !layouts.first().hasVisualOverflow) { "Résumé coupé" }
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

    /** Liste des chaînes en mode « guide » : frise des programmes (en cours et suivants). */
    @Test
    fun liveTvGuideMode() {
        insertOverlappingProgramme()
        app.container.playlists.setGuideMode(true)
        home(0)
        settle()
        focusable("TF1")
        settle(1000)
        // Programme suivant de TF1, visible dans la frise.
        compose.onAllNodes(hasText("Le Grand Bleu")).onFirst().assertExists()
        // Un seul programme par créneau : le doublon qui chevauche « Le 20h » est écarté.
        compose.onAllNodes(hasText("Doublon chevauchant")).assertCountEquals(0)
        capture("1e-tv-mode-guide")
        app.container.playlists.setGuideMode(false)
    }

    /** Catégories masquées : OK sur une catégorie la masque, elle disparaît des groupes. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun hideCategoryWithRemote() {
        compose.setContent { TvSausageTheme { com.tvsausage.app.ui.settings.CategoriesScreen() } }
        settle()
        focusable("Sport")
        settle(300)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(800)
        compose.onNode(hasText("HIDDEN")).assertExists()
        capture("10-categories-masquees")
        val hidden = runBlocking {
            app.container.playlists.hiddenGroups(playlistId, com.tvsausage.app.data.db.GroupKind.LIVE).first()
        }
        assertEquals(setOf("Sport"), hidden)
    }

    /** Réglages : l'interrupteur compacte / grille se pilote à la télécommande. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun channelListToggleWithRemote() {
        val repo = app.container.playlists
        repo.setGuideMode(false)
        compose.setContent { TvSausageTheme { com.tvsausage.app.ui.settings.SettingsScreen(onAddPlaylist = {}) } }
        settle()
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Grid"))
        settle(300)
        compose.onNode(hasText("Grid") and SemanticsMatcher.keyIsDefined(SemanticsActions.RequestFocus)).requestFocus()
        settle(300)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(300)
        assertEquals(true, repo.guideMode.value)
        capture("11-reglages-liste-grille")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        settle(300)
        assertEquals(false, repo.guideMode.value)
    }

    /** Premier lancement : le focus est dans le rail, et le rail est déplié. */
    @Test
    fun startupOpensRail() {
        home(1)
        settle()
        compose.onNode(hasContentDescription("TVSausage")).assertExists()
        capture("0-accueil-rail")
        compose.onAllNodes(hasText("Movies") and isFocused()).assertCountEquals(1)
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

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun movieDetails() {
        val id = runBlocking {
            app.container.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }.id
        }
        compose.setContent { TvSausageTheme { MovieDetailsScreen(id = id, onPlay = {}) } }
        settle(2500)
        capture("4-fiche-film")
        // Favori à la télécommande : ▶ depuis Lecture puis OK.
        focusable("Add to favorites")
        settle(300)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(800)
        compose.onNode(hasText("Remove favorite")).assertExists()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun seriesDetails() {
        val id = runBlocking {
            app.container.media.seriesItems(playlistId, GroupKey.ALL).first().first { it.name == "Lupin" }.id
        }
        compose.setContent { TvSausageTheme { SeriesDetailsScreen(id = id, onPlayEpisode = { _, _ -> }) } }
        settle(3000)
        capture("5-fiche-serie")
        // L'affiche reste entière à l'écran.
        val poster = compose.onAllNodes(hasContentDescription("Lupin")).onFirst().fetchSemanticsNode()
        assert(poster.positionInRoot.y >= 0f && poster.boundsInRoot.height >= poster.size.height - 1f) { "Affiche rognée" }
        // ▶ sur « Season 1 » : « Season 2 » prend la sélection et ses épisodes s'affichent.
        compose.onNode(hasText("Season 1") and isFocused()).assertExists()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        settle(800)
        compose.onNode(hasText("Season 2") and isFocused()).assertExists()
        compose.onAllNodes(hasText("Chapitre 6", substring = true)).onFirst().assertExists()
        capture("5b-fiche-serie-saison-2")
        // ◀ : retour à la saison 1, toujours sélectionnable.
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        settle(800)
        compose.onNode(hasText("Season 1") and isFocused()).assertExists()
        compose.onAllNodes(hasText("Chapitre 1", substring = true)).onFirst().assertExists()
    }

    /** ◀ depuis la première affiche : la colonne des groupes se redéploie et prend le focus. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun leftFromPosterOpensGroups() {
        home(1)
        settle()
        // Parcours réel : rail → groupes → catégorie → affiche, puis ◀.
        focusable("Science-fiction")
        settle(800)
        focusable("All movies")
        settle(800)
        focusable("Inception (2010)")
        settle(800)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        settle(800)
        capture("2b-films-groupes")
        // Diagnostic : quel élément a le focus après ◀ ?
        val focusedTexts = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map {
            it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString() ?: "(sans texte)"
        }
        assert(focusedTexts.any { "All movies" in it }) { "Focus après ◀ : $focusedTexts" }
    }

    /** Retour depuis le contenu : le rail de navigation se déplie avec ses libellés. */
    @Test
    fun backOpensNavigationRail() {
        home(1)
        settle()
        focusable("Inception (2010)")
        settle(800)
        // Dans le contenu, le rail est entièrement masqué.
        val railWidth = compose.onNode(hasTestTag("rail")).fetchSemanticsNode().boundsInRoot.width
        assert(railWidth < 1f) { "Rail visible dans le contenu (largeur $railWidth)" }
        // Retour : d'abord les groupes, puis le rail déplié.
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle(800)
        compose.onNode(hasText("All movies") and isFocused()).assertExists()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle(1000)
        compose.onNode(hasText("Settings")).assertExists()
        capture("2c-films-menu")
    }

    /** OK sur une section du rail : la sélection va directement sur son premier élément. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun okOnRailEntersFirstItem() {
        home(1)
        settle()
        focusable("All movies")
        settle(500)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) } // vers le rail
        settle(800)
        focusable("Series")
        settle(300)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(1500)
        val focusedTexts = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map {
            it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString() ?: "(sans texte)"
        }
        assert(focusedTexts.any { "Lupin" in it }) { "Focus après OK sur Séries : $focusedTexts" }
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
        // Panneau sous-titres dans le style de l'app (et non plus la fenêtre Android).
        // Comme à la télécommande : focus sur le bouton puis OK (les boutons TV réagissent à la touche).
        focusable("Subtitles")
        settle(300)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(800)
        capture("8-panneau-sous-titres")
        val texts = compose.onAllNodes(SemanticsMatcher("texte") { it.config.contains(androidx.compose.ui.semantics.SemanticsProperties.Text) })
            .fetchSemanticsNodes().map { it.config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString() }
        assert(texts.any { it.contains("Off") }) { "Textes affichés après « Subtitles » : $texts" }
        // Un seul Retour (vraie touche, comme la télécommande) : panneau ET barre se ferment.
        compose.onRoot().performKeyInput { pressKey(Key.Back) }
        settle(800)
        compose.onNode(hasText("Off")).assertDoesNotExist()
        compose.onNode(hasText("Subtitles")).assertDoesNotExist()
    }

    /** OK sur un groupe : la sélection passe sur la première affiche du groupe. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun okOnGroupEntersContent() {
        home(1)
        settle()
        focusable("All movies")
        settle(500)
        // All movies → Favorites → Continue watching → Recently added → Science-fiction
        repeat(4) { compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }; settle(300) }
        compose.onNode(hasText("Science-fiction") and isFocused()).assertExists()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        settle(800)
        val focusedTexts = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map {
            it.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)?.joinToString() ?: "(sans texte)"
        }
        assert(focusedTexts.any { "Inception" in it }) { "Focus après OK : $focusedTexts" }
    }

    /** Le groupe choisi est mémorisé : un écran recréé (redémarrage de l'app) le retrouve. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun lastGroupIsRemembered() {
        home(1)
        settle()
        focusable("All movies")
        settle(500)
        // All movies → … → Comédie (6e groupe)
        repeat(5) { compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }; settle(300) }
        val c = app.container
        val saved = c.playlists.lastGroupFor(com.tvsausage.app.data.db.MediaKind.VOD)
        assert(saved == "Comédie") { "Groupe enregistré : $saved" }
        val fresh = com.tvsausage.app.ui.vod.MediaViewModel(c, com.tvsausage.app.data.db.MediaKind.VOD)
        assert(fresh.selectedGroup.value == "Comédie") { "Groupe au redémarrage : ${fresh.selectedGroup.value}" }
    }

    /** Lecteur films : ▼ ouvre la barre avec la sélection sur Lecture/Pause. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun downOpensControlsOnPlayButton() {
        val id = runBlocking {
            app.container.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }.id
        }
        compose.setContent {
            TvSausageTheme { VodPlayerScreen(kind = MediaKind.VOD, id = id, episodeId = -1, startMs = 0) }
        }
        settle(1500)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        settle(800)
        compose.onNode((hasText("Play") or hasText("Pause")) and isFocused()).assertExists()
    }

    /** TV : aperçu lancé sur TF1, sélection sur France 2, ▶ = plein écran sur TF1. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun rightOpensPreviewFullscreen() {
        var played: Long? = null
        compose.setContent {
            TvSausageTheme {
                HomeScreen(
                    onPlay = { _, channelId, _ -> played = channelId },
                    onAddPlaylist = {}, onOpenMovie = {}, onOpenSeries = {}, initialTab = 0,
                )
            }
        }
        settle()
        focusable("TF1")
        settle(300)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) } // aperçu TF1
        settle(800)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) } // sélection sur France 2
        settle(500)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) } // plein écran de l'aperçu
        settle(500)
        val tf1 = runBlocking {
            app.container.playlists.channels(playlistId, GroupKey.ALL).first().first { it.name == "TF1" }.id
        }
        assert(played == tf1) { "Chaîne ouverte en plein écran : $played (attendu TF1 = $tf1)" }
    }

    /** Films : ▲ depuis une affiche atteint la loupe ; la recherche trouve le film. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun searchButtonAndResults() {
        home(1)
        settle()
        focusable("Inception (2010)")
        settle(500)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        settle(500)
        compose.onNode(hasContentDescription("Search") and isFocused()).assertExists()
    }

    @Test
    fun searchFindsMovie() {
        compose.setContent { TvSausageTheme { SearchScreen(kind = MediaKind.VOD, onOpen = {}) } }
        settle()
        compose.onNode(hasSetTextAction()).performTextInput("incep")
        settle(1200)
        compose.onAllNodes(hasText("Inception (2010)")).onFirst().assertExists()
        capture("9-recherche")
        // Sans accent ni majuscule : « asterix » trouve « Astérix ».
        compose.onNode(hasSetTextAction()).performTextReplacement("asterix")
        settle(1200)
        compose.onAllNodes(hasText("Astérix : Mission Cléopâtre")).onFirst().assertExists()
        // Touche « Rechercher » (loupe) du clavier : la sélection passe sur le premier résultat.
        compose.onNode(hasSetTextAction()).performTextReplacement("dune")
        compose.onNode(hasSetTextAction()).performImeAction()
        settle(800)
        compose.onNode(hasText("Dune") and isFocused()).assertExists()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun backKey() {
        compose.onRoot().performKeyInput { pressKey(Key.Back) }
        settle(600)
    }

    /** TV : barre (▶), liste des chaînes (◀), panneau Audio — un seul Retour ferme chacun. */
    /** Liste des chaînes du lecteur : programme en cours à gauche, résumé à droite. */
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun liveChannelListWithPreview() {
        val tf1 = runBlocking {
            app.container.playlists.channels(playlistId, GroupKey.ALL).first().first { it.name == "TF1" }.id
        }
        compose.setContent {
            TvSausageTheme { PlayerScreen(playlistId = playlistId, channelId = tf1, group = GroupKey.ALL, onExit = {}) }
        }
        settle(1500)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        settle(1000)
        // Chaîne en cours sélectionnée : mention dans le résumé.
        compose.onNode(hasText("Now playing")).assertExists()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        settle(1500)
        compose.onNode(hasText("Now playing")).assertDoesNotExist()
        capture("player_channel_list")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) } // ▶ referme la liste
        settle(600)
        compose.onNode(hasText("Now playing")).assertDoesNotExist()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun liveSingleBackClosesEverything() {
        val tf1 = runBlocking {
            app.container.playlists.channels(playlistId, GroupKey.ALL).first().first { it.name == "TF1" }.id
        }
        var exited = false
        compose.setContent {
            TvSausageTheme {
                PlayerScreen(playlistId = playlistId, channelId = tf1, group = GroupKey.ALL, onExit = { exited = true })
            }
        }
        settle(1500)
        backKey() // masque le bandeau d'arrivée

        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) } // barre de commandes
        settle(600)
        compose.onNode(hasText("Channels")).assertExists()
        backKey()
        compose.onNode(hasText("Channels")).assertDoesNotExist()

        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) } // liste des chaînes
        settle(600)
        compose.onNode(hasText("France 2")).assertExists()
        backKey()
        compose.onNode(hasText("France 2")).assertDoesNotExist()

        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        settle(600)
        focusable("Audio")
        settle(300)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) } // panneau Audio
        settle(600)
        compose.onNode(hasText("No other track available")).assertExists()
        backKey()
        compose.onNode(hasText("No other track available")).assertDoesNotExist()
        compose.onNode(hasText("Channels")).assertDoesNotExist()
        assert(!exited) { "Le lecteur ne doit pas se fermer en fermant un panneau" }

        backKey() // rien d'ouvert : on quitte le lecteur
        assert(exited) { "Retour sur la vidéo seule doit quitter le lecteur" }
    }

    /** Films : un Retour sur la vidéo seule quitte le lecteur. */
    @Test
    fun movieBackExitsPlayer() {
        val id = runBlocking {
            app.container.media.vodItems(playlistId, GroupKey.ALL).first().first { it.name.startsWith("Inception") }.id
        }
        var exited = false
        compose.setContent {
            TvSausageTheme {
                VodPlayerScreen(kind = MediaKind.VOD, id = id, episodeId = -1, startMs = 0, onExit = { exited = true })
            }
        }
        settle(1500)
        backKey()
        assert(exited) { "Retour sur la vidéo seule doit quitter le lecteur" }
    }
}
