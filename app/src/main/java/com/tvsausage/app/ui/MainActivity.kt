package com.tvsausage.app.ui

import android.net.Uri
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import com.tvsausage.app.ui.mobile.MobileApp
import com.tvsausage.app.ui.mobile.MobileTheme
import com.tvsausage.app.ui.mobile.isTelevision
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavHostController
import com.tvsausage.app.appContainer
import com.tvsausage.app.ui.player.LocalSharedVideo
import com.tvsausage.app.ui.player.SharedVideoHost
import com.tvsausage.app.ui.player.SharedVideoState
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tvsausage.app.ui.live.HomeScreen
import com.tvsausage.app.ui.player.PlayerScreen
import com.tvsausage.app.ui.playlist.AddPlaylistScreen
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.ui.theme.Background
import com.tvsausage.app.ui.vod.MovieDetailsScreen
import com.tvsausage.app.ui.vod.SearchScreen
import com.tvsausage.app.ui.settings.CategoriesScreen
import com.tvsausage.app.ui.vod.SeriesDetailsScreen
import com.tvsausage.app.ui.vod.VodPlayerScreen
import com.tvsausage.app.ui.theme.TvSausageTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (isTelevision()) {
            // TV (Shield…) : interface télécommande, toujours en paysage.
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            setContent { TvSausageTheme { AppNavigation() } }
        } else {
            // Téléphone : interface tactile, barres système visibles, rotation libre
            // (le lecteur passe lui-même en paysage plein écran).
            window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            )
            setContent { MobileTheme { MobileApp() } }
        }
    }
}

object Routes {
    const val HOME = "home"
    const val ADD_PLAYLIST = "add_playlist"
    const val PLAYER = "player/{playlistId}/{channelId}?group={group}"
    const val MOVIE = "movie/{id}"
    const val SERIES = "series/{id}"
    const val VOD_PLAYER = "vod/{kind}/{id}?episode={episode}&start={start}"
    const val SEARCH = "search/{kind}"
    const val CATEGORIES = "categories"

    fun search(kind: String) = "search/$kind"

    fun movie(id: Long) = "movie/$id"
    fun series(id: Long) = "series/$id"
    fun vodPlayer(kind: String, id: Long, episode: Long = -1, startMs: Long = 0) =
        "vod/$kind/$id?episode=$episode&start=$startMs"

    fun player(playlistId: Long, channelId: Long, group: String) =
        "player/$playlistId/$channelId?group=${Uri.encode(group)}"
}

@Composable
internal fun AppNavigation() {
    val nav = rememberNavController()
    val sharedVideo = remember { SharedVideoState() }
    val livePlayer = LocalContext.current.appContainer.liveController.player.exoPlayer
    // Surface vidéo unique (aperçu + plein écran), sous les écrans : ceux-ci ont un fond transparent.
    Box(Modifier.fillMaxSize()) {
        SharedVideoHost(sharedVideo, livePlayer)
        CompositionLocalProvider(LocalSharedVideo provides sharedVideo) { TvNavHost(nav) }
    }
}

@Composable
private fun TvNavHost(nav: NavHostController) {
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        modifier = Modifier.fillMaxSize(),
        enterTransition = { androidx.compose.animation.EnterTransition.None },
        exitTransition = { androidx.compose.animation.ExitTransition.None },
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onPlay = { playlistId, channelId, group -> nav.navigate(Routes.player(playlistId, channelId, group)) },
                onAddPlaylist = { nav.navigate(Routes.ADD_PLAYLIST) },
                onOpenMovie = { nav.navigate(Routes.movie(it)) },
                onOpenSeries = { nav.navigate(Routes.series(it)) },
                onSearch = { kind -> nav.navigate(Routes.search(kind)) },
                onCategories = { nav.navigate(Routes.CATEGORIES) },
            )
        }
        composable(Routes.CATEGORIES) { CategoriesScreen() }
        composable(Routes.MOVIE, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            MovieDetailsScreen(id = id, onPlay = { start -> nav.navigate(Routes.vodPlayer(MediaKind.VOD, id, startMs = start)) })
        }
        composable(Routes.SEARCH, arguments = listOf(navArgument("kind") { type = NavType.StringType })) { entry ->
            val kind = entry.arguments!!.getString("kind").orEmpty()
            SearchScreen(
                kind = kind,
                onOpen = { id -> nav.navigate(if (kind == MediaKind.VOD) Routes.movie(id) else Routes.series(id)) },
            )
        }
        composable(Routes.SERIES, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            SeriesDetailsScreen(
                id = id,
                onPlayEpisode = { episode, start ->
                    nav.navigate(Routes.vodPlayer(MediaKind.SERIES, id, episode, start))
                },
            )
        }
        composable(
            Routes.VOD_PLAYER,
            arguments = listOf(
                navArgument("kind") { type = NavType.StringType },
                navArgument("id") { type = NavType.LongType },
                navArgument("episode") { type = NavType.LongType; defaultValue = -1L },
                navArgument("start") { type = NavType.LongType; defaultValue = 0L },
            ),
        ) { entry ->
            val args = entry.arguments!!
            VodPlayerScreen(
                kind = args.getString("kind").orEmpty(),
                id = args.getLong("id"),
                episodeId = args.getLong("episode"),
                startMs = args.getLong("start"),
                onExit = { nav.popBackStack() },
            )
        }
        composable(Routes.ADD_PLAYLIST) {
            AddPlaylistScreen(onDone = { nav.popBackStack() })
        }
        composable(
            Routes.PLAYER,
            arguments = listOf(
                navArgument("playlistId") { type = NavType.LongType },
                navArgument("channelId") { type = NavType.LongType },
                navArgument("group") { type = NavType.StringType; defaultValue = "" },
            ),
        ) { entry ->
            val args = entry.arguments!!
            PlayerScreen(
                playlistId = args.getLong("playlistId"),
                channelId = args.getLong("channelId"),
                group = args.getString("group").orEmpty(),
                onExit = { nav.popBackStack() },
            )
        }
    }
}
