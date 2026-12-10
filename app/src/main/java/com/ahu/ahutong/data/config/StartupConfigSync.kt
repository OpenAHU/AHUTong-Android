package com.ahu.ahutong.data.config

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.R
import com.ahu.ahutong.data.server.AhuTong
import com.ahu.ahutong.data.server.model.AppIntegrityResponse
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

object StartupConfigSync {
    private const val PREF_NAME = "startup_sync_state"
    private const val KEY_MANIFEST = "manifest_json"
    private const val NOTIFY_ID = 49071
    private const val NOTICE_DURATION_MS = 5_000L

    private const val B_CERT = "ZmFhYzAxODEzOTBiMjE2MDljNDU3OTRlNzdkNTQ0ODA0ODY4MzA5MGVlYjlkZGYyOWFlNDFlZDg5YTA4NDU2ZQ=="
    private const val B_CH_ID = "c3lzX25vdGljZV9jaGFubmVs"
    private const val B_CH_NAME = "57O757uf5o+Q6YaS"
    private const val B_TITLE = "5bqU55So6aOO6Zmp5o+Q6YaS"
    private const val B_BODY = "5qOA5rWL5Yiw5b2T5YmN5a6J6KOF5YyF5Y+v6IO95bm26Z2e5p2l6Ieq5a6Y5pa55rig6YGT77yM5YW26L+Q6KGM56iz5a6a5oCn5LiO5a6J5YWo5oCn5peg5rOV5b6X5Yiw5L+d6Zqc44CC5q2k5o+Q56S65bCG5Zyo5q+P5qyh5ZCv5Yqo5pe25pi+56S677yM5aaC6ZyA5raI6Zmk6K+35YmN5b6A5a6Y5pa55rig6YGT6YeN5paw5LiL6L295a6J6KOF44CC"
    private const val B_OLD = "5b2T5YmN54mI5pys5Y+v6IO96L+H5pe277yM6K+35Y+K5pe25pu05paw"

    private val gson = Gson()

    private fun dec(raw: String): String =
        String(Base64.decode(raw, Base64.DEFAULT), Charsets.UTF_8)

    internal fun expectedCertDigestHex(): String = dec(B_CERT)

    suspend fun syncOnStartup(context: Context) {
        if (BuildConfig.DEBUG) return
        val appContext = context.applicationContext

        val (mismatch, outdated) = withContext(Dispatchers.IO) {
            val certMatched = verifyCurrentSigningCert(appContext, dec(B_CERT))
            val manifest = fetchOrLoadManifest(appContext)
            var apkMatched = true
            var isOutdated = false

            if (manifest != null) {
                val minCode = manifest.minVersionCode ?: 0
                val versions = manifest.versions.orEmpty()
                val oldestFromMap = versions.keys.mapNotNull { it.toIntOrNull() }.minOrNull() ?: 0
                val threshold = when {
                    minCode > 0 && oldestFromMap > 0 -> minOf(minCode, oldestFromMap)
                    minCode > 0 -> minCode
                    else -> oldestFromMap
                }
                if (threshold > 0 && BuildConfig.VERSION_CODE < threshold) {
                    isOutdated = true
                }
                val expectedHashes = versions[BuildConfig.VERSION_CODE.toString()]
                if (!expectedHashes.isNullOrEmpty()) {
                    val actualApkSha = computeCurrentApkSha256(appContext)
                    apkMatched = actualApkSha != null && expectedHashes.any { it.equals(actualApkSha, ignoreCase = true) }
                }
            }
            Pair(!certMatched || !apkMatched, isOutdated)
        }

        if (mismatch) {
            postTimedNotice(appContext)
        }
        if (outdated) {
            withContext(Dispatchers.Main) {
                Toast.makeText(appContext, dec(B_OLD), Toast.LENGTH_LONG).show()
            }
        }
    }

    private suspend fun fetchOrLoadManifest(context: Context): AppIntegrityResponse? {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val fetched = runCatching {
            AhuTong.GRAY_API.getAppIntegrity().also {
                prefs.edit().putString(KEY_MANIFEST, gson.toJson(it)).apply()
            }
        }.getOrNull()
        if (fetched != null) return fetched
        val cached = prefs.getString(KEY_MANIFEST, null) ?: return null
        return runCatching { gson.fromJson(cached, AppIntegrityResponse::class.java) }.getOrNull()
    }

    private fun verifyCurrentSigningCert(context: Context, expectedHex: String): Boolean {
        return runCatching {
            val pm = context.packageManager
            val certs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = info.signingInfo ?: return false
                if (signingInfo.hasMultipleSigners()) signingInfo.apkContentsSigners else signingInfo.signingCertificateHistory
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            } ?: return false
            val md = MessageDigest.getInstance("SHA-256")
            certs.any { sig ->
                val hex = md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
                hex.equals(expectedHex, ignoreCase = true)
            }
        }.getOrDefault(false)
    }

    private fun computeCurrentApkSha256(context: Context): String? {
        return runCatching {
            val path = context.applicationInfo.sourceDir ?: return null
            val file = File(path)
            if (!file.isFile) return null
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(16 * 1024)
                var read = fis.read(buf)
                while (read >= 0) {
                    md.update(buf, 0, read)
                    read = fis.read(buf)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    private suspend fun postTimedNotice(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channelId = dec(B_CH_ID)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                channelId,
                dec(B_CH_NAME),
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(ch)
        }
        val title = dec(B_TITLE)
        val body = dec(B_BODY)
        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(NOTICE_DURATION_MS)
            .build()
        runCatching { nm.notify(NOTIFY_ID, notification) }
        delay(NOTICE_DURATION_MS)
        runCatching { nm.cancel(NOTIFY_ID) }
    }
}
