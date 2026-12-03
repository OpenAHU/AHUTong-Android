package com.ahu.ahutong.ui.screen.main

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import com.ahu.ahutong.ui.haptics.hapticClickable as clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Schedule
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.AppCircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import com.ahu.ahutong.ui.haptics.HapticIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ahu.ahutong.feature.grade.R
import com.ahu.ahutong.ui.components.AppStateCard
import com.ahu.ahutong.ui.components.AppRefreshButton
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppTitleIconButton
import com.ahu.ahutong.ui.components.appLiquidGlassSurface
import com.ahu.ahutong.ui.components.SecondarySearchState
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import com.ahu.ahutong.ui.state.ExamViewModel
import com.ahu.ahutong.data.grade.PredictedExam
import com.ahu.ahutong.core.designsystem.RefreshState
import com.ahu.ahutong.ui.theme.LiquidGlassSurfaceLevel
import com.kyant.monet.a1
import com.kyant.monet.n1
import com.kyant.monet.withNight

import android.widget.Toast
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDateTime
import com.ahu.ahutong.data.model.ExamTimeRange
import com.ahu.ahutong.personalization.context.ExamDistanceBucket
import top.yukonga.miuix.kmp.icon.icons.useful.Refresh
import com.ahu.ahutong.core.designsystem.R as DesignSystemR

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Exam(
    examViewModel: ExamViewModel = hiltViewModel(),
    onBack: (() -> Unit)? = null
) {
    LaunchedEffect(Unit) {
        examViewModel.loadExam()
        examViewModel.loadPrediction()
    }
    val exam = examViewModel.data.observeAsState().value?.valueOrNull()
    val prediction by examViewModel.prediction.collectAsState()
    val profiles by examViewModel.studentProfiles.collectAsState()
    val isLoading by examViewModel.isLoading.collectAsState()
    val errorMessage by examViewModel.errorMessage.collectAsState()
    val context = LocalContext.current
    val mockRefreshRevision by examViewModel.mockRefreshRevisions.collectAsState(0L)

    LaunchedEffect(exam) {
        val now = LocalDateTime.now()
        val hoursUntil = exam.orEmpty().mapNotNull { parseStartTime(it.time) }
            .filter { !it.isBefore(now) }
            .minOfOrNull { java.time.Duration.between(now, it).toHours() }
        examViewModel.onExamDistance(
            when {
                exam.isNullOrEmpty() -> ExamDistanceBucket.NONE
                hoursUntil == null -> ExamDistanceBucket.NONE
                hoursUntil <= 24 -> ExamDistanceBucket.WITHIN_ONE_DAY
                hoursUntil <= 72 -> ExamDistanceBucket.WITHIN_THREE_DAYS
                hoursUntil <= 168 -> ExamDistanceBucket.WITHIN_SEVEN_DAYS
                else -> ExamDistanceBucket.LATER
            }
        )
    }

    LaunchedEffect(mockRefreshRevision) {
        if (mockRefreshRevision > 0 && examViewModel.usesMockData) {
            examViewModel.loadExam(isRefresh = true)
        }
    }

    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_LONG).show()
            examViewModel.errorMessage.value = null
        }
    }

    var isSearchActive by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val filteredExams = if (isSearchActive && searchQuery.isNotBlank()) {
        exam?.filter { it.course.contains(searchQuery, ignoreCase = true) } ?: emptyList()
    } else {
        exam.orEmpty()
    }

    val predictedGroups = if (prediction.visible) {
        groupPredictedExams(
            prediction.items.filter {
                !isSearchActive || searchQuery.isBlank() ||
                    it.name.orEmpty().contains(searchQuery, ignoreCase = true)
            }
        )
    } else {
        emptyList()
    }

    val pageContent: @Composable ColumnScope.() -> Unit = {
        if (isLoading != true) {
            if (predictedGroups.isNotEmpty()) {
                Text(
                    text = "预测基于教务教室占用推断，个人排考以教务最终公布为准。",
                    style = MaterialTheme.typography.bodySmall,
                    color = 50.n1 withNight 70.n1
                )
                predictedGroups.forEach { group ->
                    PredictedExamCard(group)
                }
            }
            if (filteredExams.isNotEmpty() || (profiles.size > 1 && searchQuery.isBlank())) {
                if (profiles.size > 1) {
                    profiles.filter { profile ->
                        searchQuery.isBlank() || filteredExams.any { it.studentProfile?.id == profile.id }
                    }.forEach { profile ->
                        val profileExams = filteredExams.filter { it.studentProfile?.id == profile.id }
                        Text(
                            text = profile.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                        androidx.compose.runtime.key(profile.id) {
                            if (profileExams.isEmpty()) {
                                Text("目前没有任何考试", modifier = Modifier.padding(vertical = 12.dp))
                            } else {
                                ExamList(profileExams)
                            }
                        }
                    }
                } else {
                    ExamList(filteredExams)
                }
            } else if (predictedGroups.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 80.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = when {
                            isSearchActive && searchQuery.isNotBlank() -> "未找到包含「${searchQuery}」的考试"
                            else -> "目前没有任何考试"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = 50.n1 withNight 80.n1
                    )
                }
            }
        } else {
            AppStateCard.Loading(
                message = "加载中…",
                modifier = Modifier.padding(vertical = 88.dp)
            )
        }
    }

    AppPageScaffold(
        title = stringResource(id = R.string.exam),
        onBack = onBack,
        modifier = Modifier.fillMaxSize(),
        search = SecondarySearchState(
            query = searchQuery,
            visible = isSearchActive,
            placeholder = "搜索课程名称…",
            onQueryChange = { searchQuery = it },
            onClose = {
                isSearchActive = false
                searchQuery = ""
            },
            onSubmit = {}
        ),
        trailingContent = {
            AppTitleIconButton(
                icon = DesignSystemR.drawable.ic_find,
                contentDescription = "搜索",
                onClick = { isSearchActive = true }
            )
            val refreshState by examViewModel.refreshState.collectAsState()
            AppRefreshButton(
                state = refreshState,
                contentDescription = "刷新考试",
                onClick = {
                    examViewModel.loadExam(isRefresh = true)
                }
            )
        },
        bottomPadding = 48.dp,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = pageContent
    )
}

