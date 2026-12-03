package com.ahu.ahutong.ui.screen.annualreport

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MailOutline
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.ahu.ahutong.data.annualreport.AcademicFootprintCard
import com.ahu.ahutong.data.annualreport.AnnualPrivacyOptions
import com.ahu.ahutong.data.annualreport.AnnualQuizPrompt
import com.ahu.ahutong.data.annualreport.AnnualReport
import com.ahu.ahutong.data.annualreport.AnnualReportPosterSection
import com.ahu.ahutong.data.annualreport.AnnualTimelineCard
import com.ahu.ahutong.data.annualreport.AppUsageSummaryCard
import com.ahu.ahutong.data.annualreport.AttendanceInsightCard
import com.ahu.ahutong.data.annualreport.CanteenUniverseCard
import com.ahu.ahutong.data.annualreport.DailyElectricityPoint
import com.ahu.ahutong.data.annualreport.DormLifeCard
import com.ahu.ahutong.data.annualreport.EffortAndGrowthCard
import com.ahu.ahutong.data.annualreport.GradeHighlightCard
import com.ahu.ahutong.data.annualreport.MonthlySpendPoint
import com.ahu.ahutong.data.annualreport.PersonaRadarScores
import com.ahu.ahutong.data.annualreport.SpecialMomentCard
import com.ahu.ahutong.ui.haptics.hapticClickable
import java.io.File
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/* ==================== 通用故事卡片视觉基元 ==================== */

@Composable
private fun StoryScrollContainer(
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 80.dp, bottom = 78.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content
    )
}

@Composable
private fun StoryGlassBlock(
    modifier: Modifier = Modifier,
    accent: Color = Color.White,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(24.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
private fun StoryHeroTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        lineHeight = 36.sp
    )
}

@Composable
private fun StoryCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = Color.White.copy(alpha = 0.78f),
        lineHeight = 22.sp
    )
}

@Composable
private fun MetricPairRow(
    leftLabel: String,
    leftValue: String,
    rightLabel: String,
    rightValue: String,
    accent: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MetricChipBox(Modifier.weight(1f), leftLabel, leftValue, accent)
        MetricChipBox(Modifier.weight(1f), rightLabel, rightValue, accent)
    }
}

@Composable
private fun MetricChipBox(
    modifier: Modifier,
    label: String,
    value: String,
    accent: Color
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color.White.copy(alpha = 0.07f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
        Text(
            value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ShareProgressBar(label: String, valueText: String, fraction: Float, accent: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                valueText,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.78f)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White.copy(alpha = 0.14f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0.05f, 1f))
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent)
            )
        }
    }
}

/* ==================== Page 1: 封面与时间锚点 ==================== */

