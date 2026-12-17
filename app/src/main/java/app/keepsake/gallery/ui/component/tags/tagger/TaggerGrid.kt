package app.keepsake.gallery.ui.component.tags.tagger

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.common.items.FileGridItemCoil
import app.keepsake.gallery.ui.component.common.rememberGridDragToSelectModifier
import app.keepsake.gallery.ui.component.common.rememberLazyGridFastScrollModifier
import app.keepsake.gallery.utils.AppConstants

/**
 * The Tagger's grid mode: the same filtered files the one-file view steps through. A tap opens a
 * file in the one-file view; long-press and drag select, as in the file list.
 */
@Composable
fun TaggerGrid(
    files: List<FileEntity>,
    selectedFiles: List<FileEntity>,
    isSelectionModeActive: Boolean,
    onOpenFile: (FileEntity) -> Unit,
    onToggleFileSelection: (FileEntity, Boolean) -> Unit,
    onRangeSelectionStart: (FileEntity) -> Unit,
    onRangeSelectionChange: (List<FileEntity>) -> Unit,
    onRangeSelectionEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val gridState = rememberLazyGridState()
    val fastScrollModifier = rememberLazyGridFastScrollModifier(gridState)
    val dragToSelectModifier = rememberGridDragToSelectModifier(
        state = gridState,
        onRangeSelectionStart = { anchorIndex ->
            val anchor = files.getOrNull(anchorIndex)
            anchor?.let(onRangeSelectionStart)
            anchor != null
        },
        onRangeSelectionChange = { anchorIndex, currentIndex ->
            val from = minOf(anchorIndex, currentIndex).coerceIn(0, files.lastIndex)
            val to = maxOf(anchorIndex, currentIndex).coerceIn(0, files.lastIndex)
            onRangeSelectionChange(files.subList(from, to + 1))
        },
        onRangeSelectionEnd = onRangeSelectionEnd,
    )

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 100.dp),
        modifier = modifier.fillMaxSize().then(fastScrollModifier).then(dragToSelectModifier),
        state = gridState,
        contentPadding = PaddingValues(bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items(files, key = { it.fileId }) { file ->
            val isSelected = file in selectedFiles
            FileGridItemCoil(
                file = file,
                context = context,
                isSelected = isSelected,
                isSelectionModeActive = isSelectionModeActive,
                onClick = {
                    if (isSelectionModeActive) onToggleFileSelection(file, !isSelected) else onOpenFile(file)
                },
                // long press is handled by the grid's drag-to-select modifier
                onLongClick = null,
                onCheckedChange = { isChecked -> onToggleFileSelection(file, isChecked) },
            )
        }
    }
}
