package app.keepsake.gallery.utils

import app.keepsake.gallery.R
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/**
 * Project: Keepsake
 * File: FileOpenUtils
 *
 *
 * License:
 * This code is licensed under MIT License. You may not use this file except
 * in compliance with the License.
 */

data class AppInfo(val packageName: String, val label: String)

object FileOpenUtils {

    private const val PREFS_NAME = "FileOpenPrefs"
    private const val KEY_LAST_OPENED_APP_IMAGE = "lastOpenedAppImage"
    private const val KEY_LAST_OPENED_APP_VIDEO = "lastOpenedAppVideo"
    private const val KEY_LAST_OPENED_APP_AUDIO = "lastOpenedAppAudio"

    /** Which preferred-app slot a MIME type falls into. Anything not image/audio is treated as video. */
    private fun prefsKeyForMimeType(mimeType: String): String = when {
        mimeType.startsWith("image") -> KEY_LAST_OPENED_APP_IMAGE
        mimeType.startsWith("audio") -> KEY_LAST_OPENED_APP_AUDIO
        else -> KEY_LAST_OPENED_APP_VIDEO
    }

    // Open file with a specific app
    fun openFileWithApp(context: Context, fileUri: String, packageName: String, mimeType: String) {
        try {
            val file = File(fileUri)
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file)

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                setPackage(packageName)
            }

            context.startActivity(intent)

            // Save the chosen app to shared preferences based on MIME type
            saveLastOpenedApp(context, packageName, mimeType)
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.error_open_file, e.message.orEmpty()), Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Opens [fileUri] in another app: the preferred app chosen in Settings when there is one,
     * otherwise Android's own "Open with" sheet (app names and icons, Just once / Always).
     */
    fun openExternally(context: Context, fileUri: String, mimeType: String) {
        val preferredApp = getLastOpenedApp(context, mimeType)
        if (!preferredApp.isNullOrEmpty()) {
            openFileWithApp(context, fileUri, preferredApp, mimeType)
        } else {
            promptUserForApp(context, fileUri, mimeType)
        }
    }

    // Hand the file to the system's app picker; an "Always" choice there is remembered by Android
    fun promptUserForApp(context: Context, fileUri: String, mimeType: String) {
        try {
            val file = File(fileUri)
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file)

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.error_open_file, e.message.orEmpty()), Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Hands [filePaths] to Android's share sheet. Only the receiving app the user picks gets
     * read access, and only to these files, through the FileProvider.
     */
    fun shareFiles(context: Context, filePaths: List<String>) {
        if (filePaths.isEmpty()) return
        if (filePaths.size > AppConstants.SHARE_MAX_FILES) {
            Toast.makeText(
                context,
                context.getString(R.string.share_too_many, AppConstants.SHARE_MAX_FILES),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        try {
            val authority = "${context.packageName}.fileprovider"
            val uris = filePaths.map { FileProvider.getUriForFile(context, authority, File(it)) }
            val sendIntent = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
            }.apply {
                type = sharedMimeType(filePaths.map { FilePathUtils.getMimeType(File(it)) })
                // the read grant travels with clipData; EXTRA_STREAM alone does not carry it to the chosen app
                clipData = ClipData.newRawUri(null, uris.first()).also { clip ->
                    uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(sendIntent, null))
        } catch (e: Exception) {
            // the message can carry file paths, so it is neither shown nor logged
            Toast.makeText(context, context.getString(R.string.error_share_files), Toast.LENGTH_SHORT).show()
        }
    }

    /** One MIME type for a share: the exact type when all match, any image for mixed photos, else anything. */
    fun sharedMimeType(mimeTypes: List<String>): String {
        val distinctTypes = mimeTypes.distinct()
        if (distinctTypes.size == 1) return distinctTypes.first()
        val families = distinctTypes.map { it.substringBefore('/') }.distinct()
        val family = families.singleOrNull()
        return if (family != null && family != "*") "$family/*" else "*/*"
    }

    // Save the chosen app for the given MIME type
    private fun saveLastOpenedApp(context: Context, packageName: String, mimeType: String) {
        val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(prefsKeyForMimeType(mimeType), packageName).apply()
    }

    // Retrieve the last opened app based on MIME type
    fun getLastOpenedApp(context: Context, mimeType: String): String? {
        val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(prefsKeyForMimeType(mimeType), null)
    }

    /** Explicitly set preferred app for the given MIME type (from Settings). */
    fun setPreferredApp(context: Context, packageName: String, mimeType: String) {
        saveLastOpenedApp(context, packageName, mimeType)
    }

    /** Clear preferred app so system chooser is used next time. */
    fun clearPreferredApp(context: Context, mimeType: String) {
        val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().remove(prefsKeyForMimeType(mimeType)).apply()
    }

    /** Human-readable label for a package, or package name if unavailable. */
    fun getAppLabel(context: Context, packageName: String): String {
        return try {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            packageName
        }
    }

    /** List apps that can open the given MIME type, with labels. Uses a temp file for query. */
    fun listAppsForMimeType(context: Context, mimeType: String): List<AppInfo> {
        val extension = when {
            mimeType.startsWith("image") -> "jpg"
            mimeType.startsWith("audio") -> "mp3"
            else -> "mp4"
        }
        val tempFile = File(context.cacheDir, "temp_query.$extension").apply {
            if (!exists()) createNewFile()
        }
        return try {
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, tempFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val resolveInfoList = context.packageManager.queryIntentActivities(intent, 0)
            resolveInfoList.map { info ->
                val pkg = info.activityInfo.packageName
                val label = try {
                    context.packageManager.getApplicationLabel(info.activityInfo.applicationInfo).toString()
                } catch (e: Exception) {
                    pkg
                }
                AppInfo(packageName = pkg, label = label)
            }.distinctBy { it.packageName }
        } finally {
            tempFile.delete()
        }
    }
}