@Composable
internal fun CoverStoryPage(
    report: AnnualReport,
    privacy: AnnualPrivacyOptions,
    lastYearCapsule: String?,
    accent: Color
) {
    val identity = report.identityCard
    StoryScrollContainer {
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${report.year}",
            fontSize = 68.sp,
            fontWeight = FontWeight.Black,
            color = Color.White,
            lineHeight = 72.sp
        )
        val greetingName = if (privacy.hideIdentity) "安大同学" else report.studentName
        StoryHeroTitle("${greetingName}，这是你的安大年度记忆")
        if (!privacy.hideIdentity && !report.majorOrDepartment.isNullOrBlank()) {
            StoryCaption(report.majorOrDepartment)
        }

        if (identity != null) {
            StoryGlassBlock(accent = accent) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.School, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text(
                        identity.stageBadge,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                }
                if (identity.daysAtAhu != null) {
                    Text(
                        text = "来到安大的第 ${identity.daysAtAhu} 天",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
                StoryCaption(identity.stageSubtitle)

                identity.collegeProgressPercent?.let { pct ->
                    ShareProgressBar(
                        label = "大学旅程进度",
                        valueText = "${"%.1f".format(Locale.CHINA, pct)}%",
                        fraction = pct / 100f,
                        accent = accent
                    )
                }

                val coords = listOfNotNull(identity.campus, identity.dormitoryLabel).joinToString(" · ")
                if (coords.isNotBlank()) {
                    Text(
                        text = "驻守坐标：$coords",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }

        if (!lastYearCapsule.isNullOrBlank()) {
            StoryGlassBlock(accent = Color(0xFFFFD54F)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.MailOutline, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(18.dp))
                    Text("拆封 ${report.year - 1} 年的时空胶囊", color = Color(0xFFFFD54F), fontWeight = FontWeight.Bold)
                }
                Text("「$lastYearCapsule」", color = Color.White, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/* ==================== Page 2: 互动猜一猜 ==================== */

@Composable
internal fun QuizStoryPage(
    quiz: AnnualQuizPrompt,
    selectedIndex: Int?,
    accent: Color,
    onSelect: (Int) -> Unit
) {
    StoryScrollContainer {
        Spacer(Modifier.height(6.dp))
        StoryHeroTitle(quiz.question)
        StoryCaption("选一个你心中的答案，马上揭晓真实数据。")

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            quiz.options.forEachIndexed { idx, label ->
                val isSelected = selectedIndex == idx
                val isCorrect = idx == quiz.correctIndex
                val revealed = selectedIndex != null
                val borderColor = when {
                    revealed && isCorrect -> Color(0xFF4ADE80)
                    revealed && isSelected -> Color(0xFFF87171)
                    else -> Color.White.copy(alpha = 0.22f)
                }
                val bgColor = when {
                    revealed && isCorrect -> Color(0xFF4ADE80).copy(alpha = 0.18f)
                    revealed && isSelected -> Color(0xFFF87171).copy(alpha = 0.16f)
                    else -> Color.White.copy(alpha = 0.08f)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(bgColor)
                        .border(1.5.dp, borderColor, RoundedCornerShape(18.dp))
                        .hapticClickable(enabled = selectedIndex == null) { onSelect(idx) }
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${'A' + idx}. $label",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    if (revealed && isCorrect) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Color(0xFF4ADE80))
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectedIndex != null,
            enter = fadeIn() + slideInVertically { it / 3 }
        ) {
            StoryGlassBlock(accent = Color(0xFF4ADE80)) {
                val hit = selectedIndex == quiz.correctIndex
                Text(
                    text = if (hit) "答对了！${quiz.revealHeadline}" else "揭晓：${quiz.revealHeadline}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF86EFAC)
                )
                StoryCaption(quiz.revealDetail)
            }
        }
    }
}

/* ==================== Page 3: 安大通陪伴足迹与端侧模型 ==================== */

@Composable
internal fun AppUsageStoryPage(
    year: Int,
    usage: AppUsageSummaryCard,
    accent: Color
) {
    StoryScrollContainer {
        StoryHeroTitle("今年你一共打开了 ${usage.totalAppOpens} 次安大通")

        StoryGlassBlock(accent = accent) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("$year 安大通陪伴档案", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                usage.chronotypeLabel?.let { chrono ->
                    Text(
                        text = chrono,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.18f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (!usage.topFeatureName.isNullOrBlank()) {
                val timePart = usage.peakTimeLabel?.let { "，最常在 $it 使用" }.orEmpty()
                StoryCaption("你最常用的功能是「${usage.topFeatureName}」$timePart，一共使用了 ${usage.topFeatureCount} 次。")
            } else if (!usage.peakTimeLabel.isNullOrBlank()) {
                StoryCaption("你最常在 ${usage.peakTimeLabel} 打开安大通。")
            }

            if (!usage.busiestDayLabel.isNullOrBlank() && usage.busiestDayOpens > 0) {
                StoryCaption("${usage.busiestDayLabel} 你使用的最多，这一天一共打开了 ${usage.busiestDayOpens} 次安大通。")
            }

            if (!usage.unusedPopularFeatureName.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.15f))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "大部分人都用过的「${usage.unusedPopularFeatureName}」功能，你一次都没用过。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.92f),
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (!usage.modelBestUnderstoodMoment.isNullOrBlank()) {
            StoryGlassBlock(accent = accent) {
                Text("端侧模型最懂你的时刻", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = accent)
                Text(
                    text = usage.modelBestUnderstoodMoment,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.92f),
                    lineHeight = 22.sp
                )
            }
        }

        if (usage.topActions.isNotEmpty()) {
            StoryGlassBlock(accent = accent) {
                Text("全年常用功能排行", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                usage.topActions.forEach { act ->
                    ShareProgressBar(
                        label = act.title,
                        valueText = "${act.count} 次",
                        fraction = act.share,
                        accent = accent
                    )
                }
            }
        }
    }
}

/* ==================== Page 4: 学业课表、跨楼奔袭与考勤压哨 ==================== */

@Composable
internal fun AcademicStoryPage(
    academic: AcademicFootprintCard?,
    attendance: AttendanceInsightCard?,
    accent: Color
) {
    StoryScrollContainer {
        StoryHeroTitle(
            when {
                academic != null && academic.earlyEightCount > 0 -> "这一年，你扛过了 ${academic.earlyEightCount} 节早八"
                attendance != null -> "全年留下 ${attendance.totalRecords} 次课堂打卡"
                else -> "你的课堂时光"
            }
        )

        if (academic != null) {
            MetricPairRow(
                leftLabel = "修读课程",
                leftValue = "${academic.distinctCourseCount} 门",
                rightLabel = "累计课时",
                rightValue = "${academic.totalSessionCount} 节",
                accent = accent
            )
            MetricPairRow(
                leftLabel = "晚课陪伴",
                leftValue = "${academic.nightSessionCount} 节",
                rightLabel = "最满工作日",
                rightValue = academic.busiestWeekdayLabel ?: "—",
                accent = accent
            )

            if (academic.topBuildings.isNotEmpty()) {
                StoryGlassBlock(accent = accent) {
                    Text("常驻教学楼", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                    academic.topBuildings.forEach { stat ->
                        ShareProgressBar(
                            label = stat.building,
                            valueText = "${stat.count} 次课",
                            fraction = stat.share,
                            accent = accent
                        )
                    }
                }
            }

            // 跨楼奔袭 & 深度课表彩蛋
            val scheduleHighlights = buildList {
                if (academic.crossBuildingSwitchCount > 0) {
                    val routePart = academic.topCrossBuildingRoute?.let { "，最高频路线「$it」（${academic.topCrossBuildingRouteCount} 次）" }.orEmpty()
                    add("跨楼奔袭：全年紧邻换楼上课 ${academic.crossBuildingSwitchCount} 次$routePart。")
                }
                if (academic.maxConsecutiveSessionsInDay >= 4) {
                    val dayPart = academic.maxConsecutiveDayLabel?.let { "（$it）" }.orEmpty()
                    add("满课连堂纪录：单日最高连上 ${academic.maxConsecutiveSessionsInDay} 节课$dayPart。")
                }
                if (!academic.lightestWeekdayLabel.isNullOrBlank()) {
                    add("一周最空摸鱼日：${academic.lightestWeekdayLabel}排课最轻松。")
                }
                if (academic.weekendSessionCount > 0) {
                    add("周末加练：全年周末一共上了 ${academic.weekendSessionCount} 节课。")
                }
            }
            if (scheduleHighlights.isNotEmpty()) {
                StoryGlassBlock(accent = accent) {
                    Text("课表隐藏彩蛋", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                    scheduleHighlights.forEach { item ->
                        Text("· $item", color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodySmall, lineHeight = 20.sp)
                    }
                }
            }
        }

        if (attendance != null) {
            StoryGlassBlock(accent = accent) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("教务考勤雷达", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("准点率 ${attendance.onTimeRatePercent}%", color = accent, fontWeight = FontWeight.Bold)
                }
                attendance.buzzerBeater?.let { bb ->
                    StoryCaption("最极限压哨打卡：${bb.classDate}《${bb.courseName}》，距上课仅剩 ${bb.secondsBeforeStart} 秒冲进${bb.building.ifBlank { "教室" }}！")
                }
                attendance.earliestArrival?.let { ea ->
                    StoryCaption("最早到达纪录：${ea.classDate}《${ea.courseName}》，提前 ${ea.minutesBeforeStart} 分钟就位。")
                }
                if (attendance.buzzerBeater == null && attendance.earliestArrival == null) {
                    StoryCaption("共记录 ${attendance.totalRecords} 次考勤，其中正常打卡 ${attendance.normalCount} 次。")
                }
            }
        }
    }
}

/* ==================== Page 5: 成绩与培养方案高光 ==================== */

@Composable
internal fun GradeStoryPage(
    grade: GradeHighlightCard,
    privacy: AnnualPrivacyOptions,
    accent: Color
) {
    val hasCredits = grade.totalCreditsEarned > 0.0
    StoryScrollContainer {
        StoryHeroTitle(
            when {
                grade.progressPercentText != null -> "毕业进度已点亮 ${grade.progressPercentText}"
                hasCredits -> "稳稳拿下了 ${"%.1f".format(Locale.CHINA, grade.totalCreditsEarned)} 学分"
                else -> "每一步学业推进都算数"
            }
        )

        StoryGlassBlock(accent = accent) {
            if (grade.progressFraction != null) {
                ShareProgressBar(
                    label = grade.programName ?: "培养方案完成度",
                    valueText = grade.progressPercentText ?: "${(grade.progressFraction * 100).roundToInt()}%",
                    fraction = grade.progressFraction,
                    accent = accent
                )
            }
            if (hasCredits) {
                MetricPairRow(
                    leftLabel = "累计已获学分",
                    leftValue = "${"%.1f".format(Locale.CHINA, grade.totalCreditsEarned)}",
                    rightLabel = if (privacy.hideGrade) "绩点状态" else "平均绩点",
                    rightValue = if (privacy.hideGrade) "已隐藏" else (grade.gpaText ?: "—"),
                    accent = accent
                )
            } else if (!grade.gpaText.isNullOrBlank()) {
                MetricChipBox(
                    modifier = Modifier.fillMaxWidth(),
                    label = if (privacy.hideGrade) "绩点状态" else "平均绩点",
                    value = if (privacy.hideGrade) "已隐藏" else grade.gpaText,
                    accent = accent
                )
            }
            if (!privacy.hideGrade && grade.rankJumpDelta != null && grade.rankJumpDelta > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF4ADE80).copy(alpha = 0.16f))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "本年度专业排名跃升 +${grade.rankJumpDelta} 位，持续向上的感觉真好！",
                        color = Color(0xFF86EFAC),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (!privacy.hideGrade && grade.topCourse != null) {
            StoryGlassBlock(accent = accent) {
                Text("年度高光课程", style = MaterialTheme.typography.labelLarge, color = accent)
                Text(
                    text = "《${grade.topCourse.name}》",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                StoryCaption("成绩 ${grade.topCourse.gradeText} · ${grade.topCourse.credit} 学分，付出的每一小时都结出了果。")
            }
        }

        if (grade.heaviestCourse != null && grade.heaviestCourse.name != grade.topCourse?.name) {
            StoryGlassBlock(accent = accent) {
                Text("最硬核高学分课", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.72f))
                Text(
                    text = "《${grade.heaviestCourse.name}》 · ${grade.heaviestCourse.credit} 学分",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

/* ==================== Page 6: 安大干饭宇宙与一卡通全景 ==================== */

@Composable
internal fun CanteenStoryPage(
    canteen: CanteenUniverseCard,
    privacy: AnnualPrivacyOptions,
    accent: Color
) {
    StoryScrollContainer {
        StoryHeroTitle(
            canteen.favoriteCanteen?.let { "你的年度本命食堂是「$it」" } ?: "这一年的校园烟火账单"
        )

        MetricPairRow(
            leftLabel = "校园卡支出",
            leftValue = if (privacy.hideMoney) "已隐藏" else "¥${fenToYuan(canteen.totalExpenseFen)}",
            rightLabel = "食堂消费占比",
            rightValue = "${canteen.canteenSharePercent}%",
            accent = accent
        )

        MetricPairRow(
            leftLabel = "解锁窗口数",
            leftValue = "${canteen.uniqueWindowCount} 家",
            rightLabel = "正餐均价",
            rightValue = if (privacy.hideMoney) "已隐藏" else "¥${fenToYuan(canteen.avgMealFen)}",
            accent = accent
        )

        // 本命窗口 + 全校必吃榜对照 + 隐世宝藏窗口
        if (!canteen.favoriteWindowName.isNullOrBlank()) {
            StoryGlassBlock(accent = accent) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Restaurant, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text("年度最爱窗口", color = accent, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = canteen.favoriteWindowName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                val streakPart = if (canteen.longestWindowStreak >= 2) " · 最长连续打卡 ${canteen.longestWindowStreak} 天" else ""
                StoryCaption("累计光顾 ${canteen.favoriteWindowMeals} 餐$streakPart")

                canteen.schoolComparison?.let { cmp ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.copy(alpha = 0.16f))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(cmp.badge, color = accent, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                            Text(cmp.description, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                if (!canteen.hiddenGemWindowName.isNullOrBlank() && canteen.hiddenGemWindowName != canteen.favoriteWindowName) {
                    StoryCaption(
                        "隐世宝藏挖掘：你还悄悄光顾了「${canteen.hiddenGemWindowName}」${canteen.hiddenGemWindowMeals} 餐（${canteen.hiddenGemSchoolShareText ?: "冷门好店"}）。"
                    )
                }
            }
        }

        // 校园生活节律（周末留校率 + 最长连续在校天数）
        if (canteen.weekendStayRatePercent != null || canteen.longestActiveCampusStreakDays >= 3) {
            StoryGlassBlock(accent = accent) {
                Text("校园驻守节律", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                MetricPairRow(
                    leftLabel = "周末留校率",
                    leftValue = canteen.weekendStayRatePercent?.let { "$it%" } ?: "—",
                    rightLabel = "最长连续在校",
                    rightValue = "${canteen.longestActiveCampusStreakDays} 天",
                    accent = accent
                )
                canteen.weekendStayRatePercent?.let { rate ->
                    val tag = when {
                        rate >= 75 -> "妥妥的「留校常驻党」，周末的校园也有你的身影"
                        rate >= 45 -> "张弛有度的「弹性返校派」，校内外生活平衡得刚刚好"
                        else -> "高效的「周五回家党」，每个周末都留给了远方与家人"
                    }
                    StoryCaption("在 ${canteen.semesterWeekendTotal} 个在校周里有 ${canteen.weekendStayCount} 个周末留校刷卡，$tag。")
                }
            }
        }

        // 全年各月消费柱状趋势图
        if (canteen.monthlySpend.any { it.totalFen > 0 }) {
            StoryGlassBlock(accent = accent) {
                val peakMonth = canteen.monthlySpend.maxByOrNull { if (privacy.hideMoney) it.txnCount.toLong() else it.totalFen }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        if (privacy.hideMoney) "全年各月刷卡活跃度" else "全年各月消费趋势",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    peakMonth?.let { pm ->
                        Text(
                            text = if (privacy.hideMoney) "峰值 ${pm.label} (${pm.txnCount}笔)" else "峰值 ${pm.label} ¥${fenToYuanInt(pm.totalFen)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                MonthlySpendBarChart(
                    points = canteen.monthlySpend,
                    hideMoney = privacy.hideMoney,
                    accent = accent
                )
            }
        }

        // 常驻食堂排行
        if (canteen.canteenRanks.isNotEmpty()) {
            StoryGlassBlock(accent = accent) {
                Text("你的食堂偏爱榜", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                canteen.canteenRanks.take(4).forEach { row ->
                    val valText = if (privacy.hideMoney) "${row.count} 餐" else "${row.count} 餐 · ¥${fenToYuanInt(row.totalFen)}"
                    ShareProgressBar(
                        label = row.name,
                        valueText = valText,
                        fraction = row.share,
                        accent = accent
                    )
                }
            }
        }

        // 非食堂校园消费 TOP 榜
        if (canteen.nonCanteenTopMerchants.isNotEmpty()) {
            StoryGlassBlock(accent = accent) {
                Text("食堂之外的常去据点", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                canteen.nonCanteenTopMerchants.forEach { row ->
                    val valText = if (privacy.hideMoney) "${row.count} 次" else "${row.count} 次 · ¥${fenToYuanInt(row.totalFen)}"
                    ShareProgressBar(
                        label = row.name,
                        valueText = valText,
                        fraction = row.share,
                        accent = accent
                    )
                }
            }
        }

        // 三餐与夜宵时间分布
        if (canteen.mealDistribution.isNotEmpty()) {
            StoryGlassBlock(accent = accent) {
                Text("三餐与夜宵节律", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                canteen.mealDistribution.forEach { slot ->
                    ShareProgressBar(
                        label = slot.label,
                        valueText = "${slot.count} 次 (${(slot.share * 100).roundToInt()}%)",
                        fraction = slot.share,
                        accent = accent
                    )
                }
            }
        }

        // 16 周干饭热力点阵
        if (canteen.heatmapWeeks.isNotEmpty()) {
            StoryGlassBlock(accent = accent) {
                Text("近期干饭热力图", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    canteen.heatmapWeeks.forEach { col ->
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            col.forEach { meals ->
                                val alpha = when {
                                    meals <= 0 -> 0.10f
                                    meals == 1 -> 0.45f
                                    else -> 0.92f
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(10.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (meals > 0) accent.copy(alpha = alpha) else Color.White.copy(alpha = alpha))
                                )
                            }
                        }
                    }
                }
            }
        }

        // 年度最豪横消费日回放 + 最省钱校园日
        if (canteen.highSpendDayDetail != null || canteen.frugalDay != null) {
            StoryGlassBlock(accent = accent) {
                Text("消费之最回放", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                canteen.highSpendDayDetail?.let { hd ->
                    val amountPart = if (privacy.hideMoney) "${hd.txnCount} 笔刷卡" else "¥${fenToYuan(hd.totalFen)}（${hd.txnCount} 笔）"
                    Text(
                        text = "最豪横的一天：${hd.day} · $amountPart",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent
                    )
                    hd.items.forEach { item ->
                        val sanitized = if (privacy.hideMoney) item.substringBefore(" ¥") else item
                        Text("  · $sanitized", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.84f))
                    }
                }
                if (canteen.frugalDay != null && canteen.frugalDayFen != null) {
                    val frugalText = if (privacy.hideMoney) "${canteen.frugalDay}（极简消费日）" else "${canteen.frugalDay}，全天仅花 ¥${fenToYuan(canteen.frugalDayFen)}"
                    StoryCaption("最克制的一天：$frugalText")
                }
            }
        }

        // 校园卡充值习惯与余额警戒线
        canteen.rechargeHabit?.let { rh ->
            StoryGlassBlock(accent = accent) {
                Text("校园卡充值习惯", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                MetricPairRow(
                    leftLabel = "全年充值次数",
                    leftValue = "${rh.rechargeCount} 次",
                    rightLabel = "最爱单次充",
                    rightValue = if (privacy.hideMoney) "已隐藏" else rh.mostCommonRechargeFen?.let { "¥${fenToYuanInt(it)}" } ?: "—",
                    accent = accent
                )
                if (!privacy.hideMoney && rh.avgPreRechargeBalanceFen != null) {
                    StoryCaption("你的心理安全线：平均卡里剩 ¥${fenToYuan(rh.avgPreRechargeBalanceFen)} 时就会果断续费。")
                }
            }
        }

        // 跨维度趣味彩蛋合集
        val funFacts = buildList {
            canteen.earliestMorningPurchase?.let { ep ->
                add("最早清晨刷卡：${ep.day} ${ep.time} · ${ep.merchant}。")
            }
            canteen.latestNightPurchase?.let { np ->
                add("最晚深夜消费：${np.day} ${np.time} · ${np.merchant}。")
            }
            if (canteen.earlyEightBreakfastCount != null && canteen.earlyEightTotalForMatch != null) {
                add("早八早餐率：在 ${canteen.earlyEightTotalForMatch} 个早八日里，有 ${canteen.earlyEightBreakfastCount} 次课前买到了热乎早饭。")
            }
            if (canteen.fastestPostClassSprintMinutes != null) {
                val target = canteen.fastestPostClassCanteen ?: "食堂"
                add("最快下课干饭冲刺：下课铃响后仅 ${canteen.fastestPostClassSprintMinutes} 分钟就刷上了${target}！")
            }
            if (canteen.crossParkTrips != null && canteen.crossParkTargetCanteen != null) {
                add("跨园奔赴：住在${canteen.homeParkName}的你，今年跨园干饭 ${canteen.crossParkTrips} 次，最常奔赴${canteen.crossParkTargetCanteen}。")
            }
            canteen.lowestBalanceMoment?.let { lb ->
                val balText = if (privacy.hideMoney) "不足 1 元" else "¥${fenToYuan(lb.balanceFen)}"
                add("余额惊险瞬间：${lb.day} ${lb.time} 在${lb.merchant}刷完后，卡里只剩 $balText！")
            }
            canteen.bathroomStat?.let { bs ->
                val range = if (privacy.hideMoney) "" else "（最省 ¥${fenToYuan(bs.cheapestFen)} / 最长 ¥${fenToYuan(bs.mostExpensiveFen)}）"
                add("浴室水控：全年刷卡洗浴 ${bs.count} 次$range。")
            }
        }
        if (funFacts.isNotEmpty()) {
            StoryGlassBlock(accent = accent) {
                Text("校园烟火名场面", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                funFacts.forEach { fact ->
                    Text("· $fact", color = Color.White.copy(alpha = 0.88f), style = MaterialTheme.typography.bodySmall, lineHeight = 20.sp)
                }
            }
        }
    }
}

@Composable
private fun MonthlySpendBarChart(
    points: List<MonthlySpendPoint>,
    hideMoney: Boolean,
    accent: Color
) {
    val maxVal = points.maxOfOrNull { if (hideMoney) it.txnCount.toLong() else it.totalFen }?.coerceAtLeast(1L) ?: 1L
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(112.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        points.forEach { pt ->
            val v = if (hideMoney) pt.txnCount.toLong() else pt.totalFen
            val frac = (v.toFloat() / maxVal.toFloat()).coerceIn(0f, 1f)
            val barH = if (v > 0) (frac * 78f).coerceAtLeast(6f) else 3f
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barH.dp)
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(if (v > 0) accent.copy(alpha = 0.35f + 0.65f * frac) else Color.White.copy(alpha = 0.12f))
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${pt.month}",
                    fontSize = 10.sp,
                    color = Color.White.copy(alpha = 0.68f),
                    maxLines = 1
                )
            }
        }
    }
}

/* ==================== Page 7: 年度高光时间轴 ==================== */

@Composable
internal fun TimelineStoryPage(
    year: Int,
    timeline: AnnualTimelineCard,
    accent: Color
) {
    StoryScrollContainer {
        StoryHeroTitle("你的 $year 安大高光时间轴")
        StoryCaption("把这一年散落在课表、考勤与校园卡里的关键瞬间，连成一条闪闪发光的线。")

        StoryGlassBlock(accent = accent) {
            timeline.events.forEachIndexed { idx, ev ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .size(11.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        if (idx < timeline.events.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(48.dp)
                                    .background(accent.copy(alpha = 0.32f))
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(bottom = if (idx < timeline.events.lastIndex) 12.dp else 0.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${ev.dateLabel} · ${ev.title}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent
                        )
                        Text(
                            text = ev.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.88f),
                            lineHeight = 19.sp
                        )
                    }
                }
            }
        }
    }
}

/* ==================== Page 8: 宿舍四季与生活碎片 ==================== */

@Composable
internal fun DormLifeStoryPage(
    dorm: DormLifeCard,
    accent: Color
) {
    StoryScrollContainer {
        StoryHeroTitle("安大的四季，都藏在这些日常里")

        if (dorm.electricityTotalKwh != null) {
            StoryGlassBlock(accent = accent) {
                Text("宿舍用电档案", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                MetricPairRow(
                    leftLabel = "统计期耗电",
                    leftValue = "${"%.1f".format(Locale.CHINA, dorm.electricityTotalKwh)} 度",
                    rightLabel = "约充满手机",
                    rightValue = "${dorm.equivalentPhoneCharges ?: 0} 次",
                    accent = accent
                )
                if (dorm.electricityPoints.size >= 3) {
                    ElectricityBarChart(points = dorm.electricityPoints, accent = accent)
                }
                if (dorm.peakElectricityDay != null && dorm.peakElectricityKwh != null) {
                    StoryCaption(
                        "用电峰值日：${dorm.peakElectricityDay}，单日消耗 ${"%.1f".format(Locale.CHINA, dorm.peakElectricityKwh)} 度电。"
                    )
                }
                if (dorm.lowestElectricityDay != null && dorm.lowestElectricityKwh != null) {
                    StoryCaption(
                        "最省电日：${dorm.lowestElectricityDay}，仅消耗 ${"%.1f".format(Locale.CHINA, dorm.lowestElectricityKwh)} 度电。"
                    )
                }
                if (!dorm.vacationRhythmHint.isNullOrBlank()) {
                    StoryCaption("离返校心跳：${dorm.vacationRhythmHint}")
                }
            }
        }

        if (dorm.expressTotalCount > 0) {
            StoryGlassBlock(accent = accent) {
                Text("校园驿站常客", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                MetricPairRow(
                    leftLabel = "记录取件码",
                    leftValue = "${dorm.expressTotalCount} 件",
                    rightLabel = "单日最高取件",
                    rightValue = "${dorm.maxExpressSingleDay} 件",
                    accent = accent
                )
                dorm.topExpressStation?.let { StoryCaption("最常光顾：$it") }
            }
        }

        dorm.appearanceSummary?.let { ap ->
            StoryGlassBlock(accent = accent) {
                Text("你的安大通美学偏好", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                StoryCaption(
                    "界面风格：${ap.uiThemeLabel} · 色彩模式：${ap.themeModeLabel}" +
                        if (ap.hasCustomWallpaper) " · 已换上专属自定义壁纸" else ""
                )
            }
        }
    }
}

@Composable
private fun ElectricityBarChart(
    points: List<DailyElectricityPoint>,
    accent: Color
) {
    val maxKwh = points.maxOfOrNull { it.kwh }?.coerceAtLeast(0.5) ?: 1.0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        points.forEachIndexed { idx, pt ->
            val frac = (pt.kwh / maxKwh).toFloat().coerceIn(0f, 1f)
            val barH = (frac * 64f).coerceAtLeast(5f)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barH.dp)
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(accent.copy(alpha = 0.35f + 0.65f * frac))
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (idx == 0 || idx == points.lastIndex || idx == points.size / 2) pt.dayLabel else "",
                    fontSize = 9.sp,
                    color = Color.White.copy(alpha = 0.62f),
                    maxLines = 1
                )
            }
        }
    }
}

/* ==================== Page 9: 隐形努力、笔记板书与资料库 ==================== */

@Composable
internal fun EffortStoryPage(
    effort: EffortAndGrowthCard,
    accent: Color
) {
    StoryScrollContainer {
        StoryHeroTitle("每一份隐形努力，都被悄悄记了下来")

        if (effort.notePhotoCount > 0) {
            StoryGlassBlock(accent = accent) {
                Text("课堂笔记胶片墙 · ${effort.notePhotoCount} 张", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                effort.topNoteCourse?.let { course ->
                    StoryCaption("拍照最多的硬核课程：《$course》（共 ${effort.topNoteCourseCount} 张板书）")
                }
                effort.firstNoteMoment?.let { StoryCaption("今年第一张板书：$it") }
                effort.latestNightNoteMoment?.let { StoryCaption("最晚一次拍板书：$it") }
                val validPhotos = effort.filmstripPhotoPaths.filter { it.isNotBlank() && File(it).isFile }
                if (validPhotos.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        validPhotos.forEach { path ->
                            AsyncImage(
                                model = File(path),
                                contentDescription = "课堂笔记照片",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(92.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.1f))
                            )
                        }
                    }
                }
            }
        }

        effort.repoDownloadSummary?.let { repo ->
            StoryGlassBlock(accent = accent) {
                Text("资料库学习足迹", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                MetricPairRow(
                    leftLabel = "下载复习资料",
                    leftValue = "${repo.fileCount} 份",
                    rightLabel = "累计资料体积",
                    rightValue = formatBytes(repo.totalBytes),
                    accent = accent
                )
                repo.topFolder?.let { StoryCaption("最常翻阅目录：$it") }
            }
        }

        if (effort.totalWorksCount > 0) {
            StoryGlassBlock(accent = accent) {
                Text("学习通作业与进度", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                MetricPairRow(
                    leftLabel = "已完成作业",
                    leftValue = "${effort.completedWorksCount}/${effort.totalWorksCount}",
                    rightLabel = "平均章节进度",
                    rightValue = effort.avgCourseProgressPercent?.let { "$it%" } ?: "—",
                    accent = accent
                )
                effort.toughestWorkCourse?.let { c ->
                    StoryCaption("作业量断层第一：《$c》（${effort.toughestWorkCount} 次作业）")
                }
            }
        }

        effort.assistantSummary?.let { ai ->
            StoryGlassBlock(accent = accent) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Text("安大通 AI 战友", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = Color.White)
                }
                MetricPairRow(
                    leftLabel = "对话会话",
                    leftValue = "${ai.sessionCount} 段",
                    rightLabel = "消耗 Token",
                    rightValue = formatCompact(ai.totalTokens),
                    accent = accent
                )
                StoryCaption("发出 ${ai.userMessageCount} 条提问，其中 ${ai.academicAnswerCount} 次学业答疑、${ai.lateNightSessionCount} 次深夜陪伴。")
            }
        }
    }
}

/* ==================== Page 10: 共享课表搭子默契卡 ==================== */

@Composable
internal fun SpecialMomentStoryPage(
    special: SpecialMomentCard,
    accent: Color
) {
    StoryScrollContainer {
        StoryHeroTitle("和搭子一起走过的学期默契")

        special.sharedScheduleSynergy?.let { sy ->
            StoryGlassBlock(accent = accent) {
                Text("共享课表 · 搭子默契卡", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = accent)
                MetricPairRow(
                    leftLabel = "每周共同空课",
                    leftValue = "${sy.sharedFreeSlotCount} 大节",
                    rightLabel = "同框课程",
                    rightValue = "${sy.overlappingCourseNames.size} 门",
                    accent = accent
                )
                if (sy.overlappingCourseNames.isNotEmpty()) {
                    StoryCaption("一起上过的课：${sy.overlappingCourseNames.take(4).joinToString("、")}")
                }
                val earlyCompare = when {
                    sy.myEarlyEightCount > sy.partnerEarlyEightCount -> "早八 PK：你比 TA 多扛了 ${sy.myEarlyEightCount - sy.partnerEarlyEightCount} 节早八"
                    sy.myEarlyEightCount < sy.partnerEarlyEightCount -> "早八 PK：TA 比你多扛了 ${sy.partnerEarlyEightCount - sy.myEarlyEightCount} 节早八"
                    else -> "早八 PK：你们的早八数一模一样，同甘共苦！"
                }
                StoryCaption(earlyCompare)
            }
        }
    }
}

/* ==================== Page 11: 终页年度人格 + 雷达图 + 模块自选 + 脱敏 + 长图保存 + 胶囊 ==================== */

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PersonaPosterPage(
    report: AnnualReport,
    privacy: AnnualPrivacyOptions,
    availablePosterSections: List<AnnualReportPosterSection>,
    excludedPosterSections: Set<AnnualReportPosterSection>,
    savedCapsule: String?,
    aiPoem: String?,
    generatingPoem: Boolean,
    exporting: Boolean,
    accent: Color,
    onToggleHideIdentity: () -> Unit,
    onToggleHideMoney: () -> Unit,
    onToggleHideGrade: () -> Unit,
    onTogglePosterSection: (AnnualReportPosterSection) -> Unit,
    onGenerateAiPoem: () -> Unit,
    onExportPoster: () -> Unit,
    onOpenCapsuleDialog: () -> Unit
) {
    val persona = report.personaCard
    StoryScrollContainer {
        StoryHeroTitle(persona.title)
        StoryCaption(persona.subtitle)

        StoryGlassBlock(accent = accent) {
            RadarChartCanvas(
                radar = persona.radar,
                accent = accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                persona.tags.forEach { tag ->
                    Text(
                        text = tag,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(accent.copy(alpha = 0.28f))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // 可选 AI 定制年度寄语
        StoryGlassBlock(accent = accent) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Text("AI 定制年度寄语", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(accent.copy(alpha = 0.24f))
                        .hapticClickable(enabled = !generatingPoem) { onGenerateAiPoem() }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    if (generatingPoem) {
                        CircularProgressIndicator(modifier = Modifier.size(14.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text(
                            text = if (aiPoem.isNullOrBlank()) "生成寄语" else "重新生成",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
            if (!aiPoem.isNullOrBlank()) {
                Text(
                    text = aiPoem,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.92f),
                    lineHeight = 23.sp
                )
            } else {
                StoryCaption("仅使用脱敏后的校园关键词生成专属寄语，生成后会自动写入下方长图海报。")
            }
        }

        // 自定义长图展示模块选择
        StoryGlassBlock(accent = accent) {
            val selectedCount = availablePosterSections.count { it !in excludedPosterSections }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    Text("自定义长图展示模块", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
                }
                Text(
                    text = "已选 $selectedCount/${availablePosterSections.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                availablePosterSections.forEach { section ->
                    val included = section !in excludedPosterSections
                    PrivacyTogglePill(
                        label = section.label,
                        active = included,
                        accent = accent,
                        onClick = { onTogglePosterSection(section) }
                    )
                }
            }
        }

        // 脱敏分享控制条
        StoryGlassBlock(accent = Color.White) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.VisibilityOff, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
                Text("保存长图前一键脱敏", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = Color.White)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PrivacyTogglePill("隐藏姓名/学号", privacy.hideIdentity, accent, onToggleHideIdentity)
                PrivacyTogglePill("隐藏消费金额", privacy.hideMoney, accent, onToggleHideMoney)
                PrivacyTogglePill("隐藏 GPA/成绩", privacy.hideGrade, accent, onToggleHideGrade)
            }
        }

        // 操作按钮：保存完整长图 + 写时空胶囊
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1.3f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(accent)
                    .hapticClickable(enabled = !exporting) { onExportPoster() },
                contentAlignment = Alignment.Center
            ) {
                if (exporting) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Download, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text("保存完整长图海报", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(0.95f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                    .hapticClickable { onOpenCapsuleDialog() },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.MailOutline, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(
                        if (savedCapsule.isNullOrBlank()) "写给明年" else "修改胶囊",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (!savedCapsule.isNullOrBlank()) {
            StoryCaption("已封存给 ${report.year + 1} 年的自己：「$savedCapsule」")
        }
    }
}

@Composable
private fun PrivacyTogglePill(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) accent.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.08f))
            .border(1.dp, if (active) accent else Color.White.copy(alpha = 0.2f), RoundedCornerShape(50))
            .hapticClickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (active) Color.White else Color.White.copy(alpha = 0.35f))
        )
        Text(label, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@Composable
private fun RadarChartCanvas(
    radar: PersonaRadarScores,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val values = listOf(
        radar.earlyBird,
        radar.foodieExplorer,
        radar.nightOwl,
        radar.academicDrive,
        radar.budgetMaster
    )
    val labels = listOf("早八耐力", "干饭探索", "深夜活跃", "学业推进", "精打细算")

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(164.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val radius = size.minDimension * 0.46f
            val count = values.size

            for (ring in 1..4) {
                val r = radius * ring / 4f
                val path = Path()
                for (i in 0 until count) {
                    val angle = -PI / 2 + i * 2 * PI / count
                    val x = cx + r * cos(angle).toFloat()
                    val y = cy + r * sin(angle).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, Color.White.copy(alpha = 0.2f), style = Stroke(width = 1.2.dp.toPx()))
            }

            for (i in 0 until count) {
                val angle = -PI / 2 + i * 2 * PI / count
                drawLine(
                    color = Color.White.copy(alpha = 0.16f),
                    start = Offset(cx, cy),
                    end = Offset(cx + radius * cos(angle).toFloat(), cy + radius * sin(angle).toFloat()),
                    strokeWidth = 1.dp.toPx()
                )
            }

            val dataPath = Path()
            for (i in 0 until count) {
                val angle = -PI / 2 + i * 2 * PI / count
                val r = radius * values[i].coerceIn(0.15f, 1f)
                val x = cx + r * cos(angle).toFloat()
                val y = cy + r * sin(angle).toFloat()
                if (i == 0) dataPath.moveTo(x, y) else dataPath.lineTo(x, y)
            }
            dataPath.close()
            drawPath(dataPath, accent.copy(alpha = 0.38f))
            drawPath(dataPath, accent, style = Stroke(width = 2.4.dp.toPx()))
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(labels[0], style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(labels[4], style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                Text(labels[1], style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
            }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(labels[3], style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                Text(labels[2], style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
            }
        }
    }
}

private fun fenToYuan(fen: Long): String =
    String.format(Locale.CHINA, "%d.%02d", fen / 100, fen % 100)

private fun fenToYuanInt(fen: Long): String =
    String.format(Locale.CHINA, "%.0f", fen / 100.0)

private fun formatCompact(n: Int): String = when {
    n >= 10_000 -> "%.1f万".format(Locale.CHINA, n / 10_000.0)
    else -> n.toString()
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(Locale.CHINA, bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(Locale.CHINA, bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.0f KB".format(Locale.CHINA, bytes / 1024.0)
    else -> "$bytes B"
}
