package com.tvsausage.app.ui

import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.tvsausage.app.ui.live.HomeScreen
import com.tvsausage.app.ui.player.PlayerScreen
import com.tvsausage.app.ui.playlist.AddPlaylistScreen
import com.tvsausage.app.ui.theme.Background
import com.tvsausage.app.ui.theme.TvSausageTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TvSausageTheme { AppNavigation() }
        }
    }
}

object Routes {
    const val HOME = "home"
    const val ADD_PLAYLIST = "add_playlist"
    const val PLAYER = "player/{playlistId}/{channelId}?group={group}"

    fun player(playlistId: Long, channelId: Long, group: String) =
        "player/$playlistId/$channelId?group=${Uri.encode(group)}"
}

@Composable
private fun AppNavigation() {
    val nav = rememberNavController()
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        modifier = Modifier.fillMaxSize().background(Background),
        enterTransition = { androidx.compose.animation.EnterTransition.None },
        exitTransition = { androidx.compose.animation.ExitTransition.None },
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onPlay = { playlistId, channelId, group -> nav.navigate(Routes.player(playlistId, channelId, group)) },
                onAddPlaylist = { nav.navigate(Routes.ADD_PLAYLIST) },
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
