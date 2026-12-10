package com.ahu.ahutong.ui.screen.guoce


enum class Sex(val label: String) {
    MALE("男"),
    FEMALE("女")
}

enum class GradeGroup(val label: String) {
    G12("大一 / 大二"),
    G34("大三 / 大四")
}

enum class Metric(val label: String, val weight: Int) {
    BMI("体重指数 BMI", 15),
    VITAL("肺活量", 15),
    SPRINT50("50米跑", 20),
    SITREACH("坐位体前屈", 10),
    LONGJUMP("立定跳远", 10),
    STRENGTH("上肢力量", 10),
    ENDURANCE("耐力跑", 20)
}

enum class Direction { HIGHER_IS_BETTER, LOWER_IS_BETTER }

data class Step(val score: Int, val threshold: Double)

enum class Grade(val label: String) {
    EXCELLENT("优秀"),
    GOOD("良好"),
    PASS("及格"),
    FAIL("不及格")
}

object PhysicalTestStandard {

    fun bmiScore(bmi: Double, sex: Sex): Pair<Int, String> {
        val normalLow = if (sex == Sex.MALE) 17.9 else 17.2
        return when {
            bmi < normalLow -> 80 to "低体重"
            bmi <= 23.9 -> 100 to "正常"
            bmi <= 27.9 -> 80 to "超重"
            else -> 60 to "肥胖"
        }
    }

    private class Tables(
        val vital: List<Step>,
        val sprint: List<Step>,
        val sitReach: List<Step>,
        val longJump: List<Step>,
        val strength: List<Step>,
        val endurance: List<Step>
    )

    private fun steps(vararg pairs: Pair<Int, Double>): List<Step> =
        pairs.map { Step(it.first, it.second) }

    private data class Key(val sex: Sex, val group: GradeGroup)

