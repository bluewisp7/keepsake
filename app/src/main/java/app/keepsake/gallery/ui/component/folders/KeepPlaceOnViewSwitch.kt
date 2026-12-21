package app.keepsake.gallery.ui.component.folders

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import app.keepsake.gallery.ui.component.common.FolderAnchor
import app.keepsake.gallery.ui.component.common.FolderRows

/**
 * Project: Keepsake
 * File: KeepPlaceOnViewSwitch
 *
 * Keeps what is at the top of the Folders screen there when it switches between grid and list. The
 * row of files at the top has no twin in the other view, so the list is told where to go before it
 * lays out the new rows: there is no frame at the wrong place.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun KeepPlaceOnViewSwitch(rows: FolderRows?, listState: LazyListState, selection: Any) {
    val place = remember(listState) { ShownPlace() }

    // switching back without scrolling or selecting returns to the same file, even where the other view was too
    // short to put it at the top or had it in the middle of a line
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { isScrolling -> if (isScrolling) place.anchor = null }
    }

    // what is on screen now is what the user works with, so a file just selected does not scroll away
    LaunchedEffect(selection) { place.anchor = null }

    // runs after the new rows are composed and before they are laid out, so the layout info is still the old one
    SideEffect {
        val before = place.rows
        place.rows = rows
        if (rows == null || before == null || before.isGrid == rows.isGrid) return@SideEffect

        // a row more than half scrolled away is not what the user is looking at
        val topItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.offset + it.size / 2 >= 0 }
        val topAnchor = topItem?.let { before.entries.getOrNull(it.index) }?.let(::FolderAnchor)
        val anchor = listOfNotNull(place.anchor, topAnchor).firstOrNull { it.indexIn(rows.entries) != null }
            ?: return@SideEffect
        place.anchor = anchor
        anchor.indexIn(rows.entries)?.let { listState.requestScrollToItem(it) }
    }
}

private class ShownPlace {
    var rows: FolderRows? = null
    var anchor: FolderAnchor? = null
}
