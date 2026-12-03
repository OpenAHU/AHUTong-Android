package com.ahu.ahutong.data.annualreport

import com.ahu.ahutong.assistant.model.AssistantMessage
import com.ahu.ahutong.assistant.model.AssistantModelConfigStore
import com.ahu.ahutong.assistant.model.OpenAiCompatibleChatModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 可选 AI 定制年度寄语生成器：
 * 仅在用户主动点击后触发，且只发送脱敏后的关键词摘要（不含学号、姓名、精确成绩或账单明细）。
 */
object AnnualReportPoemGenerator {

    sealed interface Result {
        data class Success(val text: String) : Result
        data object NotConfigured : Result
        data class Failed(val message: String) : Result
    }

    suspend fun generate(report: AnnualReport): Result = withContext(Dispatchers.IO) {
        val config = runCatching { AssistantModelConfigStore.load() }.getOrNull()
            ?: return@withContext Result.NotConfigured

        val facts = buildList {
            add("年份：${report.year}")
            add("年度称号：${report.personaCard.title}")
            report.identityCard?.stageBadge?.let { add("阶段：$it") }
            report.academicCard?.earlyEightCount?.takeIf { it > 0 }?.let { add("早八：$it 节") }
            report.canteenCard?.favoriteCanteen?.let { add("最爱食堂：$it") }
            report.canteenCard?.uniqueWindowCount?.takeIf { it > 0 }?.let { add("解锁食堂窗口：$it 家") }
            report.attendanceCard?.onTimeRatePercent?.let { add("考勤准点率：$it%") }
            report.personaCard.tags.takeIf { it.isNotEmpty() }?.let { add("标签：${it.joinToString(" ")}") }
        }.joinToString("；")

        val prompt = """
            请根据以下一位安徽大学学生的 ${report.year} 年脱敏校园画像，写一段温暖、真诚、带点安大青春感与烟火气的年度寄语（60-90字，3-4句，不要加标题，不要输出 Markdown 符号）：
            $facts
        """.trimIndent()

        try {
            val model = OpenAiCompatibleChatModel(config = config, maxTokens = 220)
            val reply = withTimeoutOrNull(20_000L) {
                model.complete(
                    messages = listOf(
                        AssistantMessage(role = "system", content = "你是安大通年度报告文案官，文风克制、温暖、有画面感。"),
                        AssistantMessage(role = "user", content = prompt)
                    ),
                    tools = emptyList()
                )
            } ?: return@withContext Result.Failed("生成超时，请稍后重试")

            val text = reply.content?.trim()?.takeIf { it.isNotEmpty() }
                ?: return@withContext Result.Failed("未收到寄语内容")
            Result.Success(text)
        } catch (_: Exception) {
            Result.Failed("生成失败，请检查 AI 模型配置")
        }
    }
}
