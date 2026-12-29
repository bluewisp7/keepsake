package app.keepsake.gallery.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * Project: Keepsake
 * File: KeepsakeIcons
 *
 * The app's own icon set, one icon per meaning. Grid 24x24, drawing kept inside 2..22, one 2 unit
 * stroke with round caps and joins, corner radius 4 on frames and folders. A small round dot (the
 * sun in a photo, the hole in a tag) is the recurring detail. Outline by default; `Filled` twins
 * are for the selected state, and media transport is always solid.
 */
object KeepsakeIcons {

    // ── bottom bar, with filled twins ──

    val Library by keepsakeIcon("Library") {
        line("M7 7h6a4 4 0 0 1 4 4v6a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4v-6a4 4 0 0 1 4-4z")
        line("M8.5 3H17a4 4 0 0 1 4 4v8.5")
        line("M3.2 17.6C6 17.6 7.6 13.6 10.6 13.6C13 13.6 14.4 15.8 16.9 16.2")
        dot(7.1f, 11f, 1.4f)
    }
    val LibraryFilled by keepsakeIcon("LibraryFilled") {
        solid(
            "M7 7h6a4 4 0 0 1 4 4v6a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4v-6a4 4 0 0 1 4-4z" +
                "M6 19C4.6 19 4 17.7 4.9 16.7C6.6 14.8 8.6 11.8 10.8 11.8C12.8 11.8 14 14.6 15.3 16.8C16 18 15.3 19 14.2 19z" +
                "M4.4 10.6a2.2 2.2 0 1 0 4.4 0a2.2 2.2 0 1 0-4.4 0z"
        )
        line("M8.5 3H17a4 4 0 0 1 4 4v8.5")
    }
    val Search by keepsakeIcon("Search") {
        ring(10.5f, 10.5f, 7f)
        line("M15.6 15.6L20.5 20.5")
    }
    val SearchFilled by keepsakeIcon("SearchFilled") {
        solid(
            "M3.5 10.5a7 7 0 1 0 14 0a7 7 0 1 0-14 0z" +
                "M5.2 10.5A5.3 5.3 0 0 1 10.5 5.2A2 2 0 0 1 10.5 9.2A1.3 1.3 0 0 0 9.2 10.5A2 2 0 0 1 5.2 10.5z"
        )
        line("M15.6 15.6L20.5 20.5")
    }
    val Menu by keepsakeIcon("Menu", autoMirror = true) {
        line(TILES)
    }
    val MenuFilled by keepsakeIcon("MenuFilled", autoMirror = true) {
        solid(TILES)
    }
    val Settings by keepsakeIcon("Settings") {
        line(GEAR)
        ring(12f, 12f, 3f)
    }
    val SettingsFilled by keepsakeIcon("SettingsFilled") {
        solid(GEAR + "M8 12a4 4 0 1 0 8 0a4 4 0 1 0-8 0z")
    }

    // ── tags ──

    val Tag by keepsakeIcon("Tag") {
        line("M3.5 6.5a3 3 0 0 1 3-3h4.9a3.4 3.4 0 0 1 2.4 1l6 6a3.4 3.4 0 0 1 0 4.8l-4.5 4.5a3.4 3.4 0 0 1-4.8 0l-6-6a3.4 3.4 0 0 1-1-2.4z")
        dot(8.3f, 8.3f, 1.5f)
    }
    val TagAdd by keepsakeIcon("TagAdd") {
        line(SMALL_TAG)
        dot(6.9f, 10.6f, 1.4f)
        line("M18.5 2.75v5.5M15.75 5.5h5.5")
    }
    val TagRemove by keepsakeIcon("TagRemove") {
        line(SMALL_TAG)
        dot(6.9f, 10.6f, 1.4f)
        line("M15.75 5.5h5.5")
    }
    val Tags by keepsakeIcon("Tags") {
        line("M3 7.5a2.8 2.8 0 0 1 2.8-2.8h3.6a3.2 3.2 0 0 1 2.3 1l4.9 4.9a3.2 3.2 0 0 1 0 4.5l-3.2 3.2a3.2 3.2 0 0 1-4.5 0l-4.9-4.9a3.2 3.2 0 0 1-1-2.3z")
        dot(6.9f, 8.6f, 1.4f)
        line("M14.6 4.7l4.9 4.9a4.6 4.6 0 0 1 0 6.5l-2.4 2.4")
    }
    val TagGroup by keepsakeIcon("TagGroup") {
        line("M9.5 19H7a4 4 0 0 1-4-4V9a4 4 0 0 1 4-4h2.3a3 3 0 0 1 2.1.9l1.2 1.2a3 3 0 0 0 2.1.9H17a4 4 0 0 1 3.4 1.9")
        solid(
            "M13 13.2a1.7 1.7 0 0 1 1.7-1.7h2a2 2 0 0 1 1.4.6l2.6 2.6a2 2 0 0 1 0 2.8l-1.7 1.7a2 2 0 0 1-2.8 0l-2.6-2.6a2 2 0 0 1-.6-1.4z" +
                "M13.9 14.4a2 2 0 1 0 4 0a2 2 0 1 0-4 0z"
        )
    }
    val Merge by keepsakeIcon("Merge", autoMirror = true) {
        line("M4 6h2.5C10.5 6 11 12 15 12h5M4 18h2.5C10.5 18 11 12 15 12")
        line("M16.5 8.5L20 12L16.5 15.5")
    }

