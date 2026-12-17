package app.keepsake.gallery.ui.component.tags.search

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.TextField
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.data.database.entity.TagEntity
import app.keepsake.gallery.ui.component.common.dropdown_menus.CompactDropdownMenuItem
import app.keepsake.gallery.utils.excludeTermName
import app.keepsake.gallery.utils.isExcludeTerm

/**
 * Project: Keepsake
 * File: TagSearchBar
 *
 * The comma-separated tag search field with an autocomplete suggestions dropdown.
 * A term typed (or completed from a suggestion) with a leading "-", e.g. "-Dogs",
 * excludes that tag instead of requiring it — see TagRepository.searchFilesByTags.
 * Extracted from TagsSearchScreen (IMPROVEMENTS.md #6 — oversized screen files).
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TagSearchBar(
    textFieldValue: TextFieldValue,
    onTextFieldValueChange: (TextFieldValue) -> Unit,
    allTags: List<TagEntity>,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
) {
    var suggestions by remember { mutableStateOf<List<TagEntity>>(emptyList()) }
    var isSuggestionsExpanded by remember { mutableStateOf(false) }
    // Whether the segment currently being typed/completed starts with "-" (exclude),
    // so a picked suggestion is inserted as "-TagName" instead of "TagName".
    var isTypingExclusion by remember { mutableStateOf(false) }
    val textFieldFocusRequester = remember { FocusRequester() }

    ExposedDropdownMenuBox(
        expanded = isSuggestionsExpanded,
        onExpandedChange = { isExpanded ->
            isSuggestionsExpanded = isExpanded
        }
    ) {
        TextField(
            value = textFieldValue,
            onValueChange = { newValue ->
                onTextFieldValueChange(newValue)
                onSearchQueryChange(newValue.text)

                // Names already used in the query, either as a match or as a "-name"
                // exclusion — compared bare so a suggestion isn't offered again
                // regardless of which form is already present.
                val usedNames = newValue.text.split(",")
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .map { if (isExcludeTerm(it)) excludeTermName(it) else it }

                val currentSegment = if (newValue.text.contains(",")) {
                    newValue.text.substringAfterLast(",").trimStart()
                } else {
                    newValue.text.trimStart()
                }
                isTypingExclusion = isExcludeTerm(currentSegment)
                val currentTagInput = if (isTypingExclusion) excludeTermName(currentSegment) else currentSegment

                suggestions = if (currentTagInput.isNotEmpty()) {
                    allTags.filter {
                        it.tagName.startsWith(currentTagInput, ignoreCase = true)
                                && !usedNames.contains(it.tagName)
                    }
                } else {
                    emptyList()
                }

                isSuggestionsExpanded = suggestions.isNotEmpty()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                // editable: the menu then leaves keyboard focus on the field, so backspace edits
                // the text instead of first closing the suggestions
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable, enabled = true)
                .focusRequester(textFieldFocusRequester),
            singleLine = true,
            shape = CircleShape,
            placeholder = { Text(stringResource(R.string.search_by_tags)) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (textFieldValue.text.isNotEmpty()) {
                    IconButton(onClick = {
                        onTextFieldValueChange(TextFieldValue(""))
                        onClearSearch()
                        isSuggestionsExpanded = false
                        suggestions = emptyList()
                    }) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = stringResource(R.string.clear_search)
                        )
                    }
                }
            },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )

        ExposedDropdownMenu(
            expanded = isSuggestionsExpanded,
            onDismissRequest = { isSuggestionsExpanded = false }
        ) {
            // how much of each suggestion the user already typed (the "-" of an exclusion included)
            val currentSegment = textFieldValue.text.substringAfterLast(",").trimStart()
            val typedPrefixLength = currentSegment.length
            suggestions.forEach { tag ->
                val completedName = if (isTypingExclusion) "-${tag.tagName}" else tag.tagName
                CompactDropdownMenuItem(
                    text = { Text(highlightTypedPart(completedName, typedPrefixLength)) },
                    onClick = {
                        val currentText = textFieldValue.text
                        val tagParts = currentText.split(",").map { it.trim() }

                        val newText =
                            if (tagParts.isNotEmpty() && currentText.isNotEmpty()) {
                                val existingTags =
                                    tagParts.dropLast(1).filter { it.isNotEmpty() }
                                val updatedTags = existingTags + completedName
                                if (updatedTags.isNotEmpty()) {
                                    updatedTags.joinToString(", ") + ", "
                                } else {
                                    completedName + ", "
                                }
                            } else {
                                completedName + ", "
                            }

                        onSearchQueryChange(newText)

                        // Position cursor at the end of the text
                        onTextFieldValueChange(
                            TextFieldValue(
                                text = newText,
                                selection = TextRange(newText.length)
                            )
                        )

                        // Collapse the suggestions menu
                        isSuggestionsExpanded = false
                        suggestions = emptyList()
                    }
                )
            }
        }
    }
}

// The typed start of a suggestion in bold, the rest as is, so the completion stands out.
private fun highlightTypedPart(name: String, typedLength: Int): AnnotatedString = buildAnnotatedString {
    val cut = typedLength.coerceIn(0, name.length)
    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(name.substring(0, cut)) }
    append(name.substring(cut))
}
