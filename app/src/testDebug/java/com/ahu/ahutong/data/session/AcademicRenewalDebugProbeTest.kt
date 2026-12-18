package com.ahu.ahutong.data.session

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.model.LoginOutcome
import com.ahu.ahutong.data.model.User
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import retrofit2.HttpException

class AcademicRenewalDebugProbeTest {

    @Test
    fun `only renewal records are picked out of the diagnostics ring`() {
        val snapshot = listOf(
            "2026-12-18T15:00:00Z 静默续期 outcome=ok type=undergraduate ms=1378",
            "2026-12-18T15:00:05Z 自动续期被校方拒绝：fixture",
            "2026-12-18T15:01:00Z 静默续期 outcome=server_5xx httpStatus=503 retried=true ms=900"
        ).joinToString("\n\n")

        assertEquals(
            listOf(
                "outcome=ok type=undergraduate ms=1378",
                "outcome=server_5xx httpStatus=503 retried=true ms=900"
            ),
            AcademicRenewalDebugProbe.renewalLines(snapshot)
        )
        assertEquals(emptyList(), AcademicRenewalDebugProbe.renewalLines(""))
    }

    @Test
    fun `the clipboard report keeps state history and every run in order`() {
        assertEquals(
            "课表续登探针\n账号：本科（已标记）\n协调器：代号 3\n近 10 分钟：outcome=ok\n［23:41:05 教务会话失效］\n前：教务 无\n耗时：1200 毫秒",
            AcademicRenewalDebugProbe.report(
                state = listOf("账号：本科（已标记）", "协调器：代号 3"),
                history = listOf("outcome=ok"),
                lastRun = listOf("［23:41:05 教务会话失效］", "前：教务 无", "耗时：1200 毫秒")
            )
        )
        assertEquals("课表续登探针", AcademicRenewalDebugProbe.report(emptyList(), emptyList(), emptyList()))
    }

    @Test
    fun `cooldown wording separates waiting from a lock`() {
        assertEquals("无", AcademicRenewalDebugProbe.cooldownLabel(0L))
        assertEquals("12 秒", AcademicRenewalDebugProbe.cooldownLabel(12_500L))
        assertEquals(
            "已锁，手动重登可立即恢复，否则约 ${SessionRefreshCoordinator.ACADEMIC_LOCKOUT_DECAY_MS / 60_000} 分钟后新请求才会重探",
            AcademicRenewalDebugProbe.cooldownLabel(SessionRefreshCoordinator.LOCKED)
        )
    }

    @Test
    fun `failures are labelled by status or class without response bodies`() {
        val error = HttpException(
            retrofit2.Response.error<Any>(503, ResponseBody.create("text/plain".toMediaType(), "private body"))
        )
        assertEquals("HTTP 503", AcademicRenewalDebugProbe.failureLabel(error))
        assertEquals("研究生教务登录已失效，请重新登录", AcademicRenewalDebugProbe.failureLabel(IOException("研究生教务登录已失效，请重新登录")))
        assertEquals("IllegalStateException", AcademicRenewalDebugProbe.failureLabel(IllegalStateException("secret")))
    }

    @Test
    fun `renewal outcomes are named for the probe output`() {
        assertEquals("成功", AcademicRenewalDebugProbe.outcomeLabel(AhuResult.Success(LoginOutcome.Success(User("a", "b")))))
        assertEquals(
            "需要网页验证",
            AcademicRenewalDebugProbe.outcomeLabel(AhuResult.Success(LoginOutcome.JwxtWebVerificationRequired(User("a", "b"))))
        )
        assertEquals("失败，Unauthorized", AcademicRenewalDebugProbe.outcomeLabel(AhuResult.Failure(AhuError.Unauthorized("x"))))
    }
}
