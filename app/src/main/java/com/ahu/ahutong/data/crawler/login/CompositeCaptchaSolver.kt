package com.ahu.ahutong.data.crawler.login

import kotlinx.coroutines.CancellationException

/**
 * 端端云云：前 [localAttempts] 次尝试先问端上模型，之后交给云端 OCR。
 *
 * 为什么是这个顺序，而不是"先云后端"：
 * - 每次重试都会重新拉一张验证码图片，所以两次端上是**独立抽样**：
 *   单次准确率 93.3% 时，两次都错约 0.45%，而三次都错约 0.03%。
 * - 云端留在后两次，是让它兜"端上模型对某类样式系统性认错"的情形——
 *   这类错误在同一次登录里连撞两次的概率不低，换一条完全不同的识别路径才解得开。
 * - 正常情况下云端一次都不用调，境外 OCR 偶发不灵时登录不再被它卡住。
 *
 * 唯一的跨源兜底：端上**没能给出结果**（模型缺失/图片解不出）时，同一张图立刻交给云端，
 * 不浪费一轮。端上给出的是"认错的四个字符"，这种情况无法在本地察觉，
 * 只能提交上去由校方判定，下一轮再换一张图。
 */
internal class CompositeCaptchaSolver(
    private val local: CaptchaSolver,
    private val remote: CaptchaSolver,
    private val localAttempts: Int = LOCAL_ATTEMPTS,
) : CaptchaSolver {

    override suspend fun solve(imageBytes: ByteArray, attempt: Int): String {
        if (attempt >= localAttempts) return remote.solve(imageBytes, attempt)
        val localCode = solveQuietly(local, imageBytes, attempt)
        if (localCode.isNotEmpty()) return localCode
        return remote.solve(imageBytes, attempt)
    }

    /**
     * 端上是可选优化，它自己已经把失败折叠成 null，这里再兜一层防止未来实现改动
     * 把一次"端上不可用"升级成登录失败。取消必须原样冒泡，否则重试循环会吞掉取消信号。
     */
    private suspend fun solveQuietly(solver: CaptchaSolver, imageBytes: ByteArray, attempt: Int): String =
        try {
            solver.solve(imageBytes, attempt).trim()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Throwable) {
            ""
        }

    companion object {
        /** 与登录流程的 `CAPTCHA_ATTEMPTS` 一起演进：4 次里前 2 次走端上。 */
        const val LOCAL_ATTEMPTS = 2
    }
}
