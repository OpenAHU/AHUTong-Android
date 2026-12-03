package com.ahu.ahutong.ui.screen.guoce

import java.util.Locale
import kotlin.math.roundToInt

data class AthleteInput(
    val sex: Sex = Sex.MALE,
    val group: GradeGroup = GradeGroup.G12,
    val heightCm: Double? = null,
    val weightKg: Double? = null,
    val vitalCapacity: Double? = null,
    val sprint50: Double? = null,
    val sitAndReach: Double? = null,
    val longJump: Double? = null,
    val strength: Int? = null,
    val enduranceSeconds: Int? = null
)

data class ItemResult(
    val metric: Metric,
    val name: String,
    val rawText: String,
    val score: Int,
    val weight: Int,
    val bonus: Int = 0,
    val filled: Boolean = true
) {
    val weighted: Double get() = if (filled) score * weight / 100.0 else 0.0
}

data class EvalResult(
    val bmi: Double?,
    val bmiLabel: String?,
    val items: List<ItemResult>,
    val standardTotal: Double,
    val bonusTotal: Int,
    val total: Double,
    val grade: Grade,
    val missing: List<Metric>
) {
    fun scoreOf(metric: Metric): Int = items.firstOrNull { it.metric == metric }?.score ?: 0

    fun itemOf(metric: Metric): ItemResult? = items.firstOrNull { it.metric == metric }

    val complete: Boolean get() = missing.isEmpty()

    val scoredWeight: Int = items.sumOf { if (it.filled) it.weight else 0 }

    val projectedTotal: Double?
        get() = if (scoredWeight > 0) total * 100.0 / scoredWeight else null

    val displayGrade: Grade?
        get() = projectedTotal?.let { PhysicalTestScoring.gradeOf(it) }
}

object PhysicalTestScoring {

    fun gradeOf(total: Double): Grade = when {
        total >= 90.0 -> Grade.EXCELLENT
        total >= 80.0 -> Grade.GOOD
        total >= 60.0 -> Grade.PASS
        else -> Grade.FAIL
    }

    fun scoreOf(steps: List<Step>, value: Double, direction: Direction): Int {
        for (s in steps) {
            val hit = if (direction == Direction.HIGHER_IS_BETTER) {
                value >= s.threshold
            } else {
                value <= s.threshold
            }
            if (hit) return s.score
        }
        return 0
    }

    fun evaluate(input: AthleteInput): EvalResult {
        val items = ArrayList<ItemResult>(7)
        val missing = ArrayList<Metric>()

        val bmi: Double?
        if (input.heightCm != null && input.weightKg != null && input.heightCm > 0 && input.weightKg > 0) {
            val m = input.heightCm / 100.0
            bmi = input.weightKg / (m * m)
        } else {
            bmi = null
            missing.add(Metric.BMI)
        }
        val bmiHit = bmi?.let { PhysicalTestStandard.bmiScore(it, input.sex) }
        items.add(
            ItemResult(
                metric = Metric.BMI,
                name = PhysicalTestStandard.labelOf(Metric.BMI, input.sex),
                rawText = bmi?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                score = bmiHit?.first ?: 0,
                weight = Metric.BMI.weight,
                filled = bmi != null
            )
        )

        items.add(stepItem(Metric.VITAL, input, input.vitalCapacity, missing, input.sex) { v ->
            String.format(Locale.US, "%d ml", v.toInt())
        })
        items.add(stepItem(Metric.SPRINT50, input, input.sprint50, missing, input.sex) { v ->
            String.format(Locale.US, "%.1f 秒", v)
        })
        items.add(stepItem(Metric.SITREACH, input, input.sitAndReach, missing, input.sex) { v ->
            String.format(Locale.US, "%.1f cm", v)
        })
        items.add(stepItem(Metric.LONGJUMP, input, input.longJump, missing, input.sex) { v ->
            String.format(Locale.US, "%d cm", v.toInt())
        })

        val strengthValue = input.strength?.toDouble()
        if (strengthValue == null) {
            missing.add(Metric.STRENGTH)
        }
        val strengthScore = if (strengthValue == null) 0 else {
            scoreOf(
                PhysicalTestStandard.stepsOf(Metric.STRENGTH, input.sex, input.group),
                strengthValue,
                Direction.HIGHER_IS_BETTER
            )
        }
        val strengthBonus = if (strengthScore == 100 && strengthValue != null) {
            val excess = strengthValue - PhysicalTestStandard.fullMarkRaw(Metric.STRENGTH, input.sex, input.group)
            PhysicalTestStandard.strengthBonus(input.sex, excess)
        } else 0
        items.add(
            ItemResult(
                metric = Metric.STRENGTH,
                name = PhysicalTestStandard.labelOf(Metric.STRENGTH, input.sex),
                rawText = strengthValue?.let { "${it.toInt()} 个" } ?: "--",
                score = strengthScore,
                weight = Metric.STRENGTH.weight,
                bonus = strengthBonus,
                filled = strengthValue != null
            )
        )

        val enduranceValue = input.enduranceSeconds?.toDouble()
        if (enduranceValue == null) {
            missing.add(Metric.ENDURANCE)
        }
        val enduranceScore = if (enduranceValue == null) 0 else {
            scoreOf(
                PhysicalTestStandard.stepsOf(Metric.ENDURANCE, input.sex, input.group),
                enduranceValue,
                Direction.LOWER_IS_BETTER
            )
        }
        val enduranceBonus = if (enduranceScore == 100 && enduranceValue != null) {
            val saved = PhysicalTestStandard.fullMarkRaw(Metric.ENDURANCE, input.sex, input.group) - enduranceValue
            PhysicalTestStandard.enduranceBonus(saved)
        } else 0
        items.add(
            ItemResult(
                metric = Metric.ENDURANCE,
                name = PhysicalTestStandard.labelOf(Metric.ENDURANCE, input.sex),
                rawText = enduranceValue?.let { formatDuration(it.toInt()) } ?: "--",
                score = enduranceScore,
                weight = Metric.ENDURANCE.weight,
                bonus = enduranceBonus,
                filled = enduranceValue != null
            )
        )

        val standardTotal = items.sumOf { it.weighted }
        val bonusTotal = items.sumOf { it.bonus }
        val total = standardTotal + bonusTotal

        return EvalResult(
            bmi = bmi,
            bmiLabel = bmiHit?.second,
            items = items,
            standardTotal = standardTotal,
            bonusTotal = bonusTotal,
            total = total,
            grade = gradeOf(total),
            missing = missing
        )
    }

