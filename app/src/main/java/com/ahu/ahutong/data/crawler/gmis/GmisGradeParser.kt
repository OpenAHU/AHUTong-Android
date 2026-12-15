package com.ahu.ahutong.data.crawler.gmis

import com.ahu.ahutong.data.model.Grade
import com.google.gson.JsonElement
import com.google.gson.JsonObject

internal object GmisGradeParser {
    fun parse(payload: JsonElement): Grade {
        val data = payload.takeIf { it.isJsonObject }?.asJsonObject ?: invalid()
        val coursesByTerm = (courses(data, "xwklist", "学位课") +
            courses(data, "fxwklist", "非学位课")).groupBy({ it.first }, { it.second })
        val terms = coursesByTerm.toSortedMap(compareByDescending<Int> { it }).map { (term, courses) ->
            Grade.TermGradeListBean().apply {
                // GMIS gives an ordinal from admission, without an academic year.
                schoolYear = ""
                this.term = term.toString()
                gradeList = courses
                termTotalCredit = courses.sumOf { it.credit.toBigDecimal() }.stripTrailingZeros().toPlainString()
            }
        }
        return Grade().apply {
            termGradeList = terms
            totalCredit = terms.sumOf { it.termTotalCredit.toBigDecimal() }.stripTrailingZeros().toPlainString()
        }
    }

    private fun courses(data: JsonObject, key: String, courseType: String) =
        (data.get(key)?.takeIf { it.isJsonArray }?.asJsonArray ?: invalid()).map { entry ->
            val row = entry.takeIf { it.isJsonObject }?.asJsonObject ?: invalid()
            val term = row.text("xxxq")?.toIntOrNull()?.takeIf { it > 0 } ?: invalid()
            term to Grade.TermGradeListBean.GradeListBean().apply {
                course = row.text("kcmc") ?: invalid()
                courseNum = row.text("kcbh").orEmpty()
                courseNature = courseType
                credit = row.text("kcxf")?.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }
                    ?.stripTrailingZeros()?.toPlainString() ?: invalid()
                grade = row.text("cj") ?: "暂无"
            }
        }

    private fun JsonObject.text(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.takeIf { it.isNotEmpty() }

    private fun invalid(): Nothing = throw GmisProtocolException("研究生成绩数据格式不正确，请稍后重试")
}
