package com.ahu.ahutong.ui.screen.xuexiaotong

import com.ahu.ahutong.data.xuexiaotong.CustomEvent
import com.ahu.ahutong.data.xuexiaotong.Work
import java.util.Calendar

data class CalendarCell(
    val day: Int,
    val outside: Boolean,
    val isToday: Boolean,
    val ts: Long
)

data class CalendarBlock(
    val work: Work,
    val colStart: Int,
    val colEnd: Int,
    val continueNext: Boolean,
    val lane: Int = 0
)

data class CalendarRow(
    val cells: List<CalendarCell>,
    val blocks: List<CalendarBlock>,
    val laneCount: Int,
    val layerHeight: Int
)

data class MonthModel(
    val rows: List<CalendarRow>,
    val noWorks: Boolean
)

/** 作业列表的分组顺序即展示顺序；已完成的永远在最后。 */
enum class HomeworkBucket(val label: String) {
    OVERDUE("逾期"),
    TODAY("今天"),
    WEEK("本周"),
    LATER("更晚"),
    NO_DEADLINE("无截止时间"),
    DONE("已完成")
}

data class HomeworkGroup(
    val bucket: HomeworkBucket,
    val items: List<Work>
)

/** 日视图的档位，顺序即展示顺序：自建日程置顶，已完成的无论类型沉底。 */
enum class DaySectionKind(val label: String) {
    EVENTS("自建日程"),
    TODAY("当日"),
    ONGOING("长线任务"),
    DONE("已完成")
}

data class DaySection(
    val kind: DaySectionKind,
    val items: List<Work>
)

data class DayModel(val sections: List<DaySection>) {
    val isEmpty: Boolean get() = sections.isEmpty()
    fun flatten(): List<Work> = sections.flatMap { it.items }
}

object CalendarModel {

    private const val DAY_MS = 86400000L
    const val BLOCK_H = 16
    private const val BLOCK_GAP = 3
    const val BLOCK_STEP = BLOCK_H + BLOCK_GAP
    const val LAYER_PAD = 4

