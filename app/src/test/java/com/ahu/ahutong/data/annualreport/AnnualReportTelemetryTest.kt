package com.ahu.ahutong.data.annualreport

import com.ahu.ahutong.core.common.AhuError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnnualReportTelemetryTest {

    @Test
    fun `errors map to stable reason codes and http status`() {
        assertEquals("network", AhuError.Network.reasonCode())
        assertEquals("timeout", AhuError.Timeout.reasonCode())
        assertEquals("auth_expired", AhuError.Unauthorized("登录已失效").reasonCode())
        assertEquals("protocol_changed", AhuError.ProtocolChanged("x").reasonCode())
        assertEquals("auth_expired", AhuError.Server(401, "x").reasonCode())
        assertEquals("timeout", AhuError.Server(408, "x").reasonCode())
        assertEquals("server_5xx", AhuError.Server(503, "x").reasonCode())
        assertEquals("server_4xx", AhuError.Server(403, "x").reasonCode())
        assertEquals("unknown", AhuError.Server(-1, "x").reasonCode())
        assertEquals("unknown", AhuError.Unknown("x").reasonCode())

        assertEquals(401, AhuError.Server(401, "x").httpStatus())
        assertNull(AhuError.Network.httpStatus())
        assertNull(AhuError.Server(-1, "x").httpStatus())
    }

    @Test
    fun `stage metrics count calls attempts retries and cap the failed attempt log`() {
        val metrics = AnnualReportStageMetrics("timetable")
        metrics.begin()
        repeat(6) { n ->
            metrics.recordCall()
            metrics.recordAttempt(1, 100L + n, AhuError.Server(401, "x"))
            metrics.recordAttempt(2, 50L, AhuError.Network)
            if (n == 0) metrics.recordAttempt(3, 10L, null)
        }
        metrics.cooldownWaits = 3
        metrics.cooldownWaitMs = 4500L
        metrics.cooldownStop = "over_budget"
        metrics.failAt = "semesters_list"
        metrics.source = "none"
        metrics.recordFailure(AhuError.Server(401, "x"))
        metrics.exceptionClass = "NullPointerException"
        metrics.end("failed")

        val map = metrics.toMap()
        assertEquals("timetable", map["id"])
        assertEquals("failed", map["state"])
        assertEquals("none", map["source"])
        assertEquals("semesters_list", map["failAt"])
        assertEquals("auth_expired", map["reasonCode"])
        assertEquals(401, map["httpStatus"])
        assertEquals("NullPointerException", map["exceptionClass"])
        assertEquals(3, map["cooldownWaits"])
        assertEquals(4500L, map["cooldownWaitMs"])
        assertEquals("over_budget", map["cooldownStop"])
        assertEquals(6, map["calls"])
        assertEquals(13, map["attempts"])
        assertEquals(7, map["retries"])
        val log = map["attemptLog"] as List<*>
        assertEquals(4, log.size)
        val first = log.first() as Map<*, *>
        assertEquals(1, first["n"])
        assertEquals("auth_expired", first["err"])
        assertEquals(401, first["http"])
        assertTrue((map["ms"] as Long) >= 0L)
    }

    @Test
    fun `run telemetry derives outcome from stage states and serializes details`() {
        val run = AnnualReportRunTelemetry("h5_refresh", 2026)
        run.profilesOk = true
        run.personaSource = "studentInfo"
        val card = run.beginStage(AnnualReportStage.CARD)
        card.source = "live"
        card.pagesFetched = 6
        run.endStage(AnnualReportStage.CARD, "done")
        val timetable = run.beginStage(AnnualReportStage.TIMETABLE)
        timetable.source = "none"
        timetable.failAt = "semesters_list"
        timetable.semestersInYear = 2
        timetable.semestersOk = 0
        timetable.recordFailure(AhuError.Server(401, "x"))
        run.endStage(AnnualReportStage.TIMETABLE, "failed")
        run.beginStage(AnnualReportStage.EXAM).let { it.cacheFresh = false; it.source = "live" }
        run.endStage(AnnualReportStage.EXAM, "done")
        run.beginStage(AnnualReportStage.ATTENDANCE).let { it.pagesFetched = 17; it.source = "live" }
        run.endStage(AnnualReportStage.ATTENDANCE, "done")

        run.outcome = run.finishOutcome()
        run.finish()
        assertEquals("partial", run.outcome)
        val extra = run.toExtra()
        assertEquals(2026, extra["reportYear"])
        assertEquals("h5_refresh", extra["trigger"])
        assertEquals("partial", extra["outcome"])
        assertEquals(false, extra["snapshotHit"])
        assertEquals(true, extra["profilesOk"])
        assertEquals("studentInfo", extra["personaSource"])
        val stages = extra["stages"] as List<*>
        assertEquals(4, stages.size)
        val timetableMap = stages[1] as Map<*, *>
        assertEquals("timetable", timetableMap["id"])
        assertEquals("failed", timetableMap["state"])
        assertEquals("semesters_list", timetableMap["failAt"])
        assertEquals("auth_expired", timetableMap["reasonCode"])
        assertTrue((extra["totalMs"] as Long) >= 0L)
    }

    @Test
    fun `snapshot run omits stages and all done is ok`() {
        val run = AnnualReportRunTelemetry("entry", 2026)
        run.snapshotHit = true
        run.outcome = "ok"
        run.finish()
        val extra = run.toExtra()
        assertFalse(extra.containsKey("stages"))
        assertEquals(true, extra["snapshotHit"])

        val fullRun = AnnualReportRunTelemetry("entry", 2026)
        AnnualReportStage.entries.forEach { stage ->
            fullRun.beginStage(stage)
            fullRun.endStage(stage, "done")
        }
        assertEquals("ok", fullRun.finishOutcome())

        val failedRun = AnnualReportRunTelemetry("entry", 2026)
        AnnualReportStage.entries.forEach { stage ->
            failedRun.beginStage(stage)
            failedRun.endStage(stage, "failed")
        }
        assertEquals("failed", failedRun.finishOutcome())
    }
}
