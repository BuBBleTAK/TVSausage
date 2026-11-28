package com.tvsausage.app.ui.live

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Tab
import androidx.tv.material3.TabRow
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.MediaKind
import com.tvsausage.app.ui.settings.SettingsScreen
import com.tvsausage.app.ui.vod.MediaBrowserScreen
import com.tvsausage.app.ui.vod.MediaViewModel
import com.tvsausage.app.ui.theme.Brand

@Composable
fun HomeScreen(
    onPlay: (playlistId: Long, channelId: Long, group: String) -> Unit,
    onAddPlaylist: () -> Unit,
    onOpenMovie: (id: Long) -> Unit,
    onOpenSeries: (id: Long) -> Unit,
    initialTab: Int = 0,
) {
    val container = LocalContext.current.appContainer
    val liveVm: LiveViewModel = viewModel { LiveViewModel(container) }
    val moviesVm: MediaViewModel = viewModel(key = "vod") { MediaViewModel(container, MediaKind.VOD) }
    val seriesVm: MediaViewModel = viewModel(key = "series") { MediaViewModel(container, MediaKind.SERIES) }
    val refreshing by liveVm.refreshing.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(initialTab) }
    val tabs = listOf(
        stringResource(R.string.tab_live),
        stringResource(R.string.tab_movies),
        stringResource(R.string.tab_series),
        stringResource(R.string.tab_settings),
    )

    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.headlineSmall,
                color = Brand,
            )
            Spacer(Modifier.width(32.dp))
            TabRow(selectedTabIndex = tab) {
                tabs.forEachIndexed { index, title ->
                    Tab(selected = index == tab, onFocus = { tab = index }) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (refreshing) {
                Text(
                    stringResource(R.string.refreshing),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box(Modifier.fillMaxSize().padding(top = 16.dp)) {
            when (tab) {
                0 -> LiveScreen(vm = liveVm, onPlay = onPlay, onAddPlaylist = onAddPlaylist)
                1 -> MediaBrowserScreen(vm = moviesVm, onOpen = onOpenMovie)
                2 -> MediaBrowserScreen(vm = seriesVm, onOpen = onOpenSeries)
                else -> SettingsScreen(onAddPlaylist = onAddPlaylist)
            }
        }
    }
}

@Composable
internal fun CenteredMessage(text: String) {
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
