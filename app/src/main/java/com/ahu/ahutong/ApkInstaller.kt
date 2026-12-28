package com.ahu.ahutong

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

internal fun Activity.openApkInstaller(uri: Uri, chooseManually: Boolean) {
    launchApkInstaller(uri, { request ->
        val flags = PackageManager.MATCH_DEFAULT_ONLY
        val manager = packageManager
        val selected = manager.resolveActivity(request, flags)?.activityInfo
        // The framework resolver is not a user-selected APK handler.
        selected?.takeIf { target ->
            target.exported && manager.queryIntentActivities(request, flags).any {
                it.activityInfo.packageName == target.packageName && it.activityInfo.name == target.name
            }
        }?.let { ComponentName(it.packageName, it.name) }
    }, { startActivity(it) }, chooseManually)
}

internal fun launchApkInstaller(
    uri: Uri,
    resolve: (Intent) -> ComponentName?,
    launch: (Intent) -> Unit,
    chooseManually: Boolean = false
) {
    val request = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/vnd.android.package-archive")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    if (chooseManually) {
        launch(Intent.createChooser(request, null))
        return
    }
    // An implicit APK view can be redirected to a missing vendor installer.
    val preferred = resolve(Intent(request)) ?: throw ActivityNotFoundException("No visible default installer")
    launch(request.setComponent(preferred))
}
