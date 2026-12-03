package com.ahu.ahutong.data.exam

import com.ahu.ahutong.data.grade.ExamPredictionSnapshot
import com.ahu.ahutong.data.grade.PredictedExam
import com.google.gson.annotations.SerializedName

/** 服务端静态 JSON 的 wire 契约（snake_case）；只在 :app 内解析。 */
data class ExamPredictionWire(
    @SerializedName("schema_version")
    val schemaVersion: Int = 0,
    val semester: String? = null,
    @SerializedName("generated_at")
    val generatedAt: String? = null,
    val window: Window? = null,
    val complete: Boolean? = null,
    val missing: List<String>? = null,
    val courses: List<Course>? = null
) {
    data class Window(val start: String? = null, val end: String? = null)

    data class Course(
        val code: String? = null,
        @SerializedName("base_code")
        val baseCode: String? = null,
        val name: String? = null,
        val date: String? = null,
        val start: String? = null,
        val end: String? = null
    )

    fun toSnapshot(): ExamPredictionSnapshot = ExamPredictionSnapshot(
        schemaVersion = schemaVersion,
        semester = semester,
        generatedAt = generatedAt,
        window = window?.let { ExamPredictionSnapshot.Window(it.start, it.end) },
        complete = complete ?: false,
        missing = missing,
        courses = courses.orEmpty().mapNotNull { course ->
            val code = course.code?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val date = course.date?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            PredictedExam(
                code = code,
                baseCode = course.baseCode?.trim()?.takeIf { it.isNotEmpty() },
                name = course.name,
                date = date,
                start = course.start,
                end = course.end
            )
        }
    )
}
