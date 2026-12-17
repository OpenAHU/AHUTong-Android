package com.ahu.ahutong.data.annualreport

import android.content.Context
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.data.network.AhuHttp
import com.google.gson.Gson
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
 * 年度报告匿名统计：open/share 计数，以及 run/refresh/h5/pkg 运行指标。
 * 只报事件名、匿名安装 ID（首次随机生成的 UUID，与账号/学号/设备号无关）、app 构建号、
 * 在线包版本和运行结果/耗时/失败原因码；不报学号、姓名、金额、原因原文。
 * 失败静默、不重试、不进反馈诊断环。
 */
object AnnualReportStats {
    const val EVENT_OPEN = "open"
    const val EVENT_SHARE = "share"
    const val EVENT_RUN = "run"
    const val EVENT_REFRESH = "refresh"
    const val EVENT_H5 = "h5"
    const val EVENT_PKG = "pkg"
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

    fun report(context: Context, event: String) = report(context, event, emptyMap())

    fun report(context: Context, event: String, extra: Map<String, Any?>) {
        val app = context.applicationContext
        scope.launch {
            runCatching {
                val fields = LinkedHashMap<String, Any?>()
                if ("pkgVersion" !in extra) {
                    AnnualReportPackageManager.installed(app)?.version?.let { fields["pkgVersion"] = it }
                }
                fields.putAll(extra)
                val request = Request.Builder()
                    .url(ENDPOINT)
                    .post(body(event, installId(app), BuildConfig.VERSION_CODE, fields).toRequestBody(JSON))
                    .build()
                client.newCall(request).execute().use { response -> response.close() }
            }
        }
    }

    internal fun body(event: String, install: String, appBuild: Int): String =
        "{\"event\":\"$event\",\"install\":\"$install\",\"v\":1,\"appBuild\":$appBuild}"

    internal fun body(event: String, install: String, appBuild: Int, extra: Map<String, Any?>): String {
        if (extra.isEmpty()) return body(event, install, appBuild)
        val payload = linkedMapOf<String, Any?>(
            "event" to event,
            "install" to install,
            "v" to 1,
            "appBuild" to appBuild
        )
        payload.putAll(extra)
        return Gson().toJson(payload)
    }

    private fun installId(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.getString(KEY_INSTALL, null)?.let { return it }
        val id = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_INSTALL, id).apply()
        return id
    }

    private val JSON = "application/json".toMediaType()
}
