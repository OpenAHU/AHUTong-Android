package com.ahu.ahutong.data.xuexiaotong

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 学习通考试列表页 → 作业条目。只做解析，不碰网络。 */
internal object ChaoxingExamParser {

    data class ExamKeys(val examEnc: String, val openc: String)

    private val clock = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val clockWithSeconds = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    private val listItem = Regex("""<li\b[^>]*>([\s\S]*?)</li>""")
    private val titleText = Regex("""title="([^"]*)"""")
    private val anchorText = Regex(""">([^<]+)</a>""")
    private val timeRange =
        Regex("""考试时间：(?:\s*</span>)?\s*([\d-]+\s+[\d:]+)\s*至\s*([\d-]+\s+[\d:]+)""")
    private val stateText = Regex("""考试状态：(?:\s*</span>)?\s*(?:<strong[^>]*>)?\s*([^<]+)""")

    fun examKeys(coursePageHtml: String): ExamKeys = ExamKeys(
        examEnc = hiddenValue(coursePageHtml, "examEnc"),
        openc = hiddenValue(coursePageHtml, "openc")
    )

    /** 认得出考试列表页才算抓取成功；登录页、验证页、改版页面都进到这里返回 false。 */
    fun isExamListPage(html: String): Boolean = html.contains("class=\"ulDiv\"")

    fun parseExams(
        html: String,
        course: Course,
        color: ColorPair,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Work> {
        val list = Regex("""<div class="ulDiv"[^>]*>([\s\S]*?)(?:<div class="page"|$)""")
            .find(html)?.groupValues?.get(1) ?: html
        return listItem.findAll(list).mapNotNull { match ->
            val item = match.groupValues[1]
            if (!item.contains("考试时间")) return@mapNotNull null
            val title = titleOf(item) ?: return@mapNotNull null
            val range = timeRange.find(item) ?: return@mapNotNull null
            val startText = range.groupValues[1].trim()
            val start = parseClock(startText, zone) ?: return@mapNotNull null
            val end = parseClock(range.groupValues[2].trim(), zone) ?: return@mapNotNull null
            Work(
                workId = "ks_${course.courseId}_${(title + startText).hashCode().toUInt()}",
                courseId = course.courseId,
                courseName = course.name,
                title = title,
                status = statusOf(item),
                startTs = start,
                endTs = end,
                colorBg = color.bg,
                colorText = color.text,
                source = Work.SOURCE_EXAM
            )
        }.distinctBy { it.workId }.toList()
    }

    private fun titleOf(item: String): String? {
        val paragraph = Regex("""<p[^>]*>([\s\S]*?)</p>""").find(item)?.groupValues?.get(1) ?: return null
        val raw = titleText.find(paragraph)?.groupValues?.get(1)
            ?: anchorText.find(paragraph)?.groupValues?.get(1)
            ?: return null
        return unescape(raw).trim().takeIf { it.isNotEmpty() }
    }

    private fun statusOf(item: String): String =
        unescape(stateText.find(item)?.groupValues?.get(1).orEmpty()).trim()

    private fun parseClock(text: String, zone: ZoneId): Long? = runCatching {
        val parsed = try {
            LocalDateTime.parse(text, clock)
        } catch (_: Exception) {
            LocalDateTime.parse(text, clockWithSeconds)
        }
        parsed.atZone(zone).toInstant().toEpochMilli()
    }.getOrNull()

    private fun unescape(text: String): String = text
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")

    private fun hiddenValue(html: String, id: String): String {
        val before = Regex("""<input[^>]*id=["']?$id["']?[^>]*value=["']([^"']*)["']""", RegexOption.IGNORE_CASE)
        before.find(html)?.let { return it.groupValues[1] }
        val after = Regex("""<input[^>]*value=["']([^"']*)["'][^>]*id=["']?$id["']?""", RegexOption.IGNORE_CASE)
        return after.find(html)?.groupValues?.get(1).orEmpty()
    }
}
