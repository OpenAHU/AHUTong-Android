package com.ahu.ahutong.ui.state

import com.ahu.ahutong.data.crawler.CrawlerDataSource
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.grade.ExamCourseCodeSource
import com.ahu.ahutong.data.grade.OwnCourse
import com.ahu.ahutong.data.model.Course
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 本人课表课程（课程号 + 名称）。
 *
 * 主课表链路（Rust SDK / 本地缓存）只有 lessonId 和名称；课程号需要向教务本科接口补一次。
 * 教务并不总给课程号，没号的课保留名称，匹配时按名称兜底。
 */
@Singleton
class RepositoryExamCourseCodeSource @Inject constructor() : ExamCourseCodeSource {

    override suspend fun courses(semester: String?): List<OwnCourse> = withContext(Dispatchers.IO) {
        if (semester.isNullOrBlank()) return@withContext emptyList()
        AHUCache.getExamCourses(semester)?.takeIf { it.isNotEmpty() }?.let { return@withContext it }

        val fromCache = AHUCache.getSchedule(semester).orEmpty().toOwnCourses()
        if (fromCache.any { !it.code.isNullOrBlank() }) {
            AHUCache.saveExamCourses(semester, fromCache)
            return@withContext fromCache
        }

        val fetched = try {
            CrawlerDataSource().getSchedule()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val courses = fetched?.valueOrNull().orEmpty().toOwnCourses()
        if (courses.isNotEmpty()) {
            AHUCache.saveExamCourses(semester, courses)
            return@withContext courses
        }
        fromCache
    }

    private fun List<Course>.toOwnCourses(): List<OwnCourse> = mapNotNull { course ->
        val name = course.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        OwnCourse(
            code = course.courseCode?.trim()?.takeIf { it.isNotEmpty() },
            name = name
        )
    }.distinctBy { it.code ?: it.name }
}
