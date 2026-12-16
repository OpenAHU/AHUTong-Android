package com.ahu.ahutong.ui.screen.guoce

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 交叉验证用：把一份真实的 2025 学年大学一年级男生成绩单作为标定样本，
 * 断言计算器必须复算出完全一致的分数与等级。
 */
class PhysicalTestScoringTest {

    /** 2025 学年 · 大学一年级 · 男生成绩单标定样本 */
    private val sample = AthleteInput(
        sex = Sex.MALE,
        group = GradeGroup.G12,
        heightCm = 179.2,
        weightKg = 86.4,
        vitalCapacity = 6463.0,
        sprint50 = 8.2,
        sitAndReach = 23.6,
        longJump = 203.0,
        strength = 0,
        enduranceSeconds = 221
    )

    @Test
    fun 标定样本总分与等级() {
        val r = PhysicalTestScoring.evaluate(sample)
        assertEquals(26.9, r.bmi!!, 0.05)
        assertEquals(71.1, r.total, 0.0001)
        assertEquals(Grade.PASS, r.grade)
        assertEquals(0, r.bonusTotal)
        assertEquals(0, r.missing.size)
    }

    @Test
    fun 标定样本各项得分() {
        val r = PhysicalTestScoring.evaluate(sample)
        assertEquals(80, r.scoreOf(Metric.BMI))
        assertEquals(100, r.scoreOf(Metric.VITAL))
        assertEquals(95, r.scoreOf(Metric.SITREACH))
        assertEquals(68, r.scoreOf(Metric.SPRINT50))
        assertEquals(50, r.scoreOf(Metric.LONGJUMP))
        assertEquals(0, r.scoreOf(Metric.STRENGTH))
        assertEquals(80, r.scoreOf(Metric.ENDURANCE))
    }

    @Test
    fun 大三大四档位更严_同一成绩单项得分下降() {
        val r = PhysicalTestScoring.evaluate(sample.copy(group = GradeGroup.G34))
        // 立定跳远 203cm：大一 50 分 / 大三 40 分
        assertEquals(50, PhysicalTestScoring.evaluate(sample).scoreOf(Metric.LONGJUMP))
        assertEquals(40, r.scoreOf(Metric.LONGJUMP))
        // 1000 米 3'41"：大一 80 分 / 大三 78 分
        assertEquals(80, PhysicalTestScoring.evaluate(sample).scoreOf(Metric.ENDURANCE))
        assertEquals(78, r.scoreOf(Metric.ENDURANCE))
    }

    @Test
    fun 女生大一档全表回归() {
        val r = PhysicalTestScoring.evaluate(
            AthleteInput(
                sex = Sex.FEMALE,
                group = GradeGroup.G12,
                heightCm = 165.0,
                weightKg = 55.0,
                vitalCapacity = 3200.0,
                sprint50 = 8.5,
                sitAndReach = 18.0,
                longJump = 175.0,
                strength = 45,
                enduranceSeconds = 270
            )
        )
        assertEquals(20.2, r.bmi!!, 0.05)
        assertEquals(100, r.scoreOf(Metric.BMI))
        assertEquals(85, r.scoreOf(Metric.VITAL))
        assertEquals(78, r.scoreOf(Metric.SPRINT50))
        assertEquals(78, r.scoreOf(Metric.SITREACH))
        assertEquals(76, r.scoreOf(Metric.LONGJUMP))
        assertEquals(78, r.scoreOf(Metric.STRENGTH))
        assertEquals(60, r.scoreOf(Metric.ENDURANCE))
        assertEquals(78.55, r.total, 0.0001)
        assertEquals(Grade.PASS, r.grade)
    }

    @Test
    fun 及格线边界_命中阈值即得该档分() {
        val atLine = PhysicalTestScoring.evaluate(sample.copy(sprint50 = 9.1, longJump = 208.0, sitAndReach = 3.7))
        assertEquals(60, atLine.scoreOf(Metric.SPRINT50))
        assertEquals(60, atLine.scoreOf(Metric.LONGJUMP))
        assertEquals(60, atLine.scoreOf(Metric.SITREACH))

        val belowLine = PhysicalTestScoring.evaluate(sample.copy(sprint50 = 9.11, longJump = 207.9, sitAndReach = 3.69))
        assertEquals(50, belowLine.scoreOf(Metric.SPRINT50))
        assertEquals(50, belowLine.scoreOf(Metric.LONGJUMP))
        assertEquals(50, belowLine.scoreOf(Metric.SITREACH))
    }

    @Test
    fun 附加分_男生引体向上与1000米跑() {
        val r = PhysicalTestScoring.evaluate(
            sample.copy(
                heightCm = 175.0,
                weightKg = 65.0,
                vitalCapacity = 6000.0,
                sprint50 = 6.7,
                sitAndReach = 24.9,
                longJump = 273.0,
                strength = 25,
                enduranceSeconds = 193
            )
        )
        assertEquals(100, r.scoreOf(Metric.BMI))
        // 引体向上 25 个：单项 100 分，超出 100 分档 19 个共 6 个 -> 附加 6 分
        assertEquals(6, r.itemOf(Metric.STRENGTH)!!.bonus)
        // 1000 米 3'13"：单项 100 分，比 3'17" 快 4 秒 -> 附加 1 分
        assertEquals(1, r.itemOf(Metric.ENDURANCE)!!.bonus)
        assertEquals(100.0, r.standardTotal, 0.0001)
        assertEquals(107.0, r.total, 0.0001)
        assertEquals(Grade.EXCELLENT, r.grade)
    }

