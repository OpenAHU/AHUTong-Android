package com.ahu.ahutong.ui.screen.annualreport

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ahu.ahutong.data.annualreport.AnnualReportPayload
import com.ahu.ahutong.data.annualreport.SceneId
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppRefreshButton
import com.ahu.ahutong.ui.components.AppStateCard
import com.kyant.monet.n1
import com.kyant.monet.withNight
import java.util.Locale

/**
 * 年度报告的原生兜底页：H5 包不可用、渲染失败或离线且没有缓存时，用纯文字把结论讲完。
 * 只列契约里可见的幕；每个数字都来自 payload，不做二次计算。
 */
@Composable
fun AnnualReportFallbackScreen(
    viewModel: AnnualReportViewModel = hiltViewModel(),
    onBack: (() -> Unit)? = null
) {
    LaunchedEffect(Unit) { viewModel.loadIfNeeded() }
    val state by viewModel.state.collectAsState()
    val refreshState by viewModel.refreshState.collectAsState()

    // 正文必须具名传给 content：这个骨架的最后一个参数是自由叠放层，尾随写法会让整页内容叠在一起。
    val pageContent: @Composable ColumnScope.() -> Unit = {
        when (val current = state) {
            is AnnualReportUiState.Loading -> AppStateCard.Loading(
                message = current.progress.summary(),
                modifier = Modifier.padding(vertical = 88.dp)
            )
            is AnnualReportUiState.Failed -> AppStateCard.Error(
                message = current.message,
                modifier = Modifier.padding(vertical = 88.dp),
                onRetry = { viewModel.load(force = true) }
            )
            is AnnualReportUiState.Ready -> AnnualReportText(current.payload, current.cardError)
        }
    }

    AppPageScaffold(
        title = "${(state as? AnnualReportUiState.Ready)?.payload?.year ?: AnnualReportConfig.YEAR} 年度报告",
        onBack = onBack,
        modifier = Modifier.fillMaxSize(),
        trailingContent = {
            AppRefreshButton(
                state = refreshState,
                contentDescription = "重新统计",
                onClick = { viewModel.refresh() }
            )
        },
        bottomPadding = 48.dp,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = pageContent
    )
}

