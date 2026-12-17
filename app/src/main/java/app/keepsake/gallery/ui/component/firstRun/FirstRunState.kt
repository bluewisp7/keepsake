package app.keepsake.gallery.ui.component.firstRun

import app.keepsake.gallery.data.repository.ScanFolderStatus

/** What the first-run gate knows about the app's setup. Pure, so the rules can be tested. */
data class FirstRunState(
    /** False until the first check finished, so the gate shows nothing instead of flashing the wrong screen. */
    val checked: Boolean = false,
    val folder: ScanFolderStatus = ScanFolderStatus.NotSet,
    val allFilesGranted: Boolean = true,
    val libraryHasFiles: Boolean = true,
    val firstScanDone: Boolean = true,
) {
    /**
     * The setup screen replaces the app when nothing can work yet: no folder, no all-files permission, or an
     * empty library that was never scanned. A folder that is out (SD card) only blocks an empty library;
     * with files already in the library the rest of the app, tags and thumbnails included, stays usable.
     */
    val needsSetup: Boolean
        get() = checked && (
            folder == ScanFolderStatus.NotSet ||
                !allFilesGranted ||
                (!libraryHasFiles && (!firstScanDone || folder == ScanFolderStatus.Unavailable))
            )

    val folderUnavailable: Boolean get() = folder == ScanFolderStatus.Unavailable
    val canStartScan: Boolean get() = allFilesGranted && folder is ScanFolderStatus.Available
}
