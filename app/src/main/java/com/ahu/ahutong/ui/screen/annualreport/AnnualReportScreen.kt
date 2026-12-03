package com.ahu.ahutong.ui.screen.annualreport

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import com.ahu.ahutong.ui.components.AppTextField
import com.ahu.ahutong.ui.haptics.HapticIconButton
import com.ahu.ahutong.ui.haptics.hapticClickable
import com.ahu.ahutong.ui.state.AnnualReportPageKind
import com.ahu.ahutong.ui.state.AnnualReportViewModel
import com.kyant.monet.a1
import kotlinx.coroutines.launch

/**
 * 个人版安大通年度报告主页面：全屏故事流分页 + 透明悬浮顶栏 + 动态缺省裁剪 + 完整长图海报 + 时空胶囊。
 */
@Composable
fun AnnualReportScreen(
    onBack: () -> Unit,
    viewModel: AnnualReportViewModel = hiltViewModel()
) {
    val uiState by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val monetAccent = 65.a1

    var showCapsuleDialog by remember { mutableStateOf(false) }
    var capsuleDraft by remember { mutableStateOf("") }

    val readyState = uiState as? AnnualReportViewModel.UiState.Ready
    LaunchedEffect(readyState?.noticeMessage) {
        val msg = readyState?.noticeMessage ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        viewModel.consumeNotice()
    }

    val pageCount = readyState?.pages?.size ?: 1
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val currentKind = readyState?.pages?.getOrNull(pagerState.currentPage) ?: AnnualReportPageKind.COVER

    val targetAccent = when (currentKind) {
        AnnualReportPageKind.COVER -> monetAccent
        AnnualReportPageKind.QUIZ -> Color(0xFF60A5FA)
        AnnualReportPageKind.APP_USAGE -> Color(0xFF818CF8)
        AnnualReportPageKind.ACADEMIC -> Color(0xFF38BDF8)
        AnnualReportPageKind.GRADE -> Color(0xFF34D399)
        AnnualReportPageKind.CANTEEN -> Color(0xFFFB923C)
        AnnualReportPageKind.TIMELINE -> Color(0xFF2DD4BF)
        AnnualReportPageKind.DORM_LIFE -> Color(0xFFFBBF24)
        AnnualReportPageKind.EFFORT -> Color(0xFFA78BFA)
        AnnualReportPageKind.SPECIAL_MOMENT -> Color(0xFFF472B6)
        AnnualReportPageKind.PERSONA -> monetAccent
    }
    val animatedAccent by animateColorAsState(targetAccent, tween(380), label = "annualAccent")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0C1222),
                        Color(0xFF141E36).copy(alpha = 0.96f),
                        Color(0xFF0A0F1C)
                    )
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        when (val s = uiState) {
            is AnnualReportViewModel.UiState.Loading -> {
                AnnualReportLoadingView(
                    step = s.progress.stepIndex,
                    total = s.progress.totalSteps,
                    message = s.progress.message,
                    accent = animatedAccent,
                    onBack = onBack
                )
            }
            is AnnualReportViewModel.UiState.Error -> {
                AnnualReportErrorView(
                    message = s.message,
                    accent = animatedAccent,
                    onRetry = { viewModel.load(forceRefresh = true) },
                    onSample = { viewModel.loadSamplePreview() },
                    onBack = onBack
                )
            }
            is AnnualReportViewModel.UiState.Ready -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    // 全屏可滚动故事分页：内容自然滑过透明顶栏下方
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { pageIndex ->
                        when (s.pages[pageIndex]) {
                            AnnualReportPageKind.COVER -> CoverStoryPage(
                                report = s.report,
                                privacy = s.privacy,
                                lastYearCapsule = s.lastYearCapsule,
                                accent = animatedAccent
                            )
                            AnnualReportPageKind.QUIZ -> s.report.quizPrompt?.let { quiz ->
                                QuizStoryPage(
                                    quiz = quiz,
                                    selectedIndex = s.selectedQuizOption,
                                    accent = animatedAccent,
                                    onSelect = viewModel::selectQuizOption
                                )
                            }
                            AnnualReportPageKind.APP_USAGE -> s.report.appUsageCard?.let { usage ->
                                AppUsageStoryPage(
                                    year = s.report.year,
                                    usage = usage,
                                    accent = animatedAccent
                                )
                            }
                            AnnualReportPageKind.ACADEMIC -> AcademicStoryPage(
                                academic = s.report.academicCard,
                                attendance = s.report.attendanceCard,
                                accent = animatedAccent
                            )
                            AnnualReportPageKind.GRADE -> s.report.gradeCard?.let { gr ->
                                GradeStoryPage(gr, s.privacy, animatedAccent)
                            }
                            AnnualReportPageKind.CANTEEN -> s.report.canteenCard?.let { ct ->
                                CanteenStoryPage(ct, s.privacy, animatedAccent)
                            }
                            AnnualReportPageKind.TIMELINE -> s.report.timelineCard?.let { tl ->
                                TimelineStoryPage(s.report.year, tl, animatedAccent)
                            }
                            AnnualReportPageKind.DORM_LIFE -> s.report.dormLifeCard?.let { dl ->
                                DormLifeStoryPage(dl, animatedAccent)
                            }
                            AnnualReportPageKind.EFFORT -> s.report.effortCard?.let { ef ->
                                EffortStoryPage(ef, animatedAccent)
                            }
                            AnnualReportPageKind.SPECIAL_MOMENT -> s.report.specialMomentCard?.let { sp ->
                                SpecialMomentStoryPage(sp, animatedAccent)
                            }
                            AnnualReportPageKind.PERSONA -> PersonaPosterPage(
                                report = s.report,
                                privacy = s.privacy,
                                availablePosterSections = s.availablePosterSections,
                                excludedPosterSections = s.excludedPosterSections,
                                savedCapsule = s.savedCapsule,
                                aiPoem = s.aiPoem,
                                generatingPoem = s.generatingPoem,
                                exporting = s.exportingPoster,
                                accent = animatedAccent,
                                onToggleHideIdentity = viewModel::toggleHideIdentity,
                                onToggleHideMoney = viewModel::toggleHideMoney,
                                onToggleHideGrade = viewModel::toggleHideGrade,
                                onTogglePosterSection = viewModel::togglePosterSection,
                                onGenerateAiPoem = viewModel::generateAiPoem,
                                onExportPoster = {
                                    viewModel.exportPoster(context, animatedAccent.toArgb())
                                },
                                onOpenCapsuleDialog = {
                                    capsuleDraft = s.savedCapsule.orEmpty()
                                    showCapsuleDialog = true
                                }
                            )
                        }
                    }

                    // 透明悬浮顶部进度条与标题栏（无实底色，不遮挡下方滚动内容）
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            s.pages.indices.forEach { idx ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(3.5.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (idx <= pagerState.currentPage) animatedAccent
                                            else Color.White.copy(alpha = 0.22f)
                                        )
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${s.report.year} 安大通年度报告" + if (s.report.isMockData) " · 样例" else "",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.weight(1f)
                            )
                            HapticIconButton(onClick = onBack) {
                                Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White)
                            }
                        }
                    }

                    // 透明悬浮底部翻页控制条
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val canPrev = pagerState.currentPage > 0
                        val canNext = pagerState.currentPage < s.pages.lastIndex
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = if (canPrev) 0.16f else 0.06f))
                                .hapticClickable(enabled = canPrev) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "上一页",
                                tint = Color.White.copy(alpha = if (canPrev) 1f else 0.3f)
                            )
                        }

                        Text(
                            text = "${pagerState.currentPage + 1} / ${s.pages.size}",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White.copy(alpha = 0.78f)
                        )

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (canNext) animatedAccent else Color.White.copy(alpha = 0.06f))
                                .hapticClickable(enabled = canNext) {
                                    scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "下一页",
                                tint = Color.White.copy(alpha = if (canNext) 1f else 0.3f)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCapsuleDialog && readyState != null) {
        AppDialog(
            title = "写给 ${readyState.report.year + 1} 年的自己",
            subtitle = "留言仅保存在本机，明年年底报告自动拆封",
            onDismiss = { showCapsuleDialog = false },
            actions = listOf(
                AppDialogAction("取消", onClick = { showCapsuleDialog = false }),
                AppDialogAction(
                    label = "封存胶囊",
                    style = AppDialogActionStyle.Primary,
                    onClick = {
                        viewModel.saveCapsule(capsuleDraft)
                        showCapsuleDialog = false
                    }
                )
            ),
            content = {
                AppTextField(
                    value = capsuleDraft,
                    onValueChange = { if (it.length <= 240) capsuleDraft = it },
                    label = "写给明年的自己",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        )
    }
}

@Composable
private fun AnnualReportLoadingView(
    step: Int,
    total: Int,
    message: String,
    accent: Color,
    onBack: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        HapticIconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White)
        }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator(color = accent, strokeWidth = 3.dp)
            Text(
                text = message,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.SemiBold
            )
            LinearProgressIndicator(
                progress = { (step.toFloat() / total.coerceAtLeast(1)).coerceIn(0.08f, 1f) },
                color = accent,
                trackColor = Color.White.copy(alpha = 0.16f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
            Text(
                text = "所有年度数据均在本机本地计算，不上传成绩与账单",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f)
            )
        }
    }
}

@Composable
private fun AnnualReportErrorView(
    message: String,
    accent: Color,
    onRetry: () -> Unit,
    onSample: () -> Unit,
    onBack: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        HapticIconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp)
        ) {
            Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White)
        }
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(message, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(accent)
                        .hapticClickable { onRetry() }
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text("重试", color = Color.White, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .hapticClickable { onSample() }
                        .padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text("样例体验", color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
