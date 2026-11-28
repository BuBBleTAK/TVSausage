@file:OptIn(UnstableApi::class)

package com.tvsausage.app.ui.player

import android.app.Application
import android.graphics.Color as AndroidColor
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.data.db.ChannelItem
import com.tvsausage.app.player.TrackOption
import com.tvsausage.app.data.db.ProgrammeEntity
import com.tvsausage.app.player.PlaybackStatus
import com.tvsausage.app.ui.components.ChannelLogo
import com.tvsausage.app.ui.components.NowNext
import com.tvsausage.app.ui.theme.Brand
import kotlinx.coroutines.delay

private enum class Overlay { NONE, CHANNELS, OPTIONS }

private val ASPECT_MODES = listOf(
    AspectRatioFrameLayout.RESIZE_MODE_FIT to R.string.aspect_fit,
    AspectRatioFrameLayout.RESIZE_MODE_FILL to R.string.aspect_fill,
    AspectRatioFrameLayout.RESIZE_MODE_ZOOM to R.string.aspect_zoom,
)

@Composable
fun PlayerScreen(playlistId: Long, channelId: Long, group: String, onExit: () -> Unit) {
    val app = LocalContext.current.applicationContext as Application
    val vm: PlayerViewModel = viewModel { PlayerViewModel(app, playlistId, group, channelId) }
    val channels by vm.channels.collectAsStateWithLifecycle()
    val index by vm.index.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val programmes by vm.programmes.collectAsStateWithLifecycle()

    var overlay by remember { mutableStateOf(Overlay.NONE) }
    var bannerToken by remember { mutableIntStateOf(0) }
    var bannerVisible by remember { mutableStateOf(true) }
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    val rootFocus = remember { FocusRequester() }

    fun showBanner() { bannerVisible = true; bannerToken++ }

    LaunchedEffect(index) { if (index >= 0) showBanner() }
    LaunchedEffect(bannerToken) {
        delay(4_000)
        bannerVisible = false
    }
    LaunchedEffect(overlay) {
        if (overlay == Overlay.NONE) runCatching { rootFocus.requestFocus() }
    }

    // Retour à l'accueil Android : on coupe le son ; au retour, on recale sur le direct.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        var stopped = false
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> { stopped = true; vm.controller.pause() }
                Lifecycle.Event.ON_START -> if (stopped) { stopped = false; vm.controller.resume() }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    BackHandler {
        when {
            overlay != Overlay.NONE -> overlay = Overlay.NONE
            bannerVisible -> bannerVisible = false
            else -> onExit()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onKeyEvent { event ->
                if (overlay != Overlay.NONE || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key.nativeKeyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_UP -> { vm.zap(-1); true }
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { vm.zap(+1); true }
                    AndroidKeyEvent.KEYCODE_CHANNEL_UP -> { vm.zap(+1); true }
                    AndroidKeyEvent.KEYCODE_CHANNEL_DOWN -> { vm.zap(-1); true }
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { overlay = Overlay.CHANNELS; true }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT, AndroidKeyEvent.KEYCODE_MENU -> { overlay = Overlay.OPTIONS; true }
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER,
                    AndroidKeyEvent.KEYCODE_NUMPAD_ENTER, AndroidKeyEvent.KEYCODE_INFO -> {
                        if (bannerVisible) bannerVisible = false else showBanner()
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = false
                    keepScreenOn = true
                    setShutterBackgroundColor(AndroidColor.BLACK)
                    setKeepContentOnPlayerReset(false)
                    player = vm.controller.player.exoPlayer
                }
            },
            update = { it.resizeMode = resizeMode },
            onRelease = { it.player = null },
            modifier = Modifier.fillMaxSize(),
        )

        StatusIndicator(status, Modifier.align(Alignment.Center))

        val current = channels.getOrNull(index)
        if (bannerVisible && overlay == Overlay.NONE && current != null) {
            InfoBanner(
                channel = current,
                position = index,
                programmes = programmes,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        when (overlay) {
            Overlay.CHANNELS -> ChannelOverlay(
                channels = channels,
                currentIndex = index,
                onSelect = { vm.playChannel(it.id); overlay = Overlay.NONE },
                onToggleFavorite = vm::toggleFavorite,
                onClose = { overlay = Overlay.NONE },
                modifier = Modifier.align(Alignment.CenterStart),
            )
            Overlay.OPTIONS -> OptionsOverlay(
                vm = vm,
                resizeMode = resizeMode,
                onResizeMode = { resizeMode = it },
                onClose = { overlay = Overlay.NONE },
                modifier = Modifier.align(Alignment.CenterEnd),
            )
            Overlay.NONE -> Unit
        }
    }
}

@Composable
private fun StatusIndicator(status: PlaybackStatus, modifier: Modifier) {
    val text = when (status) {
        PlaybackStatus.LOADING -> stringResource(R.string.loading)
        PlaybackStatus.RETRYING -> stringResource(R.string.player_error)
        PlaybackStatus.FAILED -> stringResource(R.string.player_error_final)
        PlaybackStatus.PLAYING, PlaybackStatus.IDLE -> return
    }
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = Color.White,
        modifier = modifier
            .background(Color(0xAA000000), RoundedCornerShape(8.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp),
    )
}

@Composable
private fun InfoBanner(channel: ChannelItem, position: Int, programmes: List<ProgrammeEntity>, modifier: Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEE000000))))
            .padding(horizontal = 48.dp, vertical = 32.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                (channel.number ?: (position + 1)).toString(),
                style = MaterialTheme.typography.displaySmall,
                color = Brand,
            )
            Spacer(Modifier.width(24.dp))
            ChannelLogo(channel.logo, channel.name, size = 72.dp)
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        channel.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (channel.favorite) {
                        Spacer(Modifier.width(12.dp))
                        Icon(Icons.Filled.Star, contentDescription = null, tint = Brand)
                    }
                }
                if (channel.groupTitle.isNotEmpty()) {
                    Text(channel.groupTitle, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFBBBBC8))
                }
                NowNext(
                    programmes = programmes,
                    descriptionLines = 2,
                    showEmpty = false,
                    modifier = Modifier.padding(top = 8.dp).fillMaxWidth(0.75f),
                )
                Text(
                    stringResource(R.string.player_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFF8A8A99),
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun OverlayPanel(modifier: Modifier, closeKey: Int, onClose: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key.nativeKeyCode == closeKey) {
                    onClose(); true
                } else false
            }
            .width(440.dp)
            .fillMaxHeight()
            .background(Color(0xE6101014))
            .padding(vertical = 24.dp, horizontal = 16.dp),
    ) { content() }
}

