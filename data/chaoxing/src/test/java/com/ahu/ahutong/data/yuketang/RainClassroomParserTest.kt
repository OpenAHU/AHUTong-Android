package com.ahu.ahutong.data.yuketang

import com.ahu.ahutong.data.xuexiaotong.Work
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

class RainClassroomParserTest {

    /** 2026-09-21 前后：样本里的未来截止都在它之后，过期样本在它之前。 */
    private val now = 1_790_000_000_000L
    private val json = Json { ignoreUnknownKeys = true }

    private val courses = """
        {"list":[
          {"term":202601,"name":"2026秋-2024级计算机科学与技术2班",
           "university_course_series_id":"202601-202620271-ZX36104.002","classroom_id":26018740,
           "course":{"name":"计算机图形学","university_id":3193,"id":1835170}},
          {"term":202502,"name":"往期班级","university_course_series_id":"202502-OLD.004",
           "classroom_id":24117996,"course":{"name":"计算机组成与体系结构（一）","university_id":3193,"id":9}},
          {"term":202601,"name":"缺课堂号的脏数据","classroom_id":0,"course":{"name":"x"}}
        ]}
    """.trimIndent()

    private val chapterTree = """
        {"course_chapter":[
          {"name":"第一章","section_leaf_list":[
            {"id":1,"name":"视频"},
            {"id":51685229,"leaf_type":6,"name":"计算机图形学大作业","is_assessed":false,"is_locked":false,
             "is_show":true,"start_time":1794796946000,"score_deadline":1797177599000},
            {"id":2,"leaf_type":6,"name":"已批阅","is_assessed":true,"is_locked":false,"is_show":true,
             "score_deadline":1797177599000},
            {"id":3,"leaf_type":6,"name":"已锁定","is_assessed":false,"is_locked":true,"is_show":true,
             "score_deadline":1797177599000},
            {"id":4,"leaf_type":6,"name":"已过期","is_assessed":false,"is_locked":false,"is_show":true,
             "score_deadline":1785513599000},
            {"id":7,"leaf_type":6,"name":"已隐藏","is_assessed":false,"is_locked":false,"is_show":false,
             "score_deadline":1797177599000},
            {"id":8,"leaf_type":6,"name":"未设截止","is_assessed":false,"is_locked":false,"is_show":true,
             "score_deadline":0}
          ]},
          {"name":"第二章","section_leaf_list":[
            {"id":100,"name":"小节","leaf_list":[
              {"id":48249486,"leaf_type":5,"name":"Test-Chapter1","is_assessed":false,"is_locked":false,
               "start_time":1790413286000,"score_deadline":1801411199000},
              {"id":48249485,"leaf_type":6,"name":"Assignment-Chapter 1","is_assessed":false,"is_locked":false,
               "is_show":true,"start_time":1788940019000,"score_deadline":1801411199000}
            ]}
          ]}
        ]}
    """.trimIndent()

    @Test
    fun `courses keep the latest term only and drop rows without a classroom`() {
        val parsed = RainClassroomParser.parseCourses(json.parseToJsonElement(courses) as JsonObject)

        assertEquals(2, parsed.size)
        val latest = RainClassroomParser.latestTermCourses(parsed)

        val course = latest.single()
        assertEquals("计算机图形学", course.name)
        assertEquals(26018740L, course.classroomId)
        assertEquals("202601-202620271-ZX36104.002", course.sign)
        assertEquals(3193L, course.universityId)
    }

    @Test
    fun `only homework due in the future and not yet assessed reaches the calendar`() {
        val course = RainClassroomParser.latestTermCourses(
            RainClassroomParser.parseCourses(json.parseToJsonElement(courses) as JsonObject)
        ).single()

        val works = RainClassroomParser.homeworkFromChapterTree(
            json.parseToJsonElement(chapterTree) as JsonObject, course, now
        )

        assertEquals(listOf("ykt_51685229", "ykt_48249485"), works.map { it.workId })
        assertEquals(
            listOf("计算机图形学大作业", "Assignment-Chapter 1"),
            works.map { it.title }
        )
        // 考试、已批阅、已锁定、已过期、已隐藏、未设截止的节点都不进日历
    }

    @Test
    fun `a homework keeps its course, times and source`() {
        val course = RainClassroomParser.latestTermCourses(
            RainClassroomParser.parseCourses(json.parseToJsonElement(courses) as JsonObject)
        ).single()

        val work = RainClassroomParser.homeworkFromChapterTree(
            json.parseToJsonElement(chapterTree) as JsonObject, course, now
        ).first()

        assertEquals("计算机图形学", work.courseName)
        assertEquals(1794796946000L, work.startTs)
        assertEquals(1797177599000L, work.endTs)
        assertEquals(Work.SOURCE_YUKETANG, work.source)
        assertTrue(work.isFromYuketang)
        assertFalse(work.isDone)
        assertEquals("", work.detailUrl)
    }

    @Test
    fun `an empty or differently shaped chapter tree yields nothing`() {
        val course = RainClassroomParser.RainCourse("课", 1L, "s", 1L, 1L)

        assertTrue(RainClassroomParser.homeworkFromChapterTree(JsonObject(emptyMap()), course, now).isEmpty())
        assertTrue(RainClassroomParser.homeworkFromChapterTree(json.parseToJsonElement("""{"course_chapter":[]}""") as JsonObject, course, now).isEmpty())
        assertEquals(emptyList(), RainClassroomParser.parseCourses(JsonObject(emptyMap())))
        assertEquals(emptyList(), RainClassroomParser.latestTermCourses(emptyList()))
    }

    @Test
    fun `works cached before the source field existed still read as chaoxing`() {
        val storeJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        val legacy = storeJson.decodeFromString<Work>("""{"workId":"1","title":"旧缓存"}""")
        val roundTrip = storeJson.decodeFromString<Work>(
            storeJson.encodeToString(Work.serializer(), Work(workId = "ykt_1", source = Work.SOURCE_YUKETANG))
        )

        assertEquals(Work.SOURCE_CHAOXING, legacy.source)
        assertFalse(legacy.isFromYuketang)
        assertEquals(Work.SOURCE_YUKETANG, roundTrip.source)
        assertNull(legacy.endTs)
    }
}