    private val tables: Map<Key, Tables> = mapOf(
        Key(Sex.MALE, GradeGroup.G12) to Tables(
            vital = steps(
                100 to 5040.0, 95 to 4920.0, 90 to 4800.0, 85 to 4550.0, 80 to 4300.0,
                78 to 4180.0, 76 to 4060.0, 74 to 3940.0, 72 to 3820.0, 70 to 3700.0,
                68 to 3580.0, 66 to 3460.0, 64 to 3340.0, 62 to 3220.0, 60 to 3100.0,
                50 to 2940.0, 40 to 2780.0, 30 to 2620.0, 20 to 2460.0, 10 to 2300.0
            ),
            sprint = steps(
                100 to 6.7, 95 to 6.8, 90 to 6.9, 85 to 7.0, 80 to 7.1,
                78 to 7.3, 76 to 7.5, 74 to 7.7, 72 to 7.9, 70 to 8.1,
                68 to 8.3, 66 to 8.5, 64 to 8.7, 62 to 8.9, 60 to 9.1,
                50 to 9.3, 40 to 9.5, 30 to 9.7, 20 to 9.9, 10 to 10.1
            ),
            sitReach = steps(
                100 to 24.9, 95 to 23.1, 90 to 21.3, 85 to 19.5, 80 to 17.7,
                78 to 16.3, 76 to 14.9, 74 to 13.5, 72 to 12.1, 70 to 10.7,
                68 to 9.3, 66 to 7.9, 64 to 6.5, 62 to 5.1, 60 to 3.7,
                50 to 2.7, 40 to 1.7, 30 to 0.7, 20 to -0.3, 10 to -1.3
            ),
            longJump = steps(
                100 to 273.0, 95 to 268.0, 90 to 263.0, 85 to 256.0, 80 to 248.0,
                78 to 244.0, 76 to 240.0, 74 to 236.0, 72 to 232.0, 70 to 228.0,
                68 to 224.0, 66 to 220.0, 64 to 216.0, 62 to 212.0, 60 to 208.0,
                50 to 203.0, 40 to 198.0, 30 to 193.0, 20 to 188.0, 10 to 183.0
            ),
            strength = steps(
                100 to 19.0, 95 to 18.0, 90 to 17.0, 85 to 16.0, 80 to 15.0,
                76 to 14.0, 72 to 13.0, 68 to 12.0, 64 to 11.0, 60 to 10.0,
                50 to 9.0, 40 to 8.0, 30 to 7.0, 20 to 6.0, 10 to 5.0
            ),
            endurance = steps(
                100 to 197.0, 95 to 202.0, 90 to 207.0, 85 to 214.0, 80 to 222.0,
                78 to 227.0, 76 to 232.0, 74 to 237.0, 72 to 242.0, 70 to 247.0,
                68 to 252.0, 66 to 257.0, 64 to 262.0, 62 to 267.0, 60 to 272.0,
                50 to 292.0, 40 to 312.0, 30 to 332.0, 20 to 352.0, 10 to 372.0
            )
        ),
        Key(Sex.MALE, GradeGroup.G34) to Tables(
            vital = steps(
                100 to 5140.0, 95 to 5020.0, 90 to 4900.0, 85 to 4650.0, 80 to 4400.0,
                78 to 4280.0, 76 to 4160.0, 74 to 4040.0, 72 to 3920.0, 70 to 3800.0,
                68 to 3680.0, 66 to 3560.0, 64 to 3440.0, 62 to 3320.0, 60 to 3200.0,
                50 to 3030.0, 40 to 2860.0, 30 to 2690.0, 20 to 2520.0, 10 to 2350.0
            ),
            sprint = steps(
                100 to 6.6, 95 to 6.7, 90 to 6.8, 85 to 6.9, 80 to 7.0,
                78 to 7.2, 76 to 7.4, 74 to 7.6, 72 to 7.8, 70 to 8.0,
                68 to 8.2, 66 to 8.4, 64 to 8.6, 62 to 8.8, 60 to 9.0,
                50 to 9.2, 40 to 9.4, 30 to 9.6, 20 to 9.8, 10 to 10.0
            ),
            sitReach = steps(
                100 to 25.1, 95 to 23.3, 90 to 21.5, 85 to 19.9, 80 to 18.2,
                78 to 16.8, 76 to 15.4, 74 to 14.0, 72 to 12.6, 70 to 11.2,
                68 to 9.8, 66 to 8.4, 64 to 7.0, 62 to 5.6, 60 to 4.2,
                50 to 3.2, 40 to 2.2, 30 to 1.2, 20 to 0.2, 10 to -0.8
            ),
            longJump = steps(
                100 to 275.0, 95 to 270.0, 90 to 265.0, 85 to 258.0, 80 to 250.0,
                78 to 246.0, 76 to 242.0, 74 to 238.0, 72 to 234.0, 70 to 230.0,
                68 to 226.0, 66 to 222.0, 64 to 218.0, 62 to 214.0, 60 to 210.0,
                50 to 205.0, 40 to 200.0, 30 to 195.0, 20 to 190.0, 10 to 185.0
            ),
            strength = steps(
                100 to 20.0, 95 to 19.0, 90 to 18.0, 85 to 17.0, 80 to 16.0,
                76 to 15.0, 72 to 14.0, 68 to 13.0, 64 to 12.0, 60 to 11.0,
                50 to 10.0, 40 to 9.0, 30 to 8.0, 20 to 7.0, 10 to 6.0
            ),
            endurance = steps(
                100 to 195.0, 95 to 200.0, 90 to 205.0, 85 to 212.0, 80 to 220.0,
                78 to 225.0, 76 to 230.0, 74 to 235.0, 72 to 240.0, 70 to 245.0,
                68 to 250.0, 66 to 255.0, 64 to 260.0, 62 to 265.0, 60 to 270.0,
                50 to 290.0, 40 to 310.0, 30 to 330.0, 20 to 350.0, 10 to 370.0
            )
        ),
        Key(Sex.FEMALE, GradeGroup.G12) to Tables(
            vital = steps(
                100 to 3400.0, 95 to 3350.0, 90 to 3300.0, 85 to 3150.0, 80 to 3000.0,
                78 to 2900.0, 76 to 2800.0, 74 to 2700.0, 72 to 2600.0, 70 to 2500.0,
                68 to 2400.0, 66 to 2300.0, 64 to 2200.0, 62 to 2100.0, 60 to 2000.0,
                50 to 1960.0, 40 to 1920.0, 30 to 1880.0, 20 to 1840.0, 10 to 1800.0
            ),
            sprint = steps(
                100 to 7.5, 95 to 7.6, 90 to 7.7, 85 to 8.0, 80 to 8.3,
                78 to 8.5, 76 to 8.7, 74 to 8.9, 72 to 9.1, 70 to 9.3,
                68 to 9.5, 66 to 9.7, 64 to 9.9, 62 to 10.1, 60 to 10.3,
                50 to 10.5, 40 to 10.7, 30 to 10.9, 20 to 11.1, 10 to 11.3
            ),
            sitReach = steps(
                100 to 25.8, 95 to 24.0, 90 to 22.2, 85 to 20.6, 80 to 19.0,
                78 to 17.7, 76 to 16.4, 74 to 15.1, 72 to 13.8, 70 to 12.5,
                68 to 11.2, 66 to 9.9, 64 to 8.6, 62 to 7.3, 60 to 6.0,
                50 to 5.2, 40 to 4.4, 30 to 3.6, 20 to 2.8, 10 to 2.0
            ),
            longJump = steps(
                100 to 207.0, 95 to 201.0, 90 to 195.0, 85 to 188.0, 80 to 181.0,
                78 to 178.0, 76 to 175.0, 74 to 172.0, 72 to 169.0, 70 to 166.0,
                68 to 163.0, 66 to 160.0, 64 to 157.0, 62 to 154.0, 60 to 151.0,
                50 to 146.0, 40 to 141.0, 30 to 136.0, 20 to 131.0, 10 to 126.0
            ),
            strength = steps(
                100 to 56.0, 95 to 54.0, 90 to 52.0, 85 to 49.0, 80 to 46.0,
                78 to 44.0, 76 to 42.0, 74 to 40.0, 72 to 38.0, 70 to 36.0,
                68 to 34.0, 66 to 32.0, 64 to 30.0, 62 to 28.0, 60 to 26.0,
                50 to 24.0, 40 to 22.0, 30 to 20.0, 20 to 18.0, 10 to 16.0
            ),
            endurance = steps(
                100 to 198.0, 95 to 204.0, 90 to 210.0, 85 to 217.0, 80 to 224.0,
                78 to 229.0, 76 to 234.0, 74 to 239.0, 72 to 244.0, 70 to 249.0,
                68 to 254.0, 66 to 259.0, 64 to 264.0, 62 to 269.0, 60 to 274.0,
                50 to 284.0, 40 to 294.0, 30 to 304.0, 20 to 314.0, 10 to 324.0
            )
        ),
        Key(Sex.FEMALE, GradeGroup.G34) to Tables(
            vital = steps(
                100 to 3450.0, 95 to 3400.0, 90 to 3350.0, 85 to 3200.0, 80 to 3050.0,
                78 to 2950.0, 76 to 2850.0, 74 to 2750.0, 72 to 2650.0, 70 to 2550.0,
                68 to 2450.0, 66 to 2350.0, 64 to 2250.0, 62 to 2150.0, 60 to 2050.0,
                50 to 2010.0, 40 to 1970.0, 30 to 1930.0, 20 to 1890.0, 10 to 1850.0
            ),
            sprint = steps(
                100 to 7.4, 95 to 7.5, 90 to 7.6, 85 to 7.9, 80 to 8.2,
                78 to 8.4, 76 to 8.6, 74 to 8.8, 72 to 9.0, 70 to 9.2,
                68 to 9.4, 66 to 9.6, 64 to 9.8, 62 to 10.0, 60 to 10.2,
                50 to 10.4, 40 to 10.6, 30 to 10.8, 20 to 11.0, 10 to 11.2
            ),
            sitReach = steps(
                100 to 26.3, 95 to 24.4, 90 to 22.4, 85 to 21.0, 80 to 19.5,
                78 to 18.2, 76 to 16.9, 74 to 15.6, 72 to 14.3, 70 to 13.0,
                68 to 11.7, 66 to 10.4, 64 to 9.1, 62 to 7.8, 60 to 6.5,
                50 to 5.7, 40 to 4.9, 30 to 4.1, 20 to 3.3, 10 to 2.5
            ),
            longJump = steps(
                100 to 208.0, 95 to 202.0, 90 to 196.0, 85 to 189.0, 80 to 182.0,
                78 to 179.0, 76 to 176.0, 74 to 173.0, 72 to 170.0, 70 to 167.0,
                68 to 164.0, 66 to 161.0, 64 to 158.0, 62 to 155.0, 60 to 152.0,
                50 to 147.0, 40 to 142.0, 30 to 137.0, 20 to 132.0, 10 to 127.0
            ),
            strength = steps(
                100 to 57.0, 95 to 55.0, 90 to 53.0, 85 to 50.0, 80 to 47.0,
                78 to 45.0, 76 to 43.0, 74 to 41.0, 72 to 39.0, 70 to 37.0,
                68 to 35.0, 66 to 33.0, 64 to 31.0, 62 to 29.0, 60 to 27.0,
                50 to 25.0, 40 to 23.0, 30 to 21.0, 20 to 19.0, 10 to 17.0
            ),
            endurance = steps(
                100 to 196.0, 95 to 202.0, 90 to 208.0, 85 to 215.0, 80 to 222.0,
                78 to 227.0, 76 to 232.0, 74 to 237.0, 72 to 242.0, 70 to 247.0,
                68 to 252.0, 66 to 257.0, 64 to 262.0, 62 to 267.0, 60 to 272.0,
                50 to 282.0, 40 to 292.0, 30 to 302.0, 20 to 312.0, 10 to 322.0
            )
        )
    )


