package app.keepsake.gallery.ui.component.help

import app.keepsake.gallery.R
import app.keepsake.gallery.ui.component.help.HelpBlock.Heading
import app.keepsake.gallery.ui.component.help.HelpBlock.Illustration
import app.keepsake.gallery.ui.component.help.HelpBlock.Paragraph
import app.keepsake.gallery.ui.component.help.HelpBlock.Release
import app.keepsake.gallery.ui.component.help.HelpBlock.Steps
import app.keepsake.gallery.ui.component.help.HelpBlock.Tip
import app.keepsake.gallery.ui.icons.KeepsakeIcons

/**
 * Project: Keepsake
 * File: HelpTopics
 *
 * Every Help page. To add one: write its strings in strings_help.xml, add a [HelpTopic] below in
 * the category it belongs to (the list order is the order on the Help home) and, if it needs a
 * new picture, a [HelpIllustration] entry with its composable. When a feature changes, update
 * its topic: the text must stay true to the app.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object HelpTopics {

    val all: List<HelpTopic> = listOf(
        // ── tags ──
        HelpTopic(
            id = "hidden-tags",
            titleRes = R.string.help_hidden_title,
            summaryRes = R.string.help_hidden_summary,
            icon = KeepsakeIcons.Hidden,
            category = HelpCategory.TAGS,
            blocks = listOf(
                Paragraph(R.string.help_hidden_intro),
                Illustration(HelpIllustration.HIDDEN_TAG, R.string.help_hidden_caption),
                Heading(R.string.help_hidden_names_heading),
                Paragraph(R.string.help_hidden_names),
                Heading(R.string.help_hidden_steps_heading),
                Steps(listOf(R.string.help_hidden_step_1, R.string.help_hidden_step_2, R.string.help_hidden_step_3)),
                Heading(R.string.help_hidden_find_heading),
                Paragraph(R.string.help_hidden_find),
                Paragraph(R.string.help_hidden_tagged),
                Tip(R.string.help_hidden_tip, titleRes = R.string.help_hidden_tip_title),
            ),
        ),
        HelpTopic(
            id = "tag-groups",
            titleRes = R.string.help_groups_title,
            summaryRes = R.string.help_groups_summary,
            icon = KeepsakeIcons.TagGroup,
            category = HelpCategory.TAGS,
            blocks = listOf(
                Paragraph(R.string.help_groups_intro),
                Illustration(HelpIllustration.TAG_GROUP, R.string.help_groups_caption),
                Heading(R.string.help_groups_steps_heading),
                Steps(listOf(R.string.help_groups_step_1, R.string.help_groups_step_2, R.string.help_groups_step_3)),
                Paragraph(R.string.help_groups_members),
                Paragraph(R.string.help_groups_merge),
                Tip(R.string.help_groups_nest_tip),
            ),
        ),
        HelpTopic(
            id = "tag-search",
            titleRes = R.string.help_search_title,
            summaryRes = R.string.help_search_summary,
            icon = KeepsakeIcons.Search,
            category = HelpCategory.TAGS,
            blocks = listOf(
                Paragraph(R.string.help_search_intro),
                Illustration(HelpIllustration.TAG_SEARCH, R.string.help_search_caption),
                Heading(R.string.help_search_mode_heading),
                Paragraph(R.string.help_search_mode),
                Heading(R.string.help_search_exclude_heading),
                Paragraph(R.string.help_search_exclude),
                Paragraph(R.string.help_search_groups),
                Tip(R.string.help_search_hidden_tip),
            ),
        ),

        // ── viewing and selecting ──
        HelpTopic(
            id = "gestures",
            titleRes = R.string.help_gestures_title,
            summaryRes = R.string.help_gestures_summary,
            icon = KeepsakeIcons.Touch,
            category = HelpCategory.VIEWING,
            blocks = listOf(
                Heading(R.string.help_gestures_viewer_heading),
                Paragraph(R.string.help_gestures_viewer),
                Illustration(HelpIllustration.VIEWER_GESTURES, R.string.help_gestures_viewer_caption),
                Steps(
                    listOf(
                        R.string.help_gestures_viewer_1,
                        R.string.help_gestures_viewer_2,
                        R.string.help_gestures_viewer_3,
                        R.string.help_gestures_viewer_4,
                    )
                ),
                Heading(R.string.help_gestures_slideshow_heading),
                Paragraph(R.string.help_gestures_slideshow),
                Illustration(HelpIllustration.SLIDESHOW_GESTURES, R.string.help_gestures_slideshow_caption),
                Steps(listOf(R.string.help_gestures_slideshow_1, R.string.help_gestures_slideshow_2, R.string.help_gestures_slideshow_3)),
                Tip(R.string.help_gestures_slideshow_tip),
            ),
        ),
        HelpTopic(
            id = "selecting",
            titleRes = R.string.help_select_title,
            summaryRes = R.string.help_select_summary,
            icon = KeepsakeIcons.Selecting,
            category = HelpCategory.VIEWING,
            blocks = listOf(
                Paragraph(R.string.help_select_intro),
                Illustration(HelpIllustration.RANGE_SELECTION, R.string.help_select_caption),
                Paragraph(R.string.help_select_list),
                Heading(R.string.help_select_toolbar_heading),
                Paragraph(R.string.help_select_toolbar),
                Paragraph(R.string.help_select_remove_tag),
                Tip(R.string.help_select_tip),
            ),
        ),

        // ── library and files ──
        HelpTopic(
            id = "content-fingerprint",
            titleRes = R.string.help_hash_title,
            summaryRes = R.string.help_hash_summary,
            icon = KeepsakeIcons.Fingerprint,
            category = HelpCategory.LIBRARY,
            blocks = listOf(
                Paragraph(R.string.help_hash_intro),
                Heading(R.string.help_hash_how_heading),
                Paragraph(R.string.help_hash_how),
                Illustration(HelpIllustration.CONTENT_FINGERPRINT, R.string.help_hash_caption_fingerprint),
                Heading(R.string.help_hash_move_heading),
                Paragraph(R.string.help_hash_move),
                Illustration(HelpIllustration.FILE_MOVE, R.string.help_hash_caption_move),
                Heading(R.string.help_hash_copies_heading),
                Paragraph(R.string.help_hash_copies),
                Illustration(HelpIllustration.IDENTICAL_COPIES, R.string.help_hash_caption_copies),
                Paragraph(R.string.help_hash_edit),
                Tip(R.string.help_hash_limit, titleRes = R.string.help_hash_limit_title),
                Heading(R.string.help_hash_scan_heading),
                Paragraph(R.string.help_hash_scan),
                Tip(R.string.help_hash_rebuild_tip),
            ),
        ),
        HelpTopic(
            id = "moving-files",
            titleRes = R.string.help_move_title,
            summaryRes = R.string.help_move_summary,
            icon = KeepsakeIcons.FolderMove,
            category = HelpCategory.LIBRARY,
            blocks = listOf(
                Paragraph(R.string.help_move_intro),
                Illustration(HelpIllustration.MOVE_CONFLICT, R.string.help_move_caption),
                Heading(R.string.help_move_clash_heading),
                Paragraph(R.string.help_move_clash),
                Steps(listOf(R.string.help_move_option_1, R.string.help_move_option_2, R.string.help_move_option_3)),
                Paragraph(R.string.help_move_folders),
                Tip(R.string.help_move_tip),
            ),
        ),
        HelpTopic(
            id = "hidden-folders",
            titleRes = R.string.help_dot_title,
            summaryRes = R.string.help_dot_summary,
            icon = KeepsakeIcons.DotFolder,
            category = HelpCategory.LIBRARY,
            blocks = listOf(
                Paragraph(R.string.help_dot_intro),
                Illustration(HelpIllustration.DOT_FOLDER, R.string.help_dot_caption),
                Paragraph(R.string.help_dot_body),
                Tip(R.string.help_dot_tip),
            ),
        ),

        // ── privacy and backups ──
        HelpTopic(
            id = "tag-backups",
            titleRes = R.string.help_backup_title,
            summaryRes = R.string.help_backup_summary,
            icon = KeepsakeIcons.Backup,
            category = HelpCategory.PRIVACY,
            blocks = listOf(
                Paragraph(R.string.help_backup_intro),
                Illustration(HelpIllustration.TAG_BACKUP, R.string.help_backup_caption),
                Heading(R.string.help_backup_holds_heading),
                Paragraph(R.string.help_backup_holds),
                Heading(R.string.help_backup_steps_heading),
                Steps(listOf(R.string.help_backup_step_1, R.string.help_backup_step_2, R.string.help_backup_step_3)),
                Heading(R.string.help_backup_pin_heading),
                Paragraph(R.string.help_backup_pin),
                Paragraph(R.string.help_backup_remember),
                Tip(R.string.help_backup_pin_tip, titleRes = R.string.help_backup_pin_tip_title),
            ),
        ),
        HelpTopic(
            id = "encrypted-folders",
            titleRes = R.string.help_encrypted_title,
            summaryRes = R.string.help_encrypted_summary,
            icon = KeepsakeIcons.FolderEncrypted,
            category = HelpCategory.PRIVACY,
            blocks = listOf(
                Paragraph(R.string.help_encrypted_intro),
                Heading(R.string.help_encrypted_steps_heading),
                Steps(listOf(R.string.help_encrypted_step_1, R.string.help_encrypted_step_2, R.string.help_encrypted_step_3)),
                Heading(R.string.help_encrypted_viewing_heading),
                Paragraph(R.string.help_encrypted_viewing),
                Heading(R.string.help_encrypted_back_heading),
                Paragraph(R.string.help_encrypted_back),
                Heading(R.string.help_encrypted_backup_heading),
                Paragraph(R.string.help_encrypted_backup),
                Tip(R.string.help_encrypted_tip, titleRes = R.string.help_encrypted_tip_title),
                Paragraph(R.string.help_encrypted_traces),
            ),
        ),
        HelpTopic(
            id = "privacy-lock",
            titleRes = R.string.help_privacy_title,
            summaryRes = R.string.help_privacy_summary,
            icon = KeepsakeIcons.Lock,
            category = HelpCategory.PRIVACY,
            blocks = listOf(
                Paragraph(R.string.help_privacy_intro),
                Illustration(HelpIllustration.APP_LOCK, R.string.help_privacy_caption),
                Heading(R.string.help_privacy_timeout_heading),
                Paragraph(R.string.help_privacy_timeout),
                Heading(R.string.help_privacy_screen_heading),
                Paragraph(R.string.help_privacy_screen),
                Paragraph(R.string.help_privacy_network),
                Tip(R.string.help_privacy_tip, titleRes = R.string.help_privacy_tip_title),
            ),
        ),
        // ── about ──
        // the changelog: newest version first, one card per version with its what's new text
        // (the same whats_new_<versionCode> string the update dialog shows). A version bump with
        // user-facing news adds its Release at the top.
        HelpTopic(
            id = "changelog",
            titleRes = R.string.help_changelog_title,
            summaryRes = R.string.help_changelog_summary,
            icon = KeepsakeIcons.WhatsNew,
            category = HelpCategory.ABOUT,
            blocks = listOf(
                Release("0.5.0", R.string.help_changelog_500, R.string.whats_new_500),
                Release("0.4.1", R.string.help_changelog_401, R.string.whats_new_401),
                Release("0.4.0", R.string.help_changelog_400, R.string.whats_new_400),
                Release("0.3.0", R.string.help_changelog_300, R.string.whats_new_300),
            ),
        ),
    )

    fun byId(id: String): HelpTopic? = all.firstOrNull { it.id == id }
}