    // ── folders and files ──

    val Folder by keepsakeIcon("Folder") {
        line(FOLDER)
    }
    val FolderFilled by keepsakeIcon("FolderFilled") {
        solid(FOLDER)
    }
    val FolderOpen by keepsakeIcon("FolderOpen") {
        line("M3 16.5V9a4 4 0 0 1 4-4h2.3a3 3 0 0 1 2.1.9l.5.5a3 3 0 0 0 2.1.9h.8a3.5 3.5 0 0 1 3.5 3.2")
        line("M3 16.5l1.4-4a3 3 0 0 1 2.8-2h12a2 2 0 0 1 1.9 2.7l-1.4 3.8a3 3 0 0 1-2.8 2H5.2A2.2 2.2 0 0 1 3 16.5z")
    }
    val FolderMove by keepsakeIcon("FolderMove", autoMirror = true) {
        line(FOLDER)
        line("M8.5 13.5h7M12.9 10.9l2.6 2.6l-2.6 2.6")
    }
    val FolderEncrypted by keepsakeIcon("FolderEncrypted") {
        // the lock takes the lower right corner: inside the folder it would be a blot at 14 dp
        line("M9.5 19H7a4 4 0 0 1-4-4V9a4 4 0 0 1 4-4h2.3a3 3 0 0 1 2.1.9l1.2 1.2a3 3 0 0 0 2.1.9H17a4 4 0 0 1 3.4 1.9")
        line("M15 16v-1.25a2.25 2.25 0 0 1 4.5 0V16")
        solid("M14.25 15.75h6a1.75 1.75 0 0 1 1.75 1.75v2.75a1.75 1.75 0 0 1-1.75 1.75h-6a1.75 1.75 0 0 1-1.75-1.75V17.5a1.75 1.75 0 0 1 1.75-1.75z")
    }
    val DotFolder by keepsakeIcon("DotFolder") {
        line(FOLDER)
        dot(12f, 13.5f, 1.75f)
    }
    val Photo by keepsakeIcon("Photo") {
        line("M8 4h8a4 4 0 0 1 4 4v8a4 4 0 0 1-4 4H8a4 4 0 0 1-4-4V8a4 4 0 0 1 4-4z")
        line("M4.4 17.3C8 17.3 9.5 12 13.2 12C16 12 17.3 14.6 19.9 15.2")
        dot(8.8f, 8.8f, 1.5f)
    }
    val Video by keepsakeIcon("Video") {
        line("M7 6h5a4 4 0 0 1 4 4v4a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4v-4a4 4 0 0 1 4-4z")
        line("M16 10.6l3.4-2.2A1 1 0 0 1 21 9.2v5.6a1 1 0 0 1-1.6.8L16 13.4")
    }
    val Audio by keepsakeIcon("Audio") {
        line("M9 17.5V7.4a2 2 0 0 1 1.5-1.9l6.9-1.8A1.7 1.7 0 0 1 19.5 5.3v10.2")
        ring(6.5f, 17.5f, 2.5f)
        ring(17f, 15.5f, 2.5f)
    }

