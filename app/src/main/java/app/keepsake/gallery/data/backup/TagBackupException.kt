package app.keepsake.gallery.data.backup

/**
 * Project: Keepsake
 * File: TagBackupException
 *
 * Why a tag backup couldn't be read or written. Every one of these is raised before restore
 * touches the database. Messages are fixed and carry no file name, PIN or content, so they
 * are safe to log; the UI maps each type to its own string.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
sealed class TagBackupException(message: String) : Exception(message) {
    /** The PIN doesn't open the file, or the file was changed after it was written. */
    class WrongPin : TagBackupException("PIN does not open this backup")

    /** The file is protected and no PIN was given. */
    class PinRequired : TagBackupException("backup needs a PIN")

    /** Not a Keepsake tag backup, truncated, or its content doesn't hold together. */
    class NotABackup(detail: String = "not a valid tag backup") : TagBackupException(detail)

    /** Written by a newer Keepsake than this one. */
    class UnsupportedVersion : TagBackupException("backup format is newer than this app")

    /** No backup folder chosen, or it can't be reached any more. */
    class NoFolder : TagBackupException("backup folder not set or not reachable")

    /** Writing failed, or what was read back didn't match what was written. */
    class WriteFailed(detail: String) : TagBackupException(detail)
}
