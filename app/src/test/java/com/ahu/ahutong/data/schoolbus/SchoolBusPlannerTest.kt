package com.ahu.ahutong.data.schoolbus

import com.ahu.ahutong.data.crawler.model.adwnh.SchoolBusStop
import com.ahu.ahutong.data.crawler.model.adwnh.SchoolBusTrip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 语料 = 2026-12-02 接口快照（T1~T16），remark 原文照抄。 */
class SchoolBusPlannerTest {

    private fun trip(id: String, from: String, time: String, remark: String?, to: String) = SchoolBusTrip(
        routeId = id, departureCampus = from, departureTime = time, remark = remark,
        detils = listOf(SchoolBusStop(campusName = to))
    )

    private val trips = listOf(
        trip("1", "磬苑", "06:55", "线路1：途经龙河", "江淮"),
        trip("2", "磬苑", "17:10", "线路5：途经龙河（节假日停开）", "江淮"),
        trip("3", "磬苑", "18:30", null, "江淮"),
        trip("4", "磬苑", "20:30", null, "江淮"),
        trip("5", "龙河", "07:00", "线路3：途经磬苑", "金寨路"),
        trip("6", "龙河", "08:10", "环线1：途经江淮、磬苑（周末、节假日及寒暑假期间停开）", "金寨路"),
        trip("7", "龙河", "11:50", "环线3：途经江淮、磬苑（周末、节假日及寒暑假期间停开）", "金寨路"),
        trip("8", "龙河", "13:00", "环线2：途经江淮、磬苑（周末、节假日及寒暑假期间停开）", "金寨路"),
        trip("9", "龙河", "17:40", "线路2", "磬苑"),
        trip("10", "金寨路", "08:00", "环线3：途经磬苑（周末、节假日及寒暑假期间停开）", "龙河"),
        trip("11", "金寨路", "11:30", "环线1：途经磬苑、江淮（周末、节假日及寒暑假期间停开）", "龙河"),
        trip("12", "金寨路", "12:50", "环线4：途经磬苑、江淮（周末、节假日及寒暑假期间停开）", "龙河"),
        trip("13", "金寨路", "15:40", "环线2：途经磬苑、江淮（周末、节假日及寒暑假期间停开）", "龙河"),
        trip("14", "金寨路", "17:30", "线路4：途经磬苑", "龙河"),
        trip("15", "江淮", "07:00", null, "磬苑"),
        trip("16", "江淮", "17:30", "环线4：途经龙河、磬苑（周末、节假日、寒暑假期间停开）", "金寨路"),
    )

    @Test
    fun `remark is split into line name, ordered via stops and stop rule`() {
        val one = SchoolBusPlanner.parseRemark("线路1：途经龙河")
        assertEquals("线路1", one.lineName); assertEquals(listOf("龙河"), one.via); assertEquals("", one.stopRule)
        val loop = SchoolBusPlanner.parseRemark("环线1：途经江淮、磬苑（周末、节假日及寒暑假期间停开）")
        assertEquals("环线1", loop.lineName); assertEquals(listOf("江淮", "磬苑"), loop.via)
        assertEquals("周末、节假日及寒暑假期间停开", loop.stopRule)
        val bare = SchoolBusPlanner.parseRemark("线路2")
        assertEquals("线路2", bare.lineName); assertTrue(bare.via.isEmpty()); assertEquals("", bare.stopRule)
        val none = SchoolBusPlanner.parseRemark(null)
        assertEquals("", none.lineName); assertTrue(none.via.isEmpty()); assertEquals("", none.stopRule)
    }

    @Test
    fun `every trip becomes a directed chain in text order`() {
        val lines = SchoolBusPlanner.parse(trips)
        assertEquals(16, lines.size)
        assertEquals(listOf("磬苑", "龙河", "江淮"), lines[0].chain)
        assertEquals(listOf("龙河", "江淮", "磬苑", "金寨路"), lines[5].chain)
        assertEquals(listOf("金寨路", "磬苑", "江淮", "龙河"), lines[10].chain)
        assertEquals(listOf("江淮", "龙河", "磬苑", "金寨路"), lines[15].chain)
        assertEquals(listOf("磬苑", "江淮"), lines[2].chain)
        assertEquals(6 * 60 + 55, lines[0].departMinutes)
        assertEquals(listOf("磬苑", "龙河", "江淮", "金寨路"), SchoolBusPlanner.campuses(lines))
    }