@Composable
private fun ChannelOverlay(
    channels: List<ChannelItem>,
    currentIndex: Int,
    onSelect: (ChannelItem) -> Unit,
    onToggleFavorite: (ChannelItem) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val listState = rememberLazyListState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        listState.scrollToItem((currentIndex - 4).coerceAtLeast(0))
        delay(16)
        runCatching { focus.requestFocus() }
    }
    OverlayPanel(modifier, AndroidKeyEvent.KEYCODE_DPAD_RIGHT, onClose) {
        LazyColumn(
            state = listState,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            itemsIndexed(channels, key = { _, c -> c.id }) { i, channel ->
                ListItem(
                    selected = i == currentIndex,
                    onClick = { onSelect(channel) },
                    onLongClick = { onToggleFavorite(channel) },
                    modifier = if (i == currentIndex) Modifier.focusRequester(focus) else Modifier,
                    scale = ListItemDefaults.scale(focusedScale = 1f),
                    leadingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                (channel.number ?: (i + 1)).toString(),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.width(44.dp),
                            )
                            ChannelLogo(channel.logo, channel.name, size = 36.dp)
                        }
                    },
                    headlineContent = { Text(channel.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingContent = if (channel.favorite) {
                        { Icon(Icons.Filled.Star, null, tint = Brand, modifier = Modifier.size(18.dp)) }
                    } else null,
                )
            }
        }
    }
}

@Composable
private fun OptionsOverlay(
    vm: PlayerViewModel,
    resizeMode: Int,
    onResizeMode: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val tracksVersion by vm.tracksVersion.collectAsStateWithLifecycle()
    var selectionVersion by remember { mutableIntStateOf(0) }
    val audio = remember(tracksVersion, selectionVersion) { vm.tracks(C.TRACK_TYPE_AUDIO) }
    val text = remember(tracksVersion, selectionVersion) { vm.tracks(C.TRACK_TYPE_TEXT) }
    val textOff = remember(tracksVersion, selectionVersion) { vm.isTextDisabled() || text.none { it.selected } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(16); runCatching { focus.requestFocus() } }

    @Composable
    fun Header(title: String) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = Brand,
            modifier = Modifier.padding(start = 12.dp, top = 16.dp, bottom = 4.dp),
        )
    }

    @Composable
    fun Option(label: String, selected: Boolean, first: Boolean = false, onClick: () -> Unit) {
        ListItem(
            selected = selected,
            onClick = onClick,
            modifier = if (first) Modifier.focusRequester(focus) else Modifier,
            scale = ListItemDefaults.scale(focusedScale = 1f),
            headlineContent = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
    }

    fun TrackOption.display(i: Int, fallback: String): String =
        listOfNotNull(label, language).distinct().joinToString(" · ").ifEmpty { fallback.format(i + 1) }

    val trackFallback = stringResource(R.string.player_track_default)
    val offLabel = stringResource(R.string.player_tracks_none)

    OverlayPanel(modifier, AndroidKeyEvent.KEYCODE_DPAD_LEFT, onClose) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            item { Header(stringResource(R.string.player_aspect)) }
            ASPECT_MODES.forEachIndexed { i, (mode, label) ->
                item {
                    Option(stringResource(label), selected = mode == resizeMode, first = i == 0) { onResizeMode(mode) }
                }
            }
            if (audio.size > 1) {
                item { Header(stringResource(R.string.player_audio)) }
                audio.forEachIndexed { i, option ->
                    item {
                        Option(option.display(i, trackFallback), option.selected) {
                            vm.selectTrack(C.TRACK_TYPE_AUDIO, option); selectionVersion++
                        }
                    }
                }
            }
            if (text.isNotEmpty()) {
                item { Header(stringResource(R.string.player_subtitles)) }
                item {
                    Option(offLabel, textOff) { vm.selectTrack(C.TRACK_TYPE_TEXT, null); selectionVersion++ }
                }
                text.forEachIndexed { i, option ->
                    item {
                        Option(option.display(i, trackFallback), !textOff && option.selected) {
                            vm.selectTrack(C.TRACK_TYPE_TEXT, option); selectionVersion++
                        }
                    }
                }
            }
        }
    }
}
