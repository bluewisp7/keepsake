package app.keepsake.gallery.ui.component.common.dropdown_menus

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.keepsake.gallery.R
import app.keepsake.gallery.data.enums.SortOrder

private val sortOrderLabels: Map<SortOrder, Int> = mapOf(
    SortOrder.CREATED_TIME_NEWEST to R.string.created_time_newest,
    SortOrder.CREATED_TIME_OLDEST to R.string.created_time_oldest,
    SortOrder.MODIFIED_TIME_NEWEST to R.string.modified_time_newest,
    SortOrder.MODIFIED_TIME_OLDEST to R.string.modified_time_oldest,
    SortOrder.NAME_ASCENDING to R.string.name_ascending,
    SortOrder.NAME_DESCENDING to R.string.name_descending,
    SortOrder.SIZE_LARGEST to R.string.size_largest,
    SortOrder.SIZE_SMALLEST to R.string.size_smallest
)

@Composable
fun SortOrderDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    onSortOrderSelected: (SortOrder) -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest
    ) {
        SortOrder.entries.forEach { order ->
            CompactDropdownMenuItem(
                text = { Text(stringResource(sortOrderLabels[order]!!)) },
                onClick = {
                    onSortOrderSelected(order)
                    onDismissRequest()
                }
            )
        }
    }
}
