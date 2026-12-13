package com.ahu.ahutong.ui.screen.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.ahu.ahutong.ui.components.AppPageScaffold
import com.ahu.ahutong.ui.components.AppSectionCard
import com.ahu.ahutong.ui.components.AppStateCard
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import com.ahu.ahutong.ui.state.ExamViewModel
import com.ahu.ahutong.ui.state.PredictedExamGroup
import com.ahu.ahutong.ui.state.confirmedCourseTimes
import com.ahu.ahutong.ui.state.groupPredictedExams
import com.ahu.ahutong.ui.state.timeText
import com.kyant.monet.n1
import com.kyant.monet.withNight
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 考试预测页：独立于正式排考，始终可进。
 * 教务已公布正式安排的课程留在列表里，标成「已出正式安排」并显示正式时间。
 */
@Composable
fun ExamPredictionScreen(
    examViewModel: ExamViewModel = hiltViewModel(),
    onBack: (() -> Unit)? = null
) {
    LaunchedEffect(Unit) {
        examViewModel.loadExam()
        examViewModel.loadPrediction()
    }
    val exams = examViewModel.data.observeAsState().value?.valueOrNull().orEmpty()
    val prediction by examViewModel.prediction.collectAsState()
    val groups = groupPredictedExams(
        prediction.items,
        remember(exams) { confirmedCourseTimes(exams) }
    )

    val footer = listOfNotNull(
        prediction.generatedAt?.let { generatedAt ->
            "数据更新于 " + GENERATED_AT.format(OffsetDateTime.parse(generatedAt).toInstant().atZone(ZoneId.systemDefault()))
        },
        "部分日期的考场数据暂缺，可能漏报".takeIf { prediction.incomplete }
    )

    // 正文必须具名传给 content：这个骨架的最后一个参数是自由叠放层，尾随写法会让整页内容叠在一起。
    val pageContent: @Composable ColumnScope.() -> Unit = {
        when {
            groups.isNotEmpty() -> {
                Text(
                    text = "预测基于教务教室占用推断，个人排考以教务最终公布为准。",
                    style = MaterialTheme.typography.bodySmall,
                    color = 50.n1 withNight 70.n1
                )
                groups.forEach { group -> PredictedExamCard(group) }
            }
            prediction.loading -> AppStateCard.Loading(
                message = "加载中…",
                modifier = Modifier.padding(vertical = 88.dp)
            )
            else -> AppStateCard.Empty(
                message = "暂无可预测的课程",
                modifier = Modifier.padding(vertical = 88.dp)
            )
        }
        if (footer.isNotEmpty()) {
            Text(
                text = footer.joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                color = 50.n1 withNight 70.n1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    AppPageScaffold(
        title = "考试预测",
        onBack = onBack,
        modifier = Modifier.fillMaxSize(),
        bottomPadding = 48.dp,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = pageContent
    )
}

@Composable
private fun PredictedExamCard(group: PredictedExamGroup) {
    val confirmed = group.formalTime != null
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
                    .background(
                        if (confirmed) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                    )
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (confirmed) "已出正式安排" else "预测",
                    color = if (confirmed) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimary
                    },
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

private val GENERATED_AT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM月dd日 HH:mm")
