package com.ahu.ahutong.ui.screen.main

import android.os.Build

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import com.ahu.ahutong.ui.haptics.hapticClickable as clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.collectAsState
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.schedule.gmis.GmisTermPolicy
import com.ahu.ahutong.data.schedule.gmis.GmisTimetableAdapter
import com.ahu.ahutong.data.schedule.PostgraduateScheduleController
import com.ahu.ahutong.data.schedule.PostgraduateTeachingWeek
import com.ahu.ahutong.data.model.ScheduleConfigBean
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.ui.screen.main.schedule.PostgraduateWeekDialog
import com.ahu.ahutong.ui.screen.main.schedule.ScheduleNowIndicator
import com.ahu.ahutong.ui.screen.main.schedule.nowIndicatorPosition
import java.time.ZoneId
import androidx.compose.material3.Icon
import com.ahu.ahutong.ui.haptics.HapticIconButton as IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.ahu.ahutong.ui.haptics.HapticTextButton as TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.hilt.navigation.compose.hiltViewModel
import com.ahu.ahutong.feature.schedule.R
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.ahu.ahutong.ui.screen.main.schedule.renderScheduleShareImage
import com.ahu.ahutong.ui.screen.main.schedule.saveScheduleBitmap
import com.ahu.ahutong.data.schedule.ScheduleSectionTimes
import com.ahu.ahutong.data.schedule.ScheduleCalendarSync
import com.ahu.ahutong.data.schedule.forDate
import com.ahu.ahutong.data.schedule.customCourseId
import com.ahu.ahutong.data.schedule.ScheduleUiPrefs
import com.ahu.ahutong.data.schedule.isSharedCourse
import com.ahu.ahutong.data.schedule.scheduleVisibleWeekdays
import com.ahu.ahutong.data.schedule.ScheduleSemester
import com.ahu.ahutong.data.debug.DebugClock
import com.ahu.ahutong.data.schedule.ScheduleHoliday
import com.ahu.ahutong.data.schedule.hasHolidayCourses
import com.ahu.ahutong.data.schedule.scheduleWeekDates
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.ui.components.appLiquidGlassSurface
import com.ahu.ahutong.ui.components.tourTarget
import com.ahu.ahutong.ui.components.AppToggle
import com.ahu.ahutong.ui.components.AppSelectField
import com.ahu.ahutong.ui.components.AppSelectOption
import com.ahu.ahutong.ui.components.AppModalBottomSheet
import com.ahu.ahutong.ui.components.AppTitleIconButton
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.GlassBackdropContainer
import com.ahu.ahutong.ui.components.headerScrim
import com.ahu.ahutong.ui.components.headerBackdropSource
import com.ahu.ahutong.ui.components.LocalIsLiquidGlassEnabled
import com.ahu.ahutong.ui.components.LocalGlassEffectsReduced
import com.ahu.ahutong.ui.components.LocalLiquidGlassAmbientBackdrop
import com.ahu.ahutong.ui.components.liquidGlassSurface
import com.ahu.ahutong.ui.components.liquidGlassTint
import com.ahu.ahutong.ui.components.isRadiantUi
import com.ahu.ahutong.ui.screen.main.schedule.CourseCard
import com.ahu.ahutong.ui.screen.main.schedule.CourseCardSpec
import com.ahu.ahutong.ui.screen.main.schedule.CourseDetailDialog
import com.ahu.ahutong.ui.screen.main.schedule.CoursePalettes
import com.ahu.ahutong.ui.screen.main.schedule.courseTonalPalettes
import com.ahu.ahutong.ui.screen.main.schedule.courseScheduleDescription
import com.ahu.ahutong.ui.screen.main.schedule.rememberCourseColors
import com.ahu.ahutong.ui.screen.main.schedule.scheduleDayDescription
import com.ahu.ahutong.ui.screen.main.schedule.schedulePeriodDescription
import com.ahu.ahutong.ui.screen.main.schedule.shortScheduleLocation
import com.ahu.ahutong.ui.screen.main.schedule.weekRangeText
import com.ahu.ahutong.ui.screen.main.schedule.weeklyCourseGroups
import com.ahu.ahutong.ui.screen.main.schedule.overlappingCourseGroups
import com.ahu.ahutong.ui.screen.main.schedule.hasCourseConflict
import com.ahu.ahutong.ui.screen.main.schedule.scheduleExamCourses
import com.ahu.ahutong.ui.screen.main.schedule.isExam
import com.ahu.ahutong.ui.screen.main.schedule.cardCapsuleText
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import com.ahu.ahutong.ui.state.ScheduleViewModel
import com.ahu.ahutong.ui.state.SharedScheduleOverlayViewModel
import com.ahu.ahutong.ui.theme.LiquidGlassSurfaceLevel
import com.kyant.capsule.ContinuousCapsule
import com.kyant.monet.LocalTonalPalettes
import com.kyant.monet.a1
import com.kyant.monet.n1
import com.kyant.monet.n2
import com.kyant.monet.withNight
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.time.LocalDate
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

import android.widget.Toast
import com.ahu.ahutong.ui.screen.main.schedule.CourseCardSpec.cellSpacing
import com.ahu.ahutong.personalization.action.AppActionId
import com.ahu.ahutong.personalization.recorder.BehaviorRecorder
import com.ahu.ahutong.personalization.semantic.ContentStateBucket
import com.ahu.ahutong.personalization.semantic.ErrorTypeBucket
import com.ahu.ahutong.personalization.semantic.MutationId
import com.ahu.ahutong.personalization.semantic.ResultCountBucket
import com.ahu.ahutong.personalization.semantic.SemanticDomain
import com.ahu.ahutong.core.common.toUserMessage
import com.ahu.ahutong.core.designsystem.R as DesignSystemR

private const val CURRENT_SEMESTER = "current"
private const val NEXT_SEMESTER = "next"

