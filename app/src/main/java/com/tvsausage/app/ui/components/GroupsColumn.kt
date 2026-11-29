package com.tvsausage.app.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CoroutineScope
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import androidx.tv.material3.LocalContentColor
import com.tvsausage.app.ui.theme.NeonCyan
import com.tvsausage.app.ui.theme.SurfaceColor

/** Une ligne de la colonne des groupes. */
data class GroupEntry(val key: String, val label: String, val count: Int?, val starred: Boolean = false)

/**
 * Colonne des groupes / catégories. Elle se replie (largeur nulle) dès que le focus
 * part dans le contenu, et se redéploie quand on y revient (◀ depuis le contenu).
 * Elle reste composée même repliée, pour que le focus puisse y revenir.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun GroupsColumn(
    groups: List<GroupEntry>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    state: GroupsState,
    onConfirm: () -> Unit = {},
    modifier: Modifier = Modifier,
    width: Dp = 230.dp,
) {
    val expanded = state.expanded
    val animatedWidth by animateDpAsState(if (expanded) width else 0.dp, tween(180), label = "groups")
    // En entrant dans la colonne, la sélection va sur le groupe en cours (pas sur celui le plus proche à l'écran).
    val selectedRow = state.selectedRow
    val selectedIndex = groups.indexOfFirst { it.key == selectedKey }
    state.selectedIndex = selectedIndex
    val listState = state.listState
    // Au premier affichage, on fait défiler jusqu'au groupe mémorisé (il doit être composé pour recevoir le focus).
    LaunchedEffect(groups.isNotEmpty()) {
        if (selectedIndex > 0) listState.scrollToItem((selectedIndex - 3).coerceAtLeast(0))
    }
    Box(
        modifier
            .width(animatedWidth)
            .fillMaxHeight()
            .clipToBounds()
            .background(SurfaceColor.copy(alpha = 0.6f)),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .width(width)
                .fillMaxHeight()
                .onFocusChanged { state.onFocusInside(it.hasFocus) }
                .focusRequester(state.focusRequester)
                .focusProperties {
                    enter = {
                        val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == selectedIndex }
                        if (visible) selectedRow else FocusRequester.Default
                    }
                },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            items(groups, key = { it.key }) { group ->
                CompactRow(
                    selected = group.key == selectedKey,
                    // OK sur un groupe : on entre dans son contenu (comme ▶).
                    onClick = { onSelect(group.key); onConfirm() },
                    modifier = (if (group.key == selectedKey) Modifier.focusRequester(selectedRow) else Modifier)
                        .onFocusChanged { if (it.isFocused) onSelect(group.key) },
                    height = 34.dp,
                ) {
                    if (group.starred) {
                        Icon(Icons.Filled.Star, contentDescription = null, tint = NeonCyan, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        group.label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    group.count?.let {
                        Text(
                            it.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalContentColor.current.copy(alpha = 0.6f),
                        )
                    }
                }
            }
        }
    }
}

/**
 * État de la colonne des groupes : dépliée quand elle a le focus, ou le temps
 * d'y entrer après ◀ depuis le contenu. Repliée, elle fait 0 dp de large ; la
 * recherche de focus d'Android l'ignore alors (et irait vers le rail) : on y
 * entre donc explicitement avec [open].
 */
class GroupsState(val focusRequester: FocusRequester, private val scope: CoroutineScope) {
    var hasFocus by mutableStateOf(false)
        private set
    private var opening by mutableStateOf(false)

    val listState = LazyListState()
    val selectedRow = FocusRequester()
    internal var selectedIndex = -1

    val expanded: Boolean get() = hasFocus || opening

    /** Vrai quand le focus est dans le contenu (affiches, chaînes) : le rail de gauche est alors masqué. */
    var contentFocused by mutableStateOf(false)

    fun onFocusInside(focused: Boolean) {
        hasFocus = focused
        if (focused) opening = false
    }

    /** Déplie la colonne puis y place le focus (sur le groupe en cours). */
    fun open() {
        opening = true
        scope.launch {
            // Le groupe en cours doit être composé (visible) pour recevoir le focus.
            if (selectedIndex >= 0) runCatching { listState.scrollToItem(selectedIndex) }
            // On laisse la colonne prendre de la largeur avant de lui donner le focus.
            repeat(2) { withFrameNanos { } }
            val ok = runCatching { selectedRow.requestFocus() }.isSuccess
            if (!ok) runCatching { focusRequester.requestFocus() }
            delay(600)
            if (!hasFocus) opening = false
        }
    }
}

@Composable
fun rememberGroupsState(focusRequester: FocusRequester): GroupsState {
    val scope = rememberCoroutineScope()
    return remember(focusRequester) { GroupsState(focusRequester, scope) }
}

/** ◀ sur cet élément (première colonne du contenu) : retour dans les groupes. */
fun Modifier.leftOpensGroups(state: GroupsState, enabled: Boolean = true): Modifier =
    if (!enabled) this else onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key.nativeKeyCode == android.view.KeyEvent.KEYCODE_DPAD_LEFT) {
            state.open(); true
        } else false
    }
