package app.keepsake.gallery.ui.navigation

import androidx.navigation.NavController
import app.keepsake.gallery.data.database.entity.DirectoryEntity
import app.keepsake.gallery.data.database.entity.FileEntity
import app.keepsake.gallery.ui.component.encrypted.EncryptRequest
import app.keepsake.gallery.ui.component.encrypted.encryptRequestHolder

/**
 * Opens the Encrypted folders screen to encrypt this selection. Nothing moves yet: that screen
 * asks for the password if it has to, then for a confirmation.
 */
fun NavController.navigateToEncrypt(files: List<FileEntity>, directories: List<DirectoryEntity> = emptyList()) {
    if (files.isEmpty() && directories.isEmpty()) return
    encryptRequestHolder(context).handOver(EncryptRequest(files.toList(), directories.toList()))
    navigate(Screen.EncryptedFolders.route) { launchSingleTop = true }
}
