package com.ahu.ahutong.data.annualreport

import android.content.Context
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.data.network.AhuHttp
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 年度报告匿名计数：点入口报 open、分享出图报 share。
 * 只报事件名、匿名安装 ID（首次随机生成的 UUID，与账号/学号/设备号无关）和 app 构建号；
 * 失败静默、不重试、不进反馈诊断环。
 */
object AnnualReportStats {
    const val EVENT_OPEN = "open"
    const val EVENT_SHARE = "share"
    private const val ENDPOINT = "https://openahu.org/api/annual_report/stats"
    private const val PREFS = "annual_report_stats"
    private const val KEY_INSTALL = "install_id"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client: OkHttpClient by lazy {
        AhuHttp.plain(
            connectTimeoutSeconds = 3,
            readTimeoutSeconds = 3,
            callTimeoutSeconds = 6,
            captureDiagnostics = false
        ).build()
    }

    fun report(context: Context, event: String) {
        val app = context.applicationContext
        scope.launch {
            runCatching {
                val request = Request.Builder()
                    .url(ENDPOINT)
                    .post(body(event, installId(app), BuildConfig.VERSION_CODE).toRequestBody(JSON))
                    .build()
                client.newCall(request).execute().use { response -> response.close() }
            }
        }
    }

    internal fun body(event: String, install: String, appBuild: Int): String =
        "{\"event\":\"$event\",\"install\":\"$install\",\"v\":1,\"appBuild\":$appBuild}"

    private fun installId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_INSTALL, null)?.let { return it }
        val id = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL, id).apply()
        return id
    }

    private val JSON = "application/json".toMediaType()
}
