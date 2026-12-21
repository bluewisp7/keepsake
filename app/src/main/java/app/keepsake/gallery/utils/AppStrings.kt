package app.keepsake.gallery.utils

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Project: Keepsake
 *
 * String resources for view models that are not AndroidViewModels, so their user-facing messages
 * (snackbars, toasts) come from strings.xml like the rest of the UI.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
@Singleton
class AppStrings @Inject constructor(@ApplicationContext private val context: Context) {
    fun get(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)

    fun getQuantity(@PluralsRes id: Int, quantity: Int, vararg args: Any): String =
        context.resources.getQuantityString(id, quantity, *args)
}
