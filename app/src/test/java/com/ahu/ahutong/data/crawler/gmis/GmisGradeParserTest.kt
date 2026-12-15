package com.ahu.ahutong.data.crawler.gmis

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GmisGradeParserTest {
    @Test
    fun groupsPublishedCoursesByOrdinalAndPreservesScoreText() {
        val grade = parse(
            """
            {
              "xwklist": [
                {"xxxq": 1, "kcbh": "D01", "kcmc": "研究方法", "kcxf": 2.5, "cj": "优秀"}
              ],
              "fxwklist": [
                {"xxxq": "2", "kcbh": "E01", "kcmc": "数据分析", "kcxf": 1.5, "cj": 90},
                {"xxxq": 1, "kcbh": "E02", "kcmc": "写作", "kcxf": 1, "cj": "合格"}
              ],
              "pyjhxwklist": [{"xxxq": 3, "kcmc": "培养计划课程", "kcxf": 3}]
            }
            """.trimIndent()
        )

        assertEquals("5", grade.totalCredit)
        assertNull(grade.totalGradePointAverage)
        assertEquals(listOf("2", "1"), grade.termGradeList.map { it.term })
        val (second, first) = grade.termGradeList
        assertEquals("90", second.gradeList.single().grade)
        assertEquals("3.5", first.termTotalCredit)
        assertEquals(listOf("优秀", "合格"), first.gradeList.map { it.grade })
        assertEquals(listOf("学位课", "非学位课"), first.gradeList.map { it.courseNature })
        assertNull(first.gradeList.first().gradePoint)
    }

    @Test
    fun acceptsEmptyCourseLists() {
        val grade = parse("""{"xwklist":[],"fxwklist":[]}""")
        assertEquals(emptyList<Any>(), grade.termGradeList)
        assertEquals("0", grade.totalCredit)
    }

    @Test(expected = GmisProtocolException::class)
    fun malformedPayloadDoesNotMasqueradeAsEmptyGrades() {
        parse("""{"xwklist":[]}""")
    }

    private fun parse(json: String) = GmisGradeParser.parse(JsonParser.parseString(json))
}
