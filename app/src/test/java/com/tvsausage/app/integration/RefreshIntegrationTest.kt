package com.tvsausage.app.integration

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.tvsausage.app.data.GroupKey
import com.tvsausage.app.data.MediaRepository
import com.tvsausage.app.data.PlaylistRepository
import com.tvsausage.app.data.db.AppDatabase
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.data.db.GroupKind
import com.tvsausage.app.data.epg.EpgRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RefreshIntegrationTest {
    private lateinit var server: FakeServer
    private lateinit var db: AppDatabase
    private lateinit var playlists: PlaylistRepository
    private lateinit var media: MediaRepository
    private lateinit var epg: EpgRepository

    @Before
    fun setUp() {
        server = FakeServer().start()
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val http = OkHttpClient()
        epg = EpgRepository(db, http, context.cacheDir)
        playlists = PlaylistRepository(
            db, http, context.getSharedPreferences("test", Context.MODE_PRIVATE), epg,
            CoroutineScope(SupervisorJob() + Dispatchers.IO),
        )
        media = MediaRepository(db, http)
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
    }

    @Test
    fun xtreamImportsLiveMoviesSeriesAndDetails() = runBlocking {
        val id = playlists.addXtream("Test", server.base, "user", "pass")
        val p = playlists.get(id)!!
        assertEquals(4, p.channelCount)
        assertEquals(6, p.vodCount)
        assertEquals(2, p.seriesCount)

        // Groupes dans l'ordre du fournisseur.
        assertEquals(listOf("France", "Sport"), playlists.groups(id).first().map { it.name })
        assertEquals(listOf("Science-fiction", "Comédie"), media.vodGroups(id).first().map { it.name })
        val channels = playlists.channels(id, GroupKey.ALL).first()
        assertEquals("${server.base}/live/user/pass/101.ts", channels.first().streamUrl)

        // Ajouts récents : du plus récent au plus ancien.
        assertEquals("Dune", media.vodItems(id, GroupKey.RECENT).first().first().name)

        // Fiche film chargée à la demande.
        val inception = media.vodItems(id, "Science-fiction").first().first { it.name.startsWith("Inception") }
        media.loadMovieInfo(inception.id)
        val movie = media.movie(inception.id).first()!!
        assertTrue(movie.infoLoaded)
        assertEquals("Christopher Nolan", movie.director)
        assertEquals(8880, movie.durationSecs)
        assertEquals(2010, movie.year)
        assertTrue(movie.streamUrl.endsWith("/movie/user/pass/501.mkv"))

        // Série : saisons et épisodes.
        val lupin = media.seriesItems(id, GroupKey.ALL).first().first { it.name == "Lupin" }
        media.loadSeriesInfo(lupin.id)
        val episodes = media.episodeList(lupin.id)
        assertEquals(listOf(1 to 1, 1 to 2, 2 to 1), episodes.map { it.season to it.episode })
        assertTrue(episodes.first().streamUrl.endsWith("/series/user/pass/9001.mp4"))
        assertEquals("Louis Leterrier", media.series(lupin.id).first()!!.director)

        // Reprise de lecture.
        media.saveProgress(episodes[1].streamUrl, 600_000, 2_700_000)
        assertEquals(600_000L, media.progress(episodes[1].streamUrl)!!.positionMs)
        assertEquals(listOf("Lupin"), media.seriesItems(id, GroupKey.CONTINUE).first().map { it.name })

        // EPG XMLTV : programme en cours par chaîne.
        epg.refresh(id)
        val now = epg.nowPlaying(id).first()
        assertEquals("Le 20h", now["tf1.fr"]?.title)
        assertEquals("Top Chef", now["m6.fr"]?.title)
        assertEquals(3, now.size)
        val tf1 = channels.first { it.name == "TF1" }
        val upcoming = epg.upcoming(id, epg.channelKey(tf1)!!).first()
        assertEquals(listOf("Le 20h", "Le Grand Bleu"), upcoming.map { it.title })
    }

    @Test
    fun m3uSplitsLiveMoviesAndSeries() = runBlocking {
        val id = playlists.addM3u("M3U", "${server.base}/list.m3u", null)
        val p = playlists.get(id)!!
        assertEquals(2, p.channelCount)
        assertEquals(1, p.vodCount)
        assertEquals(2, p.seriesCount)
        assertEquals("${server.base}/epg.xml", p.epgUrl)

        val series = media.seriesItems(id, GroupKey.ALL).first()
        val lupin = series.first { it.name == "Lupin" }
        assertEquals(2, media.episodeList(lupin.id).size)
        assertNotNull(series.firstOrNull { it.name == "Dark" })

        epg.refresh(id)
        assertEquals("Le 20h", epg.nowPlaying(id).first()["tf1.fr"]?.title)
    }

    /** Actualisation automatique : seule une playlist mise à jour il y a plus de 24 h est rafraîchie. */
    @Test
    fun refreshesOnlyStalePlaylists() = runBlocking {
        val id = playlists.addM3u("M3U", "${server.base}/list.m3u", null)
        val fresh = playlists.get(id)!!.lastRefresh
        server.requests.clear()

        playlists.refreshStale(playlistMaxAgeMs = 24 * 3_600_000L, epgMaxAgeMs = 12 * 3_600_000L)
        assertTrue("Playlist récente : pas de nouveau téléchargement", server.requests.none { it.endsWith("/list.m3u") })

        val old = System.currentTimeMillis() - 25 * 3_600_000L
        db.openHelper.writableDatabase.execSQL("UPDATE playlists SET lastRefresh = $old WHERE id = $id")
        playlists.refreshStale(playlistMaxAgeMs = 24 * 3_600_000L, epgMaxAgeMs = 12 * 3_600_000L)
        assertTrue("Playlist de plus de 24 h : retéléchargée", server.requests.any { it.endsWith("/list.m3u") })
        assertTrue(playlists.get(id)!!.lastRefresh >= fresh)
    }

    /** Favoris films / séries : groupe dédié, conservés après une actualisation de la playlist. */
    @Test
    fun mediaFavoritesSurviveRefresh() = runBlocking {
        val id = playlists.addXtream("Test", server.base, "user", "pass")
        val dune = media.vodItems(id, GroupKey.ALL).first().first { it.name == "Dune" }
        val lupin = media.seriesItems(id, GroupKey.ALL).first().first { it.name == "Lupin" }

        assertTrue(media.toggleFavorite(MediaKind.VOD, dune.id))
        assertTrue(media.toggleFavorite(MediaKind.SERIES, lupin.id))
        assertTrue(media.isFavorite(MediaKind.VOD, dune.id).first())
        assertEquals(listOf("Dune"), media.vodItems(id, GroupKey.FAVORITES).first().map { it.name })
        assertEquals(1, media.favoriteCount(id, MediaKind.SERIES).first())

        // Après actualisation, les lignes sont recréées (nouveaux id) : les favoris restent.
        playlists.refresh(id)
        assertEquals(listOf("Dune"), media.vodItems(id, GroupKey.FAVORITES).first().map { it.name })
        assertEquals(listOf("Lupin"), media.seriesItems(id, GroupKey.FAVORITES).first().map { it.name })

        val newDune = media.vodItems(id, GroupKey.FAVORITES).first().first()
        assertFalse(media.toggleFavorite(MediaKind.VOD, newDune.id))
        assertTrue(media.vodItems(id, GroupKey.FAVORITES).first().isEmpty())
    }

    /** Catégories masquées : absentes de « Tout », des ajouts récents et de la recherche. */
    @Test
    fun hiddenGroupsAreExcluded() = runBlocking {
        val id = playlists.addXtream("Test", server.base, "user", "pass")
        playlists.setGroupHidden(id, GroupKind.LIVE, "Sport", hidden = true)
        playlists.setGroupHidden(id, MediaKind.VOD, "Comédie", hidden = true)
        assertEquals(setOf("Sport"), playlists.hiddenGroups(id, GroupKind.LIVE).first())

        val channels = playlists.channels(id, GroupKey.ALL).first().map { it.name }
        assertTrue("beIN Sports 1" !in channels)
        assertTrue("TF1" in channels)
        val movies = media.vodItems(id, GroupKey.ALL).first().map { it.name }
        assertTrue(movies.none { it.startsWith("Astérix") })
        assertTrue(media.vodItems(id, GroupKey.RECENT).first().none { it.name.startsWith("Astérix") })
        assertTrue(media.search(MediaKind.VOD, id, "asterix").isEmpty())

        // Réaffichée : de retour partout.
        playlists.setGroupHidden(id, MediaKind.VOD, "Comédie", hidden = false)
        assertTrue(media.vodItems(id, GroupKey.ALL).first().any { it.name.startsWith("Astérix") })
    }

    @Test
    fun migratesVersion3To4() {
        val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)
        helper.createDatabase("migration-test-4", 3).close()
        val db = helper.runMigrationsAndValidate("migration-test-4", 4, true)
        db.query("SELECT COUNT(*) FROM hidden_groups").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun migratesVersion2To3() {
        val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)
        helper.createDatabase("migration-test-3", 2).close()
        val db = helper.runMigrationsAndValidate("migration-test-3", 3, true)
        db.query("SELECT COUNT(*) FROM media_favorites").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
    }

    @Test
    fun migratesVersion1Database() {
        val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)
        helper.createDatabase("migration-test", 1).apply {
            execSQL("INSERT INTO playlists (id, name, type, url, lastRefresh, channelCount) VALUES (1, 'Old', 'M3U', 'http://x', 5, 2)")
            execSQL("INSERT INTO channels (playlistId, sortIndex, name, groupTitle, streamUrl) VALUES (1, 0, 'TF1', 'TNT', 'http://x/1')")
            close()
        }
        val db = helper.runMigrationsAndValidate("migration-test", 2, true)
        db.query("SELECT name, epgLastRefresh, vodCount FROM playlists").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Old", c.getString(0))
            assertEquals(0L, c.getLong(1))
        }
        db.query("SELECT COUNT(*) FROM channels").use { c -> c.moveToFirst(); assertEquals(1, c.getInt(0)) }
    }
}
