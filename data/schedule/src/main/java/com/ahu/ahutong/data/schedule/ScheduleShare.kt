package com.ahu.ahutong.data.schedule

import com.ahu.ahutong.data.model.Course
import java.io.IOException

/**
 * 课表分享载荷：经安大通服务器内存中转，30 分钟有效。
 * 字段名刻意短；[v] 是格式版本，接收端据此决定怎么解。
 */
data class ScheduleSharePayload(
    val v: Int = VERSION,
    val semester: String? = null,
    val term: String? = null,
    val startDate: String? = null,
    val courses: List<ScheduleShareCourse> = emptyList()
) {
    companion object {
        const val VERSION = 1
    }
}

/** 一条上课时间片：星期 [w]、起始节 [s]、节数 [e]、周次 [ws]；其余可选。 */
data class ScheduleShareCourse(
    val n: String,
    val w: Int,
    val s: Int,
    val e: Int,
    val ws: List<Int>,
    val t: String? = null,
    val l: String? = null,
    val x: String? = null,
    val c: String? = null,
    val sd: String? = null,
    val id: String? = null
)

/** 课表分享的出站端口：实现留在 :app（Retrofit + 匿名 token），feature 只见接口。 */
interface ScheduleSharePort {

    /** @return 8 位分享码；当日次数用完抛 [ScheduleShareLimitException]，其余失败抛 [IOException]。 */
    suspend fun createShare(payload: ScheduleSharePayload): String
}

class ScheduleShareLimitException : IOException("daily share limit reached")

/** 课表 → 分享载荷。只做搬运与清洗，不改任何时间语义。 */
object ScheduleShareCodec {

    const val MAX_NAME = 60
    const val MAX_TEXT = 120
    const val MAX_WEEK = 30
    const val MAX_SECTION = 20

    fun encode(
        semester: SemesterKey?,
        term: String?,
        startDate: String?,
        courses: List<Course>
    ): ScheduleSharePayload? {
        val entries = courses.mapNotNull(::encodeCourse)
        if (entries.isEmpty()) return null
        return ScheduleSharePayload(
            semester = clean(semester?.raw, 32),
            term = clean(term, 64),
            startDate = clean(startDate, 32),
            courses = entries
        )
    }

    fun encodeCourse(course: Course): ScheduleShareCourse? {
        val name = clean(course.name, MAX_NAME) ?: return null
        val weekday = course.weekday?.takeIf { it in 1..7 } ?: return null
        val start = course.startTime?.takeIf { it in 1..MAX_SECTION } ?: return null
        val length = course.length?.takeIf { it in 1..MAX_SECTION } ?: return null
        val weeks = (course.weekIndexes ?: emptyList())
            .filter { it in 1..MAX_WEEK }
            .distinct()
            .sorted()
            .ifEmpty {
                val first = course.startWeek
                val last = course.endWeek
                if (first != null && last != null && first in 1..MAX_WEEK && last in first..MAX_WEEK) {
                    (first..last).toList()
                } else {
                    emptyList()
                }
            }
            .ifEmpty { return null }
        return ScheduleShareCourse(
            n = name,
            w = weekday,
            s = start,
            e = length,
            ws = weeks,
            t = clean(course.teacher, MAX_TEXT),
            l = clean(course.location, MAX_TEXT),
            x = clean(course.extra, MAX_TEXT),
            c = clean(course.clockRange, 20),
            sd = clean(course.singleDouble, 10),
            id = clean(course.courseId, 64)
        )
    }

    private fun clean(value: String?, max: Int): String? = value
        ?.filterNot { it.isISOControl() }
        ?.trim()
        ?.take(max)
        ?.takeIf { it.isNotBlank() }
}
