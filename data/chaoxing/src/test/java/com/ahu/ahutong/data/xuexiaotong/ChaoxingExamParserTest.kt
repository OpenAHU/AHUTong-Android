package com.ahu.ahutong.data.xuexiaotong

import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** 样例取自 2026-12-13 的真实考试列表页，密钥与个人字段已去掉。 */
class ChaoxingExamParserTest {

    private val zone = ZoneId.of("Asia/Shanghai")
    private val course = Course(courseId = "265619534", clazzId = "152934623", cpi = "489494027", name = "数字电路与逻辑设计")
    private val color = ColorPair("#FFE8E0", "#C05621")

    private val listHtml = """
        <div class="CeYan">
          <input type="hidden" id="examEnc" name="examEnc" value="">
          <div class="ulDiv" style="padding-top:10px;">
            <ul>
              <li class="lookLi">
                <div class="titTxt" style="height:128px;">
                  <p>
                    <a href="javascript:void(0)" onclick="WAY.box.show({'divid':'notAllowLookPaperWin'});" title="测试1（1-2章）">测试1（1-2章）</a>
                  </p>
                  <span title="" class="pt5"><span class="fl">考试时间：</span>2026-10-12 11:55 至 2026-10-12 12:15</span>
                  <span title="" class="pt5"><span class="fl">考试状态：</span> <strong> 已完成&nbsp; </strong> </span>
                </div>
                <div class="titOper">
                  <span style="color:red;font-weight:bold;font-size:18px;">50分 </span>
                  <p>
                    <a class="aBtn bRed_1" href="#"></a>
                    <a href="javascript:void(0)" title="" class="Btn_blue_1" onclick="WAY.box.show({'divid':'notAllowLookPaperWin'});"> <span>查看</span> </a>
                  </p>
                </div>
              </li>
              <li class="lookLi">
                <div class="titTxt">
                  <p><a href="javascript:void(0)" title="思想道德与法治卷一">思想道德与法治卷一</a></p>
                  <span class="pt5"><span class="fl">考试时间：</span>2026-06-05 11:03 至 2026-06-20 23:59</span>
                  <span class="pt5"><span class="fl">考试状态：</span> <strong> 已过期 </strong> </span>
                </div>
                <div class="titOper"><p><a class="Btn_blue_1" href="#"><span>查看</span></a></p></div>
              </li>
            </ul>
          </div>
          <div class="page"> </div>
        </div>
    """.trimIndent()

    private fun millisOf(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `each list item becomes an exam with its window and status`() {
        val exams = ChaoxingExamParser.parseExams(listHtml, course, color, zone)

        assertEquals(listOf("测试1（1-2章）", "思想道德与法治卷一"), exams.map { it.title })
        val first = exams[0]
        assertEquals(millisOf("2026-10-12T11:55"), first.startTs)
        assertEquals(millisOf("2026-10-12T12:15"), first.endTs)
        assertEquals("已完成", first.status)
        assertEquals("已过期", exams[1].status)
        assertEquals(course.courseId, first.courseId)
        assertEquals(course.name, first.courseName)
        assertEquals(Work.SOURCE_EXAM, first.source)
        assertEquals(color.bg, first.colorBg)
        assertEquals(color.text, first.colorText)
        assertEquals("", first.detailUrl)
    }

    @Test
    fun `the id is stable across fetches and distinct per exam`() {
        val first = ChaoxingExamParser.parseExams(listHtml, course, color, zone)
        val second = ChaoxingExamParser.parseExams(listHtml, course, color, zone)

        assertEquals(first.map { it.workId }, second.map { it.workId })
        assertEquals(first.size, first.map { it.workId }.distinct().size)
        assertTrue(first.all { it.workId.startsWith("ks_${course.courseId}_") })
    }

    @Test
    fun `an empty list page is recognized and yields nothing`() {
        val empty = """
            <div class="CeYan">
              <div class="ulDiv" style="padding-top:10px;">
                <ul> <p style="font-size:16px;color:#999;text-align:center;">暂无内容</p> </ul>
              </div>
              <div class="page"> </div>
            </div>
        """.trimIndent()

        assertTrue(ChaoxingExamParser.isExamListPage(empty))
        assertTrue(ChaoxingExamParser.parseExams(empty, course, color, zone).isEmpty())
    }

    @Test
    fun `a login or redesigned page is not mistaken for an empty list`() {
        assertFalse(ChaoxingExamParser.isExamListPage("<html><body>用户登录</body></html>"))
        assertFalse(ChaoxingExamParser.isExamListPage(""))
    }

    @Test
    fun `an item without a readable time is dropped`() {
        val broken = listHtml.replace("2026-10-12 11:55 至 2026-10-12 12:15", "待定")

        assertEquals(listOf("思想道德与法治卷一"), ChaoxingExamParser.parseExams(broken, course, color, zone).map { it.title })
    }

    @Test
    fun `exam keys come from the hidden inputs of the course page`() {
        val page = """
            <input type="hidden" id="openc" name="openc" value="openc-value">
            <input type="hidden" id="workEnc" value="work-value">
            <input type="hidden" id="examEnc" name="examEnc" value="exam-value">
        """.trimIndent()

        assertEquals(ChaoxingExamParser.ExamKeys("exam-value", "openc-value"), ChaoxingExamParser.examKeys(page))
        assertEquals(ChaoxingExamParser.ExamKeys("", ""), ChaoxingExamParser.examKeys("<html></html>"))
    }

    @Test
    fun `a finished, pending-review or expired exam counts as done while a pending one does not`() {
        fun exam(status: String) = Work(status = status, source = Work.SOURCE_EXAM)

        assertTrue(exam("已完成").isDone)
        assertTrue(exam("已完成 [重考]").isDone)
        assertTrue(exam("待批阅").isDone)
        assertTrue(exam("已过期").isDone)
        assertFalse(exam("待做").isDone)
        // 作业的口径不变：过期不等于已交
        assertFalse(Work(status = "已过期").isDone)
        assertTrue(Work(status = "已完成").isDone)
    }
}