    /** Any other kind of file. */
    val File by keepsakeIcon("File") {
        line("M13.5 3H9a4 4 0 0 0-4 4v10a4 4 0 0 0 4 4h6a4 4 0 0 0 4-4V8.5z")
        line("M13.5 3v3.5a2 2 0 0 0 2 2H19")
        line("M9 13h6M9 17h4")
    }

    // ── playing ──

    val Slideshow by keepsakeIcon("Slideshow") {
        line("M10.5 4h3a4 4 0 0 1 4 4v8a4 4 0 0 1-4 4h-3a4 4 0 0 1-4-4V8a4 4 0 0 1 4-4z")
        line("M3 8v8M21 8v8")
        solid("M11 10.2v3.6L13.7 12z")
    }
    val Play by keepsakeIcon("Play") {
        solid("M8 7.3a1.7 1.7 0 0 1 2.6-1.4l7.3 4.7a1.7 1.7 0 0 1 0 2.8l-7.3 4.7A1.7 1.7 0 0 1 8 16.7z")
    }
    val Pause by keepsakeIcon("Pause") {
        solid("M7.5 6h1.5v12h-1.5zM15 6h1.5v12h-1.5z")
    }
    val Previous by keepsakeIcon("Previous") {
        solid("M18.5 7.3a1.5 1.5 0 0 0-2.4-1.2l-6.3 4.7a1.5 1.5 0 0 0 0 2.4l6.3 4.7a1.5 1.5 0 0 0 2.4-1.2z")
        line("M5 6v12")
    }
    val Next by keepsakeIcon("Next") {
        solid("M5.5 7.3a1.5 1.5 0 0 1 2.4-1.2l6.3 4.7a1.5 1.5 0 0 1 0 2.4l-6.3 4.7a1.5 1.5 0 0 1-2.4-1.2z")
        line("M19 6v12")
    }
    val Rewind by keepsakeIcon("Rewind") {
        solid("M21 8.3a1.2 1.2 0 0 0-1.9-1l-4.8 3.7a1.3 1.3 0 0 0 0 2l4.8 3.7a1.2 1.2 0 0 0 1.9-1zM10.7 8.3a1.2 1.2 0 0 0-1.9-1l-4.8 3.7a1.3 1.3 0 0 0 0 2l4.8 3.7a1.2 1.2 0 0 0 1.9-1z")
    }
    val FastForward by keepsakeIcon("FastForward") {
        solid("M3 8.3a1.2 1.2 0 0 1 1.9-1l4.8 3.7a1.3 1.3 0 0 1 0 2l-4.8 3.7a1.2 1.2 0 0 1-1.9-1zM13.3 8.3a1.2 1.2 0 0 1 1.9-1l4.8 3.7a1.3 1.3 0 0 1 0 2l-4.8 3.7a1.2 1.2 0 0 1-1.9-1z")
    }

    // ── viewing, sorting and searching ──

