package com.ahu.ahutong.ui.state

import com.ahu.ahutong.data.grade.PredictedExam
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.model.ExamTimeRange
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

private val examTypeSuffix = Regex("\\([^()]*\\)\\s*$")
private val examClock: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val examClockEnd: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** 预测与正式考试按课程名对齐用的键：去掉所有空白。 */
internal fun courseNameKey(name: String?): String? =
    name?.filterNot { it.isWhitespace() }?.takeIf { it.isNotEmpty() }

/**
 * 本人还能拉到的正式安排：课程键 → 教务给的考试时间。
 * 没有时间的行还没公布；已结束或已经考完的场次（期中、旧学期）不是这场考试的安排，都不算。
 * 同一课程有多场时取最晚的一场。
 */
internal fun confirmedCourseTimes(
    exams: List<Exam>,
    now: LocalDateTime = LocalDateTime.now()
): Map<String, String> = buildMap {
    exams.filter { it.isUpcomingArrangement(now) }
        .groupBy { courseNameKey(it.course?.replace(examTypeSuffix, "")) }
        .forEach { (key, rows) ->
            val latest = rows.map { it.time.orEmpty() }.filter { it.isNotEmpty() }.maxOrNull()
            if (key != null && latest != null) put(key, latest)
        }
}

private fun Exam.isUpcomingArrangement(now: LocalDateTime): Boolean {
    if (finished == true) return false
    val range = ExamTimeRange.parse(time) ?: return false
    return !range.end.isBefore(now)
}

/** 预测页的一条：同课同日合并；[formalTime] 非空表示教务已公布这门课的正式安排。 */
internal data class PredictedExamGroup(
    val name: String,
    val date: String,
    val starts: List<String>,
    val end: String?,
    val formalTime: String? = null
) {
    /** 排序用的开始时刻：已出正式安排取正式时间，否则取最早批次的时刻。 */
    val startTime: String
        get() = formalTime?.substringAfter(' ')?.substringBefore('–') ?: starts.firstOrNull().orEmpty()
}

internal fun groupPredictedExams(
    items: List<PredictedExam>,
    confirmed: Map<String, String> = emptyMap()
): List<PredictedExamGroup> =
    items.groupBy { it.name.orEmpty().trim() to it.date }
        .map { (key, group) ->
            val formal = confirmed[courseNameKey(key.first)]?.let(::formatExamTime)
            PredictedExamGroup(
                name = key.first,
                date = formal?.substringBefore(' ') ?: key.second,
                starts = group.mapNotNull { it.start?.trim()?.takeIf(String::isNotEmpty) }
                    .distinct()
                    .sorted(),
                end = group.mapNotNull { it.end?.trim()?.takeIf(String::isNotEmpty) }.maxOrNull(),
                formalTime = formal
            )
        }
        // 只按时间排：日期、开始时刻、课程名；是否已出正式安排不参与先后。
        .sortedWith(compareBy({ it.date }, { it.startTime }, { it.name }))

/** 预测只承诺日期，同日多批次写「最早 起多批次」；已出正式安排的直接显示正式时间。 */
internal fun PredictedExamGroup.timeText(): String = when {
    formalTime != null -> formalTime
    starts.size > 1 -> "$date ${starts.first()} 起多批次"
    starts.size == 1 -> end?.let { "$date ${starts.first()}–$it" } ?: "$date ${starts.first()}"
    else -> date
}

private fun formatExamTime(raw: String): String? {
    val range = ExamTimeRange.parse(raw) ?: return null
    return "${range.start.format(examClock)}–${range.end.format(examClockEnd)}"
}
