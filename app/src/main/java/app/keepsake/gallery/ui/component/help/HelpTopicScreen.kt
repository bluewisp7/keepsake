package app.keepsake.gallery.ui.component.help

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.keepsake.gallery.BuildConfig
import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.common.AppBarWithOptionalBackButton
import app.keepsake.gallery.ui.component.common.EmptyState
import app.keepsake.gallery.ui.component.whatsNew.ReleaseNotesView
import app.keepsake.gallery.utils.AppConstants

/**
 * Project: Keepsake
 * File: HelpTopicScreen
 *
 * One Help page: a header with the topic's badge, title and summary, then its blocks in order.
 * Block looks follow the first-run screen, the reference for explanatory screens: tonal tip
 * cards, numbered step badges.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Composable
fun HelpTopicScreen(topicId: String, onBack: () -> Unit) {
    val topic = HelpTopics.byId(topicId)
    Scaffold(
        topBar = {
            AppBarWithOptionalBackButton(
                // the page header shows the full title; long ones would be cut off in the bar
                title = stringResource(topic?.category?.titleRes ?: R.string.help_title),
                onBackClick = onBack,
            )
        }
    ) { innerPadding ->
        if (topic == null) {
            // a stale route (a topic removed in an update) after process death
            EmptyState(
                icon = Icons.AutoMirrored.Outlined.HelpOutline,
                title = stringResource(R.string.help_topic_missing),
                body = null,
                actionLabel = stringResource(R.string.back),
                onAction = onBack,
                modifier = Modifier.padding(innerPadding),
            )
            return@Scaffold
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 20.dp,
                    bottom = AppConstants.BOTTOM_NAV_CONTENT_PADDING,
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "header") { TopicHeader(topic) }
                itemsIndexed(topic.blocks) { _, block -> HelpBlockView(block) }
            }
        }
    }
}

@Composable
private fun TopicHeader(topic: HelpTopic) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                topic.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(32.dp),
            )
        }
        Text(
            text = stringResource(topic.titleRes),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(top = 12.dp)
                .semantics { heading() },
        )
        Text(
            text = stringResource(topic.summaryRes),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Draws one block; a new block type gets its branch here. */
@Composable
private fun HelpBlockView(block: HelpBlock) {
    when (block) {
        is HelpBlock.Heading -> Text(
            text = stringResource(block.textRes),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .padding(top = 10.dp)
                .semantics { heading() },
        )
        is HelpBlock.Paragraph -> Text(
            text = stringResource(block.textRes),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        is HelpBlock.Tip -> TipCard(block)
        is HelpBlock.Illustration -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HelpIllustrationView(block.kind)
            Text(
                text = stringResource(block.captionRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp),
            )
        }
        is HelpBlock.Steps -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            block.stepRes.forEachIndexed { index, stepRes -> StepRow(index + 1, stringResource(stepRes)) }
        }
        is HelpBlock.Release -> ReleaseCard(block)
    }
}

/** A version of the changelog: number and date on top, its changes grouped below. */
@Composable
private fun ReleaseCard(release: HelpBlock.Release) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
                    Text(text = release.versionName, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = stringResource(release.dateRes),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (release.versionName == BuildConfig.VERSION_NAME) {
                    Text(
                        text = stringResource(R.string.release_installed),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            ReleaseNotesView(stringResource(release.notesRes))
        }
    }
}

@Composable
private fun TipCard(tip: HelpBlock.Tip) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(
                Icons.Outlined.Lightbulb,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (tip.titleRes != null) {
                    Text(
                        text = stringResource(tip.titleRes),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
                Text(
                    text = stringResource(tip.textRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@Composable
private fun StepRow(number: Int, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(28.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        ) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier
                .weight(1f)
                .padding(top = 3.dp),
        )
    }
}