    val Grid by keepsakeIcon("Grid") {
        line("M6 4h2a2 2 0 0 1 2 2v2a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z")
        line("M16 4h2a2 2 0 0 1 2 2v2a2 2 0 0 1-2 2h-2a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z")
        line("M6 14h2a2 2 0 0 1 2 2v2a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2v-2a2 2 0 0 1 2-2z")
        line("M16 14h2a2 2 0 0 1 2 2v2a2 2 0 0 1-2 2h-2a2 2 0 0 1-2-2v-2a2 2 0 0 1 2-2z")
    }
    val List by keepsakeIcon("List", autoMirror = true) {
        dot(4.5f, 6f, 1.5f)
        dot(4.5f, 12f, 1.5f)
        dot(4.5f, 18f, 1.5f)
        line("M10 6h10.5M10 12h10.5M10 18h10.5")
    }
    val Sort by keepsakeIcon("Sort", autoMirror = true) {
        line("M7 5v14M3.5 15.5L7 19l3.5-3.5")
        line("M13.5 6h7M13.5 12h4.5M13.5 18h2")
    }
    val Shuffle by keepsakeIcon("Shuffle", autoMirror = true) {
        line("M3.5 7h2.2a4.5 4.5 0 0 1 3.6 1.8l4.8 6.4a4.5 4.5 0 0 0 3.6 1.8H20")
        line("M3.5 17h2.2a4.5 4.5 0 0 0 3.6-1.8l.3-.4M13.8 9.2l.3-.4a4.5 4.5 0 0 1 3.6-1.8H20")
        line("M17.5 4.2L20.3 7l-2.8 2.8M17.5 14.2L20.3 17l-2.8 2.8")
    }
    val Filter by keepsakeIcon("Filter") {
        line("M5.5 4.5h13a1.5 1.5 0 0 1 1.2 2.4l-5 6.5a1 1 0 0 0-.2.6v3.6a1.5 1.5 0 0 1-.8 1.3l-2.7 1.4a1 1 0 0 1-1.5-.9V14a1 1 0 0 0-.2-.6l-5-6.5a1.5 1.5 0 0 1 1.2-2.4z")
    }
    val MatchAll by keepsakeIcon("MatchAll") {
        ring(8.5f, 12f, 5.5f)
        ring(15.5f, 12f, 5.5f)
        solid("M12 7.8a5.5 5.5 0 0 1 0 8.4a5.5 5.5 0 0 1 0-8.4z")
    }
    val SavedSearch by keepsakeIcon("SavedSearch") {
        line("M6 8a4 4 0 0 1 4-4h4a4 4 0 0 1 4 4v10.6a1.2 1.2 0 0 1-1.9 1L12 16.6l-4.1 3A1.2 1.2 0 0 1 6 18.6z")
    }
    val NoResults by keepsakeIcon("NoResults") {
        ring(10.5f, 10.5f, 7f)
        line("M15.6 15.6L20.5 20.5M8.5 8.5l4 4M12.5 8.5l-4 4")
    }

    // ── actions ──

    val Add by keepsakeIcon("Add") {
        line("M12 5v14M5 12h14")
    }
    val Remove by keepsakeIcon("Remove") {
        line("M5 12h14")
    }
    val Close by keepsakeIcon("Close") {
        line("M6 6l12 12M18 6L6 18")
    }
    val Check by keepsakeIcon("Check") {
        line("M5 12.7l4.5 4.5L19 7.2")
    }
    val Done by keepsakeIcon("Done") {
        ring(12f, 12f, 9f)
        line("M8.1 12.4l2.7 2.7l5.2-5.6")
    }
    val More by keepsakeIcon("More") {
        dot(12f, 5.5f, 1.75f)
        dot(12f, 12f, 1.75f)
        dot(12f, 18.5f, 1.75f)
    }
    val Back by keepsakeIcon("Back", autoMirror = true) {
        line("M20 12H4.5M10.5 6l-6 6l6 6")
    }
    val ChevronRight by keepsakeIcon("ChevronRight", autoMirror = true) {
        line("M9.5 6.5L15 12l-5.5 5.5")
    }
    val ChevronDown by keepsakeIcon("ChevronDown") {
        line("M6.5 9.5L12 15l5.5-5.5")
    }
    val Share by keepsakeIcon("Share") {
        ring(17.5f, 5.5f, 2.5f)
        ring(6f, 12f, 2.5f)
        ring(17.5f, 18.5f, 2.5f)
        line("M8.2 10.75l7.1-4M8.2 13.25l7.1 4")
    }
    val OpenExternal by keepsakeIcon("OpenExternal", autoMirror = true) {
        line("M10 4.5H8a4 4 0 0 0-4 4V16a4 4 0 0 0 4 4h7.5a4 4 0 0 0 4-4v-2")
        line("M14.5 3.5h6v6M20.5 3.5L12 12")
    }
    val Delete by keepsakeIcon("Delete") {
        line("M4 6.5h16M9 6.5v-1a2 2 0 0 1 2-2h2a2 2 0 0 1 2 2v1")
        line("M6 6.5l.7 10.3a4 4 0 0 0 4 3.7h2.6a4 4 0 0 0 4-3.7L18 6.5")
        line("M10.2 11v5M13.8 11v5")
    }
    val Rename by keepsakeIcon("Rename") {
        line("M4 20l.9-4.2a2 2 0 0 1 .5-1L15.6 4.6a2.7 2.7 0 0 1 3.8 3.8L9.2 18.6a2 2 0 0 1-1 .5z")
        line("M13.3 6.9l3.8 3.8M14.5 20h6")
    }
    val SelectAll by keepsakeIcon("SelectAll") {
        line("M4 8.5V8a4 4 0 0 1 4-4h.5M15.5 4h.5a4 4 0 0 1 4 4v.5M20 15.5v.5a4 4 0 0 1-4 4h-.5M8.5 20H8a4 4 0 0 1-4-4v-.5")
        line("M8.2 12.3l2.7 2.7l5-5.4")
    }
    val Selecting by keepsakeIcon("Selecting", autoMirror = true) {
        line("M3.5 7l2 2l3.5-4M3.5 17l2 2l3.5-4")
        line("M13.5 7h7M13.5 17h7")
    }
    val KeepBoth by keepsakeIcon("KeepBoth") {
        line("M12 8.5h4.5a4 4 0 0 1 4 4V16.5a4 4 0 0 1-4 4H12a4 4 0 0 1-4-4V12.5a4 4 0 0 1 4-4z")
        line("M3.5 13.5V7.5a4 4 0 0 1 4-4h6")
    }
    val Replace by keepsakeIcon("Replace") {
        line("M4 8h15.5M16 4.5L19.5 8L16 11.5")
        line("M20 16H4.5M8 12.5L4.5 16L8 19.5")
    }