    private inline fun stepItem(
        metric: Metric,
        input: AthleteInput,
        value: Double?,
        missing: MutableList<Metric>,
        sex: Sex,
        rawText: (Double) -> String
    ): ItemResult {
        if (value == null) {
            missing.add(metric)
            return ItemResult(
                metric,
                PhysicalTestStandard.labelOf(metric, sex),
                "--",
                0,
                metric.weight,
                filled = false
            )
        }
        val score = scoreOf(
            PhysicalTestStandard.stepsOf(metric, sex, input.group),
            value,
            PhysicalTestStandard.directionOf(metric)
        )
        return ItemResult(metric, PhysicalTestStandard.labelOf(metric, sex), rawText(value), score, metric.weight)
    }

    fun formatDuration(seconds: Int): String {
        val m = seconds / 60
        val s = seconds % 60
        return String.format(Locale.US, "%d'%02d\"", m, s)
    }

    fun sanitizeDecimalInput(raw: String): String {
        val negative = raw.trimStart().startsWith("-")
        val filtered = raw.filter { it.isDigit() || it == '.' }
        val dot = filtered.indexOf('.')
        val normalized = if (dot < 0) {
            filtered
        } else {
            filtered.substring(0, dot + 1) + filtered.substring(dot + 1).replace(".", "")
        }
        return if (negative) "-$normalized" else normalized
    }

    fun sanitizeDurationInput(raw: String): String =
        raw.filter { it.isDigit() || it == ':' || it == '\'' || it == '"' || it == '′' || it == '″' }

    fun parseDuration(text: String): Int? {        val t = text.trim().replace('′', '\'').replace('″', '"').replace('：', ':').replace(" ", "")
        if (t.isEmpty()) return null
        val colon = t.indexOf(':')
        if (colon > 0) {
            val m = t.substring(0, colon).toDoubleOrNull() ?: return null
            val s = t.substring(colon + 1).toDoubleOrNull() ?: return null
            return (m * 60 + s).roundToInt()
        }
        val minute = t.indexOf('\'')
        if (minute > 0) {
            val m = t.substring(0, minute).toDoubleOrNull() ?: return null
            val s = t.substring(minute + 1).replace("\"", "").toDoubleOrNull() ?: 0.0
            return (m * 60 + s).roundToInt()
        }
        val plain = t.replace("\"", "").toDoubleOrNull() ?: return null
        return plain.roundToInt()
    }
}
