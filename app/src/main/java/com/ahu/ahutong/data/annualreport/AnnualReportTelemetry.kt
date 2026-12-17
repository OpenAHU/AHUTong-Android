package com.ahu.ahutong.data.annualreport

import android.content.Context
import com.ahu.ahutong.core.common.AhuError

internal fun telemetryNowMs(): Long = System.nanoTime() / 1_000_000L

internal fun AhuError.reasonCode(): String = when (this) {
    AhuError.Network -> "network"
    AhuError.Timeout -> "timeout"
    is AhuError.Unauthorized -> "auth_expired"
    is AhuError.ProtocolChanged -> "protocol_changed"
    is AhuError.Server -> when {
        code == 401 -> "auth_expired"
        code == 408 -> "timeout"
        code in 500..599 -> "server_5xx"
        code in 400..499 -> "server_4xx"
        else -> "unknown"
    }
    is AhuError.Unknown -> "unknown"
}

internal fun AhuError.httpStatus(): Int? =
    (this as? AhuError.Server)?.code?.takeIf { it in 100..599 }

/** 一次数据源阶段的细粒度指标；只在本地累积，聚合结束时随 run 事件匿名上报。 */
internal class AnnualReportStageMetrics(val id: String) {
    var state: String = "pending"
    var startedAtMs: Long = 0L
    var ms: Long = 0L
    var source: String? = null
    var pagesFetched: Int? = null
    var semestersInYear: Int? = null
    var semestersOk: Int? = null
    var failAt: String? = null
    var fallbackUsed: Boolean? = null
    var fallbackOk: Boolean? = null
    var cacheFresh: Boolean? = null
    var cacheFallbackUsed: Boolean? = null
    var calls: Int = 0
    var attempts: Int = 0
    var retries: Int = 0
    var cooldownWaits: Int = 0
    var cooldownWaitMs: Long = 0L
    var cooldownStop: String? = null
    var reasonCode: String? = null
    var httpStatus: Int? = null
    var exceptionClass: String? = null
    private val failedAttempts = mutableListOf<Map<String, Any?>>()

    fun begin() {
        state = "running"
        startedAtMs = telemetryNowMs()
    }

    fun end(state: String) {
        this.state = state
        ms = telemetryNowMs() - startedAtMs
    }

    fun recordCall() {
        calls++
    }

    fun recordAttempt(attempt: Int, durationMs: Long, error: AhuError?) {
        attempts++
        if (attempt > 1) retries++
        if (error != null && failedAttempts.size < MAX_FAILED_ATTEMPTS) {
            val entry = linkedMapOf<String, Any?>("n" to attempt, "ms" to durationMs, "err" to error.reasonCode())
            error.httpStatus()?.let { entry["http"] = it }
            failedAttempts += entry
        }
    }

    fun recordFailure(error: AhuError?) {
        if (error != null) {
            reasonCode = error.reasonCode()
            httpStatus = error.httpStatus()
        } else {
            recordFailure("unknown")
        }
    }

    fun recordFailure(code: String, http: Int? = null) {
        reasonCode = code
        httpStatus = http
    }

    fun toMap(): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>("id" to id, "state" to state, "ms" to ms)
        source?.let { map["source"] = it }
        pagesFetched?.let { map["pagesFetched"] = it }
        semestersInYear?.let { map["semestersInYear"] = it }
        semestersOk?.let { map["semestersOk"] = it }
        failAt?.let { map["failAt"] = it }
        fallbackUsed?.let { map["fallbackUsed"] = it }
        fallbackOk?.let { map["fallbackOk"] = it }
        cacheFresh?.let { map["cacheFresh"] = it }
        cacheFallbackUsed?.let { map["cacheFallbackUsed"] = it }
        map["calls"] = calls
        map["attempts"] = attempts
        map["retries"] = retries
        map["cooldownWaits"] = cooldownWaits
        map["cooldownWaitMs"] = cooldownWaitMs
        cooldownStop?.let { map["cooldownStop"] = it }
        reasonCode?.let { map["reasonCode"] = it }
        httpStatus?.let { map["httpStatus"] = it }
        exceptionClass?.let { map["exceptionClass"] = it }
        if (failedAttempts.isNotEmpty()) map["attemptLog"] = failedAttempts.toList()
        return map
    }

    private companion object {
        const val MAX_FAILED_ATTEMPTS = 4
    }
}

/** 一次年度报告聚合的 run 事件载荷。 */
internal class AnnualReportRunTelemetry(val trigger: String, val year: Int) {
    private val startedAtMs = telemetryNowMs()
    private val stages = linkedMapOf<AnnualReportStage, AnnualReportStageMetrics>()
    var currentStage: AnnualReportStage? = null
        private set
    var profilesOk: Boolean = false
    var personaSource: String = "none"
    var snapshotHit: Boolean = false
    var outcome: String? = null
    var cancelledAtStage: String? = null
    var errorCode: String? = null
    var totalMs: Long = 0L

    fun stage(stage: AnnualReportStage): AnnualReportStageMetrics =
        stages.getOrPut(stage) { AnnualReportStageMetrics(stage.id) }

    fun beginStage(stage: AnnualReportStage): AnnualReportStageMetrics {
        currentStage = stage
        return stage(stage).also { it.begin() }
    }

    fun endStage(stage: AnnualReportStage, state: String) {
        stage(stage).end(state)
        if (currentStage == stage) currentStage = null
    }

    fun finishOutcome(): String {
        val states = AnnualReportStage.entries.map { stages[it]?.state }
        val done = states.count { it == "done" }
        return when {
            done == AnnualReportStage.entries.size -> "ok"
            done == 0 -> "failed"
            else -> "partial"
        }
    }

    fun finish() {
        totalMs = telemetryNowMs() - startedAtMs
    }

    fun toExtra(): Map<String, Any?> {
        val map = linkedMapOf<String, Any?>(
            "reportYear" to year,
            "trigger" to trigger,
            "outcome" to outcome,
            "totalMs" to totalMs,
            "snapshotHit" to snapshotHit,
            "profilesOk" to profilesOk,
            "personaSource" to personaSource
        )
        cancelledAtStage?.let { map["cancelledAtStage"] = it }
        errorCode?.let { map["errorCode"] = it }
        if (!snapshotHit && outcome != "cancelled") {
            map["stages"] = AnnualReportStage.entries.mapNotNull { stages[it]?.toMap() }
        }
        return map
    }
}

internal fun AnnualReportRunTelemetry.report(context: Context) {
    AnnualReportStats.report(context, AnnualReportStats.EVENT_RUN, toExtra())
}