    // ── library upkeep ──

    val Sync by keepsakeIcon("Sync") {
        line("M4 11.5A8 8 0 0 1 18.6 7.4M19.5 3.5V8H15")
        line("M20 12.5A8 8 0 0 1 5.4 16.6M4.5 20.5V16H9")
    }
    val Rebuild by keepsakeIcon("Rebuild") {
        line("M4 20L12 12")
        line("M10.3 6.8l2.5-2.5a2 2 0 0 1 2.8 0l5.6 5.6a2 2 0 0 1 0 2.8l-2.5 2.5a2 2 0 0 1-2.8 0l-5.6-5.6a2 2 0 0 1 0-2.8z")
    }
    val Backup by keepsakeIcon("Backup") {
        line(BOX)
        line("M12 11v5.5M9.4 14.1L12 16.7l2.6-2.6")
    }
    val Restore by keepsakeIcon("Restore") {
        line(BOX)
        line("M12 16.9v-5.5M9.4 13.9L12 11.3l2.6 2.6")
    }

    // ── privacy and settings ──

    val Hidden by keepsakeIcon("Hidden") {
        line("M3 7.5C5.5 11.3 8.5 13 12 13S18.5 11.3 21 7.5")
        line("M12 13v3.5M6.8 11.6l-1.9 2.9M17.2 11.6l1.9 2.9")
    }
    val Visible by keepsakeIcon("Visible") {
        line("M3 12C5.5 7.9 8.5 6 12 6S18.5 7.9 21 12C18.5 16.1 15.5 18 12 18S5.5 16.1 3 12z")
        dot(12f, 12f, 2.75f)
    }
    val Lock by keepsakeIcon("Lock") {
        line("M9 10.5h6a4 4 0 0 1 4 4v2a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4v-2a4 4 0 0 1 4-4z")
        line("M8 10.5v-3a4 4 0 0 1 8 0v3")
        dot(12f, 15.5f, 1.5f)
    }
    val Decrypt by keepsakeIcon("Decrypt") {
        line("M9 10.5h6a4 4 0 0 1 4 4v2a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4v-2a4 4 0 0 1 4-4z")
        line("M8 10.5v-3a4 4 0 0 1 7.6-1.75")
        dot(12f, 15.5f, 1.5f)
    }
    val Pin by keepsakeIcon("Pin") {
        dot(6f, 4.5f, 1.5f)
        dot(12f, 4.5f, 1.5f)
        dot(18f, 4.5f, 1.5f)
        dot(6f, 9.5f, 1.5f)
        dot(12f, 9.5f, 1.5f)
        dot(18f, 9.5f, 1.5f)
        dot(6f, 14.5f, 1.5f)
        dot(12f, 14.5f, 1.5f)
        dot(18f, 14.5f, 1.5f)
        dot(12f, 19.5f, 1.5f)
    }
    val Key by keepsakeIcon("Key") {
        ring(8f, 16f, 4.5f)
        line("M11.2 12.8L20 4M15.5 8.5l3 3")
    }
    val RecoveryKey by keepsakeIcon("RecoveryKey") {
        ring(12f, 12f, 9f)
        ring(12f, 12f, 3.5f)
        line("M5.6 5.6L9.5 9.5M14.5 9.5L18.4 5.6M14.5 14.5L18.4 18.4M9.5 14.5L5.6 18.4")
    }
    val Fingerprint by keepsakeIcon("Fingerprint") {
        line("M4.7 16.2C4.2 14.9 4 13.5 4 12a8 8 0 0 1 16 0c0 1.7-.2 3.3-.6 4.8")
        line("M8 19.2c-.1-.5 0-4.7 0-7.2a4 4 0 0 1 8 0c0 3-.4 5.7-1.3 8.3")
        line("M12 12c0 3.3-.2 6-.7 8.8")
    }
    val LockTimeout by keepsakeIcon("LockTimeout") {
        ring(12f, 13.5f, 7.5f)
        line("M12 9.5v4l2.5 1.5M9.5 3h5")
    }
    val Theme by keepsakeIcon("Theme") {
        ring(12f, 12f, 9f)
        solid("M12 6a6 6 0 0 1 0 12z")
    }
    val Offline by keepsakeIcon("Offline") {
        line("M3 9.5a13 13 0 0 1 18 0M6.8 13.6a7.6 7.6 0 0 1 6.2-2")
        line("M16 14.5l4.5 4.5M20.5 14.5L16 19")
        dot(11.5f, 18f, 1.75f)
    }