@Composable
private fun ExamList(exams: List<com.ahu.ahutong.data.model.Exam>) {
    val sortedExams = exams.sortedWith(
        compareBy(
            { calcTime(it.time) },
            { parseStartTime(it.time) ?: LocalDateTime.MAX }
        )
    )
    // Split into active and finished
    val activeExams = sortedExams.filter { calcTime(it.time) != 2 }
    val finishedExams = sortedExams.filter { calcTime(it.time) == 2 }
    var showFinished by rememberSaveable { mutableStateOf(false) }

    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Active exams — always visible
        activeExams.forEach { examItem ->
            ExamCard(examItem = examItem, status = calcTime(examItem.time))
        }

        // Finished exams — collapsible
        if (finishedExams.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .appLiquidGlassSurface(
                        shape = SmoothRoundedCornerShape(12.dp),
                        fallbackColor = 100.n1 withNight 20.n1,
                        level = LiquidGlassSurfaceLevel.Control
                    )
                    .clickable { showFinished = !showFinished }
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "已结束 (${finishedExams.size})",
                    color = 30.n1 withNight 90.n1,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                Icon(
                    imageVector = if (showFinished) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (showFinished) "收起" else "展开",
                    tint = 50.n1 withNight 70.n1
                )
            }

            AnimatedVisibility(
                visible = showFinished,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    finishedExams.forEach { examItem ->
                        ExamCard(examItem = examItem, status = 2)
                    }
                }
            }
        }
    }
}

