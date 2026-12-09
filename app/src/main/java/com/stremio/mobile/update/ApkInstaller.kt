package com.stremio.mobile.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import timber.log.Timber
import java.io.File

class ApkInstaller(private val context: Context) {
    /**
     * Opens the system installer for [file]. Returns true when the "install unknown apps" permission
     * screen was opened instead (the user must allow it and then retry).
     *
     * @throws IllegalStateException with a message for the user when the device has no screen to
     * handle the request (some Fire OS builds hide the per-app permission screen).
     */
    fun install(file: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(settingsIntent)
            } catch (error: ActivityNotFoundException) {
                Timber.w(error, "No activity for ACTION_MANAGE_UNKNOWN_APP_SOURCES")
                throw IllegalStateException(UNKNOWN_SOURCES_HELP, error)
            }
            return true
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(installIntent)
        } catch (error: ActivityNotFoundException) {
            Timber.w(error, "No activity can install APKs")
            throw IllegalStateException(
                "Could not open the system installer. $UNKNOWN_SOURCES_HELP",
                error,
            )
        }
        return false
    }

    companion object {
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val UNKNOWN_SOURCES_HELP =
            "Allow this app to install updates in Fire TV Settings > My Fire TV > " +
                "Developer options > Install unknown apps, then try again."
    }
}
