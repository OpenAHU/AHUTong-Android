package com.ahu.ahutong.data.schoolbus

import com.ahu.ahutong.data.crawler.model.adwnh.SchoolBusTrip

/** 接口原文 + 解析结果：原数据页展示 rawJson，列表用 trips。 */
data class SchoolBusFeed(val rawJson: String, val trips: List<SchoolBusTrip>)

/**
 * 一条班次 = 一条有向经停链：[起点] + 途经（按 remark 文本顺序）+ [终点]。
 * remark 里的途经顺序就是实际停靠顺序，同一条环线正反向是两条独立记录。
 */
data class SchoolBusLine(
    val id: String,
    val lineName: String,
    val departureTime: String,
    val chain: List<String>,
    val stopRule: String
) {
    val departMinutes: Int
        get() = runCatching {
            departureTime.substringBefore(':').trim().toInt() * 60 + departureTime.substringAfter(':').trim().toInt()
        }.getOrDefault(0)
}

data class SchoolBusMatch(
    val line: SchoolBusLine,
    /** 起点是发车站时为起点名，否则为「途经X」。 */
    val boardedAt: String,
    val greyed: Boolean
)

data class ParsedRemark(val lineName: String, val via: List<String>, val stopRule: String)

object SchoolBusPlanner {

    private val LINE_NAME = Regex("^(环线\\s*\\d+|线路\\s*\\d+)\\s*[:：]?\\s*")
    private val VIA = Regex("途经([^（(]+)")
    private val RULE = Regex("[（(]([^）)]*)[）)]")

    fun parseRemark(remark: String?): ParsedRemark {
        val text = remark?.trim().orEmpty()
        val name = LINE_NAME.find(text)?.groupValues?.get(1)?.replace(" ", "").orEmpty()
        val via = VIA.find(text)?.groupValues?.get(1)
            ?.split('、', ',', '，')?.map(String::trim)?.filter(String::isNotEmpty).orEmpty()
        val rule = RULE.find(text)?.groupValues?.get(1)?.trim().orEmpty()
        return ParsedRemark(name, via, rule)
    }

    fun parse(trips: List<SchoolBusTrip>): List<SchoolBusLine> = buildList {
        trips.forEachIndexed { index, trip ->
            val departure = trip.departureCampus.trim()
            val terminals = trip.detils.orEmpty().mapNotNull { it.campusName?.trim()?.takeIf(String::isNotEmpty) }
            if (departure.isEmpty() || terminals.isEmpty()) return@forEachIndexed
            val parsed = parseRemark(trip.remark)
            terminals.forEach { terminal ->
                add(
                    SchoolBusLine(
                        id = trip.routeId.ifBlank { index.toString() },
                        lineName = parsed.lineName,
                        departureTime = trip.departureTime.trim(),
                        chain = listOf(departure) + parsed.via + listOf(terminal),
                        stopRule = parsed.stopRule
                    )
                )
            }
        }
    }

    /** 按首次出现顺序列出所有校区，供起点/终点选择。 */
    fun campuses(lines: List<SchoolBusLine>): List<String> = lines.flatMap { it.chain }.distinct()

    /**
     * A→B 可坐 ⇔ A 在链中先于 B。已发车或当日停开的班次置灰排后，其余按发车时间升序。
     * 停开只识别「周末」，节假日/寒暑假日历拿不到，只在卡片上原文显示。
     */
    fun matches(
        lines: List<SchoolBusLine>,
        origin: String?,
        destination: String?,
        nowMinutes: Int,
        weekend: Boolean
    ): List<SchoolBusMatch> {
        if (origin.isNullOrBlank() || destination.isNullOrBlank() || origin == destination) return emptyList()
        return lines.mapNotNull { line ->
            val from = line.chain.indexOf(origin)
            val to = line.chain.indexOf(destination)
            if (from < 0 || to <= from) return@mapNotNull null
            val stoppedToday = weekend && line.stopRule.contains("周末")
            val past = line.departMinutes < nowMinutes
            SchoolBusMatch(
                line = line,
                boardedAt = if (from == 0) origin else "途经$origin",
                greyed = past || stoppedToday
            )
        }.sortedWith(compareBy(SchoolBusMatch::greyed, { it.line.departMinutes }))
    }
}
