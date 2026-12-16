package com.ahu.ahutong.data.annualreport

import java.io.File
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 给 H5 侧的联调样例：用一份覆盖全部数据口和全部幕的输入跑真实聚合，
 * 把输出写到 build/reports/annual-report/sample-v2.json，随交付转交。
 */
class AnnualReportSampleTest {

    @Test
    fun `a full year of every source is written as the v2 sample`() {
        val monday = LocalDate.of(2026, 2, 23)
        val builder = AnnualReportBuilder(2026, today = LocalDate.of(2026, 12, 20)).apply {
            setPersona(
                StudentFacts("统计学", "大数据与统计学院", "磬苑校区", LocalDate.of(2007, 3, 4), LocalDate.of(2025, 9, 10), "测试中学")
            )
            markCardAvailable()

            // 全年每月都有吃饭，余额随交易起伏；穿插洗澡、超市与充值
            var balance = 8_000L
            val windows = listOf("77-139" to ("榴园食堂" to "榴园食堂一楼"), "77-140" to ("榴园食堂" to "榴园食堂一楼"), "77-201" to ("桔园" to "桔园二楼"))
            fun mealAt(date: LocalDate, hour: Int, minute: Int, fen: Long, terminal: String, place: Pair<String, String>) {
                balance -= fen
                addCardRecord(CardRecord(date.atTime(hour, minute), fen, CardKind.MEAL, balance, terminal, place.first, place.second, "食堂"))
            }
            for (day in 1..300) {
                val date = LocalDate.of(2026, 1, 1).plusDays((day * 1.21).toLong())
                balance += 2_500
                addCardRecord(CardRecord(date.atTime(9, 5), 2500, CardKind.INCOME, balance, "", "", "", "充值"))
                mealAt(date, 7, 40 + day % 20, 300, "77-000", "榴园食堂" to "榴园食堂一楼")        // 早餐不计入窗口
                mealAt(date, 12, 10, 600, windows[day % 3].first, windows[day % 3].second)
                mealAt(date, 17, 50, 800, windows[(day + 1) % 3].first, windows[(day + 1) % 3].second)
                if (day % 9 == 0) addCardRecord(CardRecord(date.atTime(21, 30), 300, CardKind.OTHER_EXPENSE, null, "", "浴室水控", "", "浴室水控"))
                if (day % 13 == 0) mealAt(date, 22, 15, 900, "77-139", windows[0].second)
            }

            setWindowMap(mapOf("77-139" to "一楼麻辣香锅", "77-140" to "榴园二楼面馆", "77-201" to "桔园烧腊"))
            setTimetable(
                listOf(
                    TimetableSemester(
                        "2025-2026-2", monday,
                        listOf(
                            TimetableActivity("高等数学A（二）", 1, "08:00", 1, 2, (1..16).toList(), "磬苑校区 博学北楼"),
                            TimetableActivity("概率论与数理统计A", 2, "10:00", 3, 4, (1..16).toList(), "磬苑校区 博学北楼"),
                            TimetableActivity("大学英语", 3, "19:00", 11, 12, (1..16).toList(), "磬苑校区 文典阁"),
                            TimetableActivity("体育", 6, "10:00", 3, 4, (1..8).toList(), "磬苑校区 西体育场")
                        )
                    ),
                    TimetableSemester(
                        "2026-2027-1", LocalDate.of(2026, 9, 7),
                        listOf(
                            TimetableActivity("数字电路与逻辑设计", 1, "08:00", 1, 2, (1..16).toList(), "磬苑校区 博学北楼"),
                            TimetableActivity("电子线路", 4, "14:00", 6, 8, (1..16).toList(), "磬苑校区 文典阁"),
                            TimetableActivity("马克思主义基本原理", 5, "19:00", 11, 12, (1..16).toList(), "磬苑校区 博学北楼")
                        )
                    )
                )
            )
            // 三个学期的考试都在 2026 年内：1 月期末、5 月期中、7 月期末、11 月期中，外加 12 月底两场
            val exams = mutableListOf<ExamRecord>()
            val rooms = listOf("磬苑校区-博学楼-博学楼A101", "磬苑校区-博学楼-博学楼B203", "磬苑校区-文典阁-文典阁201", "磬苑校区-文典阁-文典阁305")
            listOf(
                Triple(1, 12, listOf(8 to 0)), Triple(1, 14, listOf(14 to 0)), Triple(1, 16, listOf(9 to 0)), Triple(1, 18, listOf(14 to 0)),
                Triple(5, 17, listOf(10 to 20)), Triple(5, 20, listOf(14 to 0)), Triple(5, 23, listOf(8 to 0)),
                Triple(7, 6, listOf(13 to 40)), Triple(7, 7, listOf(10 to 20)), Triple(7, 8, listOf(19 to 0)), Triple(7, 9, listOf(8 to 0)),
                Triple(11, 7, listOf(16 to 0)), Triple(11, 8, listOf(16 to 0)), Triple(11, 14, listOf(8 to 0)), Triple(11, 15, listOf(19 to 0)),
                Triple(12, 28, listOf(14 to 0)), Triple(12, 30, listOf(9 to 0))
            ).forEachIndexed { index, (month, day, starts) ->
                starts.forEach { (hour, minute) ->
                    val begin = LocalDateTime.of(2026, month, day, hour, minute)
                    exams += ExamRecord("课程${index + 1}", begin, begin.plusMinutes(100), rooms[index % rooms.size], if (index % 5 == 3) "7号" else (1 + index % 20).toString())
                }
            }
            setExams(exams)
            // 40 次点名，从开学起大约每两天一次，铺满到 12 月中旬
            setAttendance(
                (1..40).map { n ->
                    val date = LocalDate.of(2026, 9, 8).plusDays(((n - 1) * 2.51).toLong())
                    val status = when (n % 11) { 0 -> AttendanceStatus.LATE; 5 -> AttendanceStatus.LEAVE; else -> AttendanceStatus.NORMAL }
                    AttendanceRecord(status, if (n % 2 == 0) "数字电路与逻辑设计" else "电子线路", date.atTime(7, 48 + n % 10, n % 60), date.atTime(8, 0), "磬苑校区 博学北楼")
                }
            )
        }

        val payload = builder.build()
        val json = AnnualReportJson.encode(payload)

        assertEquals(SceneId.entries.toList(), payload.scenes)          // 每一幕都有数据
        assertEquals("一楼麻辣香锅", payload.window?.top?.windowName)
        assertTrue(json.length in 8_000..60_000)                          // 几十 KB 以内

        val target = File(System.getProperty("user.dir"), "build/reports/annual-report/sample-v2.json")
        target.parentFile?.mkdirs()
        target.writeText(json, StandardCharsets.UTF_8)
    }
}
