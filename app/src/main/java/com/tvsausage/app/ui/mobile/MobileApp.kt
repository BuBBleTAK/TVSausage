package com.tvsausage.app.ui.mobile

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.ui.Routes
import com.tvsausage.app.ui.playlist.AddPlaylistScreen

/** Navigation de la version mobile : mêmes routes que la TV, écrans tactiles. */
@Composable
fun MobileApp() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.HOME, modifier = Modifier.fillMaxSize()) {
        composable(Routes.HOME) {
            MobileHome(
                onPlay = { playlistId, channelId, group -> nav.navigate(Routes.player(playlistId, channelId, group)) },
                onAddPlaylist = { nav.navigate(Routes.ADD_PLAYLIST) },
                onOpenMovie = { nav.navigate(Routes.movie(it)) },
                onOpenSeries = { nav.navigate(Routes.series(it)) },
                onSearch = { kind -> nav.navigate(Routes.search(kind)) },
            )
        }
        composable(Routes.MOVIE, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            MobileMovieDetails(
                id = id,
                onPlay = { start -> nav.navigate(Routes.vodPlayer(MediaKind.VOD, id, startMs = start)) },
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SERIES, arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments!!.getLong("id")
            MobileSeriesDetails(
                id = id,
                onPlayEpisode = { episode, start -> nav.navigate(Routes.vodPlayer(MediaKind.SERIES, id, episode, start)) },
                onBack = { nav.popBackStack() },
            )
        }
        composable(Routes.SEARCH, arguments = listOf(navArgument("kind") { type = NavType.StringType })) { entry ->
            val kind = entry.arguments!!.getString("kind").orEmpty()
            MobileSearch(
                kind = kind,
                onOpen = { id -> nav.navigate(if (kind == MediaKind.VOD) Routes.movie(id) else Routes.series(id)) },
                onBack = { nav.popBackStack() },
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
            MobileVodPlayer(
                kind = args.getString("kind").orEmpty(),
                id = args.getLong("id"),
                episodeId = args.getLong("episode"),
                startMs = args.getLong("start"),
                onExit = { nav.popBackStack() },
            )
        }
        composable(Routes.ADD_PLAYLIST) {
            Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                AddPlaylistScreen(onDone = { nav.popBackStack() }, horizontalPadding = 20.dp)
            }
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
            MobileLivePlayer(
                playlistId = args.getLong("playlistId"),
                channelId = args.getLong("channelId"),
                group = args.getString("group").orEmpty(),
                onExit = { nav.popBackStack() },
            )
        }
    }
}