    fun labelOf(metric: Metric, sex: Sex): String = when (metric) {
        Metric.STRENGTH -> if (sex == Sex.MALE) "引体向上" else "1分钟仰卧起坐"
        Metric.ENDURANCE -> if (sex == Sex.MALE) "1000米跑" else "800米跑"
        else -> metric.label
    }

    fun unitOf(metric: Metric, sex: Sex): String = when (metric) {
        Metric.BMI -> ""
        Metric.VITAL -> "ml"
        Metric.SPRINT50 -> "秒"
        Metric.SITREACH -> "cm"
        Metric.LONGJUMP -> "cm"
        Metric.STRENGTH -> "个"
        Metric.ENDURANCE -> ""
    }

    /**
     * 上肢力量的取值范围。引体向上满分 19 或 20 个，加分封顶后到 30；
     * 一分钟仰卧起坐满分 56 或 57 个，加分封顶要再多做 13 个，所以到 70。
     */
    fun strengthRange(sex: Sex): ClosedFloatingPointRange<Float> =
        if (sex == Sex.MALE) 0f..30f else 0f..70f

    fun directionOf(metric: Metric): Direction = when (metric) {
        Metric.SPRINT50, Metric.ENDURANCE -> Direction.LOWER_IS_BETTER
        else -> Direction.HIGHER_IS_BETTER
    }

