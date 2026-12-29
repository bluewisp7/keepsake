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
    val route = currentDestination?.route.orEmpty()
    val tab = when {
        route == Screen.FileList.route -> Screen.FileList.route
        route.startsWith(Screen.Tags.baseRoute) -> Screen.Tags.baseRoute
        // the Menu's own screens
        else -> null
    }
    encryptRequestHolder(context).handOver(EncryptRequest(files.toList(), directories.toList(), tab))
    // the screen belongs to the Menu's tab; on top of another one it would stay there and come back
    // each time that tab is opened
    if (tab != null) switchToTab(Screen.Menu.route, restore = false)
    navigate(Screen.EncryptedFolders.route) { launchSingleTop = true }
}

/** Leaves the Encrypted folders screen for where [request] came from, when nothing was encrypted. */
fun NavController.returnFromEncrypt(request: EncryptRequest) {
    popBackStack(Screen.EncryptedFolders.route, inclusive = true)
    request.originTab?.let { switchToTab(it, restore = true) }
}

// like a tap in the bottom bar
private fun NavController.switchToTab(route: String, restore: Boolean) = navigate(route) {
    launchSingleTop = true
    restoreState = restore
    popUpTo(graph.startDestinationId) { saveState = true }
}