/** "磬苑校区-博学楼-博学楼A101" → "磬苑校区 博学楼A101" */
private fun shortenLocation(raw: String): String {
    val parts = raw.split("-")
    return if (parts.size >= 3) "${parts.first()} ${parts.last()}" else raw
}

@Composable
private fun ExamCard(
    examItem: com.ahu.ahutong.data.model.Exam,
    status: Int
) {
    val (statusText, statusIcon) = when (status) {
        0 -> "进行中" to Icons.Filled.AccessTime
        1 -> "未开始" to Icons.Outlined.Schedule
        2 -> "已结束" to Icons.Filled.CheckCircle
        else -> "时间错误" to Icons.Filled.Close
    }
    val badgeBg = when (status) {
        0 -> 95.a1 withNight 30.a1
        1 -> Color(0xFF2E7D32)
        2 -> 30.n1 withNight 70.n1
        else -> Color(0xFFC62828)
    }

    val cardContent: @Composable ColumnScope.() -> Unit = {
        // Course name + status badge
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = examItem.course,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleMedium,
                color = 0.n1 withNight 100.n1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .clip(SmoothRoundedCornerShape(8.dp))
                    .background(badgeBg)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = statusText,
                    color = Color.White,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
        // Time
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.AccessTime, null, tint = 50.n1 withNight 70.n1, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(examItem.time, color = 30.n1 withNight 90.n1, style = MaterialTheme.typography.bodyMedium)
        }
        // Location (shortened)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.LocationOn, null, tint = 50.n1 withNight 70.n1, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(shortenLocation(examItem.location), color = 50.n1 withNight 80.n1, style = MaterialTheme.typography.bodyMedium)
        }
        // Seat number — separate row
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.EventSeat, null, tint = 50.n1 withNight 70.n1, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("座位号：${examItem.seatNum}", color = 50.n1 withNight 80.n1, style = MaterialTheme.typography.bodyMedium)
        }
    }

    AppSectionCard(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = cardContent
    )
}


private data class PredictedExamGroup(
    val name: String,
    val date: String,
    val starts: List<String>,
    val end: String?
)

/** 同课同日合并成一条（预测只承诺日期）；多批次时段写「最早 起多批次」。 */
private fun groupPredictedExams(items: List<PredictedExam>): List<PredictedExamGroup> =
    items.groupBy { it.name.orEmpty().trim() to it.date }
        .map { (key, group) ->
            PredictedExamGroup(
                name = key.first,
                date = key.second,
                starts = group.mapNotNull { it.start?.trim()?.takeIf(String::isNotEmpty) }
                    .distinct()
                    .sorted(),
                end = group.mapNotNull { it.end?.trim()?.takeIf(String::isNotEmpty) }.maxOrNull()
            )
        }
        .sortedWith(compareBy({ it.date }, { it.starts.firstOrNull().orEmpty() }, { it.name }))

private fun PredictedExamGroup.timeText(): String = when {
    starts.size > 1 -> "$date ${starts.first()} 起多批次"
    starts.size == 1 -> end?.let { "$date ${starts.first()}–$it" } ?: "$date ${starts.first()}"
    else -> date
}

@Composable
private fun PredictedExamCard(group: PredictedExamGroup) {
    AppSectionCard(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = group.name,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleMedium,
                color = 0.n1 withNight 100.n1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .clip(SmoothRoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "预测",
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Filled.AccessTime,
                contentDescription = null,
                tint = 50.n1 withNight 70.n1,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = group.timeText(),
                color = 30.n1 withNight 90.n1,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}


fun calcTime(time: String?): Int {
    val now = LocalDateTime.now()
    val range = ExamTimeRange.parse(time) ?: return 3
    return when {
        now.isBefore(range.start) -> 1
        now.isAfter(range.end) -> 2
        else -> 0
    }
}

private fun parseStartTime(time: String?): LocalDateTime? = ExamTimeRange.parse(time)?.start
