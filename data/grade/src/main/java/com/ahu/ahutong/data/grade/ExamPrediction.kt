package com.ahu.ahutong.data.grade

import com.ahu.ahutong.core.common.AhuResult

/**
 * 教务已排考场、但个人排考尚未公布时，按课程号推断出的考试时段。
 *
 * 数据来自服务端每天聚合的静态 JSON（教室占用里 activityType == Exam 的记录），
 * 只有日期与时段，没有考场与座位；同一门课同一天可能有多个批次。
 */
data class PredictedExam(
    val code: String,
    val baseCode: String?,
    val name: String?,
    val date: String,
    val start: String?,
    val end: String?
)

/** 服务端产物；字段都可能缺省，读取方必须容忍 null。 */
data class ExamPredictionSnapshot(
    val schemaVersion: Int = 0,
    val semester: String? = null,
    val generatedAt: String? = null,
    val window: Window? = null,
    val complete: Boolean = false,
    val missing: List<String>? = null,
    val courses: List<PredictedExam>? = null
) {
    data class Window(val start: String? = null, val end: String? = null)

    val items: List<PredictedExam> get() = courses.orEmpty()

    companion object {
        const val VERSION = 1
    }
}

/** 预测数据的出站端口；实现（HTTP + 缓存）留在 :app。 */
interface ExamPredictionSource {

    /** 本机缓存的最近一份产物；没有则 null。 */
    fun cached(): ExamPredictionSnapshot?

    /** 缓存写入时间（epoch millis）；0 表示从没取过。 */
    fun cachedAt(): Long

    suspend fun fetch(): AhuResult<ExamPredictionSnapshot>
}

/**
 * 本人课表的一门课。教务课表并不总给课程号：没有号的课只能退化为按课程名匹配。
 */
data class OwnCourse(
    val code: String?,
    val name: String
)

/**
 * 本人课表的课程集合。
 *
 * 课表主链路（Rust SDK / 本地缓存）只有 lessonId，没有课程号；实现方负责在需要时向教务
 * 本科接口补齐一次，并按学期缓存。
 */
interface ExamCourseCodeSource {

    suspend fun courses(semester: String?): List<OwnCourse>
}

object ExamPredictionRefreshPolicy {

    const val INTERVAL_MS = 6 * 60 * 60 * 1_000L

    fun shouldRefresh(cachedAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean =
        cachedAtMillis <= 0L || nowMillis < cachedAtMillis || nowMillis - cachedAtMillis >= INTERVAL_MS
}

/** 预测时段 ↔ 本人课表：课程号大小写归一，同时比 code 与 baseCode；无课程号的课按课程名兜底。 */
object ExamPredictionMatcher {

    fun match(
        snapshot: ExamPredictionSnapshot?,
        semester: String?,
        ownCourses: Collection<OwnCourse>
    ): List<PredictedExam> {
        if (snapshot == null || snapshot.schemaVersion != ExamPredictionSnapshot.VERSION) return emptyList()
        val snapshotSemester = snapshot.semester
        if (!semester.isNullOrBlank() && !snapshotSemester.isNullOrBlank() && semester != snapshotSemester) {
            return emptyList()
        }
        val codes = ownCourses.mapNotNull { normalize(it.code) }.toSet()
        val names = ownCourses.mapNotNull { normalizeName(it.name) }.toSet()
        if (codes.isEmpty() && names.isEmpty()) return emptyList()
        return snapshot.items
            .filter { exam ->
                normalize(exam.code) in codes ||
                    (exam.baseCode?.let(::normalize) in codes) ||
                    normalizeName(exam.name) in names
            }
            .sortedWith(compareBy({ it.date }, { it.start.orEmpty() }, { it.code }))
    }

    private val CODE_TOKEN = Regex("[A-Z]{2}\\d{5}(?:-\\d+)?")

    /** 大写归一并从 `202620271-GG61115.026` 这类写法里抠出课程号。 */
    fun normalize(code: String?): String? {
        val raw = code?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: return null
        return CODE_TOKEN.find(raw)?.value ?: raw
    }

    fun normalizeName(name: String?): String? =
        name?.filterNot { it.isWhitespace() }?.takeIf { it.isNotEmpty() }
}
