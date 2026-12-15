package com.tinhcd.myesalesmanager.core.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation.NavigableListDetailPaneScaffold
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tinhcd.myesalesmanager.R
import kotlinx.coroutines.launch

/**
 * A list and the item opened from it, side by side where the window has room
 * for two panes, as Material's directive decides: 840 dp and wider, so a
 * tablet in landscape or an unfolded phone. Narrower, the list is all there
 * is, and [openAlone] opens an item as its own screen, as it always has.
 *
 * Side by side, opening an item fills the right pane instead of covering the
 * list, and the detail's back arrow empties the pane again and calls [onClose],
 * for the list to reload what the detail may have changed. [detail] is keyed by
 * the item, so each one keeps its own state while the screen is open.
 *
 * Android 16 ignores an app's orientation and size limits on a screen this
 * wide, so the phone layout stretched across a tablet was the alternative.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun ListDetail(
    list: @Composable (open: (String) -> Unit) -> Unit,
    detail: @Composable (id: String, close: () -> Unit) -> Unit,
    openAlone: (String) -> Unit,
    onClose: () -> Unit = {},
    directive: PaneScaffoldDirective = calculatePaneScaffoldDirective(currentWindowAdaptiveInfoV2()),
) {
    // The list moves between the phone layout and its pane rather than being built
    // anew, so turning a tablet or unfolding a phone keeps its scroll and filters.
    val currentList by rememberUpdatedState(list)
    val movableList = remember { movableContentOf { open: (String) -> Unit -> currentList(open) } }
    if (directive.maxHorizontalPartitions < 2) {
        movableList(openAlone)
        return
    }
    val navigator = rememberListDetailPaneScaffoldNavigator<String>(scaffoldDirective = directive)
    val scope = rememberCoroutineScope()
    NavigableListDetailPaneScaffold(
        navigator = navigator,
        listPane = {
            AnimatedPane {
                movableList { id ->
                    scope.launch {
                        // One item open at a time: another replaces it, so closing it
                        // empties the pane rather than stepping back to the one before.
                        if (navigator.currentDestination?.contentKey != null) {
                            navigator.navigateBack(BackNavigationBehavior.PopLatest)
                        }
                        navigator.navigateTo(ListDetailPaneScaffoldRole.Detail, id)
                    }
                }
            }
        },
        detailPane = {
            AnimatedPane {
                when (val id = navigator.currentDestination?.contentKey) {
                    null -> NothingOpen()
                    else -> key(id) {
                        detail(id) {
                            scope.launch { navigator.navigateBack(BackNavigationBehavior.PopLatest) }
                            onClose()
                        }
                    }
                }
            }
        },
    )
}

/** The right pane before anything is picked from the list. */
@Composable
private fun NothingOpen() {
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            modifier = Modifier.padding(32.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Filled.ViewList,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(48.dp),
            )
            Text(
                stringResource(R.string.list_detail_pick),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
