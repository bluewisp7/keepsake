package app.keepsake.gallery.ui.component.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.EmptyState
import app.keepsake.gallery.ui.component.common.GroupedChevron
import app.keepsake.gallery.ui.component.common.GroupedDivider
import app.keepsake.gallery.ui.component.common.GroupedRow
import app.keepsake.gallery.ui.component.common.GroupedSection
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: HelpScreen
 *
 * Help home: a search field over every topic's text, then the topics grouped by category in
 * the grouped-list style of Settings. While a query is typed the groups give way to one ranked
 * list of matches.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun HelpScreen(
    onBack: () -> Unit,
    onTopicClick: (String) -> Unit,
    topics: List<HelpTopic> = HelpTopics.all,
) {
    val resources = LocalContext.current.resources
    val focusManager = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(query, topics) { HelpSearch.filter(topics, query, resources::getString) }
    val isSearching = query.isNotBlank()

    Scaffold(
        topBar = { AppBarWithOptionalBackButton(title = stringResource(R.string.help_title), onBackClick = onBack) }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 12.dp,
                bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item(key = "intro") {
                Text(
                    text = stringResource(R.string.help_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            item(key = "search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.help_search_hint)) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = if (isSearching) {
                        {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.help_search_clear))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = CircleShape,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedBorderColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                )
            }
            when {
                isSearching && matches.isEmpty() -> item(key = "empty") {
                    EmptyState(
                        icon = Icons.Outlined.SearchOff,
                        title = stringResource(R.string.help_search_empty_title),
                        body = stringResource(R.string.help_search_empty_body),
                        modifier = Modifier.padding(top = 32.dp),
                    )
                }
                isSearching -> item(key = "results") {
                    TopicGroup(
                        header = pluralStringResource(R.plurals.help_search_results, matches.size, matches.size),
                        topics = matches,
                        onTopicClick = onTopicClick,
                    )
                }
                else -> items(
                    HelpCategory.entries.filter { category -> topics.any { it.category == category } },
                    key = { it.name },
                ) { category ->
                    TopicGroup(
                        header = stringResource(category.titleRes),
                        topics = topics.filter { it.category == category },
                        onTopicClick = onTopicClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun TopicGroup(header: String, topics: List<HelpTopic>, onTopicClick: (String) -> Unit) {
    GroupedSection(header = header) {
        topics.forEachIndexed { index, topic ->
            if (index > 0) GroupedDivider()
            GroupedRow(
                title = stringResource(topic.titleRes),
                supportingText = stringResource(topic.summaryRes),
                icon = topic.icon,
                onClick = { onTopicClick(topic.id) },
                trailing = { GroupedChevron() },
            )
        }
    }
}
