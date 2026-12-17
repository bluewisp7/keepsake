package app.keepsake.gallery.data.repository

/**
 * Project: Keepsake
 *
 * What a rebuild or sync is doing right now, reported by [FileRepository.scanStep] so the scan
 * screens can explain it in one line. Only a label: nothing in the scan depends on it.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
enum class ScanStep {
    // rebuild (and the first scan)
    PREPARING,
    COUNTING,
    READING,
    PHOTO_THUMBNAILS,
    VIDEO_THUMBNAILS,
    SAVING,

    // sync ("Scan for changes")
    LOOKING_FOR_CHANGES,
    COMPARING,
    SAVING_CHANGES
}
