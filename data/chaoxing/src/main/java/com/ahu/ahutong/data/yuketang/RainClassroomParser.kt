package com.ahu.ahutong.data.yuketang

import com.ahu.ahutong.data.xuexiaotong.CourseColors
import com.ahu.ahutong.data.xuexiaotong.Work
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** 雨课堂接口 JSON → 作业。只做解析与取舍，不碰网络。 */
object RainClassroomParser {

    private const val LEAF_HOMEWORK = 6

    data class RainCourse(
        val name: String,
        val classroomId: Long,
        val sign: String,
        val universityId: Long,
        val term: Long
    )

    /** 课程列表接口把历年课程全部返回，只留最新学期。 */
    fun latestTermCourses(courses: List<RainCourse>): List<RainCourse> {
        val term = courses.maxOfOrNull { it.term } ?: return emptyList()
        return courses.filter { it.term == term }
    }

    fun parseCourses(data: JsonObject): List<RainCourse> =
        data.array("list").mapNotNull { element ->
            val item = element as? JsonObject ?: return@mapNotNull null
            val info = item["course"] as? JsonObject
            val classroomId = item.long("classroom_id") ?: return@mapNotNull null
            if (classroomId <= 0) return@mapNotNull null
            RainCourse(
                name = info?.string("name") ?: item.string("name").orEmpty(),
                classroomId = classroomId,
                sign = item.string("university_course_series_id").orEmpty(),
                universityId = info?.long("university_id") ?: 0L,
                term = item.long("term") ?: 0L
            )
        }

    fun homeworkFromChapterTree(data: JsonObject, course: RainCourse, nowMillis: Long): List<Work> {
        val colors = CourseColors.byCourseId(course.sign.ifEmpty { course.name })
        val works = mutableListOf<Work>()

        fun visit(node: JsonObject) {
            val nested = node.array("leaf_list")
            if (nested.isNotEmpty()) {
                nested.forEach { (it as? JsonObject)?.let(::visit) }
                return
            }
            homeworkLeaf(node, course.name, colors.bg, colors.text, nowMillis)?.let(works::add)
        }

        data.array("course_chapter").forEach { chapter ->
            (chapter as? JsonObject)?.array("section_leaf_list")?.forEach { section ->
                (section as? JsonObject)?.let(::visit)
            }
        }
        return works.distinctBy { it.workId }
    }

    /**
     * 只收「作业」且「截止在未来、未批阅、未锁定、对学生可见」的节点：
     * 已批阅即已交，锁定的还未开放，考试节点（leaf_type=5）不进日历。
     */
    private fun homeworkLeaf(
        leaf: JsonObject,
        courseName: String,
        colorBg: String,
        colorText: String,
        nowMillis: Long
    ): Work? {
        if (leaf.int("leaf_type") != LEAF_HOMEWORK) return null
        if (leaf.bool("is_assessed") || leaf.bool("is_locked")) return null
        if (leaf["is_show"]?.let { it as? JsonPrimitive }?.booleanOrNull == false) return null
        val deadline = leaf.long("score_deadline") ?: 0L
        if (deadline <= nowMillis) return null
        val id = leaf.long("id") ?: return null
        return Work(
            workId = "ykt_$id",
            courseName = courseName,
            title = leaf.string("name").orEmpty(),
            startTs = leaf.long("start_time")?.takeIf { it > 0L },
            endTs = deadline,
            colorBg = colorBg,
            colorText = colorText,
            source = Work.SOURCE_YUKETANG
        )
    }

    private fun JsonObject.array(key: String): JsonArray = this[key] as? JsonArray ?: JsonArray(emptyList())

    private fun JsonObject.primitive(key: String): JsonPrimitive? =
        (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }

    private fun JsonObject.string(key: String): String? = primitive(key)?.content

    private fun JsonObject.long(key: String): Long? =
        primitive(key)?.let { it.longOrNull ?: it.doubleOrNull?.toLong() }

    private fun JsonObject.int(key: String): Int? =
        primitive(key)?.let { it.longOrNull?.toInt() ?: it.doubleOrNull?.toInt() }

    private fun JsonObject.bool(key: String): Boolean = primitive(key)?.booleanOrNull == true
}