    @Test
    fun 附加分_女生仰卧起坐按官方附表数值() {
        val r = PhysicalTestScoring.evaluate(
            AthleteInput(
                sex = Sex.FEMALE,
                group = GradeGroup.G12,
                heightCm = 165.0,
                weightKg = 55.0,
                vitalCapacity = 3400.0,
                sprint50 = 7.5,
                sitAndReach = 25.8,
                longJump = 207.0,
                strength = 63,
                enduranceSeconds = 198
            )
        )
        // 63 个超出 100 分档 56 个共 7 个：附表 7 个对应加 4 分
        assertEquals(100, r.scoreOf(Metric.STRENGTH))
        assertEquals(4, r.itemOf(Metric.STRENGTH)!!.bonus)
        // 800 米 3'18" 正好是 100 分档，无附加分
        assertEquals(100, r.scoreOf(Metric.ENDURANCE))
        assertEquals(0, r.itemOf(Metric.ENDURANCE)!!.bonus)
    }

    @Test
    fun 用时解析() {
        assertEquals(221, PhysicalTestScoring.parseDuration("3'41\""))
        assertEquals(221, PhysicalTestScoring.parseDuration("3:41"))
        assertEquals(221, PhysicalTestScoring.parseDuration("221"))
        assertEquals(221, PhysicalTestScoring.parseDuration(" 3′41″ "))
        assertNull(PhysicalTestScoring.parseDuration(""))
        assertNull(PhysicalTestScoring.parseDuration("abc"))
    }

    @Test
    fun 未填写的项目标记为缺失() {
        val r = PhysicalTestScoring.evaluate(AthleteInput())
        assertEquals(7, r.missing.size)
        assertFalse(r.complete)
    }
    @Test
    fun 未测项目按0分计入总分() {
        val r = PhysicalTestScoring.evaluate(AthleteInput())
        assertEquals(0.0, r.total, 0.001)
        assertEquals(Grade.FAIL, r.grade)
        assertEquals(7, r.missing.size)
        r.items.forEach { assertEquals(0.0, it.weighted, 0.001) }
    }

    @Test
    fun 部分未测时未测项记0分不折算() {
        val r = PhysicalTestScoring.evaluate(sample.copy(strength = null, enduranceSeconds = null))
        assertFalse(r.complete)
        assertEquals(0, r.scoreOf(Metric.STRENGTH))
        assertEquals(0, r.scoreOf(Metric.ENDURANCE))
        assertEquals(0.0, r.itemOf(Metric.STRENGTH)!!.weighted, 0.001)
        assertEquals(0.0, r.itemOf(Metric.ENDURANCE)!!.weighted, 0.001)
        // 标定样本 71.1 去掉耐力跑 80×20% = 16 分，引体向上本来就是 0 分
        assertEquals(55.1, r.total, 0.0001)
        assertEquals(Grade.FAIL, r.grade)
    }

    @Test
    fun 填满七项时总分不差一分() {
        val r = PhysicalTestScoring.evaluate(sample)
        assertTrue(r.complete)
        assertEquals(71.1, r.total, 0.0001)
        assertEquals(Grade.PASS, r.grade)
    }

    @Test
    fun 用时输入保留分秒分隔符() {
        assertEquals("3:41", PhysicalTestScoring.sanitizeDurationInput("3:41"))
        assertEquals(221, PhysicalTestScoring.parseDuration(PhysicalTestScoring.sanitizeDurationInput("3:41")))
        assertEquals("3'41\"", PhysicalTestScoring.sanitizeDurationInput("3'41\""))
        assertEquals(221, PhysicalTestScoring.parseDuration(PhysicalTestScoring.sanitizeDurationInput("3'41\"")))
    }

    @Test
    fun 小数输入允许负号且只留一个小数点() {
        assertEquals("12.34", PhysicalTestScoring.sanitizeDecimalInput("12.3.4"))
        assertEquals("8.2", PhysicalTestScoring.sanitizeDecimalInput("8.2 秒"))
        assertEquals("-0.3", PhysicalTestScoring.sanitizeDecimalInput("-0.3"))
        assertEquals("-", PhysicalTestScoring.sanitizeDecimalInput("-"))
    }

    @Test
    fun 上肢力量取值范围男女不同且装得下满分加附加分() {
        assertEquals(0f..30f, PhysicalTestStandard.strengthRange(Sex.MALE))
        assertEquals(0f..70f, PhysicalTestStandard.strengthRange(Sex.FEMALE))
        GradeGroup.entries.forEach { group ->
            val maleTop = PhysicalTestStandard.fullMarkRaw(Metric.STRENGTH, Sex.MALE, group) + 10
            val femaleTop = PhysicalTestStandard.fullMarkRaw(Metric.STRENGTH, Sex.FEMALE, group) + 13
            assertTrue(PhysicalTestStandard.strengthRange(Sex.MALE).endInclusive >= maleTop)
            assertTrue(PhysicalTestStandard.strengthRange(Sex.FEMALE).endInclusive >= femaleTop)
        }
    }
}