@Composable
fun Schedule(
    scheduleViewModel: ScheduleViewModel = hiltViewModel(),
    behaviorRecorder: BehaviorRecorder,
    graduateController: PostgraduateScheduleController? = null,
    graduateAccountId: String? = null,
    isActive: Boolean = true,
    onOpenCustomCourses: () -> Unit = {},
    onEditCustomCourse: (String) -> Unit = {},
    onOpenScheduleShare: () -> Unit = {},
    exams: List<Exam> = emptyList(),
    onLoadExams: (Boolean) -> Unit = {}
) {
    val isGraduate = graduateController != null
    val lifecycleOwner = LocalLifecycleOwner.current
    var currentTime by remember { mutableStateOf(DebugClock.nowZonedDateTime().withSecond(0).withNano(0)) }
    val today = currentTime.toLocalDate()
    val graduateState = graduateController?.state?.collectAsState()?.value
    LaunchedEffect(graduateController, today, isActive) {
        if (isActive) graduateController?.refreshCalendar()
    }
    val graduateCurrentTerm = graduateState?.selectedTerm?.let { term ->
        term == GmisTermPolicy.current(graduateState.terms, today)
    } == true
    val requiresGraduateWeek = isGraduate && graduateCurrentTerm && graduateState?.firstWeekMonday == null
    val graduateConfig = remember(
        graduateState?.firstWeekMonday, graduateState?.today, graduateCurrentTerm
    ) {
        graduateState?.firstWeekMonday?.let { monday ->
            val today = requireNotNull(graduateState).today
            val actualWeek = PostgraduateTeachingWeek.weekOn(monday, today)
            ScheduleConfigBean().apply {
                startTime = Date.from(monday.atStartOfDay(ZoneId.systemDefault()).toInstant())
                week = actualWeek.coerceIn(1, PostgraduateTeachingWeek.MAX_WEEK)
                weekDay = today.dayOfWeek.value
                isInSemester = graduateCurrentTerm && actualWeek in 1..PostgraduateTeachingWeek.MAX_WEEK
                isShowAll = false
            }
        }
    }
    val graduateGrid = remember(graduateState?.timetable) {
        graduateState?.timetable?.let(GmisTimetableAdapter::adapt)
    }
    val sectionTimetable = if (isGraduate) graduateGrid?.timetable.orEmpty() else ScheduleSectionTimes.timetable
    val sectionCount = if (isGraduate) sectionTimetable.keys.maxOrNull() ?: 14 else 13
    var showUnplacedCourses by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val undergraduateConfig by scheduleViewModel.scheduleConfig.observeAsState()
    val examStart = if (isGraduate || undergraduateConfig == null) null else scheduleViewModel.confirmedSemesterStart
    val examCourses = remember(exams, examStart) {
        examStart?.let { scheduleExamCourses(exams, it) }.orEmpty()
    }
    val currentTermWeekCount = maxOf(20, examCourses.maxOfOrNull { it.endWeek } ?: 0)
    val calendarWeekCount = if (isGraduate) PostgraduateTeachingWeek.MAX_WEEK else currentTermWeekCount
    val baseScheduleConfig = if (isGraduate) graduateConfig else undergraduateConfig
    val scheduleConfig = remember(
        baseScheduleConfig?.startTime?.time, baseScheduleConfig?.week,
        baseScheduleConfig?.isShowAll, baseScheduleConfig?.isInSemester, today, calendarWeekCount
    ) {
        baseScheduleConfig?.forDate(today, weekCount = calendarWeekCount)
    }
    val currentWeekday = scheduleConfig?.weekDay ?: 1
    var selectedSemesterKey by rememberSaveable(graduateAccountId, isGraduate, scheduleViewModel.currentAccountId) {
        mutableStateOf(CURRENT_SEMESTER)
    }
    val isSemesterPreview = !isGraduate && selectedSemesterKey != CURRENT_SEMESTER
    val weekCount = when {
        isGraduate -> maxOf(graduateGrid?.weekCount ?: 20, graduateConfig?.week ?: 1)
        isSemesterPreview -> 20
        else -> currentTermWeekCount
    }
    var currentWeek by rememberSaveable { mutableStateOf(scheduleConfig?.week ?: 1) }
    val pagerState = rememberPagerState(
        initialPage = (currentWeek - 1).coerceAtLeast(0),
        pageCount = { weekCount }
    )
    val state = rememberLazyListState(
        initialFirstVisibleItemIndex = (currentWeek - 3).coerceAtLeast(0)
    )
    val undergraduateResult = scheduleViewModel.schedule.observeAsState().value
    val graduateResult = remember(graduateGrid, graduateState?.error) {
        when {
            graduateGrid != null -> AhuResult.Success(graduateGrid.courses)
            graduateState?.error != null -> AhuResult.Failure(AhuError.Unknown(graduateState.error.orEmpty()))
            else -> null
        }
    }
    val scheduleResult = if (isGraduate) graduateResult else undergraduateResult
    val undergraduateNextResult = scheduleViewModel.nextSchedule.observeAsState().value
    val nextScheduleResult = if (isGraduate) null else undergraduateNextResult
    val isNextScheduleLoading by scheduleViewModel.isNextScheduleLoading.observeAsState(false)
    val semestersResult by scheduleViewModel.semesters.observeAsState()
    val isSemestersLoading by scheduleViewModel.isSemestersLoading.observeAsState(false)
    val semesterScheduleResult by scheduleViewModel.semesterSchedule.observeAsState()
    val previewedSemesterId by scheduleViewModel.previewedSemesterId.observeAsState()
    val isSemesterScheduleLoading by scheduleViewModel.isSemesterScheduleLoading.observeAsState(false)
    val scheduleFetchedAt by scheduleViewModel.scheduleFetchedAt.observeAsState()
    val weekResolvedAt by scheduleViewModel.weekResolvedAt.observeAsState()
    val isScheduleRefreshing by scheduleViewModel.isScheduleRefreshing.observeAsState(false)
    val scheduleRefreshError by scheduleViewModel.scheduleRefreshError.observeAsState()
    val scheduleHolidays by scheduleViewModel.scheduleHolidays.observeAsState(emptyMap())
    val selectedSemesterId = selectedSemesterKey.toIntOrNull()
    val availableSemesters = semestersResult?.valueOrNull().orEmpty()
    val selectedSemester = availableSemesters.firstOrNull { it.id == selectedSemesterId }
    val selectedSemesterLabel = when (selectedSemesterKey) {
        CURRENT_SEMESTER -> "当前学期"
        NEXT_SEMESTER -> "下学期（预览）"
        else -> selectedSemester?.name ?: "所选学期"
    }
    var isOverviewSchedule by rememberSaveable(graduateAccountId, isGraduate) { mutableStateOf(false) }
    var isSettingsVisible by rememberSaveable { mutableStateOf(false) }
    var renderCourseCards by remember { mutableStateOf(true) }
    var hasRenderedCards by remember { mutableStateOf(false) }
    val activeScheduleResult = when {
        !isSemesterPreview -> scheduleResult
        selectedSemesterKey == NEXT_SEMESTER -> nextScheduleResult
        previewedSemesterId == selectedSemesterId -> semesterScheduleResult
        else -> null
    }
    val schedule = remember(activeScheduleResult, isSemesterPreview, examCourses) {
        val courses = activeScheduleResult?.valueOrNull().orEmpty()
        if (isSemesterPreview) courses else courses + examCourses
    }
    val customCourseList by scheduleViewModel.customCourses.observeAsState(emptyList())
    val sharedOverlayViewModel: SharedScheduleOverlayViewModel = hiltViewModel()
    val sharedOverlayState by sharedOverlayViewModel.state.collectAsState()
    val overlayCourses by sharedOverlayViewModel.overlayCourses.collectAsState()
    val context = LocalContext.current

    // 并列课表与总览课表互斥：并列开着时总览一律让位（从共享课表页回来、进程重建都一样），并提示
    LaunchedEffect(sharedOverlayState.overlayEnabled) {
        if (sharedOverlayState.overlayEnabled && isOverviewSchedule) {
            isOverviewSchedule = false
            Toast.makeText(context, "已关闭总览课表", Toast.LENGTH_SHORT).show()
        }
    }

    val account = if (isGraduate) graduateAccountId else scheduleViewModel.currentAccountId
    var calendarSyncEnabled by remember {
        mutableStateOf(ScheduleUiPrefs.isCalendarSyncEnabled() && ScheduleCalendarSync.hasPermissions(context))
    }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            calendarSyncEnabled = ScheduleUiPrefs.isCalendarSyncEnabled() && ScheduleCalendarSync.hasPermissions(context)
        }
    }
    val calendarPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val granted = ScheduleCalendarSync.hasPermissions(context)
        ScheduleUiPrefs.setCalendarSyncEnabled(granted)
        calendarSyncEnabled = granted
        if (!granted) {
            Toast.makeText(context, "需在系统设置中授予日历权限才能同步", Toast.LENGTH_LONG).show()
        }
    }
    LaunchedEffect(isActive, account, graduateController, calendarSyncEnabled, lifecycleOwner) {
        if (!isActive) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (graduateController != null) {
                graduateController.onScheduleEntered(graduateAccountId)
                if (calendarSyncEnabled) graduateController.cleanPreviousCalendarWeek()
            } else {
                if (calendarSyncEnabled) scheduleViewModel.cleanPreviousCalendarWeek()
                scheduleViewModel.onScheduleEntered()
                onLoadExams(false)
            }
        }
    }
    LaunchedEffect(isActive, scheduleViewModel) {
        if (isActive) scheduleViewModel.calendarSyncFailures.collect {
            Toast.makeText(context, "写入系统日历失败，下次打开课表时重试", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(isSettingsVisible, isGraduate, scheduleViewModel.currentAccountId) {
        if (isSettingsVisible && !isGraduate) scheduleViewModel.loadSemesters()
    }

    // 当前时间指示线开关（持久化，默认关）：课表设置弹窗里可打开。
    var showNowTimeline by remember { mutableStateOf(ScheduleUiPrefs.isNowTimelineVisible()) }
    // 周末列开关（持久化，默认开）：关闭后剩余列自动均分宽度。
    var showSaturday by remember { mutableStateOf(ScheduleUiPrefs.isSaturdayVisible()) }
    var showSunday by remember { mutableStateOf(ScheduleUiPrefs.isSundayVisible()) }
    var showSectionEndTime by remember { mutableStateOf(ScheduleUiPrefs.isSectionEndTimeVisible()) }
    var coursePaletteId by remember { mutableStateOf(ScheduleUiPrefs.coursePaletteId()) }
    val visibleWeekdays = remember(showSaturday, showSunday) {
        scheduleVisibleWeekdays(showSaturday, showSunday)
    }
    val visibleDays = remember(visibleWeekdays) { visibleWeekdays.toSet() }
    val dayCount = visibleWeekdays.size

    val nowMinutes = currentTime.hour * 60 + currentTime.minute
    LaunchedEffect(isActive, showNowTimeline, lifecycleOwner) {
        if (!isActive) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = DebugClock.nowZonedDateTime()
                currentTime = now.withSecond(0).withNano(0)
                val interval = if (showNowTimeline) 1_000L else 30_000L
                delay(DebugClock.nextCalendarRefreshDelayMillis(now, interval))
            }
        }
    }

    // 首次组合即渲染卡片，随页面转场正常淡入；
    // 仅数据变更时才走"清空一帧再重渲染"防闪烁，避免转场中段卡片整体弹入
    LaunchedEffect(schedule, isOverviewSchedule) {
        if (hasRenderedCards) {
            renderCourseCards = false
            withFrameNanos { }
            delay(48L)
        }
        renderCourseCards = true
        hasRenderedCards = true
    }

    LaunchedEffect(currentWeek) {
        state.animateScrollToItem(
            (currentWeek - 3).coerceAtLeast(0)
        )
    }

    LaunchedEffect(scheduleConfig?.week, selectedSemesterKey, graduateState?.selectedTerm?.code) {
        if (!isSemesterPreview) {
            (scheduleConfig?.week ?: if (isGraduate) 1 else null)?.let { resolvedWeek ->
                currentWeek = resolvedWeek
                val targetPage = (resolvedWeek - 1).coerceIn(0, weekCount - 1)
                if (pagerState.currentPage != targetPage) {
                    pagerState.scrollToPage(targetPage)
                }
            }
        }
    }

    LaunchedEffect(pagerState.currentPage) {
        currentWeek = pagerState.currentPage + 1
    }

    LaunchedEffect(scheduleResult) {
    scheduleResult?.errorOrNull()?.let {
        Toast.makeText(context, "加载课表失败: ${it.toUserMessage()}", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(nextScheduleResult) {
    nextScheduleResult?.errorOrNull()?.let {
        Toast.makeText(context, "加载下学期课表失败: ${it.toUserMessage()}", Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(semesterScheduleResult, selectedSemesterKey) {
        if (selectedSemesterId != null && previewedSemesterId == selectedSemesterId) {
            semesterScheduleResult?.errorOrNull()?.let {
                Toast.makeText(context, "加载学期课表失败: ${it.toUserMessage()}", Toast.LENGTH_LONG).show()
            }
        }
    }

    LaunchedEffect(activeScheduleResult, isSemesterPreview) {
        when {
            activeScheduleResult == null -> Unit
            activeScheduleResult.isFailure -> behaviorRecorder.recordContentState(
                SemanticDomain.SCHEDULE,
                ContentStateBucket.ERROR,
                freshnessBucket = 7,
                resultCount = ResultCountBucket.ZERO,
                errorType = ErrorTypeBucket.NETWORK
            )
            else -> behaviorRecorder.recordContentState(
                SemanticDomain.SCHEDULE,
                if (schedule.isEmpty()) ContentStateBucket.EMPTY else ContentStateBucket.READY,
                freshnessBucket = 1,
                resultCount = scheduleResultBucket(schedule.size),
                errorType = ErrorTypeBucket.NONE
            )
        }
    }

    LaunchedEffect(selectedSemesterKey, isGraduate) {
        if (!isGraduate) {
            when (selectedSemesterKey) {
                CURRENT_SEMESTER -> scheduleViewModel.closeSemesterPreview()
                NEXT_SEMESTER -> {
                    scheduleViewModel.closeSemesterPreview()
                    if (nextScheduleResult == null) scheduleViewModel.refreshNextSchedule()
                }
                else -> selectedSemesterId?.let {
                    scheduleViewModel.loadSemesters()
                    scheduleViewModel.loadSemester(it)
                }
            }
        }
        val targetWeek = if (isSemesterPreview) 1 else scheduleConfig?.week ?: 1
        currentWeek = targetWeek
        pagerState.animateScrollToPage((targetWeek - 1).coerceAtLeast(0))
    }

    val radiant = isRadiantUi
    // 课程配色：调色盘组件（schedule/ScheduleColors.kt），各主题保留各自实现；
    // 自定义课程允许用户选色，这里把用户选择叠加到自动配色上。
    val customCourseColors = remember(customCourseList) {
        customCourseList.mapNotNull { custom ->
            custom.colorArgb?.let { argb -> custom.name to Color(argb) }
        }.toMap()
    }
    val examColor = 40.a1 withNight 35.a1
    val baseCourseColors = rememberCourseColors(schedule, customCourseColors, coursePaletteId)
    val courseColors = remember(baseCourseColors, examCourses, examColor) {
        baseCourseColors + examCourses.associate { it.name to examColor }
    }
    val scheduleWithOverlay = if (overlayCourses.isEmpty()) schedule else schedule + overlayCourses
    val courseGroupsByWeek = remember(scheduleWithOverlay, weekCount, visibleDays) {
        List(weekCount) { pageIndex ->
            weeklyCourseGroups(scheduleWithOverlay, pageIndex + 1, visibleDays)
        }
    }
    val overviewCourseGroups = remember(schedule, visibleDays) {
        overlappingCourseGroups(schedule, visibleDays)
    }
    val previewStart = remember(selectedSemester?.startDate) {
        selectedSemester?.startDate?.let {
            runCatching {
                LocalDate.parse(it).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            }.getOrNull()
        }
    }
    val displayStartTime = if (isSemesterPreview) {
        previewStart?.let { Date.from(it.atStartOfDay(ZoneId.systemDefault()).toInstant()) }
    } else scheduleConfig?.startTime
    val weekDateLabels = remember(displayStartTime, isGraduate, isSemesterPreview, weekCount) {
        if ((isGraduate || isSemesterPreview) && displayStartTime == null) {
            return@remember List(weekCount) { List(7) { "" } }
        }
        val fallbackStart = requireNotNull(
            SimpleDateFormat("MM-dd", Locale.CHINA).parse("09-01")
        )
        val startTime = displayStartTime ?: fallbackStart
        val formatter = SimpleDateFormat("MM-dd", Locale.CHINA)
        List(weekCount) { pageIndex ->
            List(7) { dayIndex ->
                Calendar.getInstance().apply {
                    time = startTime
                    add(Calendar.DATE, pageIndex * 7 + dayIndex)
                }.let { formatter.format(it.time) }
            }
        }
    }

    val semesterStart = remember(displayStartTime) {
        displayStartTime?.toInstant()?.atZone(ZoneId.systemDefault())?.toLocalDate()
    }
    val fullWeekDates = remember(semesterStart, weekCount) {
        semesterStart?.let { scheduleWeekDates(it, weekCount) }.orEmpty()
    }
    LaunchedEffect(semesterStart, weekCount, isActive) {
        if (isActive) {
            while (true) {
                scheduleViewModel.loadHolidays(semesterStart, weekCount = weekCount)
                kotlinx.coroutines.delay(5 * 60_000L)
            }
        }
    }
    val weekHolidays = remember(fullWeekDates, scheduleHolidays, isSemesterPreview) {
        fullWeekDates.map { dates ->
            dates.map { date ->
                if (isSemesterPreview) null
                else scheduleHolidays[date]
            }
        }
    }
    val showHolidayNotice = !isSemesterPreview && (
        hasHolidayCourses(
            schedule,
            currentWeek,
            fullWeekDates.getOrElse(currentWeek - 1) { emptyList() },
            scheduleHolidays
        ) || weekHolidays.getOrNull(currentWeek - 1)?.any { it?.isOffDay == false } == true
    )

    var detailedCourse by rememberSaveable { mutableStateOf<Course?>(null) }
    val settingsCardColor = 100.n1 withNight 20.n1

    @Composable
    fun ScheduleHeaderRow() {
        Row(
            modifier = if (radiant) {
                Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp)
            } else {
                Modifier.padding(top = 4.dp, end = 8.dp, bottom = 4.dp)
            },
            // 40dp 周次胶囊与 52dp 操作胶囊居中对齐
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // week selector
            LazyRow(
                modifier = Modifier.weight(1f),
                state = state,
                contentPadding = if (radiant) {
                    PaddingValues(0.dp)
                } else {
                    PaddingValues(horizontal = 16.dp)
                },
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(weekCount) {
                    val week = it + 1
                    val isSelected = week == currentWeek
                    CompositionLocalProvider(
                        LocalIndication provides ripple(
                            color = if (isSelected) {
                                100.n1 withNight 0.n1
                            } else {
                                0.n1 withNight 100.n1
                            }
                        )
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(ContinuousCapsule)
                                .background(
                                    animateColorAsState(
                                        targetValue = if (isSelected) {
                                            40.a1 withNight 90.a1
                                        } else {
                                            Color.Transparent
                                        }
                                    ).value
                                )
                                .clickable {
                                    if (currentWeek != week) {
                                        behaviorRecorder.reportCommittedMutation(
                                            MutationId.SCHEDULE_WEEK_CHANGED,
                                            currentWeek,
                                            week,
                                            coarseValueBucket = if (week == scheduleConfig?.week) "CURRENT_WEEK" else "OTHER_WEEK"
                                        )
                                    }
                                    scope.launch {
                                        pagerState.animateScrollToPage(week - 1)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = week.toString(),
                                color = animateColorAsState(
                                    targetValue = if (isSelected) {
                                        100.n1 withNight 0.n1
                                    } else {
                                        0.n1 withNight 100.n1
                                    }
                                ).value,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }
                }
            }
            // actions
            Row(
                modifier = (if (radiant) {
                    Modifier
                        .clip(ContinuousCapsule)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                } else {
                    Modifier.appLiquidGlassSurface(
                        shape = ContinuousCapsule,
                        fallbackColor = 100.n1 withNight 30.n1,
                        level = LiquidGlassSurfaceLevel.Floating
                    )
                }).padding(horizontal = 2.dp, vertical = 2.dp)
            ) {

                IconButton(
                    modifier = Modifier.size(if (radiant) 38.dp else 48.dp),
                    enabled = !isGraduate || scheduleConfig?.isInSemester == true,
                    onClick = {
                        if (isSemesterPreview) {
                            behaviorRecorder.reportCommittedMutation(
                                MutationId.SCHEDULE_SEMESTER_PREVIEW_CHANGED,
                                true,
                                false,
                                coarseValueBucket = "CURRENT_SEMESTER"
                            )
                            selectedSemesterKey = CURRENT_SEMESTER
                        }
                        scope.launch {
                            state.animateScrollToItem((currentWeek - 3).coerceAtLeast(0))
                        }
                        scope.launch {
                            pagerState.animateScrollToPage((scheduleConfig?.week ?: 1) - 1)
                        }
                    }
                ) {
                    if (radiant) {
                        Icon(
                            painter = painterResource(R.drawable.ic_aiming),
                            contentDescription = "回到本周",
                            modifier = Modifier.size(17.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.MyLocation,
                            contentDescription = "回到本周",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(
                    modifier = Modifier.size(if (radiant) 38.dp else 48.dp),
                    onClick = {
                        if (isGraduate) {
                            scheduleViewModel.loadHolidays(semesterStart, refresh = true, weekCount = weekCount)
                            graduateController?.refresh()
                        } else if (isSemesterPreview) {
                            if (selectedSemesterKey == NEXT_SEMESTER) {
                                scheduleViewModel.refreshNextSchedule(true)
                            } else selectedSemesterId?.let { scheduleViewModel.loadSemester(it, true) }
                        } else {
                            behaviorRecorder.recordOrganicAction(AppActionId.MANUAL_REFRESH_SCHEDULE)
                            scheduleViewModel.refreshSchedule(true)
                            onLoadExams(true)
                        }
                    }
                ) {
                    if (radiant) {
                        Icon(
                            painter = painterResource(DesignSystemR.drawable.ic_refresh),
                            contentDescription = "刷新课表",
                            modifier = Modifier.size(17.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "刷新课表",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                IconButton(
                    modifier = Modifier
                        .size(if (radiant) 38.dp else 48.dp)
                        .tourTarget("schedule_settings"),
                    onClick = { isSettingsVisible = true }
                ) {
                    Icon(
                        painter = painterResource(com.ahu.ahutong.feature.schedule.R.drawable.ic_hamburger_button),
                        contentDescription = "更多",
                        modifier = Modifier.size(if (radiant) 17.dp else 20.dp)
                    )
                }
            }
        }
    }

    @Composable
    fun ScheduleGrid() {
        val cellWidth = (
                LocalConfiguration.current.screenWidthDp.dp -
                        12.dp -
                        CourseCardSpec.mainColumnWidth -
                        CourseCardSpec.cellSpacing * (dayCount + 2)
                ) / dayCount
        val cellHeight = 48.dp
        val sharedCourseColor = Color(0xFFFFD1F5)
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val pageWeek = page + 1
            val gridShape = SmoothRoundedCornerShape(32.dp)
            val gridSurface = if (radiant) {
                // 阴影由 liquidGlassSurface 内部的 Shadow(radius=14dp, alpha=0.12) 提供，
                // 勿再叠 Modifier.shadow——双层叠加会产生又黑又重的重影
                if (LocalGlassEffectsReduced.current) {
                    // 性能开关：课表大卡降级为纯色表面（不再实时采样模糊）
                    Modifier.clip(gridShape).background(99.n1 withNight 20.n1)
                } else {
                    Modifier.liquidGlassSurface(
                        backdrop = LocalLiquidGlassAmbientBackdrop.current,
                        shape = gridShape,
                        surfaceColor = liquidGlassTint()
                    )
                }
            } else {
                Modifier.appLiquidGlassSurface(
                    shape = gridShape,
                    fallbackColor = 99.n1 withNight 20.n1
                )
            }
            Box(
                modifier = with(CourseCardSpec) {
                    Modifier
                        .fillMaxWidth()
                        .then(
                            // 全主题统一左右各 6dp：32dp 圆角卡片不再贴屏幕边缘被裁
                            Modifier.padding(horizontal = 6.dp)
                        )
                        .height(mainRowHeight + (cellHeight + cellSpacing) * sectionCount + 24.dp)
                        .then(gridSurface)
                        .padding(top = 8.dp)
                        .padding(cellSpacing)
                }
            ) {
                // 当前时间指示线（位置换算）：设置开关打开、本周页、学期内、
                // 非下学期预览且非总览模式时显示；研究生课表使用 GMIS 节次时间表换算
                val nowIndicatorPosition = if (!showNowTimeline) {
                    null
                } else if (
                    !isSemesterPreview &&
                    !isOverviewSchedule &&
                    scheduleConfig?.isInSemester == true &&
                    pageWeek == scheduleConfig?.week &&
                    !isGraduate
                ) {
                    nowIndicatorPosition(nowMinutes, ScheduleSectionTimes.timetable)
                } else if (
                    !isSemesterPreview &&
                    !isOverviewSchedule &&
                    graduateConfig?.isInSemester == true &&
                    pageWeek == graduateConfig?.week
                ) {
                    nowIndicatorPosition(nowMinutes, sectionTimetable)
                } else {
                    null
                }
                // weekday tags

                val weekDates = weekDateLabels.getOrElse(page) { emptyList() }
                val holidays = weekHolidays.getOrElse(page) { emptyList() }
                val visibleWeekDates = visibleWeekdays.map { weekDates.getOrNull(it - 1) ?: "" }
                val visibleHolidays = visibleWeekdays.map { holidays.getOrNull(it - 1) }

                ScheduleGridLabels(
                    weekDates = visibleWeekDates,
                    holidays = visibleHolidays,
                    visibleWeekdays = visibleWeekdays,
                    cellWidth = cellWidth,
                    cellHeight = cellHeight,
                    pageWeek = pageWeek,
                    currentWeek = scheduleConfig?.week,
                    currentWeekday = currentWeekday,
                    isInSemester = scheduleConfig?.isInSemester == true,
                    isSemesterPreview = isSemesterPreview,
                    timetable = sectionTimetable,
                    showEndTime = showSectionEndTime
                )
                // courses
                if (!renderCourseCards) {
                    Unit
                } else if (isOverviewSchedule) {
                    overviewCourseGroups
                        .filter { visibleWeekdays.contains(it.first().weekday) }
                        .forEach { sameTimeCourses ->
                        val dayIndex = visibleWeekdays.indexOf(sameTimeCourses.first().weekday)
                        key(sameTimeCourses.joinToString("-") { it.hashCode().toString() }) {
                            GroupedCourseCard(
                                courses = sameTimeCourses,
                                colors = courseColors,
                                sharedColor = sharedCourseColor,
                                cellWidth = cellWidth,
                                cellHeight = cellHeight,
                                dayIndex = dayIndex,
                                currentWeek = pageWeek,
                                timetable = sectionTimetable,
                                holidayName = holidays.getOrNull(sameTimeCourses.first().weekday - 1)
                                    ?.takeIf { it.isOffDay }?.name,
                                onClick = {
                                    behaviorRecorder.recordOrganicAction(AppActionId.OPEN_COURSE_DETAIL)
                                    detailedCourse = it
                                }
                            )
                        }
                    }
                } else {
                    courseGroupsByWeek.getOrElse(page) { emptyList() }
                        .filter { visibleWeekdays.contains(it.first().weekday) }
                        .forEach { courses ->
                        val dayIndex = visibleWeekdays.indexOf(courses.first().weekday)
                        key(courses.joinToString("-") { it.hashCode().toString() }) {
                            if (courses.size > 1) {
                                GroupedCourseCard(
                                    courses = courses,
                                    colors = courseColors,
                                    sharedColor = sharedCourseColor,
                                    cellWidth = cellWidth,
                                    cellHeight = cellHeight,
                                    dayIndex = dayIndex,
                                    currentWeek = pageWeek,
                                    includeWeeks = false,
                                    date = weekDates.getOrNull(courses.first().weekday - 1),
                                    timetable = sectionTimetable,
                                    holidayName = holidays.getOrNull(courses.first().weekday - 1)
                                        ?.takeIf { it.isOffDay }?.name,
                                    onClick = {
                                        behaviorRecorder.recordOrganicAction(AppActionId.OPEN_COURSE_DETAIL)
                                        detailedCourse = it
                                    }
                                )
                            } else {
                                val course = courses.first()
                                CourseCard(
                                    course = course,
                                    color = if (course.isSharedCourse()) {
                                        sharedCourseColor
                                    } else {
                                        courseColors.getOrElse(course.name) { 50.a1 }
                                    },
                                    cellWidth = cellWidth,
                                    cellHeight = cellHeight,
                                    dayIndex = dayIndex,
                                    isCurrentWeek = true,
                                    date = weekDates.getOrNull(course.weekday - 1),
                                    timetable = sectionTimetable,
                                    holidayName = holidays.getOrNull(course.weekday - 1)
                                        ?.takeIf { it.isOffDay && !course.isExam() }?.name,
                                    onClick = {
                                        behaviorRecorder.recordOrganicAction(AppActionId.OPEN_COURSE_DETAIL)
                                        detailedCourse = it
                                    }
                                )
                            }
                        }
                    }
                }
                // 当前时间指示线：声明在课程卡片之后，绘制在卡片上层，
                // 直观展示当前课程进度与即将开始的课程
                nowIndicatorPosition?.let { position ->
                    ScheduleNowIndicator(
                        position = position,
                        nowMinutes = nowMinutes,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        dayCount = dayCount
                    )
                }
            }
        }
    }

    @Composable
    fun ScheduleFreshnessLabel() {
        if (isGraduate) return
        if (isSemesterPreview) {
            val loading = if (selectedSemesterKey == NEXT_SEMESTER) {
                isNextScheduleLoading
            } else isSemesterScheduleLoading || previewedSemesterId != selectedSemesterId
            val status = when {
                loading || activeScheduleResult == null -> "正在加载课表…"
                activeScheduleResult.isFailure -> "加载失败，点击刷新重试"
                schedule.isEmpty() -> "本学期暂无课程"
                else -> "第 ${currentWeek} 周"
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "$selectedSemesterLabel · $status",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium
                )
                if (loading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            return
        }
        val fetchedText = remember(scheduleFetchedAt) {
            scheduleFetchedAt?.let {
                SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(it))
            }
        }
        val text = when {
            isScheduleRefreshing && fetchedText == null -> "正在获取最新课表…"
            isScheduleRefreshing -> "正在检查更新 · 上次获取 $fetchedText"
            scheduleRefreshError != null && fetchedText != null -> "更新失败 · 上次获取 $fetchedText"
            scheduleRefreshError != null -> "最新课表获取失败"
            fetchedText != null -> "课表获取于 $fetchedText"
            else -> "尚未从教务系统获取课表"
        }
        Text(
            text = text,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            color = 50.n1 withNight 70.n1,
            style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center
        )
        weekResolvedAt?.let { resolved ->
            val resolvedText = remember(resolved) {
                SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(resolved))
            }
            Text(
                text = "周次获取于 $resolvedText",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                color = 50.n1 withNight 70.n1,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center
            )
        }
        if (showHolidayNotice) {
            Text(
                text = "节假日及调休标注由系统依据国家放假安排自动生成，实际是否上课及补课安排请结合学校通知及教师安排自行确认。",
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                color = 50.n1 withNight 70.n1,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center
            )
        }
    }

    val shareScheme = MaterialTheme.colorScheme
    val shareBackground = if (shareScheme.surface.luminance() > 0.5f) {
        0xFFF7F8FA.toInt()
    } else {
        0xFF15171C.toInt()
    }
    val shareTitleColor = shareScheme.onSurface.toArgb()
    val shareSecondaryColor = shareScheme.onSurfaceVariant.toArgb()
    val shareCourseColors = courseColors.mapValues { it.value.toArgb() }
    var pendingShareBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val bmp = pendingShareBitmap
        pendingShareBitmap = null
        if (!granted) {
            Toast.makeText(context, "未授予存储权限，无法保存课表图片", Toast.LENGTH_SHORT).show()
        } else if (bmp != null) {
            scope.launch {
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    saveScheduleBitmap(context, bmp, currentWeek)
                }
                Toast.makeText(
                    context,
                    if (ok) "课表图片已保存到相册" else "保存失败",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun exportScheduleImage() {
        val semesterYear = if (isGraduate) {
            graduateState?.selectedTerm?.name.orEmpty()
        } else {
            scheduleViewModel.schoolYear
        }
        val subtitle = buildString {
            if (semesterYear.isNotBlank()) append(semesterYear).append(' ')
            append("第 ").append(currentWeek).append(" 周")
        }
        val logo = runCatching {
            val res = context.resources.getIdentifier(
                "ic_launcher_foreground", "mipmap", context.packageName
            )
            if (res != 0) android.graphics.BitmapFactory.decodeResource(context.resources, res) else null
        }.getOrNull()
        scope.launch {
            val bitmap = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                renderScheduleShareImage(
                    context = context,
                    weekLabel = "课表",
                    subtitle = subtitle,
                    visibleDays = visibleWeekdays.toList().sorted(),
                    groups = weeklyCourseGroups(schedule, currentWeek, visibleWeekdays.toSet()),
                    sectionCount = sectionCount,
                    courseColors = shareCourseColors,
                    background = shareBackground,
                    titleColor = shareTitleColor,
                    secondaryColor = shareSecondaryColor,
                    logo = logo
                )
            }
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                android.content.pm.PackageManager.PERMISSION_GRANTED !=
                androidx.core.content.ContextCompat.checkSelfPermission(
                    context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            ) {
                pendingShareBitmap = bitmap
                storagePermission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    saveScheduleBitmap(context, bitmap, currentWeek)
                }
                Toast.makeText(
                    context,
                    if (ok) "课表图片已保存到相册" else "保存失败",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    if (requiresGraduateWeek) {
        graduateState?.selectedTerm?.let { term ->
            PostgraduateWeekDialog(
                termCode = term.code,
                termName = term.name,
                currentWeek = graduateConfig?.week,
                required = true,
                onSave = { week ->
                    if (graduateController?.saveCurrentWeek(week) == true) {
                        isOverviewSchedule = false
                    }
                },
                onDismiss = {}
            )
        }
    }
    val openSharePage: () -> Unit = {
        isSettingsVisible = false
        onOpenScheduleShare()
    }
    if (isSettingsVisible) {
        ScheduleSettingsDialog(
            isOverviewSchedule = isOverviewSchedule,
            semesterKey = selectedSemesterKey,
            semesterLabel = selectedSemesterLabel,
            semesters = availableSemesters,
            isSemestersLoading = isSemestersLoading,
            semesterError = semestersResult?.errorOrNull()?.toUserMessage(),
            onReloadSemesters = { scheduleViewModel.loadSemesters(true) },
            showNowTimeline = showNowTimeline,
            showSaturday = showSaturday,
            showSunday = showSunday,
            onShowSaturdayChange = { enabled ->
                showSaturday = enabled
                ScheduleUiPrefs.setSaturdayVisible(enabled)
            },
            onShowSundayChange = { enabled ->
                showSunday = enabled
                ScheduleUiPrefs.setSundayVisible(enabled)
            },
            onShowNowTimelineChange = { enabled ->
                val oldValue = showNowTimeline
                showNowTimeline = enabled
                ScheduleUiPrefs.setNowTimelineVisible(enabled)
                behaviorRecorder.reportCommittedMutation(
                    MutationId.SCHEDULE_NOW_TIMELINE_CHANGED,
                    oldValue,
                    enabled
                )
            },
            paletteId = coursePaletteId,
            onPaletteChange = { id ->
                coursePaletteId = id
                ScheduleUiPrefs.setCoursePaletteId(id)
            },
            showSemesterBrowser = !isGraduate,
            onExportImage = if (isSemesterPreview) null else ::exportScheduleImage,
            showSectionEndTime = showSectionEndTime,
            onShowSectionEndTimeChange = { enabled ->
                showSectionEndTime = enabled
                ScheduleUiPrefs.setSectionEndTimeVisible(enabled)
            },
            onOpenShare = if (isSemesterPreview || isGraduate) {
                null
            } else {
                openSharePage
            },
            extraSettings = {
                if (!isGraduate) {
                    if (isSemesterPreview) {
                        Text(
                            "自定义课程只在当前学期维护，切回当前学期后可添加。",
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else {
                        ScheduleSettingEntryRow(
                            title = "自定义课程",
                            description = "添加教务课表里没有的加课、晚自习；只保存在本机",
                            value = if (customCourseList.isEmpty()) "添加" else "${customCourseList.size} 门",
                            onClick = {
                                isSettingsVisible = false
                                onOpenCustomCourses()
                            }
                        )
                    }
                }
                ScheduleSettingRow(
                    title = "同步到系统日历",
                    description = if (isGraduate) "同步本周及接下来两周的课程，提前 15 分钟提醒"
                    else "同步本周及接下来两周的课程，提前 15 分钟提醒。未结束的考试提前 30 分钟提醒",
                    selected = calendarSyncEnabled,
                    onSelect = { enabled ->
                        if (enabled && !ScheduleCalendarSync.hasPermissions(context)) {
                            calendarPermissions.launch(ScheduleCalendarSync.permissions.toTypedArray())
                        } else {
                            ScheduleUiPrefs.setCalendarSyncEnabled(enabled)
                            calendarSyncEnabled = enabled
                        }
                    }
                )
                if (isGraduate) {
                    val savedWeek = graduateConfig?.week
                    var weekInput by rememberSaveable(graduateState?.selectedTerm?.code, savedWeek) {
                        mutableStateOf(savedWeek?.toString().orEmpty())
                    }
                    val enteredWeek = weekInput.trim().toIntOrNull()
                    val weekIsValid = enteredWeek != null && enteredWeek in 1..PostgraduateTeachingWeek.MAX_WEEK
                    val terms = graduateState?.terms.orEmpty()
                    AppSelectField(
                        label = "学期",
                        selected = graduateState?.selectedTerm?.code,
                        options = terms.map { AppSelectOption(it.code, GmisTermPolicy.label(it)) },
                        liquidLabelWeight = 0.6f,
                        placeholder = "正在读取学期",
                        onSelected = { code -> terms.firstOrNull { it.code == code }?.let {
                            graduateController?.selectTerm(it)
                        } },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = weekInput,
                        onValueChange = { weekInput = it.take(8) },
                        label = { Text("当前教学周") },
                        supportingText = { Text("请输入 1–${PostgraduateTeachingWeek.MAX_WEEK} 的整数") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = weekInput.isNotBlank() && !weekIsValid
                    )
                    TextButton(
                        enabled = weekIsValid && enteredWeek != savedWeek,
                        onClick = {
                            enteredWeek?.let { week ->
                                if (graduateController?.saveCurrentWeek(week) == true) {
                                    isOverviewSchedule = false
                                }
                            }
                        }
                    ) { Text("保存当前周") }
                    Text(
                        "当前周按日期自动更新；每个学期单独保存。",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            onOverviewChange = { enabled ->
                if (enabled && sharedOverlayState.overlayEnabled) {
                    sharedOverlayViewModel.setOverlayEnabled(false)
                    Toast.makeText(context, "已关闭并列课表", Toast.LENGTH_SHORT).show()
                }
                val oldValue = isOverviewSchedule
                isOverviewSchedule = enabled
                behaviorRecorder.reportCommittedMutation(
                    MutationId.SCHEDULE_OVERVIEW_CHANGED,
                    oldValue,
                    enabled
                )
            },
            onSemesterChange = { semesterKey ->
                val oldValue = isSemesterPreview
                selectedSemesterKey = semesterKey
                val enabled = semesterKey != CURRENT_SEMESTER
                behaviorRecorder.reportCommittedMutation(
                    MutationId.SCHEDULE_SEMESTER_PREVIEW_CHANGED,
                    oldValue,
                    enabled,
                    coarseValueBucket = when (semesterKey) {
                        CURRENT_SEMESTER -> "CURRENT_SEMESTER"
                        NEXT_SEMESTER -> "NEXT_SEMESTER"
                        else -> "OTHER_SEMESTER"
                    }
                )
            },
            onDismiss = { isSettingsVisible = false }
        )
    }
    if (showUnplacedCourses) {
        AppDialog(
            onDismiss = { showUnplacedCourses = false },
            title = "未排定课程",
            contentScrollable = true,
            content = {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    graduateGrid?.unplaced.orEmpty().forEach { course ->
                        Text(listOf(course.name, scheduleDayDescription(course.weekday), course.teacher, course.weekLabel,
                            course.location.ifBlank { "地点待定" },
                            course.details.ifBlank { "节次或周次尚未明确" }).filter(String::isNotBlank).joinToString("\n"))
                    }
                }
            },
            actions = listOf(AppDialogAction("关闭", onClick = { showUnplacedCourses = false }))
        )
    }
    @Composable
    fun GraduateScheduleStatus() {
        if (isGraduate) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (graduateState?.loading == true) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (graduateGrid != null && graduateState?.error != null) {
                    Text(
                        "刷新失败，正在显示本地课表：${graduateState.error}",
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2
                    )
                }
                if (graduateGrid?.unplaced?.isNotEmpty() == true) {
                    TextButton(onClick = { showUnplacedCourses = true }) {
                        Text("未排定课程（${graduateGrid.unplaced.size}）")
                    }
                }
            }
        }
    }
    // course dialog
    detailedCourse?.let { course ->
        val editCustomAction: (() -> Unit)? = course.customCourseId()?.let { id ->
            {
                detailedCourse = null
                onEditCustomCourse(id)
            }
        }
        CourseDetailDialog(
            course = course,
            onDismiss = { detailedCourse = null },
            onEditCustom = editCustomAction
        )
    }

    GlassBackdropContainer(modifier = Modifier.fillMaxSize()) { backdrop ->
        CompositionLocalProvider(
            LocalLiquidGlassAmbientBackdrop provides backdrop
        ) {
            run {
                val headerBg = if (LocalIsLiquidGlassEnabled.current) {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                } else {
                    96.n1 withNight 10.n1
                }
                // 标题栏模糊采样层：只包滚动内容（标题栏自身在层外，避免自采样）；
                // 模糊关闭时 headerBackdropSource 零开销直通（对象创建极轻，无层开销）
                val headerBlurLayer = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
                Box(modifier = Modifier.fillMaxSize()) {
                    // 标题栏实际高度动态测量：内容避让量随 statusBar/机型/显示比例自适应，
                    // 替代原硬编码 102.dp（不同机型上会被标题栏遮挡的根因）
                    var headerHeightPx by remember { mutableIntStateOf(0) }
                    val density = LocalDensity.current
                    // 固定标题栏（遮罩层）：与内容区为兄弟叠加关系，zIndex 盖在可穿透内容之上；
                    // 关玻璃开→纯色渐变（降级），液态可用→均匀模糊+渐变 scrim（方案 a）
                    // onSizeChanged 必须在 statusBarsPadding 之前：测得的是含状态栏的完整高度。
                    // 放在之后只量到标题行，内容避让就隐含"状态栏 ≤ 余量"的假设，
                    // 状态栏较高的机型（如 Pixel 约 68dp）上表头的"休/调"角标会被操作胶囊盖住。
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(20f)
                            .onSizeChanged { size ->
                                headerHeightPx = size.height
                            }
                            .headerScrim(headerBg, headerBlurLayer)
                            .statusBarsPadding()
                    ) {
                        ScheduleHeaderRow()
                    }
                    // 可穿透滚动内容区——上穿渐变标题栏、下穿底部导航
                    // 可穿透滚动内容区——上穿遮罩标题栏、下穿底部导航；
                    // 同时作为标题栏模糊的采样源（模糊激活时才建层）
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .headerBackdropSource(headerBlurLayer)
                            .verticalScroll(rememberScrollState())
                            .navigationBarsPadding()
                            .padding(bottom = 96.dp)
                    ) {
                        // 首屏停靠在标题栏（含状态栏）下缘 + 固定间距，与机型状态栏高度无关；
                        // 滚动后内容仍从渐变遮罩下穿过，保留穿透视觉效果
                        Spacer(
                            modifier = Modifier.height(
                                with(density) { headerHeightPx.toDp() } + ScheduleHeaderGap
                            )
                        )
                        GraduateScheduleStatus()
                        if (isSemesterPreview) ScheduleFreshnessLabel()
                        ScheduleGrid()
                        if (!isSemesterPreview) ScheduleFreshnessLabel()
                    }
                }
            }
        }
    }
}

/** 固定标题栏下缘与课表网格卡之间的间距。 */
private val ScheduleHeaderGap = 4.dp
private val PaletteDotSize = 20.dp
private val PaletteDotStep = PaletteDotSize * 0.6f
private val PaletteDotStroke = 1.dp

@Composable
private fun BoxScope.ScheduleGridLabels(
    weekDates: List<String>,
    holidays: List<ScheduleHoliday?>,
    visibleWeekdays: List<Int>,
    cellWidth: Dp,
    cellHeight: Dp,
    pageWeek: Int,
    currentWeek: Int?,
    currentWeekday: Int,
    isInSemester: Boolean,
    isSemesterPreview: Boolean,
    timetable: Map<Int, String>,
    showEndTime: Boolean = false
) {
    val textMeasurer = rememberTextMeasurer()
    val contentColor = LocalContentColor.current
    val secondaryColor = 50.n1 withNight 80.n1
    val selectedBackground = 90.a1
    val selectedContent = 0.n1
    val holidayBadgeBackground = MaterialTheme.colorScheme.errorContainer
    val holidayBadgeContent = MaterialTheme.colorScheme.onErrorContainer
    val adjustedBadgeBackground = MaterialTheme.colorScheme.tertiaryContainer
    val adjustedBadgeContent = MaterialTheme.colorScheme.onTertiaryContainer
    val dayStyle = MaterialTheme.typography.labelLarge
    val secondaryStyle = MaterialTheme.typography.labelSmall
    // 全主题同一种表头排法：短星期、只画"日"，月份画在左侧节次栏顶部
    val dayNames = remember(visibleWeekdays) {
        val names = listOf("一", "二", "三", "四", "五", "六", "日")
        visibleWeekdays.map { names[it - 1] }
    }
    val timeLabels = remember {
        ScheduleSectionTimes.timetable.map { (index, time) -> index.toString() to time }
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
        fun drawCentered(text: String, style: TextStyle, center: Offset) {
            val result = textMeasurer.measure(text = text, style = style)
            drawText(
                textLayoutResult = result,
                topLeft = Offset(
                    x = center.x - result.size.width / 2f,
                    y = center.y - result.size.height / 2f
                )
            )
        }

        val cellWidthPx = cellWidth.toPx()
        val cellHeightPx = cellHeight.toPx()
        val mainColumnWidthPx = CourseCardSpec.mainColumnWidth.toPx()
        val mainRowHeightPx = CourseCardSpec.mainRowHeight.toPx()
        val spacingPx = CourseCardSpec.cellSpacing.toPx()
        val cornerRadius = CornerRadius(8.dp.toPx())

        if (weekDates.firstOrNull()?.isNotBlank() == true) {
            val month = weekDates.first().substringBefore("-").trimStart('0')
            drawCentered(
                text = month,
                style = dayStyle.copy(color = secondaryColor),
                center = Offset(mainColumnWidthPx / 2f, mainRowHeightPx * 0.34f)
            )
            drawCentered(
                text = "月",
                style = secondaryStyle.copy(color = secondaryColor),
                center = Offset(mainColumnWidthPx / 2f, mainRowHeightPx * 0.70f)
            )
        }

        weekDates.forEachIndexed { index, date ->
            val left = mainColumnWidthPx + (cellWidthPx + spacingPx) * index + spacingPx
            val isCurrentWeekday = !isSemesterPreview &&
                isInSemester &&
                pageWeek == currentWeek &&
                visibleWeekdays.getOrNull(index) == currentWeekday
            if (isCurrentWeekday) {
                drawRoundRect(
                    color = selectedBackground,
                    topLeft = Offset(left, 0f),
                    size = Size(cellWidthPx, mainRowHeightPx),
                    cornerRadius = cornerRadius
                )
            }
            val color = if (isCurrentWeekday) selectedContent else contentColor
            val dateColor = if (isCurrentWeekday) selectedContent else secondaryColor
            val centerX = left + cellWidthPx / 2f
            drawCentered(
                text = dayNames.getOrElse(index) { "" },
                style = dayStyle.copy(color = color),
                center = Offset(centerX, mainRowHeightPx * 0.34f)
            )
            drawCentered(
                text = date.substringAfter("-").trimStart('0'),
                style = secondaryStyle.copy(color = dateColor),
                center = Offset(centerX, mainRowHeightPx * 0.70f)
            )
            holidays.getOrNull(index)?.let { holiday ->
                // 角标贴在星期文字右上角，而不是单元格右上角：后者在最右一列会压到
                // 课表卡片的大圆角描边上。水平方向仍限制在单元格内。
                val badgeSize = 14.dp.toPx()
                val badgeInset = 2.dp.toPx()
                val dayNameWidth = textMeasurer.measure(
                    text = dayNames.getOrElse(index) { "" },
                    style = dayStyle
                ).size.width
                val badgeLeft = (centerX + dayNameWidth / 2f)
                    .coerceAtMost(left + cellWidthPx - badgeSize - badgeInset)
                val badgeTop = badgeInset
                drawRoundRect(
                    color = if (holiday.isOffDay) holidayBadgeBackground else adjustedBadgeBackground,
                    topLeft = Offset(badgeLeft, badgeTop),
                    size = Size(badgeSize, badgeSize),
                    cornerRadius = CornerRadius(3.dp.toPx())
                )
                drawCentered(
                    text = if (holiday.isOffDay) "休" else "调",
                    style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        color = if (holiday.isOffDay) holidayBadgeContent else adjustedBadgeContent),
                    center = Offset(badgeLeft + badgeSize / 2f, badgeTop + badgeSize / 2f)
                )
            }
        }

        timeLabels.forEachIndexed { itemIndex, (section, time) ->
            val top = mainRowHeightPx + (cellHeightPx + spacingPx) * itemIndex + spacingPx
            val centerX = mainColumnWidthPx / 2f
            val timeStyle = TextStyle(fontSize = 9.sp).copy(color = secondaryColor)
            // 开了结束时间：节次号上移，开始/结束时间叠两行；没开保持原来的节次 + 开始时间
            val sectionY: Float
            val startTimeY: Float
            if (showEndTime) {
                sectionY = 0.26f
                startTimeY = 0.56f
                drawCentered(
                    text = time.substringAfter("-", ""),
                    style = timeStyle,
                    center = Offset(centerX, top + cellHeightPx * 0.82f)
                )
            } else {
                sectionY = 0.34f
                startTimeY = 0.70f
            }
            drawCentered(
                text = section,
                style = dayStyle.copy(color = contentColor),
                center = Offset(centerX, top + cellHeightPx * sectionY)
            )
            drawCentered(
                text = time.substringBefore("-"),
                style = timeStyle,
                center = Offset(centerX, top + cellHeightPx * startTimeY)
            )
        }
    }

    // Keep Canvas drawing inexpensive while exposing individually discoverable labels at the
    // same positions as the visual day headers and time-axis cells.
    weekDates.forEachIndexed { index, date ->
        Box(
            modifier = Modifier
                .offset(x = CourseCardSpec.mainColumnWidth + (cellWidth + cellSpacing) * index + cellSpacing)
                .size(cellWidth, CourseCardSpec.mainRowHeight)
                .semantics {
                    contentDescription = scheduleDayDescription(index + 1, date, holidays.getOrNull(index))
                    heading()
                }
        )
    }
    ScheduleSectionTimes.timetable.entries.forEachIndexed { index, (section, time) ->
        Box(
            modifier = Modifier
                .offset(y = CourseCardSpec.mainRowHeight + (cellHeight + cellSpacing) * index + cellSpacing)
                .size(CourseCardSpec.mainColumnWidth, cellHeight)
                .semantics {
                    contentDescription = schedulePeriodDescription(section, time)
                }
        )
    }
}

private fun scheduleResultBucket(count: Int): ResultCountBucket = when (count) {
    0 -> ResultCountBucket.ZERO
    in 1..5 -> ResultCountBucket.ONE_TO_FIVE
    in 6..20 -> ResultCountBucket.SIX_TO_TWENTY
    else -> ResultCountBucket.TWENTY_ONE_PLUS
}

@Composable
private fun ScheduleSettingsDialog(
        isOverviewSchedule: Boolean,
        semesterKey: String,
        semesterLabel: String,
        semesters: List<ScheduleSemester>,
        isSemestersLoading: Boolean,
        semesterError: String?,
        onReloadSemesters: () -> Unit,
        showNowTimeline: Boolean,
        showSaturday: Boolean,
        showSunday: Boolean,
        onShowSaturdayChange: (Boolean) -> Unit,
        onShowSundayChange: (Boolean) -> Unit,
        onShowNowTimelineChange: (Boolean) -> Unit,
        paletteId: String,
        onPaletteChange: (String) -> Unit,
        onOverviewChange: (Boolean) -> Unit,
        onSemesterChange: (String) -> Unit,
        onDismiss: () -> Unit,
        showSemesterBrowser: Boolean = true,
        showSectionEndTime: Boolean = false,
        onShowSectionEndTimeChange: (Boolean) -> Unit = {},
        onExportImage: (() -> Unit)? = null,
        onOpenShare: (() -> Unit)? = null,
        extraSettings: @Composable () -> Unit = {}
    ) {
        val maxSheetHeight = LocalConfiguration.current.screenHeightDp.dp * 0.8f
        AppModalBottomSheet(
            title = "更多",
            onDismissRequest = onDismiss,
            modifier = Modifier.heightIn(max = maxSheetHeight)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 顶部一排：两个动作 + 三个状态开关（六/日/总），选中态用主题色字与浅主题色圆底
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    onExportImage?.let {
                        AppTitleIconButton(
                            onClick = it,
                            contentDescription = "保存课表图片",
                            icon = com.ahu.ahutong.feature.schedule.R.drawable.ic_down_picture
                        )
                    }
                    onOpenShare?.let {
                        AppTitleIconButton(
                            onClick = it,
                            contentDescription = "共享课表",
                            icon = com.ahu.ahutong.feature.schedule.R.drawable.ic_share_three
                        )
                    }
                    ScheduleStateIcon(
                        icon = com.ahu.ahutong.feature.schedule.R.drawable.ic_go_end_down,
                        selected = showSectionEndTime,
                        description = "显示结束时间"
                    ) {
                        onShowSectionEndTimeChange(!showSectionEndTime)
                    }
                    // 动作在左，周六/周日/总览三个状态靠右
                    Spacer(Modifier.weight(1f))
                    ScheduleStateGlyph(text = "六", selected = showSaturday, description = "显示周六") {
                        onShowSaturdayChange(!showSaturday)
                    }
                    ScheduleStateGlyph(text = "日", selected = showSunday, description = "显示周日") {
                        onShowSundayChange(!showSunday)
                    }
                    ScheduleStateGlyph(text = "总", selected = isOverviewSchedule, description = "总览课表") {
                        onOverviewChange(!isOverviewSchedule)
                    }
                }
                extraSettings()
                SchedulePaletteRow(selectedId = paletteId, onSelect = onPaletteChange)
                ScheduleSettingRow(
                    title = "显示当前时间线",
                    description = "在课表上标记现在的时间，直观显示当前课程进度",
                    selected = showNowTimeline,
                    onSelect = onShowNowTimelineChange
                )
                if (showSemesterBrowser) {
                    AppSelectField(
                        label = "浏览学期课表",
                        selected = semesterKey,
                        placeholder = semesterLabel,
                        options = listOf(
                            AppSelectOption(CURRENT_SEMESTER, "当前学期"),
                            AppSelectOption(NEXT_SEMESTER, "下学期（预览）")
                        ) + semesters.filterNot { it.isCurrent }.map {
                            AppSelectOption(it.id.toString(), it.name)
                        },
                        onSelected = onSemesterChange,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (isSemestersLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("正在读取可浏览的学期…", style = MaterialTheme.typography.bodySmall)
                    } else if (semesterError != null) {
                        Text(
                            "学期列表加载失败：$semesterError",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                        TextButton(onClick = onReloadSemesters) { Text("重新加载学期") }
                    } else if (semesters.none { !it.isCurrent }) {
                        Text("暂无其他可浏览的学期", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = onReloadSemesters) { Text("重新加载学期") }
                    } else {
                        Text(
                            "可查看历史学期；选择当前学期或点击回到本周即可返回。",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }


    /** 抽屉顶部的状态图标钮：与 [ScheduleStateGlyph] 同一套选中态。 */
    @Composable
    private fun ScheduleStateIcon(
        @DrawableRes icon: Int,
        selected: Boolean,
        description: String,
        onClick: () -> Unit
    ) {
        val primary = MaterialTheme.colorScheme.primary
        AppTitleIconButton(
            onClick = onClick,
            contentDescription = description,
            icon = icon,
            tint = if (selected) primary else null,
            containerColor = if (selected) primary.copy(alpha = 0.14f) else null
        )
    }

    /** 抽屉顶部的状态字钮：选中时主题色字 + 浅主题色圆底，未选中与普通标题栏按钮一致。 */
    @Composable
    private fun ScheduleStateGlyph(
        text: String,
        selected: Boolean,
        description: String,
        onClick: () -> Unit
    ) {
        val primary = MaterialTheme.colorScheme.primary
        AppTitleIconButton(
            onClick = onClick,
            contentDescription = description,
            containerColor = if (selected) primary.copy(alpha = 0.14f) else null
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }

    /** 配色套装：每套等间隔取 7 色画成相互叠一半的圆点，选中与否只体现在名称上。 */
    @Composable
    private fun SchedulePaletteRow(
        selectedId: String,
        onSelect: (String) -> Unit
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "课程配色",
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                CoursePalettes.forEach { palette ->
                    val selected = palette.id == selectedId
                    Column(
                        modifier = Modifier.clickable { onSelect(palette.id) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(PaletteDotStep * 6 + PaletteDotSize)
                                .height(PaletteDotSize)
                        ) {
                            palette.colors
                                .filterIndexed { index, _ -> index % 2 == 0 }
                                .take(7)
                                .forEachIndexed { index, color ->
                                    // 实心白圆里套一个缩进一圈的色圆：不裁剪、不描边，
                                    // 否则白边外沿和裁剪边缘重合，最外一圈像素会透出底色。
                                    Box(
                                        modifier = Modifier
                                            .offset(x = PaletteDotStep * index)
                                            .size(PaletteDotSize)
                                            .drawBehind {
                                                val stroke = PaletteDotStroke.toPx()
                                                drawCircle(Color.White, radius = size.minDimension / 2f)
                                                drawCircle(
                                                    color,
                                                    radius = (size.minDimension - stroke * 2f) / 2f
                                                )
                                            }
                                    )
                                }
                        }
                        Text(
                            text = palette.label,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (selected) FontWeight.Bold else null,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun ScheduleSettingRow(
        title: String,
        description: String? = null,
        selected: Boolean,
        onSelect: (Boolean) -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SmoothRoundedCornerShape(12.dp))
                .clickable { onSelect(!selected) }
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                description?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            AppToggle(
                checked = selected,
                onCheckedChange = onSelect,
                modifier = Modifier.padding(start = 16.dp),
                contentDescription = title
            )
        }
    }

    @Composable
    private fun ScheduleSettingEntryRow(
        title: String,
        description: String? = null,
        value: String,
        onClick: () -> Unit
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(SmoothRoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                description?.let {
                    Text(
                        text = it,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Text(
                text = value,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }

@Composable
private fun GroupedCourseCard(
    courses: List<Course>,
    colors: Map<String, Color>,
    sharedColor: Color,
    cellWidth: Dp,
    cellHeight: Dp,
    dayIndex: Int,
    currentWeek: Int,
    timetable: Map<Int, String>,
    holidayName: String?,
    includeWeeks: Boolean = true,
    date: String? = null,
    onClick: (Course) -> Unit
) {
    val course = courses.firstOrNull() ?: return
    val startPeriod = courses.minOf { it.startTime }
    val periodCount = courses.maxOf { it.startTime + it.length } - startPeriod
    val fullHeight = cellHeight * periodCount + cellSpacing * (periodCount - 1)
    // 冲突只看本人的课；并列进来的他人课程不算冲突，只参与平分高度
    val isConflict = remember(courses) { hasCourseConflict(courses.filterNot { it.isSharedCourse() }) }
    val conflictHeaderHeight = if (isConflict) 12.dp else 0.dp
    val slotHeight = (fullHeight - conflictHeaderHeight - (courses.size - 1).dp) / courses.size
    val contentPadding = if (slotHeight < 28.dp) 2.dp else 4.dp
    val showPeriods = courses.any { it.startTime != startPeriod || it.length != periodCount }
    val sortedCourses = remember(courses) {
        courses.sortedWith(
            compareBy<Course>({ it.isSharedCourse() }, { it.startTime })
                .thenBy { it.startWeek }
                .thenBy { it.endWeek }
                .thenBy { it.name ?: "" }
        )
    }
    Box(
        modifier = with(CourseCardSpec) {
            Modifier
                .size(
                    cellWidth,
                    fullHeight
                )
                .offset(
                    x = mainColumnWidth +
                                (cellWidth + cellSpacing) * dayIndex +
                                cellSpacing,
                    y = mainRowHeight +
                            (cellHeight + cellSpacing) * (startPeriod - 1) +
                                cellSpacing
                )
                .clip(SmoothRoundedCornerShape(8.dp))
                .background(95.a1 withNight 30.n1)
        }
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(top = conflictHeaderHeight)) {
            sortedCourses.forEachIndexed { index, item ->
                val isCurrentWeek = currentWeek in item.weekIndexes
                val courseHoliday = holidayName?.takeUnless { item.isExam() }
                val color = if (item.isSharedCourse()) {
                    sharedColor
                } else {
                    colors.getOrElse(item.name) { 50.a1 }
                }
                val tonalPalettes = remember(color) {
                    courseTonalPalettes(color)
                }
                CompositionLocalProvider(
                    LocalTonalPalettes provides tonalPalettes
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .alpha(if (isCurrentWeek && courseHoliday != null) 0.45f else 1f)
                            .background(if (isCurrentWeek) color else color.copy(alpha = 0.45f))
                            .clickable { onClick(item) }
                            .semantics(mergeDescendants = true) {
                                contentDescription = courseScheduleDescription(
                                    item,
                                    timetable,
                                    date = date,
                                    includeWeeks = includeWeeks
                                ) + (if (isConflict) "，时间冲突" else "") +
                                    (courseHoliday?.takeIf { isCurrentWeek }
                                        ?.let { "，$it 放假日期，是否上课请自行确认" } ?: "")
                            }
                            .padding(contentPadding)
                    ) {
                        OverviewCourseContent(
                            course = item,
                            stackedCount = sortedCourses.size,
                            slotHeightDp = slotHeight - contentPadding * 2,
                            includeWeeks = includeWeeks,
                            showPeriods = showPeriods
                        )
                    }
                }
                if (index != sortedCourses.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(100.n1.copy(alpha = 0.65f) withNight 0.n1.copy(alpha = 0.35f))
                    )
                }
            }
        }
        if (isConflict) {
            Text(
                text = "冲突",
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 4.dp),
                color = MaterialTheme.colorScheme.error,
                style = TextStyle(fontSize = 9.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold)
            )
        }
    }
}

@Composable
private fun BoxScope.OverviewCourseContent(
    course: Course,
    stackedCount: Int,
    slotHeightDp: Dp,
    includeWeeks: Boolean,
    showPeriods: Boolean
) {
    // Small conflict slices must keep a readable course name; details remain available on tap.
    val compact = slotHeightDp < 24.dp
    val showLocation = slotHeightDp >= 48.dp
    val detailText = if (slotHeightDp < 64.dp || course.isExam()) null else when {
        includeWeeks -> course.weekRangeText()
        showPeriods -> "${course.startTime}-${course.startTime + course.length - 1}节"
        else -> null
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = course.name.orEmpty(),
            modifier = Modifier.weight(1f).fillMaxWidth(),
            color = 100.n1,
            fontWeight = FontWeight.Bold,
            maxLines = if (compact) 1 else 8,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                fontSize = if (compact) 9.sp else 12.sp,
                lineHeight = if (compact) 11.sp else 15.sp
            )
        )
        if (detailText != null) {
            Text(
                text = detailText,
                modifier = Modifier.fillMaxWidth(),
                color = 100.n1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold)
            )
        }
        if (showLocation) {
            OverviewLocationPill(
                text = if (course.isExam()) course.cardCapsuleText(isCurrentWeek = true)
                    else course.location.shortScheduleLocation(),
                maxLines = if (stackedCount <= 1) 2 else 1
            )
        }
    }
}

@Composable
private fun OverviewLocationPill(
    text: String,
    maxLines: Int
) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(SmoothRoundedCornerShape(6.dp))
            .background(95.a1 withNight 30.n2)
            .padding(2.dp),
        textAlign = TextAlign.Center,
        overflow = TextOverflow.Ellipsis,
        maxLines = maxLines,
        style = TextStyle(
            fontSize = if (isRadiantUi) 9.sp else 11.sp,
            color = 10.n1 withNight 90.n1,
            fontWeight = FontWeight.Bold
        )
    )
}
