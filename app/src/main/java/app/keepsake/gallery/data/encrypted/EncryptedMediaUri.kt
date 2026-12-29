package app.keepsake.gallery.data.encrypted

/**
 * Project: Keepsake
 * File: EncryptedMediaUri
 *
 * How the viewer names an encrypted item where a plain one has its path. Only this app's own
 * readers understand it; it never leaves the app.
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */
object EncryptedMediaUri {
    private const val PREFIX = "keepsake-encrypted://item/"

    fun of(id: String): String = PREFIX + id

    /** The item id in [uri], or null for an ordinary file. */
    fun idOf(uri: String): String? = if (uri.startsWith(PREFIX)) uri.removePrefix(PREFIX) else null
}