    fun stepsOf(metric: Metric, sex: Sex, group: GradeGroup): List<Step> {
        val t = tables[Key(sex, group)] ?: return emptyList()
        return when (metric) {
            Metric.BMI -> emptyList()
            Metric.VITAL -> t.vital
            Metric.SPRINT50 -> t.sprint
            Metric.SITREACH -> t.sitReach
            Metric.LONGJUMP -> t.longJump
            Metric.STRENGTH -> t.strength
            Metric.ENDURANCE -> t.endurance
        }
    }

    fun fullMarkRaw(metric: Metric, sex: Sex, group: GradeGroup): Double =
        stepsOf(metric, sex, group).firstOrNull { it.score == 100 }?.threshold ?: 0.0


    private val pullUpBonusSteps = steps(
        1 to 1.0, 2 to 2.0, 3 to 3.0, 4 to 4.0, 5 to 5.0,
        6 to 6.0, 7 to 7.0, 8 to 8.0, 9 to 9.0, 10 to 10.0
    )

    private val sitUpBonusSteps = steps(
        1 to 2.0, 2 to 4.0, 3 to 6.0, 4 to 7.0, 5 to 8.0,
        6 to 9.0, 7 to 10.0, 8 to 11.0, 9 to 12.0, 10 to 13.0
    )

    private val enduranceBonusSteps = steps(
        1 to 4.0, 2 to 8.0, 3 to 12.0, 4 to 16.0, 5 to 20.0,
        6 to 23.0, 7 to 26.0, 8 to 29.0, 9 to 32.0, 10 to 35.0
    )

    private const val STRENGTH_BONUS_CAP = 10

    fun strengthBonus(sex: Sex, excess: Double): Int {
        val table = if (sex == Sex.MALE) pullUpBonusSteps else sitUpBonusSteps
        var best = 0
        for (s in table) {
            if (excess >= s.threshold && s.score > best) best = s.score
        }
        return best.coerceAtMost(STRENGTH_BONUS_CAP)
    }

    fun enduranceBonus(savedSeconds: Double): Int {
        var best = 0
        for (s in enduranceBonusSteps) {
            if (savedSeconds >= s.threshold && s.score > best) best = s.score
        }
        return best.coerceAtMost(10)
    }
}
