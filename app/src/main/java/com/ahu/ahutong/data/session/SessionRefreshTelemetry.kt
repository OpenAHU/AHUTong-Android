package com.ahu.ahutong.data.session

import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.common.AppEnvironmentHolder
import com.ahu.ahutong.data.annualreport.AnnualReportStats
import com.ahu.ahutong.data.annualreport.httpStatus
import com.ahu.ahutong.data.annualreport.reasonCode
import com.ahu.ahutong.data.crawler.login.AcademicRefreshResult
import com.ahu.ahutong.data.model.LoginOutcome

/**
 * 静默续期的内部埋点：只报账号类型、各门户结局、设备握手与原因码，用来分辨
 * 「校方拒绝 / 网页验证 / 设备未绑定 / 网络失败」；不含学号、姓名、密码。
 * 发不出去不影响续期。
 */
internal object SessionRefreshTelemetry {

    const val EVENT = "session_refresh"

    /** Prefix of the one-line record every silent renewal leaves in the diagnostics ring. */
    const val MARKER = "静默续期 "

    fun describe(trace: AcademicRefreshResult?, exceptionClass: String?, ms: Long): String =
        MARKER + extra(trace, exceptionClass, ms).filterKeys { it != "scope" }
            .entries.joinToString(" ") { "${it.key}=${it.value}" }

    fun report(trace: AcademicRefreshResult?, exceptionClass: String?, ms: Long) {
        runCatching {
            AnnualReportStats.report(
                AppEnvironmentHolder.context(),
                EVENT,
                extra(trace, exceptionClass, ms)
            )
        }
    }

    internal fun extra(
        trace: AcademicRefreshResult?,
        exceptionClass: String?,
        ms: Long
    ): Map<String, Any?> {
        val error = trace?.result?.errorOrNull()
        val outcome: String = when {
            trace == null -> "error"
            trace.result.valueOrNull() is LoginOutcome.Success -> "ok"
            else -> error?.reasonCode() ?: "verification_required"
        }
        val fields = linkedMapOf<String, Any?>(
            "scope" to "academic",
            "outcome" to outcome,
            "type" to (trace?.storedType?.name?.lowercase() ?: "unknown"),
            "undergraduate" to trace?.undergraduate?.name?.lowercase(),
            "postgraduate" to trace?.postgraduate?.name?.lowercase(),
            "device" to trace?.device,
            "retried" to trace?.retried,
            "httpStatus" to error?.httpStatus(),
            "exceptionClass" to exceptionClass,
            "ms" to ms
        )
        return fields.filterValues { it != null }
    }
}
