package com.studynotes.app.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File

/**
 * The last step of the updater: hand the downloaded APK to Android's own installer.
 *
 * Android only lets an app start the installer when the user has allowed "install unknown apps"
 * for it, so the screen checks [canInstall] first and offers [openInstallPermissionSettings].
 */
object ApkInstaller {

    private const val AUTHORITY_SUFFIX = ".fileprovider"
    private const val APK_MIME = "application/vnd.android.package-archive"

    /** True when the user has already allowed this app to install packages (API 26+, which is our minSdk). */
    fun canInstall(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /** Opens the Android screen where the user turns on "Allow from this source". */
    fun openInstallPermissionSettings(context: Context): Result<Unit> = runCatching {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** Opens the system installer for [apk]. The FileProvider uri is what makes it readable by the installer. */
    fun install(context: Context, apk: File): Result<Unit> = runCatching {
        require(apk.exists()) { "APK file is missing" }
        val uri = FileProvider.getUriForFile(context, context.packageName + AUTHORITY_SUFFIX, apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
