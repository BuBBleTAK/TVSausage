package com.tvsausage.app.ui.playlist

import com.tvsausage.app.ui.components.PrimaryButton
import com.tvsausage.app.ui.components.SecondaryButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.tvsausage.app.R
import com.tvsausage.app.appContainer
import com.tvsausage.app.data.db.PlaylistType
import com.tvsausage.app.ui.components.TvTextField
import kotlinx.coroutines.launch

@Composable
fun AddPlaylistScreen(onDone: () -> Unit, horizontalPadding: androidx.compose.ui.unit.Dp = 160.dp) {
    val repo = LocalContext.current.appContainer.playlists
    val scope = rememberCoroutineScope()

    var type by rememberSaveable { mutableStateOf(PlaylistType.M3U) }
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var epgUrl by rememberSaveable { mutableStateOf("") }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val requiredMissing = stringResource(R.string.error_required_fields)
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstFocus.requestFocus() } }

    fun save() {
        val ok = when (type) {
            PlaylistType.M3U -> url.isNotBlank()
            else -> url.isNotBlank() && username.isNotBlank() && password.isNotBlank()
        }
        if (!ok) { error = requiredMissing; return }
        loading = true
        error = null
        scope.launch {
            val displayName = name.trim().ifEmpty {
                url.trim().removePrefix("https://").removePrefix("http://").substringBefore('/')
            }
            runCatching {
                when (type) {
                    PlaylistType.M3U -> repo.addM3u(displayName, url, epgUrl)
                    else -> repo.addXtream(displayName, url, username, password)
                }
            }.onSuccess { onDone() }
                .onFailure { e -> loading = false; error = e.message ?: e.javaClass.simpleName }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding, vertical = 40.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text(stringResource(R.string.add_playlist), style = MaterialTheme.typography.headlineMedium)

        Row {
            TypeButton(
                label = stringResource(R.string.playlist_type_m3u),
                selected = type == PlaylistType.M3U,
                modifier = Modifier.focusRequester(firstFocus),
            ) { type = PlaylistType.M3U }
            Spacer(Modifier.width(16.dp))
            TypeButton(
                label = stringResource(R.string.playlist_type_xtream),
                selected = type == PlaylistType.XTREAM,
            ) { type = PlaylistType.XTREAM }
        }

        TvTextField(name, { name = it }, stringResource(R.string.field_name), keyboardType = KeyboardType.Text)
        if (type == PlaylistType.M3U) {
            TvTextField(url, { url = it }, stringResource(R.string.field_m3u_url))
            TvTextField(epgUrl, { epgUrl = it }, stringResource(R.string.field_epg_url), imeAction = ImeAction.Done)
        } else {
            TvTextField(url, { url = it }, stringResource(R.string.field_server))
            TvTextField(username, { username = it }, stringResource(R.string.field_username), keyboardType = KeyboardType.Text)
            TvTextField(password, { password = it }, stringResource(R.string.field_password), password = true, imeAction = ImeAction.Done)
        }

        error?.let { Text(stringResource(R.string.error_load_failed, it), color = MaterialTheme.colorScheme.error) }

        Row {
            PrimaryButton(onClick = ::save, enabled = !loading) {
                Text(if (loading) stringResource(R.string.refreshing) else stringResource(R.string.save))
            }
            Spacer(Modifier.width(16.dp))
            SecondaryButton(onClick = onDone, enabled = !loading) { Text(stringResource(R.string.cancel)) }
        }
        Spacer(Modifier.height(40.dp))
    }
}

@Composable
private fun TypeButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    if (selected) {
        PrimaryButton(onClick = onClick, modifier = modifier) { Text(label) }
    } else {
        SecondaryButton(
            onClick = onClick,
            modifier = modifier,
        ) { Text(label) }
    }
}