    @Test
    fun `origin to destination keeps only trips where origin precedes destination`() {
        val lines = SchoolBusPlanner.parse(trips)
        val toLonghe = SchoolBusPlanner.matches(lines, "磬苑", "龙河", nowMinutes = 0, weekend = false)
        // 磬苑上车不只能坐磬苑发车的两班：金寨路回程的环线都先经磬苑再到龙河
        assertEquals(listOf("06:55", "08:00", "11:30", "12:50", "15:40", "17:10", "17:30"), toLonghe.map { it.line.departureTime })
        assertEquals(listOf("磬苑", "途经磬苑", "途经磬苑", "途经磬苑", "途经磬苑", "磬苑", "途经磬苑"), toLonghe.map { it.boardedAt })

        val toJinzhai = SchoolBusPlanner.matches(lines, "磬苑", "金寨路", nowMinutes = 0, weekend = false)
        assertEquals(listOf("07:00", "08:10", "11:50", "13:00", "17:30"), toJinzhai.map { it.line.departureTime })
        assertTrue(toJinzhai.all { it.boardedAt == "途经磬苑" })

        assertTrue(SchoolBusPlanner.matches(lines, "龙河", "磬苑", 0, false).any { it.line.departureTime == "17:40" })
        assertTrue(SchoolBusPlanner.matches(lines, "龙河", "江淮", 0, false).none { it.line.departureTime == "07:00" })
        assertTrue(SchoolBusPlanner.matches(lines, "龙河", "龙河", 0, false).isEmpty())
        assertTrue(SchoolBusPlanner.matches(lines, null, "龙河", 0, false).isEmpty())
    }

    @Test
    fun `past and weekend-stopped trips are greyed and pushed back in time order`() {
        val lines = SchoolBusPlanner.parse(trips)
        val weekday = SchoolBusPlanner.matches(lines, "磬苑", "江淮", nowMinutes = 18 * 60, weekend = false)
        assertEquals(listOf("18:30", "20:30", "06:55", "11:30", "12:50", "15:40", "17:10"), weekday.map { it.line.departureTime })
        assertEquals(listOf(false, false, true, true, true, true, true), weekday.map { it.greyed })

        val weekend = SchoolBusPlanner.matches(lines, "龙河", "金寨路", nowMinutes = 0, weekend = true)
        assertEquals(listOf("07:00", "08:10", "11:50", "13:00", "17:30"), weekend.map { it.line.departureTime })
        assertEquals(listOf(false, true, true, true, true), weekend.map { it.greyed })

        val sameOnWeekday = SchoolBusPlanner.matches(lines, "龙河", "金寨路", nowMinutes = 0, weekend = false)
        assertTrue(sameOnWeekday.none { it.greyed })
    }

    @Test
    fun `json feed keeps the raw body and rejects login redirect`() {
        val raw = """{"code":10000,"msg":"操作成功！","object":[{"routeId":"a","departureCampus":"磬苑","departureTime":"06:55","remark":"线路1：途经龙河","detils":[{"campusName":"江淮","arrivalTime":null}]}]}"""
        val feed = SchoolBusJson.parseFeed(raw)!!
        assertEquals(raw, feed.rawJson)
        assertEquals(1, feed.trips.size)
        assertEquals(listOf("磬苑", "龙河", "江淮"), SchoolBusPlanner.parse(feed.trips).single().chain)
        assertEquals(10000, SchoolBusJson.code(raw))
        assertTrue(SchoolBusJson.isLoginRedirect("<html><body>tologin</body></html>"))
        assertNull(SchoolBusJson.parseFeed("""{"code":10000,"object":null}"""))
        assertNull(SchoolBusJson.parseFeed("not json"))
    }
}
