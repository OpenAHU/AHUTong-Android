package com.ahu.ahutong.data.crawler.login

import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.test.assertFailsWith

/**
 * "端端云云"的选择逻辑：哪一次尝试走端上、哪一次走云端、端上坏掉时怎么兜。
 *
 * 这里不测识别准确率（那是模型自己的事，由 [com.ahu.ahutong.data.crawler.login.captcha]
 * 里的 parity 测试钉住），只测策略——策略错了，再准的模型也白搭。
 */
class CompositeCaptchaSolverTest {

    @Test
    fun theFirstTwoAttemptsStayOnDeviceAndNeverTouchTheCloud() = runTest {
        val local = RecordingSolver("ABCD")
        val remote = RecordingSolver("WXYZ")
        val solver = CompositeCaptchaSolver(local = local, remote = remote)

        assertEquals("ABCD", solver.solve(IMAGE, attempt = 0))
        assertEquals("ABCD", solver.solve(IMAGE, attempt = 1))

        assertEquals(listOf(0, 1), local.attempts)
        assertTrue(remote.attempts.isEmpty())
    }

    @Test
    fun laterAttemptsGoToTheCloudOnly() = runTest {
        val local = RecordingSolver("ABCD")
        val remote = RecordingSolver("WXYZ")
        val solver = CompositeCaptchaSolver(local = local, remote = remote)

        assertEquals("WXYZ", solver.solve(IMAGE, attempt = 2))
        assertEquals("WXYZ", solver.solve(IMAGE, attempt = 3))

        assertEquals(listOf(2, 3), remote.attempts)
        assertTrue(local.attempts.isEmpty())
    }

    @Test
    fun aBrokenOnDeviceModelFallsThroughToTheCloudWithoutWastingAnAttempt() = runTest {
        val local = RecordingSolver("")
        val remote = RecordingSolver("WXYZ")
        val solver = CompositeCaptchaSolver(local = local, remote = remote)

        assertEquals("WXYZ", solver.solve(IMAGE, attempt = 0))
        assertEquals(listOf(0), local.attempts)
        assertEquals(listOf(0), remote.attempts)
    }

    @Test
    fun anOnDeviceCrashIsTreatedAsUnavailableRatherThanAsALoginFailure() = runTest {
        val remote = RecordingSolver("WXYZ")
        val solver = CompositeCaptchaSolver(local = ThrowingSolver(), remote = remote)

        assertEquals("WXYZ", solver.solve(IMAGE, attempt = 0))
        assertEquals(listOf(0), remote.attempts)
    }

    @Test
    fun aCloudFailureStillPropagatesSoTheLoginLoopCanReportTheNetworkError() = runTest {
        val solver = CompositeCaptchaSolver(
            local = RecordingSolver(""),
            remote = ThrowingSolver(),
        )

        assertFailsWith<IOException> { solver.solve(IMAGE, attempt = 2) }
    }

    @Test
    fun theOnDeviceAnswerIsPassedThroughWithoutSecondGuessing() = runTest {
        // 端上认错的四个字符在本地无从分辨；提交上去由校方判定，下一轮换图再试。
        val solver = CompositeCaptchaSolver(
            local = RecordingSolver("QQQQ"),
            remote = RecordingSolver("WXYZ"),
        )

        assertEquals("QQQQ", solver.solve(IMAGE, attempt = 0))
    }

    @Test
    fun theScheduleIsConfigurableForLaterTuning() = runTest {
        val local = RecordingSolver("ABCD")
        val remote = RecordingSolver("WXYZ")
        val solver = CompositeCaptchaSolver(local = local, remote = remote, localAttempts = 0)

        assertEquals("WXYZ", solver.solve(IMAGE, attempt = 0))
        assertTrue(local.attempts.isEmpty())
    }

    private class RecordingSolver(private val answer: String) : CaptchaSolver {
        val attempts = mutableListOf<Int>()

        override suspend fun solve(imageBytes: ByteArray, attempt: Int): String {
            attempts += attempt
            return answer
        }
    }

    private class ThrowingSolver : CaptchaSolver {
        override suspend fun solve(imageBytes: ByteArray, attempt: Int): String =
            throw IOException("offline")
    }

    private companion object {
        val IMAGE = byteArrayOf(1, 2, 3)
    }
}