    fun buildMonth(
        year: Int,
        month: Int,
        works: List<Work>,
        customEvents: List<CustomEvent>,
        showDone: Boolean = true
    ): MonthModel {
        val cal = Calendar.getInstance()
        val now = Calendar.getInstance()

        cal.set(year, month - 1, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.clear(Calendar.MINUTE); cal.clear(Calendar.SECOND); cal.clear(Calendar.MILLISECOND)
        val startWeekday = cal.get(Calendar.DAY_OF_WEEK) - 1
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        val cells = mutableListOf<CalendarCell>()
        val prevCal = Calendar.getInstance().apply {
            set(year, month - 2, 1)
            set(Calendar.HOUR_OF_DAY, 0); clear(Calendar.MINUTE); clear(Calendar.SECOND); clear(Calendar.MILLISECOND)
        }
        val prevDays = prevCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        for (i in startWeekday - 1 downTo 0) {
            val d = prevDays - i
            val ts = prevCal.apply { set(Calendar.DAY_OF_MONTH, d) }.timeInMillis
            cells.add(CalendarCell(d, true, false, ts))
        }
        for (d in 1..daysInMonth) {
            val ts = cal.apply { set(Calendar.DAY_OF_MONTH, d) }.timeInMillis
            val isToday = now.get(Calendar.YEAR) == year && (now.get(Calendar.MONTH) + 1) == month && now.get(Calendar.DAY_OF_MONTH) == d
            cells.add(CalendarCell(d, false, isToday, ts))
        }
        var fill = 42 - cells.size
        val nextCal = Calendar.getInstance().apply {
            set(year, month, 1)
            set(Calendar.HOUR_OF_DAY, 0); clear(Calendar.MINUTE); clear(Calendar.SECOND); clear(Calendar.MILLISECOND)
        }
        var d = 1
        while (fill > 0) {
            val ts = nextCal.apply { set(Calendar.DAY_OF_MONTH, d) }.timeInMillis
            cells.add(CalendarCell(d, true, false, ts))
            d++; fill--
        }

        val gridStart = cells.first().ts
        val gridEnd = cells.last().ts

        val filteredWorks = if (showDone) works else works.filter { !it.isDone }

        val rowBlocks = Array(6) { mutableListOf<CalendarBlock>() }

        filteredWorks.forEach { w ->
            val ws = w.startTs ?: return@forEach
            val we = w.endTs ?: return@forEach
            val s = maxOf(startOfDay(ws), gridStart)
            val e = minOf(startOfDay(we), gridEnd)
            if (s > e) return@forEach

            val sIdx = ((s - gridStart) / DAY_MS).toInt()
            val eIdx = ((e - gridStart) / DAY_MS).toInt()

            var idx = sIdx
            while (idx <= eIdx) {
                val row = idx / 7
                val rowStart = row * 7
                val segEnd = minOf(eIdx, rowStart + 6)
                rowBlocks[row].add(
                    CalendarBlock(
                        work = w,
                        colStart = idx - rowStart,
                        colEnd = segEnd - rowStart,
                        continueNext = segEnd < eIdx
                    )
                )
                idx = segEnd + 1
            }
        }

        customEvents.forEach { ev ->
            val st = if (ev.startTs > 0) ev.startTs else (parseDateTs(ev.startDate) ?: return@forEach)
            val et = if (ev.endTs > 0) ev.endTs else (parseDateTs(ev.endDate) ?: st)
            val es = startOfDay(st).coerceAtLeast(gridStart)
            val ee = startOfDay(et).coerceAtMost(gridEnd)
            if (es > ee) return@forEach

            val item = Work(
                workId = "event_${ev.id}",
                courseId = "",
                courseName = "自定义日程",
                title = ev.title,
                status = if (ev.done) "已完成" else "未完成",
                startTs = st,
                endTs = et,
                colorBg = ev.colorBg,
                colorText = ev.colorText
            )

            val sIdx = ((es - gridStart) / DAY_MS).toInt()
            val eIdx = ((ee - gridStart) / DAY_MS).toInt()
            var idx = sIdx
            while (idx <= eIdx) {
                val row = idx / 7
                val rowStart = row * 7
                val segEnd = minOf(eIdx, rowStart + 6)
                rowBlocks[row].add(
                    CalendarBlock(
                        work = item,
                        colStart = idx - rowStart,
                        colEnd = segEnd - rowStart,
                        continueNext = segEnd < eIdx
                    )
                )
                idx = segEnd + 1
            }
        }

        val rows = mutableListOf<CalendarRow>()
        var hasAnyBlock = false
        for (r in 0 until 6) {
            val blocks = rowBlocks[r].sortedWith(
                compareBy<CalendarBlock> { it.colStart }.thenByDescending { it.colEnd }
            )
            val laneEnds = mutableListOf<Int>()
            val placed = blocks.map { b ->
                var lane = 0
                var found = false
                for (li in laneEnds.indices) {
                    if (b.colStart > laneEnds[li]) {
                        laneEnds[li] = b.colEnd
                        lane = li
                        found = true
                        break
                    }
                }
                if (!found) {
                    laneEnds.add(b.colEnd)
                    lane = laneEnds.size - 1
                }
                b.copy(lane = lane)
            }
            if (placed.isNotEmpty()) hasAnyBlock = true
            val laneCount = maxOf(1, laneEnds.size)
            rows.add(
                CalendarRow(
                    cells = cells.slice(r * 7 until (r + 1) * 7),
                    blocks = placed,
                    laneCount = laneCount,
                    layerHeight = if (placed.isNotEmpty()) laneCount * BLOCK_STEP + LAYER_PAD else LAYER_PAD
                )
            )
        }

        return MonthModel(rows, !hasAnyBlock)
    }

    /**
     * 日视图的分档：自建日程置顶；当天开始或当天截止的作业按节点时间排（开始的按开始时刻、
     * 截止的按截止时刻）；只是跨越当天的作业单独归入"长线任务"（可折叠）；已完成的一律沉到最后一档。
     * 与 [buildMonth] 同一覆盖口径（起止都落在当天或跨越当天）；空档不输出。
     */
    fun buildDay(
        ts: Long,
        works: List<Work>,
        customEvents: List<CustomEvent>,
        showDone: Boolean = true
    ): DayModel {
        val dayStart = startOfDay(ts)
        val events = mutableListOf<Work>()
        val today = mutableListOf<Pair<Long, Work>>()
        val ongoing = mutableListOf<Work>()
        val done = mutableListOf<Work>()

        fun place(work: Work, asEvent: Boolean) {
            val start = work.startTs ?: return
            val end = work.endTs ?: return
            val s = startOfDay(start)
            val e = startOfDay(end)
            if (s > dayStart || e < dayStart) return
            when {
                work.isDone -> done += work
                asEvent -> events += work
                s == dayStart || e == dayStart -> today += (if (s == dayStart) start else end) to work
                else -> ongoing += work
            }
        }

        works.forEach { w ->
            if (!w.isDone || showDone) place(w, asEvent = false)
        }
        customEvents.forEach { ev ->
            if (ev.done && !showDone) return@forEach
            val st = if (ev.startTs > 0) ev.startTs else (parseDateTs(ev.startDate) ?: return@forEach)
            val et = if (ev.endTs > 0) ev.endTs else (parseDateTs(ev.endDate) ?: st)
            place(
                Work(
                    workId = "event_${ev.id}",
                    courseId = "",
                    courseName = "自定义日程",
                    title = ev.title,
                    status = if (ev.done) "已完成" else "未完成",
                    startTs = st,
                    endTs = et,
                    colorBg = ev.colorBg,
                    colorText = ev.colorText
                ),
                asEvent = true
            )
        }

        val byStart = compareBy<Work>({ it.startTs ?: Long.MAX_VALUE }, { it.title })
        return DayModel(
            listOf(
                DaySection(DaySectionKind.EVENTS, events.sortedWith(byStart)),
                DaySection(DaySectionKind.TODAY, today.sortedWith(compareBy({ it.first }, { it.second.title })).map { it.second }),
                DaySection(DaySectionKind.ONGOING, ongoing.sortedWith(compareBy<Work>({ it.endTs ?: Long.MAX_VALUE }, { it.title }))),
                DaySection(DaySectionKind.DONE, done.sortedWith(byStart))
            ).filter { it.items.isNotEmpty() }
        )
    }

    /**
     * 纯作业列表的分组：未完成的按截止时间落到 逾期 / 今天 / 本周（到本周日）/ 更晚，
     * 已完成的无论截止时间一律放最后一组；没有截止时间的归入无截止时间。
     */
    fun buildHomework(
        works: List<Work>,
        showDone: Boolean = true,
        now: Long = System.currentTimeMillis()
    ): List<HomeworkGroup> {
        val todayStart = startOfDay(now)
        val tomorrowStart = startOfDayCalendar(now).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
        val weekEnd = startOfDayCalendar(now).apply {
            val dow = get(Calendar.DAY_OF_WEEK)
            add(Calendar.DAY_OF_MONTH, if (dow == Calendar.SUNDAY) 1 else Calendar.SATURDAY - dow + 2)
        }.timeInMillis

        val grouped = linkedMapOf<HomeworkBucket, MutableList<Work>>()
        works.forEach { w ->
            if (w.isDone && !showDone) return@forEach
            val end = w.endTs
            val bucket = when {
                w.isDone -> HomeworkBucket.DONE
                end == null -> HomeworkBucket.NO_DEADLINE
                end < todayStart -> HomeworkBucket.OVERDUE
                end < tomorrowStart -> HomeworkBucket.TODAY
                end < weekEnd -> HomeworkBucket.WEEK
                else -> HomeworkBucket.LATER
            }
            grouped.getOrPut(bucket) { mutableListOf() } += w
        }

        return HomeworkBucket.entries.mapNotNull { bucket ->
            val list = grouped[bucket] ?: return@mapNotNull null
            val sorted = if (bucket == HomeworkBucket.DONE) {
                list.sortedWith(compareByDescending<Work> { it.endTs ?: 0L }.thenBy { it.title })
            } else {
                list.sortedWith(compareBy<Work>({ it.endTs ?: Long.MAX_VALUE }, { it.title }))
            }
            HomeworkGroup(bucket, sorted)
        }
    }

    fun startOfDay(ts: Long): Long = startOfDayCalendar(ts).timeInMillis

    private fun startOfDayCalendar(ts: Long): Calendar = Calendar.getInstance().apply {
        timeInMillis = ts
        set(Calendar.HOUR_OF_DAY, 0); clear(Calendar.MINUTE); clear(Calendar.SECOND); clear(Calendar.MILLISECOND)
    }

    private fun parseDateTs(date: String): Long? {
        val parts = date.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return null
        return try {
            val c = Calendar.getInstance()
            c.clear()
            c.set(parts[0], parts[1] - 1, parts[2])
            c.timeInMillis
        } catch (e: Exception) { null }
    }
}