    // ── help and hints ──

    val Help by keepsakeIcon("Help") {
        ring(12f, 12f, 9f)
        line("M9.5 9.7a2.5 2.5 0 1 1 3.9 2.1c-.9.6-1.4 1-1.4 1.9")
        dot(12f, 16.7f, 1.2f)
    }
    val Tip by keepsakeIcon("Tip") {
        line("M9.2 17.2c0-1.5-.8-2.5-1.7-3.5a6.2 6.2 0 1 1 9 0c-.9 1-1.7 2-1.7 3.5z")
        line("M10 21h4")
    }
    val Recent by keepsakeIcon("Recent") {
        line("M4.3 8.5A8.5 8.5 0 1 1 3.6 13.5M3.8 4v4.7h4.7")
        line("M12 8v4.2l2.8 1.7")
    }
    val WhatsNew by keepsakeIcon("WhatsNew") {
        line("M11 4c.9 4.9 3.1 7.1 8 8c-4.9.9-7.1 3.1-8 8c-.9-4.9-3.1-7.1-8-8c4.9-.9 7.1-3.1 8-8z")
        dot(19.5f, 5f, 1.5f)
    }
    val Touch by keepsakeIcon("Touch") {
        line("M9 13.5V5.5a2 2 0 0 1 4 0V11l4 .8a3 3 0 0 1 2.4 3.5l-.6 3.2a3 3 0 0 1-3 2.5h-3.6a4 4 0 0 1-3.2-1.6l-3.8-5a1.7 1.7 0 0 1 2.5-2.3z")
    }
    val Zoom by keepsakeIcon("Zoom") {
        line("M14 10l6-6M14.5 4H20v5.5M10 14l-6 6M4 14.5V20h5.5")
    }
    val SwipeDown by keepsakeIcon("SwipeDown") {
        ring(12f, 6f, 3f)
        line("M12 13v7.5M8 16.5l4 4l4-4")
    }
}

