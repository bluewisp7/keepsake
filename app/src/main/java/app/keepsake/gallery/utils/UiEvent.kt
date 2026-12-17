package app.keepsake.gallery.utils

/**
 * Project: Keepsake
 * File: UiEvent
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

sealed class UiEvent {
    data class ShowToast(val message: String) : UiEvent()
}
