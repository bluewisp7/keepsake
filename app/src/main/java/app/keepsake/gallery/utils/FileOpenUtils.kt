package app.keepsake.gallery.utils

import app.keepsake.gallery.R
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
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

    // Prompt the user to choose an app for opening the file
    fun promptUserForApp(context: Context, fileUri: String, mimeType: String) {
        try {
            val file = File(fileUri)
            val authority = "${context.packageName}.fileprovider"
            val uri = FileProvider.getUriForFile(context, authority, file)

            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooserIntent = Intent.createChooser(intent, context.getString(R.string.open_with))
            context.startActivity(chooserIntent)
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.error_open_file, e.message.orEmpty()), Toast.LENGTH_SHORT).show()
        }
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

    // Fetch a list of apps that can open files with the given URI and MIME type
    fun listAllAppsForFile(context: Context, fileUri: String, mimeType: String): List<String> {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(fileUri)), mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val resolveInfoList = context.packageManager.queryIntentActivities(intent, 0)
        return resolveInfoList.map { it.activityInfo.packageName }
    }
}
