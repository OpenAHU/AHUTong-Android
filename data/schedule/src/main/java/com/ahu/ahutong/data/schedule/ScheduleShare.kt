package com.ahu.ahutong.data.schedule

import com.ahu.ahutong.data.model.Course
import java.io.IOException
import kotlinx.coroutines.flow.StateFlow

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
    val ws: List<Int> = emptyList(),
    val t: String? = null,
    val l: String? = null,
    val x: String? = null,
    val c: String? = null,
    val sd: String? = null,
    val id: String? = null
)

/** `GET /api/schedule-share/{code}` 的响应：载荷包在 [schedule] 里，[expiresIn] 是剩余秒数。 */
data class ScheduleShareFetched(
    val schedule: ScheduleSharePayload? = null,
    val expiresIn: Int? = null
)

/** 导入的他人课表：只读副本，不并入本人的课表、提醒与小组件。 */
data class SharedSchedule(
    val semester: String,
    val term: String?,
    val startDate: String?,
    val courses: List<Course>
)

/** 导入的课表 + 「并列课表」开关；两者一起持久化，删除课表时开关随之消失。 */
data class SharedScheduleState(
    val schedule: SharedSchedule? = null,
    val overlayEnabled: Boolean = false
)

/** 课表分享的出站端口：实现留在 :app（Retrofit + 匿名 token），feature 只见接口。 */
interface ScheduleSharePort {

    /** @return 8 位分享码；当日次数用完抛 [ScheduleShareLimitException]，其余失败抛 [IOException]。 */
    suspend fun createShare(payload: ScheduleSharePayload): String

    /** @throws ScheduleShareNotFoundException 码不存在或已过期 */
    suspend fun fetchShare(code: String): ScheduleSharePayload
}

class ScheduleShareLimitException : IOException("daily share limit reached")

class ScheduleShareNotFoundException : IOException("share code not found or expired")

interface SharedScheduleStore {

    val state: StateFlow<SharedScheduleState>

    /** 保存导入的课表，并打开并列开关。 */
    suspend fun save(schedule: SharedSchedule)

    suspend fun setOverlayEnabled(enabled: Boolean)

    suspend fun clear()
}

const val SHARED_COURSE_ID_PREFIX = "shared:"

fun Course.isSharedCourse(): Boolean = courseId?.startsWith(SHARED_COURSE_ID_PREFIX) == true

/** 课表 ↔ 分享载荷。只做搬运与清洗，不改任何时间语义。 */
object ScheduleShareCodec {

    const val MAX_NAME = 60
    const val MAX_TEXT = 120
    const val MAX_WEEK = 30
    const val MAX_SECTION = 20

    private val CODE_LENGTH = 8
    private val CODE_RE = Regex("(?<![A-Z0-9])[A-Z0-9]{%d}(?![A-Z0-9])".format(CODE_LENGTH))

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
        val weeks = validWeeks(course.weekIndexes).ifEmpty {
            val first = course.startWeek
            val last = course.endWeek
            if (first != null && last != null && first in 1..MAX_WEEK && last in first..MAX_WEEK) {
                (first..last).toList()
            } else {
                emptyList()
            }
        }
        if (weeks.isEmpty()) return null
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

    /** 载荷 → 只读课表；没有学期或没有任何可用时间片都视为无效。 */
    fun decode(payload: ScheduleSharePayload): SharedSchedule? {
        val semester = clean(payload.semester, 32) ?: return null
        val courses = payload.courses.orEmpty().mapIndexedNotNull { index, entry ->
            val name = clean(entry.n, MAX_NAME) ?: return@mapIndexedNotNull null
            val weekday = entry.w.takeIf { it in 1..7 } ?: return@mapIndexedNotNull null
            val start = entry.s.takeIf { it in 1..MAX_SECTION } ?: return@mapIndexedNotNull null
            val length = entry.e.takeIf { it in 1..MAX_SECTION } ?: return@mapIndexedNotNull null
            val weeks = validWeeks(entry.ws)
            if (weeks.isEmpty()) return@mapIndexedNotNull null
            Course().apply {
                this.name = name
                setWeekday(weekday.toString())
                setStartTime(start.toString())
                setLength(length.toString())
                setStartWeek(weeks.first().toString())
                setEndWeek(weeks.last().toString())
                weekIndexes = weeks
                teacher = clean(entry.t, MAX_TEXT)
                location = clean(entry.l, MAX_TEXT)
                extra = clean(entry.x, MAX_TEXT)
                clockRange = clean(entry.c, 20)
                singleDouble = clean(entry.sd, 10)
                courseId = SHARED_COURSE_ID_PREFIX + (clean(entry.id, 64) ?: index.toString())
            }
        }
        if (courses.isEmpty()) return null
        return SharedSchedule(
            semester = semester,
            term = clean(payload.term, 64),
            startDate = clean(payload.startDate, 32),
            courses = courses
        )
    }

    /** 从粘贴文本里抠分享码：接受整句分享文案或裸码，取最后一个独立的 8 位字母数字串。 */
    fun extractCode(text: String): String? =
        CODE_RE.findAll(text.trim().uppercase()).lastOrNull()?.value

    private fun validWeeks(weeks: List<Int>?): List<Int> =
        weeks.orEmpty().filter { it in 1..MAX_WEEK }.distinct().sorted()

    private fun clean(value: String?, max: Int): String? = value
        ?.filterNot { it.isISOControl() }
        ?.trim()
        ?.take(max)
        ?.takeIf { it.isNotBlank() }
}
