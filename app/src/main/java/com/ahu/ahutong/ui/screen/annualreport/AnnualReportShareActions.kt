package com.ahu.ahutong.ui.screen.annualreport

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/** 分享面板的三个去向；微信和 QQ 直接按包名拉起，和洗衣房分享同一做法。 */
enum class AnnualReportShareTarget(val label: String, val packageName: String) {
    WECHAT("微信", "com.tencent.mm"),
    QQ("QQ", "com.tencent.mobileqq")
}

/** Android 10 起写相册走 MediaStore 不需要权限；更早的系统要先拿到存储写权限。 */
fun needsAlbumPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

/** 写进系统相册 Pictures/AHUTong（和笔记照片同一个目录）。失败抛异常，由调用方提示。 */
fun savePngToGallery(context: Context, png: ByteArray, fileName: String) {
    val resolver = context.contentResolver
    val scoped = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (scoped) {
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AHUTong")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("相册不可用")
    try {
        resolver.openOutputStream(uri)?.use { it.write(png) } ?: error("相册写入失败")
        if (scoped) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
    } catch (failure: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw failure
    }
}

/** 把 PNG 交给微信 / QQ；没装或拒绝拉起时抛异常，由调用方提示。 */
fun sharePngToApp(context: Context, png: ByteArray, fileName: String, target: AnnualReportShareTarget) {
    val directory = File(context.cacheDir, "annual-share").apply { mkdirs() }
    val file = File(directory, fileName)
    file.writeBytes(png)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        setPackage(target.packageName)
    }
    context.startActivity(intent)
}
