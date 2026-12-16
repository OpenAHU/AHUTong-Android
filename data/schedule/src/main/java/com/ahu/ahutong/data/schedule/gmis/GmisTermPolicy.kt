package com.ahu.ahutong.data.schedule.gmis

import java.time.LocalDate

object GmisTermPolicy {
    private val pattern = Regex("""(\d{4})\s*[-—–]\s*(\d{4})\s*(?:学年)?\s*([春秋])学期""")

    fun label(term: GmisTerm): String {
        val match = pattern.matchEntire(term.name.trim()) ?: return term.name
        val (start, end, season) = match.destructured
        val year = if (season == "秋") start else end
        return "$year $season"
    }

    fun season(date: LocalDate): String = when (date.monthValue) {
        1 -> "${date.year - 1} 秋"
        in 2..8 -> "${date.year} 春"
        else -> "${date.year} 秋"
    }

    fun current(terms: List<GmisTerm>, date: LocalDate): GmisTerm {
        val expected = season(date)
        return terms.firstOrNull { label(it) == expected }
            ?: terms.firstOrNull { it.selected }
            ?: terms.first()
    }
}
