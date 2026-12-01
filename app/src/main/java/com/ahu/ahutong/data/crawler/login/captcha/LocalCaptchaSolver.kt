package com.ahu.ahutong.data.crawler.login.captcha

import com.ahu.ahutong.core.common.AppEnvironmentHolder
import com.ahu.ahutong.data.crawler.login.CaptchaSolver

/**
 * 端上识别：验证码图片交给随包模型，**不出设备**。
 *
 * 契约与 [com.ahu.ahutong.data.crawler.login.AhuTongCaptchaSolver] 一致，只是把"送出去"
 * 换成"本机算"：模型只有 357 KiB、纯 Kotlin 推理，没有第三方运行时，也没有网络往返。
 *
 * 失败一律折叠成空串（模型没加载起来、图片解不出来、推理抛错），由
 * [com.ahu.ahutong.data.crawler.login.CompositeCaptchaSolver] 决定要不要换云端补一次。
 * 这里不抛异常，是因为"端上认不出"属于常态而不是故障——真正该冒泡的是云端那一路的错误。
 */
internal class LocalCaptchaSolver(
    private val recognizer: () -> AdwmhCaptchaRecognizer? = { sharedRecognizer },
) : CaptchaSolver {

    override suspend fun solve(imageBytes: ByteArray, attempt: Int): String =
        recognizer()?.recognize(imageBytes)?.trim().orEmpty()

    companion object {
        /**
         * 进程内只解析一次模型：每次构造都要重新读 357 KiB 的 assets 并建数组，
         * 登录重试循环里反复构造是纯浪费。
         *
         * 取 Context 走 [AppEnvironmentHolder]，:app 在 `AHUApplication.onCreate()` 最前面安装，
         * 因此不需要为了这个类改 Java 侧或加 Hilt 绑定；万一没装，这里也只是"端上不可用"。
         */
        private val sharedRecognizer: AdwmhCaptchaRecognizer? by lazy {
            runCatching { AdwmhCaptchaRecognizer(AppEnvironmentHolder.context()) }.getOrNull()
        }
    }
}