@Composable
private fun AnnualReportText(payload: AnnualReportPayload, cardError: String?) {
    val scenes = payload.scenes.toSet()

    payload.persona?.let { persona ->
        val rows = listOfNotNull(
            persona.department?.let { "学院" to it },
            persona.major?.let { "专业" to it },
            persona.campus?.let { "校区" to it },
            persona.birthDate?.let { date ->
                "出生" to date + (persona.daysSinceBirth?.let { "，已 $it 天" } ?: "")
            },
            persona.admissionDate?.let { date ->
                "来到安大" to date + (persona.daysSinceAdmission?.let { "，已 $it 天" } ?: "")
            },
            persona.highSchool?.let { "毕业中学" to it },
            persona.lifeShareAtAHU?.let { "人生在安大" to percent(it) }
        )
        if (rows.isNotEmpty()) ReportSection(null, rows)
    }
    if (SceneId.activity in scenes) payload.activity?.let { activity ->
        ReportSection(
            "在校日常",
            buildList {
                add("活跃天数" to "${activity.activeDays} 天")
                val streakStart = activity.streakStart
                val streakEnd = activity.streakEnd
                if (activity.longestStreak > 1 && streakStart != null && streakEnd != null) {
                    add("最长连续在校" to "${activity.longestStreak} 天（${monthDay(streakStart)} 至 ${monthDay(streakEnd)}）")
                }
            }
        )
    }
    if (SceneId.wallet in scenes) payload.wallet?.let { wallet ->
        val rows = listOfNotNull(
            wallet.balanceMinFen?.let { min -> wallet.balanceMaxFen?.let { max -> "余额" to "${money(min)} 至 ${money(max)}" } },
            wallet.firstMeal?.let { "全年第一顿" to "${monthDay(it.date)} ${it.time} ${money(it.amountFen)}" },
            wallet.priciestMeal?.let { "最贵一餐" to "${monthDay(it.date)} ${it.time} ${money(it.amountFen)}" }
        )
        if (rows.isNotEmpty()) ReportSection(null, rows)
    }
    if (SceneId.bill in scenes) payload.bill?.let { bill ->
        ReportSection(
            "年度账单",
            buildList {
                add("全年支出" to money(bill.totalExpenseFen))
                add("其中在食堂" to "${money(bill.canteenFen)}，${bill.canteenCount} 笔")
                if (bill.nonCanteenCount > 0) add("非食堂支出" to "${money(bill.nonCanteenFen)}，${bill.nonCanteenCount} 笔")
                add("有消费的天数" to "${bill.activeDays} 天")
                bill.maxDay?.let { add("单日最高" to "${monthDay(it.date)} ${money(it.expenseFen)}（${it.count} 笔）") }
            }
        )
    }
    if (SceneId.meals in scenes) payload.meals?.let { meals ->
        ReportSection(
            "三餐占比",
            listOf(
                "早餐" to percent(meals.amountShare.breakfast),
                "午餐" to percent(meals.amountShare.lunch),
                "晚餐" to percent(meals.amountShare.dinner),
                "夜宵" to percent(meals.amountShare.night)
            )
        )
    }
    if (SceneId.breakfast in scenes) payload.breakfast?.let { breakfast ->
        ReportSection(
            null,
            listOf(
                "早餐出勤率" to "${percent(breakfast.rate)}（${breakfast.breakfastDays} / ${breakfast.eligibleDays} 天）"
            )
        )
    }
    if (SceneId.extremes in scenes) payload.extremes?.let { extremes ->
        val rows = listOfNotNull(
            extremes.earliestMeal?.let { "最早开饭" to "${monthDay(it.date)} ${it.time} ${money(it.amountFen)}" },
            extremes.latestNight?.let { "最迟宵夜" to "${monthDay(it.date)} ${it.time} ${money(it.amountFen)}" }
        )
        if (rows.isNotEmpty()) ReportSection(null, rows)
    }
    if (SceneId.window in scenes) payload.window?.let { window ->
        window.top?.let { top ->
            ReportSection(
                "最常去窗口",
                buildList {
                    add("位置" to (top.windowName ?: top.location.ifEmpty { top.canteen }))
                    add("正餐次数" to "${top.mealCount} 次")
                    add("均价" to money(top.avgFen))
                }
            )
        }
    }
    if (SceneId.exam in scenes) payload.exam?.let { exam ->
        ReportSection(
            "考试",
            buildList {
                add("考试场次" to "${exam.count} 场")
                add("考场" to "${exam.roomCount} 个")
                exam.luckySeat?.let { add("幸运座位" to "${it.seatNum} 号（出现 ${it.count} 次）") }
            }
        )
    }
    if (SceneId.hardestDay in scenes) payload.exam?.let { exam ->
        val rows = listOfNotNull(
            exam.hardestDay?.let { day ->
                "最累的一天" to "${monthDay(day.date)} ${day.startTime} 至 ${day.endTime}，${day.examCount} 场"
            },
            exam.busiestDay?.let { "考试最多的一天" to "${monthDay(it.date)}，${it.count} 场" },
            if (exam.backToBackCount > 0) "连考" to "${exam.backToBackCount} 次" else null
        )
        if (rows.isNotEmpty()) ReportSection(null, rows)
    }
    if (SceneId.attendance in scenes) payload.attendance?.let { attendance ->
        ReportSection(
            "出勤",
            listOf(
                "出勤率" to percent(attendance.rate),
                "正常 迟到 缺勤 请假" to "${attendance.normal} ${attendance.late} ${attendance.absent} ${attendance.leave}"
            )
        )
    }
    if (SceneId.punch in scenes) payload.punch?.let { punch ->
        val rows = listOfNotNull(
            punch.earliest?.let { "到得最早" to "${monthDay(it.date)} ${it.punchTime}，提前 ${it.leadMinutes} 分钟" },
            punch.tightest?.let { "最极限" to "${monthDay(it.date)} ${it.punchTime}，提前 ${it.leadSeconds} 秒" },
            punch.topBuilding?.let { "最常打卡" to "${it.name} ${it.count} 次" }
        )
        if (rows.isNotEmpty()) ReportSection(null, rows)
    }
    if (SceneId.timetable in scenes) payload.timetable?.let { timetable ->
        ReportSection(
            "年度课表",
            buildList {
                add("课程" to "${timetable.courseCount} 门")
                add("课次" to "${timetable.sessionCount} 次")
                add("上课时长" to "约 ${Math.round(timetable.totalMinutes / 60.0)} 小时")
                timetable.topBuilding?.let { add("最常上课" to "${it.name} ${it.count} 次") }
            }
        )
    }
    if (SceneId.earlyWeekend in scenes) payload.timetable?.let { timetable ->
        ReportSection(
            null,
            listOf(
                "早八" to "${timetable.earlyEightCount} 次",
                "周末课" to "${timetable.weekendSessionCount} 次"
            )
        )
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    val coverage = payload.coverage
    val notes = buildList {
        add("数据起点" to (coverage.dataStartAt ?: "未知"))
        coverage.card.let {
            add(
                "校园卡" to if (it.available) {
                    range(it.from, it.to) + "，${it.recordCount} 条"
                } else {
                    "未拉到" + (cardError?.let { "：$it" } ?: "")
                }
            )
        }
        coverage.attendance.let {
            add("考勤" to if (it.available) range(it.from, it.to) + "，${it.recordCount} 条" else "未获取到")
        }
        add("考试" to if (coverage.exam.available) "覆盖 ${coverage.exam.semesterCount} 个学期" else "未获取到")
        coverage.timetable.let {
            add("课表" to if (it.available) it.semesters.joinToString(" ") else "未获取到")
        }
    }
    notes.forEach { (label, value) -> NoteRow(label, value) }
}

@Composable
private fun ReportSection(title: String?, rows: List<Pair<String, String>>) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        rows.forEach { (label, value) -> ReportRow(label, value) }
    }
}

@Composable
private fun ReportRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = 50.n1 withNight 70.n1,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(2f),
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun NoteRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = 50.n1 withNight 70.n1,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = 50.n1 withNight 70.n1,
            modifier = Modifier.weight(2f),
            textAlign = TextAlign.End
        )
    }
}

private fun money(fen: Long): String = String.format(Locale.ROOT, "¥%.2f", fen / 100.0)

private fun percent(share: Double): String = "${Math.round(share * 100)}%"

private fun monthDay(date: String): String = date.takeLast(5)

private fun range(from: String?, to: String?): String =
    if (from == null || to == null) "暂无记录" else "${monthDay(from)} 至 ${monthDay(to)}"
