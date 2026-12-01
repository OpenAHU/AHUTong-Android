package com.ahu.ahutong.data.schedule

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 换取接口把载荷包在 `schedule` 里；这条钉住响应信封与 decode 的衔接。 */
class ScheduleShareFetchedTest {

    @Test
    fun `server envelope decodes into a usable schedule`() {
        val json = """
            {"schedule":{"v":1,"courses":[{"n":"数据结构","w":2,"s":1,"e":2,"ws":[1,2,3],
            "t":"陈晓东","l":"博学北楼C401"}],"semester":"2026-2027-1",
            "term":"2026-2027-1","startDate":"2026-09-07"},"expiresIn":1799}
        """.trimIndent()
        val fetched = Gson().fromJson(json, ScheduleShareFetched::class.java)
        assertEquals(1799, fetched.expiresIn)
        assertNotNull(fetched.schedule)
        val decoded = ScheduleShareCodec.decode(fetched.schedule!!)
        assertNotNull(decoded)
        assertEquals("2026-2027-1", decoded!!.semester)
        assertEquals(1, decoded.courses.size)
        assertTrue(decoded.courses.single().isSharedCourse())
        assertEquals(listOf(1, 2, 3), decoded.courses.single().weekIndexes)
    }
}
