package com.ahu.ahutong.core.plugin

/** Optional API 2 extension. Existing API 1 plugins need no new methods. */
interface PluginServices {
    fun <T : Any> service(type: Class<T>): T?
    fun granted(capability: PluginCapability): Boolean
}

fun interface PluginImagePicker {
    fun pick(callback: PluginUriCallback)
}

interface PluginScheduleService {
    fun read(callback: PluginScheduleCallback)
}

fun interface PluginScheduleCallback {
    /** Null means no accessible snapshot. An empty list is a valid empty semester. */
    fun onResult(courses: List<PluginCourse>?)
}

class PluginCourse(val name: String, val room: String, val weekday: Int, val section: Int)

/** Local snapshots only. Null means unavailable; an empty list is a valid snapshot. */
fun interface PluginExamService {
    fun read(callback: PluginExamCallback)
}

fun interface PluginExamCallback {
    fun onResult(exams: List<PluginExam>?)
}

class PluginExam(val course: String, val time: String, val room: String)

fun interface PluginGradeService {
    fun read(callback: PluginGradeCallback)
}

fun interface PluginGradeCallback {
    fun onResult(grades: List<PluginGrade>?)
}

class PluginGrade(
    val schoolYear: String,
    val term: String,
    val course: String,
    val score: String,
    val credit: String,
    val gradePoint: String
)
