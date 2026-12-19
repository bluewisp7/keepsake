package app.keepsake.gallery.ui.component.whatsNew

/**
 * Project: Keepsake
 * File: WhatsNewDecision
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

/** What the start of the app does about the "What's new" dialog. */
sealed class WhatsNewDecision {
    /** Show the current version's text; the version is stored when the dialog is dismissed. */
    data object Show : WhatsNewDecision()

    /** Store the current version without showing anything. */
    data object StoreSilently : WhatsNewDecision()

    /** This version was already handled. */
    data object None : WhatsNewDecision()
}

/**
 * Decides on the "What's new" dialog. [storedVersion] is the last versionCode handled (null when none
 * was ever stored); [setupDone] says the library was set up before (a scan ran or it holds files).
 *
 * No stored value means either a fresh install or an upgrade from 0.3.0, which stored nothing; the
 * setup tells them apart, so a fresh install never sees news about changes it never knew. A version
 * without user-facing text ([hasTextForCurrent] false) is stored silently. A downgrade shows nothing.
 */
fun decideWhatsNew(
    storedVersion: Int?,
    currentVersion: Int,
    setupDone: Boolean,
    hasTextForCurrent: Boolean
): WhatsNewDecision {
    val isUpgrade = when (storedVersion) {
        null -> setupDone
        else -> storedVersion < currentVersion
    }
    return when {
        storedVersion == null && !setupDone -> WhatsNewDecision.StoreSilently
        !isUpgrade -> WhatsNewDecision.None
        hasTextForCurrent -> WhatsNewDecision.Show
        else -> WhatsNewDecision.StoreSilently
    }
}