/** A soft eight-toothed gear, r = 7.95 + 1.05 tanh(1.7 (cos 8t + 0.05)) / tanh 1.7, as cubic curves. */
private const val GEAR =
    "M21.01 12C21.01 12.39 21.01 12.8 20.7 13.15C20.38 13.49 19.39 13.65 18.98 13.87C18.57 14.09 18.5 14.37 18.39 1" +
        "4.65C18.27 14.92 18.12 15.17 18.26 15.61C18.39 16.06 18.98 16.87 18.96 17.34C18.94 17.81 18.65 18.09 18.37 18." +
        "37C18.09 18.65 17.81 18.94 17.34 18.96C16.87 18.98 16.06 18.39 15.61 18.26C15.17 18.12 14.92 18.27 14.65 18.39" +
        "C14.37 18.5 14.09 18.57 13.87 18.98C13.65 19.39 13.49 20.38 13.15 20.7C12.8 21.01 12.39 21.01 12 21.01C11.61 2" +
        "1.01 11.2 21.01 10.85 20.7C10.51 20.38 10.35 19.39 10.13 18.98C9.91 18.57 9.63 18.5 9.35 18.39C9.08 18.27 8.83" +
        " 18.12 8.39 18.26C7.94 18.39 7.13 18.98 6.66 18.96C6.19 18.94 5.91 18.65 5.63 18.37C5.35 18.09 5.06 17.81 5.04" +
        " 17.34C5.02 16.87 5.61 16.06 5.74 15.61C5.88 15.17 5.73 14.92 5.61 14.65C5.5 14.37 5.43 14.09 5.02 13.87C4.61 " +
        "13.65 3.62 13.49 3.3 13.15C2.99 12.8 2.99 12.39 2.99 12C2.99 11.61 2.99 11.2 3.3 10.85C3.62 10.51 4.61 10.35 5" +
        ".02 10.13C5.43 9.91 5.5 9.63 5.61 9.35C5.73 9.08 5.88 8.83 5.74 8.39C5.61 7.94 5.02 7.13 5.04 6.66C5.06 6.19 5" +
        ".35 5.91 5.63 5.63C5.91 5.35 6.19 5.06 6.66 5.04C7.13 5.02 7.94 5.61 8.39 5.74C8.83 5.88 9.08 5.73 9.35 5.61C9" +
        ".63 5.5 9.91 5.43 10.13 5.02C10.35 4.61 10.51 3.62 10.85 3.3C11.2 2.99 11.61 2.99 12 2.99C12.39 2.99 12.8 2.99" +
        " 13.15 3.3C13.49 3.62 13.65 4.61 13.87 5.02C14.09 5.43 14.37 5.5 14.65 5.61C14.92 5.73 15.17 5.88 15.61 5.74C1" +
        "6.06 5.61 16.87 5.02 17.34 5.04C17.81 5.06 18.09 5.35 18.37 5.63C18.65 5.91 18.94 6.19 18.96 6.66C18.98 7.13 1" +
        "8.39 7.94 18.26 8.39C18.12 8.83 18.27 9.08 18.39 9.35C18.5 9.63 18.57 9.91 18.98 10.13C19.39 10.35 20.38 10.51" +
        " 20.7 10.85C21.01 11.2 21.01 11.61 21.01 12z"

private const val FOLDER =
    "M3 9a4 4 0 0 1 4-4h2.3a3 3 0 0 1 2.1.9l1.2 1.2a3 3 0 0 0 2.1.9H17a4 4 0 0 1 4 4v3a4 4 0 0 1-4 4H7a4 4 0 0 1-4-" +
    "4z"

/** The tag at a size that leaves the top right corner free for a mark. */
private const val SMALL_TAG =
    "M3 9.5a2.8 2.8 0 0 1 2.8-2.8h3.6a3.2 3.2 0 0 1 2.3 1l4.9 4.9a3.2 3.2 0 0 1 0 4.5l-3.2 3.2a3.2 3.2 0 0 1-4.5 0l" +
    "-4.9-4.9a3.2 3.2 0 0 1-1-2.3z"

/** A lidded storage box, the body open towards the lid. */
private const val BOX =
    "M5 4h14a1.5 1.5 0 0 1 1.5 1.5v1a1.5 1.5 0 0 1-1.5 1.5H5a1.5 1.5 0 0 1-1.5-1.5v-1a1.5 1.5 0 0 1 1.5-1.5zM5 8v8a" +
    "4 4 0 0 0 4 4h6a4 4 0 0 0 4-4V8"

/** The Menu screen in small: a wide card over two half cards. */
private const val TILES =
    "M6 4h12a2 2 0 0 1 2 2v2a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zM6 14h2a2 2 0 0 1 2 2v2a2 2 0 0 1-2 2H6a" +
    "2 2 0 0 1-2-2v-2a2 2 0 0 1 2-2zM16 14h2a2 2 0 0 1 2 2v2a2 2 0 0 1-2 2h-2a2 2 0 0 1-2-2v-2a2 2 0 0 1 2-2z"
