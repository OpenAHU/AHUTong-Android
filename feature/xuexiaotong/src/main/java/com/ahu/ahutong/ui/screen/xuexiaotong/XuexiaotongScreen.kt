package com.ahu.ahutong.ui.screen.xuexiaotong

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import com.ahu.ahutong.ui.haptics.hapticClickable as clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import androidx.annotation.DrawableRes
import com.ahu.ahutong.ui.components.AppTitleIconButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.ahu.ahutong.ui.haptics.HapticIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ahu.ahutong.feature.xuexiaotong.R
import com.ahu.ahutong.data.xuexiaotong.CourseProgress
import com.ahu.ahutong.data.xuexiaotong.CustomEvent
import com.ahu.ahutong.data.xuexiaotong.Work
import com.ahu.ahutong.ui.components.AppButton
import com.ahu.ahutong.ui.components.AppButtonVariant
import com.ahu.ahutong.ui.components.AppToggle
import com.ahu.ahutong.ui.components.GlassBackdropContainer
import com.ahu.ahutong.ui.components.headerScrim
import com.ahu.ahutong.ui.components.tourTarget
import com.ahu.ahutong.ui.components.headerBackdropSource
import com.ahu.ahutong.ui.components.appLiquidGlassSceneBackground
import com.ahu.ahutong.ui.components.AppModalBottomSheet
import com.ahu.ahutong.ui.components.LocalIsLiquidGlassEnabled
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import com.ahu.ahutong.ui.components.AppFilterChip
import com.ahu.ahutong.ui.components.LocalAppUiTheme
import com.ahu.ahutong.ui.components.isRadiantUi
import com.ahu.ahutong.ui.components.LocalGlassEffectsReduced
import com.ahu.ahutong.ui.components.liquidGlassSurface
import com.ahu.ahutong.ui.components.liquidGlassTint
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import com.kyant.backdrop.Backdrop
import com.kyant.capsule.ContinuousCapsule
import com.kyant.monet.n1
import com.kyant.monet.withNight
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import java.util.Calendar
import com.ahu.ahutong.core.designsystem.R as DesignSystemR

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun XuexiaotongScreen(tourDemo: Boolean = false) {
    val viewModel: XuexiaotongViewModel = androidx.hilt.navigation.compose.hiltViewModel()

    val loggedIn by viewModel.loggedIn.collectAsState()
    val works by viewModel.works.collectAsState()
    val exams by viewModel.exams.collectAsState()
    val progress by viewModel.progress.collectAsState()
    // 导览演示：整段导览期间都用内存样例渲染，不混入真实数据、不写入存储、不参与提醒与 AI
    val demoWorks = remember(tourDemo) {
        if (tourDemo) demoTourWorks() else emptyList()
    }
    val demoProgress = remember(tourDemo) {
        if (tourDemo) demoTourProgress() else emptyList()
    }
    val shownWorks = if (tourDemo) demoWorks else works
    val shownExams = if (tourDemo) emptyList() else exams
    val shownProgress = if (tourDemo) demoProgress else progress
    val tourWorkId = if (tourDemo) demoWorks.firstOrNull()?.workId else null
    val syncing by viewModel.syncing.collectAsState()
    val syncMsg by viewModel.syncProgress.collectAsState()
    val courseSyncing by viewModel.courseSyncing.collectAsState()
    val courseSyncMsg by viewModel.courseSyncProgress.collectAsState()
    val lastSync by viewModel.lastSync.collectAsState()
    val customEvents by viewModel.customEvents.collectAsState()
    val showDone by viewModel.showDone.collectAsState()
    val doneGray by viewModel.doneGray.collectAsState()
    val showEmptyCourses by viewModel.showEmptyCourses.collectAsState()
    val fullSyncEnabled by viewModel.fullSyncEnabled.collectAsState()
    val examSyncing by viewModel.examSyncing.collectAsState()
    val examMsg by viewModel.examProgress.collectAsState()
    val scheduleView by viewModel.scheduleView.collectAsState()

    // 未登录也可直接使用日历（自建日程本地可用），仅登录/同步需进独立登录页
    var showLogin by remember { mutableStateOf(false) }

    if (showLogin) {
        val onLoginBack: (() -> Unit)? = if (LocalAppUiTheme.current.usesLiquidGlass) null else ({ showLogin = false })
        // 系统返回回到日历/课程子页，而不是 pop 掉整个学习通路由
        androidx.activity.compose.BackHandler { showLogin = false }
        // 登录页全主题去玻璃（低频页面，不值得为它碰采样层）：
        // 实测「背景+关玻璃开关」下任何 backdrop 容器/采样都会在换页时把渲染树弄成自引用环
        // （RenderThread prepareTree 512 帧递归 SIGSEGV）。强制 Material 组件包 + 纯色面，彻底零玻璃。
        CompositionLocalProvider(
            com.ahu.ahutong.ui.theme.pack.LocalComponentPack provides
                com.ahu.ahutong.ui.theme.pack.MaterialComponentPack,
            LocalIsLiquidGlassEnabled provides false
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                XuexiaotongLoginScreen(
                    login = viewModel::login,
                    onBack = onLoginBack,
                    onLoginSuccess = {
                        viewModel.onLoginSuccess()
                        showLogin = false
                    }
                )
            }
        }
        return
    }

    // 全主题统一：子页（日程/课程）由底部导航栏再次点击轮换（全局状态，重进停留在上次子页）
    val isRadiant = isRadiantUi
    val tab = XuexiaotongDockState.tab

    var sideMenuOpen by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    var selectedWork by remember { mutableStateOf<Work?>(null) }
    LaunchedEffect(selectedWork != null) {
        XuexiaotongTourState.workDetailOpen = selectedWork != null
    }
    LaunchedEffect(XuexiaotongTourState.closeWorkDetailRequested) {
        if (XuexiaotongTourState.closeWorkDetailRequested) {
            selectedWork = null
            XuexiaotongTourState.closeWorkDetailRequested = false
        }
    }
    LaunchedEffect(XuexiaotongTourState.openWorkDetailRequested, shownWorks) {
        if (XuexiaotongTourState.openWorkDetailRequested) {
            XuexiaotongTourState.openWorkDetailRequested = false
            val cal = Calendar.getInstance()
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH)
            selectedWork = shownWorks.firstOrNull { work ->
                val c = Calendar.getInstance().apply { timeInMillis = work.endTs ?: 0L }
                c.get(Calendar.YEAR) == year && c.get(Calendar.MONTH) == month
            } ?: shownWorks.firstOrNull()
        }
    }
    var webViewWork by remember { mutableStateOf<Work?>(null) }
    var showAddEvent by remember { mutableStateOf(false) }
    var pendingDeleteEvent by remember { mutableStateOf<Work?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showRainLogin by remember { mutableStateOf(false) }
    var showRainBrowse by remember { mutableStateOf(false) }
    var showClearRainConfirm by remember { mutableStateOf(false) }

    // 雨课堂同步的进度只走独立 toast，不占学习通页面的任何状态位
    LaunchedEffect(viewModel) {
        viewModel.rainMessages.collect { message ->
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    val today = Calendar.getInstance()
    var year by remember { mutableIntStateOf(today.get(Calendar.YEAR)) }
    var month by remember { mutableIntStateOf(today.get(Calendar.MONTH) + 1) }

    // 日视图锚点默认今天；导览演示固定月视图（导览目标挂在月网格的作业块上）
    var dayTs by remember { mutableStateOf(today.timeInMillis) }
    val view = if (tourDemo) ScheduleView.MONTH else scheduleView
    val viewCal = remember(dayTs) { Calendar.getInstance().apply { timeInMillis = dayTs } }
    // 年月 / 日期已经写在卡片页头里，标题栏只标明当前视图
    val scheduleTitle = when {
        tab != XuexiaotongSubTab.SCHEDULE -> "课程任务"
        view == ScheduleView.HOMEWORK -> "作业列表"
        view == ScheduleView.EXAM -> "考试列表"
        view == ScheduleView.DAY -> "日视图"
        else -> "月视图"
    }
    val onSelectView: (ScheduleView) -> Unit = { target ->
        if (target != view) {
            viewModel.setScheduleView(target)
            when (target) {
                ScheduleView.DAY -> {
                    // 从月视图切过来：落在当前显示的月份（当月取今天，否则取 1 号）
                    val now = Calendar.getInstance()
                    val showingCurrentMonth =
                        now.get(Calendar.YEAR) == year && now.get(Calendar.MONTH) + 1 == month
                    dayTs = if (showingCurrentMonth) now.timeInMillis
                    else Calendar.getInstance().apply {
                        set(year, month - 1, 1, 12, 0, 0)
                        set(Calendar.MILLISECOND, 0)
                    }.timeInMillis
                }
                ScheduleView.MONTH -> {
                    // 回到月视图时显示日视图所在的月份
                    year = viewCal.get(Calendar.YEAR)
                    month = viewCal.get(Calendar.MONTH) + 1
                }
                ScheduleView.HOMEWORK, ScheduleView.EXAM -> Unit
            }
        }
    }
    val onChangeDay: (Int) -> Unit = { delta ->
        dayTs = Calendar.getInstance().apply {
            timeInMillis = dayTs
            add(Calendar.DAY_OF_MONTH, delta)
        }.timeInMillis
    }
    val onJumpToday: () -> Unit = { dayTs = System.currentTimeMillis() }
    val onJumpThisMonth: () -> Unit = {
        val now = Calendar.getInstance()
        year = now.get(Calendar.YEAR)
        month = now.get(Calendar.MONTH) + 1
    }

    if (isRadiant) {
        // Radiant：课表页同款结构——页面级 GlassBackdropContainer（一个背景层服务全部玻璃卡）+
        // 兄弟叠加：渐变标题栏 zIndex 盖在可穿透内容之上，内容上穿标题栏、下穿导航栏。
        GlassBackdropContainer(modifier = Modifier.fillMaxSize()) { pageBackdrop ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .appLiquidGlassSceneBackground(96.n1 withNight 10.n1)
            ) {
                // 固定标题栏（遮罩层）
                val headerBg = if (LocalIsLiquidGlassEnabled.current) {
                    MaterialTheme.colorScheme.surfaceContainerLowest
                } else {
                    96.n1 withNight 10.n1
                }
                // 标题栏模糊采样层：只包标签页内容（标题栏自身在层外，避免自采样）
                val headerBlurLayer = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
                // 固定标题栏（遮罩层）。实际高度（含状态栏）动态测量：子页内容避让量随
                // statusBar/机型/显示比例自适应，替代各子页硬编码 102dp；+4dp 固定间距。
                // onSizeChanged 须在 statusBarsPadding 之前，否则量不到状态栏，高状态栏机型会被遮挡。
                // 关玻璃开→纯色渐变（降级），液态可用→均匀模糊+渐变 scrim（方案 a）
                var headerHeightPx by remember { mutableIntStateOf(0) }
                val density = LocalDensity.current
                val headerTopPadding = with(density) { headerHeightPx.toDp() } + 4.dp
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 左槽：标题 + 副标题
                        Column(modifier = Modifier.weight(1f)) {
                            val mainTitle = scheduleTitle
                            Text(
                                mainTitle,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val isSyncing = if (tab == XuexiaotongSubTab.COURSE) courseSyncing else syncing
                            val msg = if (tab == XuexiaotongSubTab.COURSE) courseSyncMsg else syncMsg
                            val subtitleText = if (isSyncing && msg.message.isNotEmpty()) {
                                msg.message
                            } else if (tab == XuexiaotongSubTab.SCHEDULE && examSyncing && examMsg.message.isNotEmpty()) {
                                examMsg.message
                            } else if (lastSync > 0) {
                                val c = Calendar.getInstance().apply { timeInMillis = lastSync }
                                val mm = (c.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
                                val dd = c.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
                                val hh = c.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
                                val mi = c.get(Calendar.MINUTE).toString().padStart(2, '0')
                                "上次同步 $mm-$dd $hh:$mi"
                            } else ""
                            if (subtitleText.isNotEmpty()) {
                                Text(
                                    subtitleText,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        // 操作按钮胶囊（对齐课表：38dp 按钮 + 17dp 图标 + 2dp 内边距）
                        Row(
                            modifier = Modifier
                                .clip(ContinuousCapsule)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                                .padding(horizontal = 2.dp, vertical = 2.dp)
                        ) {
                            if (tab == XuexiaotongSubTab.SCHEDULE && view != ScheduleView.HOMEWORK && view != ScheduleView.EXAM) {
                                IconButton(
                                    modifier = Modifier.size(38.dp),
                                    onClick = { showAddEvent = true }
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_add),
                                        contentDescription = "新建日程",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            val isSyncingBtn = if (tab == XuexiaotongSubTab.COURSE) courseSyncing else syncing
                            if (isSyncingBtn) {
                                Box(
                                    modifier = Modifier.size(38.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    androidx.compose.material3.CircularProgressIndicator(
                                        modifier = Modifier.size(17.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                            } else if (!loggedIn && !tourDemo) {
                                IconButton(
                                    modifier = Modifier.size(38.dp),
                                    onClick = { showLogin = true }
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_permission),
                                        contentDescription = "登录",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            } else {
                                IconButton(
                                    modifier = Modifier.size(38.dp).tourTarget("xuexiaotong_refresh"),
                                    onClick = {
                                        if (!tourDemo) {
                                            if (tab == XuexiaotongSubTab.COURSE) viewModel.syncCourseProgress()
                                            else if (view == ScheduleView.EXAM) viewModel.syncExams()
                                            else viewModel.syncWorks()
                                        }
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(DesignSystemR.drawable.ic_refresh),
                                        contentDescription = "同步",
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                            IconButton(
                                modifier = Modifier.size(38.dp),
                                onClick = { sideMenuOpen = true }
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_hamburger_button),
                                    contentDescription = "更多",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
                // 标签页内容：可穿透滚动（上穿遮罩标题栏、下穿底部导航）；
                // 同时作为标题栏模糊的采样源（模糊激活时才建层）
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        if (targetState.ordinal > initialState.ordinal) {
                            (slideInHorizontally { it } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally { -it / 2 } + fadeOut(tween(180)))
                        } else {
                            (slideInHorizontally { -it } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally { it / 2 } + fadeOut(tween(180)))
                        }
                    },
                    label = "tabContent",
                    modifier = Modifier.headerBackdropSource(headerBlurLayer)
                ) { t ->
                    Box(Modifier.fillMaxSize()) {
                        when (t) {
                            XuexiaotongSubTab.SCHEDULE -> {
                                ScheduleTab(
                                    works = shownWorks,
                                    exams = shownExams,
                                    customEvents = customEvents,
                                    tourTargetWorkId = tourWorkId,
                                    syncing = syncing,
                                    syncMsg = syncMsg,
                                    showDone = showDone,
                                    doneGray = doneGray,
                                    year = year,
                                    month = month,
                                    onChangeMonth = { delta ->
                                        var m = month + delta
                                        var y = year
                                        if (m < 1) { m = 12; y-- }
                                        if (m > 12) { m = 1; y++ }
                                        year = y; month = m
                                    },
                                    onWorkClick = { selectedWork = it },
                                    isRadiant = isRadiant,
                                    pageBackdrop = pageBackdrop,
                                    headerTopPadding = headerTopPadding,
                                    loggedIn = loggedIn,
                                    onLogin = { showLogin = true },
                                    view = view,
                                    dayTs = dayTs,
                                    onChangeDay = onChangeDay,
                                    onJumpToday = onJumpToday,
                                    onJumpThisMonth = onJumpThisMonth
                                )
                            }
                            XuexiaotongSubTab.COURSE -> {
                                CourseTab(
                                    progress = shownProgress,
                                    syncing = courseSyncing,
                                    syncMsg = courseSyncMsg,
                                    showEmptyCourses = showEmptyCourses,
                                    loggedIn = loggedIn,
                                    isRadiant = isRadiant,
                                    pageBackdrop = pageBackdrop,
                                    headerTopPadding = headerTopPadding,
                                    onLogin = { showLogin = true }
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        Box(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(
                Modifier.fillMaxSize()
            ) {
                // 标题栏：标题+副标题紧凑排列，右侧按钮
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, top = 12.dp, end = 24.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column {
                            val mainTitle = scheduleTitle
                            Text(
                                mainTitle,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            // 副标题：同步时显示进度，否则显示上次同步时间
                            val isSyncing = if (tab == XuexiaotongSubTab.COURSE) courseSyncing else syncing
                            val msg = if (tab == XuexiaotongSubTab.COURSE) courseSyncMsg else syncMsg
                            val subtitleText = if (isSyncing && msg.message.isNotEmpty()) {
                                msg.message
                            } else if (tab == XuexiaotongSubTab.SCHEDULE && examSyncing && examMsg.message.isNotEmpty()) {
                                examMsg.message
                            } else if (lastSync > 0) {
                                val c = Calendar.getInstance().apply { timeInMillis = lastSync }
                                val mm = (c.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
                                val dd = c.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
                                val hh = c.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
                                val mi = c.get(Calendar.MINUTE).toString().padStart(2, '0')
                                "上次同步 $mm-$dd $hh:$mi"
                            } else ""
                            if (subtitleText.isNotEmpty()) {
                                Text(
                                    subtitleText,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    // 操作按钮
                    Row(
                        modifier = Modifier
                            .clip(ContinuousCapsule)
                            .background(
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                            )
                    ) {
                        if (tab == XuexiaotongSubTab.SCHEDULE && view != ScheduleView.HOMEWORK && view != ScheduleView.EXAM) {
                            IconButton(onClick = { showAddEvent = true }) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = "新建日程",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        val isSyncingBtn = if (tab == XuexiaotongSubTab.COURSE) courseSyncing else syncing
                        if (isSyncingBtn) {
                            Box(
                                modifier = Modifier.size(48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                androidx.compose.material3.CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            }
                        } else if (!loggedIn && !tourDemo) {
                            // 未登录：右上角按钮切换为「登录」（占位图标，待替换正式图）
                            IconButton(onClick = { showLogin = true }) {
                                Icon(
                                    Icons.Filled.Person,
                                    contentDescription = "登录",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        } else {
                            IconButton(
                                modifier = Modifier.tourTarget("xuexiaotong_refresh"),
                                onClick = {
                                    if (!tourDemo) {
                                        if (tab == XuexiaotongSubTab.COURSE) viewModel.syncCourseProgress()
                                        else if (view == ScheduleView.EXAM) viewModel.syncExams()
                                        else viewModel.syncWorks()
                                    }
                                }
                            ) {
                                Icon(
                                    Icons.Filled.Refresh,
                                    contentDescription = "同步",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        IconButton(onClick = { sideMenuOpen = true }) {
                            Icon(
                                painter = painterResource(R.drawable.ic_hamburger_button),
                                contentDescription = "更多",
                                tint = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // 标签页内容
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        if (targetState.ordinal > initialState.ordinal) {
                            (slideInHorizontally { it } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally { -it / 2 } + fadeOut(tween(180)))
                        } else {
                            (slideInHorizontally { -it } + fadeIn(tween(220))) togetherWith
                                (slideOutHorizontally { it / 2 } + fadeOut(tween(180)))
                        }
                    },
                    label = "tabContent"
                ) { t ->
                    Box(Modifier.weight(1f)) {
                        when (t) {
                            XuexiaotongSubTab.SCHEDULE -> {
                                ScheduleTab(
                                    works = shownWorks,
                                    exams = shownExams,
                                    customEvents = customEvents,
                                    tourTargetWorkId = tourWorkId,
                                    syncing = syncing,
                                    syncMsg = syncMsg,
                                    showDone = showDone,
                                    doneGray = doneGray,
                                    year = year,
                                    month = month,
                                    onChangeMonth = { delta ->
                                        var m = month + delta
                                        var y = year
                                        if (m < 1) { m = 12; y-- }
                                        if (m > 12) { m = 1; y++ }
                                        year = y; month = m
                                    },
                                    onWorkClick = { selectedWork = it },
                                    isRadiant = false,
                                    loggedIn = loggedIn,
                                    onLogin = { showLogin = true },
                                    view = view,
                                    dayTs = dayTs,
                                    onChangeDay = onChangeDay,
                                    onJumpToday = onJumpToday,
                                    onJumpThisMonth = onJumpThisMonth
                                )
                            }
                            XuexiaotongSubTab.COURSE -> {
                                CourseTab(
                                    progress = shownProgress,
                                    syncing = courseSyncing,
                                    syncMsg = courseSyncMsg,
                                    showEmptyCourses = showEmptyCourses,
                                    loggedIn = loggedIn,
                                    isRadiant = false,
                                    onLogin = { showLogin = true }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 任务详情弹窗
    selectedWork?.let { work ->
        val isDemoWork = work.workId.startsWith("demo_")
        WorkDetailDialog(
            work = work,
            onDismiss = { selectedWork = null },
            actionsEnabled = !isDemoWork,
            onToggleDone = if (work.workId.startsWith("event_")) {
                {
                    viewModel.toggleCustomEventDone(work.workId.removePrefix("event_"))
                    selectedWork = null
                }
            } else null,
            onDelete = if (work.workId.startsWith("event_")) {
                {
                    pendingDeleteEvent = work
                    selectedWork = null
                }
            } else null,
            onViewQuestions = if (!work.workId.startsWith("event_") && work.detailUrl.isNotEmpty()) {
                {
                    webViewWork = work
                    selectedWork = null
                }
            } else null,
            onOpenInChaoxing = if (!work.workId.startsWith("event_") && work.detailUrl.isNotEmpty()) {
                {
                    openWorkInChaoxingApp(context, work)
                    selectedWork = null
                }
            } else null,
            onOpenRainClassroom = if (work.isFromYuketang && !isDemoWork) {
                {
                    showRainBrowse = true
                    selectedWork = null
                }
            } else null
        )
    }

    // 雨课堂网页版：「更多」里的登录并同步，与作业详情里的「前往雨课堂」共用一个弹窗
    if (showRainLogin) {
        RainClassroomWebViewDialog(
            onDismiss = { showRainLogin = false },
            onLoggedIn = { cookie ->
                showRainLogin = false
                viewModel.onRainClassroomLoggedIn(cookie)
            }
        )
    }
    if (showRainBrowse) {
        RainClassroomWebViewDialog(onDismiss = { showRainBrowse = false })
    }

    // 作业题目查看（WebView 只读弹窗）
    webViewWork?.let { work ->
        WorkWebViewDialog(
            work = work,
            cookieHeader = viewModel.cookieHeader(),
            onDismiss = { webViewWork = null }
        )
    }

    // 新建日程弹窗
    if (showAddEvent) {
        AddEventDialog(
            onDismiss = { showAddEvent = false },
            onSave = { ev ->
                viewModel.addCustomEvent(ev)
                showAddEvent = false
            }
        )
    }

    // 删除自建日程确认弹窗
    pendingDeleteEvent?.let { event ->
        AppDialog(
            title = "删除日程",
            onDismiss = { pendingDeleteEvent = null },
            content = { Text("确定删除「${event.title}」吗？") },
            actions = listOf(
                AppDialogAction("取消", onClick = { pendingDeleteEvent = null }),
                AppDialogAction("删除", style = AppDialogActionStyle.Danger, onClick = {
                    viewModel.deleteCustomEvent(event.workId.removePrefix("event_"))
                    pendingDeleteEvent = null
                })
            )
        )
    }

    // 清空自建日程确认弹窗
    if (showClearConfirm) {
        AppDialog(
            title = "清空自建日程",
            onDismiss = { showClearConfirm = false },
            content = { Text("确定删除全部 ${customEvents.size} 条自建日程吗？此操作不可恢复") },
            actions = listOf(
                AppDialogAction("取消", onClick = { showClearConfirm = false }),
                AppDialogAction("全部删除", style = AppDialogActionStyle.Danger, onClick = {
                    viewModel.clearCustomEvents()
                    showClearConfirm = false
                })
            )
        )
    }

    // 清除雨课堂数据确认弹窗
    if (showClearRainConfirm) {
        AppDialog(
            title = "清除雨课堂数据",
            onDismiss = { showClearRainConfirm = false },
            content = { Text("确定清除雨课堂登录状态与已同步的雨课堂作业吗？") },
            actions = listOf(
                AppDialogAction("取消", onClick = { showClearRainConfirm = false }),
                AppDialogAction("清除", style = AppDialogActionStyle.Danger, onClick = {
                    viewModel.clearRainClassroomData()
                    showClearRainConfirm = false
                })
            )
        )
    }

    // 底部抽屉菜单（与课表设置抽屉同一套行式布局）
    if (sideMenuOpen) {
        val maxSheetHeight =
            androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.8f
        AppModalBottomSheet(
            title = "更多",
            onDismissRequest = { sideMenuOpen = false },
            modifier = Modifier.heightIn(max = maxSheetHeight)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 日程视图三选一：月 / 日 / 作业；只在日程子页显示（课程子页切了也看不到效果）
                if (tab == XuexiaotongSubTab.SCHEDULE) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "视图",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.weight(1f))
                        ScheduleView.entries.forEach { candidate ->
                            AppFilterChip(
                                selected = view == candidate,
                                onClick = {
                                    onSelectView(candidate)
                                    // 选完即关抽屉，让用户直接看到切换后的视图
                                    sideMenuOpen = false
                                },
                                label = { Text(candidate.label) },
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                    )
                }
                // 顶部一排：左侧三个状态图标，右侧「雨」（雨课堂同步）与「考」（学习通考试抓取）入口；与课表「更多」抽屉同一套容器与选中态
                val context = LocalContext.current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    XxtStateIcon(
                        icon = R.drawable.ic_success,
                        selected = showDone,
                        description = "查看已完成作业"
                    ) { enabled ->
                        viewModel.setShowDone(enabled)
                        Toast.makeText(
                            context,
                            if (enabled) "已显示已完成作业" else "已隐藏已完成作业",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    XxtStateIcon(
                        icon = R.drawable.ic_contrast_view,
                        selected = showEmptyCourses,
                        description = "查看无任务点课程"
                    ) { enabled ->
                        viewModel.setShowEmptyCourses(enabled)
                        Toast.makeText(
                            context,
                            if (enabled) "已显示无任务点课程" else "已隐藏无任务点课程",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    XxtStateIcon(
                        icon = R.drawable.ic_contrast_view_circle,
                        selected = doneGray,
                        description = "已完成任务置灰"
                    ) { enabled ->
                        viewModel.setDoneGray(enabled)
                        Toast.makeText(
                            context,
                            if (enabled) "已完成任务已置灰" else "已完成任务取消置灰",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    Spacer(Modifier.weight(1f))
                    AppTitleIconButton(
                        onClick = { sideMenuOpen = false; showRainLogin = true },
                        contentDescription = "雨课堂同步"
                    ) {
                        Text("雨", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    AppTitleIconButton(
                        onClick = { sideMenuOpen = false; viewModel.syncExams() },
                        contentDescription = "抓取学习通考试",
                        loading = examSyncing
                    ) {
                        Text("考", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                }
                XxtSettingSwitchRow(
                    title = "全量抓取",
                    description = "开启后每次刷新都会重抓已完成作业的详情，耗时更长",
                    selected = fullSyncEnabled,
                    onSelect = { viewModel.setFullSyncEnabled(it) }
                )
                Spacer(Modifier.height(8.dp))
                XxtSettingActionRow(
                    title = "清空自建日程",
                    onClick = { sideMenuOpen = false; showClearConfirm = true }
                )
                // 清雨课堂数据与退出登录同为破坏性操作，放在相邻位置并同样标红
                XxtSettingActionRow(
                    title = "清除雨课堂数据",
                    danger = true,
                    onClick = { sideMenuOpen = false; showClearRainConfirm = true }
                )
                // 未登录时置灰不可点
                XxtSettingActionRow(
                    title = "退出学习通登录",
                    enabled = loggedIn,
                    danger = true,
                    onClick = { viewModel.logout(); sideMenuOpen = false }
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** 抽屉顶部的状态图标钮：选中时主题色图标 + 浅主题色圆底，未选中与普通标题栏按钮一致。 */
@Composable
private fun XxtStateIcon(
    @DrawableRes icon: Int,
    selected: Boolean,
    description: String,
    onToggle: (Boolean) -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    AppTitleIconButton(
        onClick = { onToggle(!selected) },
        contentDescription = description,
        icon = icon,
        tint = if (selected) primary else null,
        containerColor = if (selected) primary.copy(alpha = 0.14f) else null
    )
}

/**
 * 与课表设置同款开关行：整行可点，开关本体保留原生交互（点按与玻璃主题拖动）。
 * 回调按目标值设置而非翻转，重复触发也只会落在同一个值上。
 */
@Composable
private fun XxtSettingSwitchRow(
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
private fun XxtSettingActionRow(
    title: String,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val color = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        danger -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SmoothRoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyLarge,
            color = color
        )
    }
}


/* ==================== 日程标签页 ==================== */

@Composable
private fun ScheduleTab(
    works: List<Work>,
    exams: List<Work> = emptyList(),
    customEvents: List<CustomEvent>,
    syncing: Boolean,
    syncMsg: com.ahu.ahutong.ui.screen.xuexiaotong.SyncProgress,
    showDone: Boolean,
    doneGray: Boolean,
    year: Int,
    month: Int,
    onChangeMonth: (Int) -> Unit,
    onWorkClick: (Work) -> Unit,
    tourTargetWorkId: String? = null,
    isRadiant: Boolean = false,
    pageBackdrop: Backdrop? = null,
    headerTopPadding: Dp = 102.dp,
    loggedIn: Boolean = true,
    onLogin: () -> Unit = {},
    view: ScheduleView = ScheduleView.MONTH,
    dayTs: Long = 0L,
    onChangeDay: (Int) -> Unit = {},
    onJumpToday: () -> Unit = {},
    onJumpThisMonth: () -> Unit = {}
) {
    // 纯作业、考试列表是整页 LazyColumn（条目可能很多），不套月视图那层整页竖向滚动
    if (view == ScheduleView.HOMEWORK || view == ScheduleView.EXAM) {
        HomeworkListTab(
            works = if (view == ScheduleView.EXAM) exams else works,
            emptyText = if (view == ScheduleView.EXAM) "暂无考试" else "暂无作业",
            loginHint = if (view == ScheduleView.EXAM) "登录后可抓取考试" else "登录后同步作业列表",
            showDone = showDone,
            doneGray = doneGray,
            onWorkClick = onWorkClick,
            isRadiant = isRadiant,
            pageBackdrop = pageBackdrop,
            headerTopPadding = headerTopPadding,
            loggedIn = loggedIn,
            onLogin = onLogin
        )
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        // Radiant：滚动内容顶部停靠占位（渐变标题栏下方，动态测量高度）+ 底部穿导航栏留白
        if (isRadiant) {
            Spacer(Modifier.height(headerTopPadding))
        }
        if (view == ScheduleView.DAY) {
            ScheduleCard(isRadiant = isRadiant, pageBackdrop = pageBackdrop) {
                ScheduleDayContent(
                    works = works + exams,
                    customEvents = customEvents,
                    showDone = showDone,
                    doneGray = doneGray,
                    dayTs = dayTs,
                    onChangeDay = onChangeDay,
                    onJumpToday = onJumpToday,
                    onWorkClick = onWorkClick,
                    loggedIn = loggedIn,
                    onLogin = onLogin
                )
            }
        } else if (isRadiant && pageBackdrop != null) {
            // Radiant：玻璃日历卡（课表网格卡同款材质与 32dp 圆角），卡片自身左右各缩 6dp
            // 性能开关开启时降级为纯色表面（不再实时采样模糊）
            val calendarShape = SmoothRoundedCornerShape(32.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .then(
                        if (LocalGlassEffectsReduced.current) {
                            Modifier.clip(calendarShape)
                                .background(MaterialTheme.colorScheme.surface)
                        } else {
                            Modifier.liquidGlassSurface(
                                backdrop = pageBackdrop,
                                shape = calendarShape,
                                surfaceColor = liquidGlassTint()
                            )
                        }
                    )
                    .padding(16.dp)
            ) {
                ScheduleCalendarContent(
                    works = works + exams,
                    customEvents = customEvents,
                    showDone = showDone,
                    doneGray = doneGray,
                    year = year,
                    month = month,
                    onChangeMonth = onChangeMonth,
                    onJumpThisMonth = onJumpThisMonth,
                    onWorkClick = onWorkClick,
                    tourTargetWorkId = tourTargetWorkId,
                    loggedIn = loggedIn,
                    onLogin = onLogin
                )
            }
        } else {
        // 日历卡片
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Column(
                modifier = Modifier
                    .padding(12.dp)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var accumulated = 0f
                        var started = false
                        detectHorizontalDragGestures(
                            onDragStart = { accumulated = 0f },
                            onDragEnd = {
                                if (started) {
                                    if (accumulated < -40f) onChangeMonth(1)
                                    else if (accumulated > 40f) onChangeMonth(-1)
                                }
                            },
                            onDragCancel = {}
                        ) { change, dragAmount ->
                            change.consume()
                            started = true
                            accumulated += dragAmount
                        }
                    }
            ) {
                MonthCardHeader(year, month, onChangeMonth, onJumpThisMonth)
                // 星期表头
                Row(Modifier.fillMaxWidth()) {
                    listOf("日", "一", "二", "三", "四", "五", "六").forEach { day ->
                        Text(
                            day,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))

                // 月份滑动动画
                val monthKey = year * 12 + (month - 1)
                AnimatedContent(
                    targetState = monthKey,
                    transitionSpec = {
                        if (targetState > initialState) {
                            (slideInHorizontally { it } + fadeIn(tween(260))) togetherWith
                                (slideOutHorizontally { -it / 2 } + fadeOut(tween(220)))
                        } else {
                            (slideInHorizontally { -it } + fadeIn(tween(260))) togetherWith
                                (slideOutHorizontally { it / 2 } + fadeOut(tween(220)))
                        }
                    },
                    label = "monthContent"
                ) { key ->
                    val y = key / 12
                    val m = key % 12 + 1
                    val model = remember(key, works, customEvents, showDone) {
                        CalendarModel.buildMonth(y, m, works, customEvents, showDone)
                    }
                    Column {
                        model.rows.forEachIndexed { ri, row ->
                            MonthRowView(
                        row = row,
                        isShade = ri % 2 == 1,
                        doneGray = doneGray,
                        onWorkClick = onWorkClick,
                        tourTargetWorkId = tourTargetWorkId
                    )
                        }
                        if (model.noWorks) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                            CircleShape
                                        )
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "本月暂无作业安排",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!loggedIn) {
                                Spacer(Modifier.height(10.dp))
                                LoginToXuexiaotongButton(
                                    onLogin = onLogin,
                                    modifier = Modifier.align(Alignment.CenterHorizontally)
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
        }
        Spacer(Modifier.height(if (isRadiant) 108.dp else 60.dp))
    }
}

@Composable
private fun ScheduleCalendarContent(
    works: List<Work>,
    customEvents: List<CustomEvent>,
    showDone: Boolean,
    doneGray: Boolean,
    year: Int,
    month: Int,
    onChangeMonth: (Int) -> Unit,
    onJumpThisMonth: () -> Unit = {},
    onWorkClick: (Work) -> Unit,
    tourTargetWorkId: String? = null,
    loggedIn: Boolean = true,
    onLogin: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                var accumulated = 0f
                var started = false
                detectHorizontalDragGestures(
                    onDragStart = { accumulated = 0f },
                    onDragEnd = {
                        if (started) {
                            if (accumulated < -40f) onChangeMonth(1)
                            else if (accumulated > 40f) onChangeMonth(-1)
                        }
                    },
                    onDragCancel = {}
                ) { change, dragAmount ->
                    change.consume()
                    started = true
                    accumulated += dragAmount
                }
            }
    ) {
        MonthCardHeader(year, month, onChangeMonth, onJumpThisMonth)
        // 星期表头
        Row(Modifier.fillMaxWidth()) {
            listOf("日", "一", "二", "三", "四", "五", "六").forEach { day ->
                Text(
                    day,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        // 月份滑动动画
        val monthKey = year * 12 + (month - 1)
        AnimatedContent(
            targetState = monthKey,
            transitionSpec = {
                if (targetState > initialState) {
                    (slideInHorizontally { it } + fadeIn(tween(260))) togetherWith
                        (slideOutHorizontally { -it / 2 } + fadeOut(tween(220)))
                } else {
                    (slideInHorizontally { -it } + fadeIn(tween(260))) togetherWith
                        (slideOutHorizontally { it / 2 } + fadeOut(tween(220)))
                }
            },
            label = "monthContent"
        ) { key ->
            val y = key / 12
            val m = key % 12 + 1
            val model = remember(key, works, customEvents, showDone) {
                CalendarModel.buildMonth(y, m, works, customEvents, showDone)
            }
            Column {
                model.rows.forEachIndexed { ri, row ->
                    MonthRowView(
                        row = row,
                        isShade = ri % 2 == 1,
                        doneGray = doneGray,
                        onWorkClick = onWorkClick,
                        tourTargetWorkId = tourTargetWorkId
                    )
                }
                if (model.noWorks) {
                    if (loggedIn) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                        CircleShape
                                    )
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "暂无日程，您可以右上角新建自建日程",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "暂无日程，您可以右上角新建自建日程\n或登录学习通同步作业列表",
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                textAlign = TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            LoginToXuexiaotongButton(onLogin = onLogin)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** 空态里的显式登录入口：右上角图标太隐蔽，这里再放一个按钮。 */
@Composable
private fun LoginToXuexiaotongButton(onLogin: () -> Unit, modifier: Modifier = Modifier) {
    AppButton(onClick = onLogin, modifier = modifier, variant = AppButtonVariant.Primary) {
        Text("登录学习通")
    }
}

@Composable
private fun MonthRowView(
    row: com.ahu.ahutong.ui.screen.xuexiaotong.CalendarRow,
    isShade: Boolean,
    doneGray: Boolean,
    onWorkClick: (Work) -> Unit,
    tourTargetWorkId: String? = null
) {
    val cellBg = if (isShade) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.02f) else Color.Transparent

    Column(Modifier.fillMaxWidth()) {
        // 日期层
        Row(Modifier.fillMaxWidth().background(cellBg)) {
            row.cells.forEach { cell ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .background(
                                if (cell.isToday) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (cell.day == 0) "" else "${cell.day}",
                            fontSize = 12.sp,
                            color = when {
                                cell.isToday -> MaterialTheme.colorScheme.primary
                                cell.outside -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            fontWeight = if (cell.isToday) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
        // 色块层
        if (row.blocks.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((row.layerHeight).dp)
                    .padding(top = 2.dp)
            ) {
                row.blocks.forEach { b ->
                    WorkBlockView(
                        b = b,
                        doneGray = doneGray,
                        onWorkClick = onWorkClick,
                        isTourTarget = b.work.workId == tourTargetWorkId
                    )
                }
            }
        } else {
            Spacer(Modifier.height(CalendarModel.LAYER_PAD.dp))
        }
    }
}

@Composable
private fun WorkBlockView(
    b: com.ahu.ahutong.ui.screen.xuexiaotong.CalendarBlock,
    doneGray: Boolean,
    onWorkClick: (Work) -> Unit,
    isTourTarget: Boolean = false
) {
    val cellPct = 100f / 7f
    val leftPct = b.colStart * cellPct
    val widthPct = (b.colEnd - b.colStart + 1) * cellPct
    val topPx = b.lane * CalendarModel.BLOCK_STEP

    var parentWidth by remember { mutableStateOf(0) }
    val density = LocalDensity.current

    val bg = try { Color(android.graphics.Color.parseColor(b.work.colorBg)) } catch (e: Exception) { Color(0xFF9E9E9E) }
    val text = try { Color(android.graphics.Color.parseColor(b.work.colorText)) } catch (e: Exception) { Color(0xFF9E9E9E) }
    val isDone = b.work.isDone

    val finalBg = if (isDone && doneGray) bg.copy(alpha = 0.25f) else bg.copy(alpha = 0.7f)
    val finalText = if (isDone && doneGray) text.copy(alpha = 0.4f) else text

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onSizeChanged { parentWidth = it.width }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(widthPct / 100f)
                .offset {
                    IntOffset(
                        x = (parentWidth * leftPct / 100f).roundToInt(),
                        y = with(density) { topPx.dp.roundToPx() }
                    )
                }
                .padding(horizontal = 1.dp)
                .height(CalendarModel.BLOCK_H.dp)
                .background(finalBg, RoundedCornerShape(6.dp))
                .then(
                    if (isTourTarget) Modifier.tourTarget("tour_work_card") else Modifier
                )
                .clickable { onWorkClick(b.work) },
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    b.work.title,
                    modifier = Modifier.weight(1f),
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = finalText
                )
                if (b.continueNext) {
                    Text("▸", fontSize = 8.sp, lineHeight = 11.sp, color = finalText)
                }
            }
        }
    }
}

/* ==================== 日视图 / 作业列表 ==================== */

private val WEEKDAY_LABELS = listOf("日", "一", "二", "三", "四", "五", "六")

private const val DAY_MS = 86_400_000L

private fun parseHexColor(value: String, fallback: Color): Color =
    try { Color(android.graphics.Color.parseColor(value)) } catch (e: Exception) { fallback }

private fun clockText(ts: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = ts }
    val hh = c.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
    val mm = c.get(Calendar.MINUTE).toString().padStart(2, '0')
    return "$hh:$mm"
}

/**
 * 单日条目的时间说明：当天起止显示时刻区间；当天截止显示截止时刻；当天开始显示开始时刻与结束日；
 * 只是跨越当天的进行中作业只显示结束日；起止相同视为无时刻，当天 00:00 到 23:59 视为全天。
 */
private fun dayTimeText(work: Work, dayStart: Long): String {
    val start = work.startTs ?: return ""
    val end = work.endTs ?: return ""
    if (start == end) return ""
    val s = CalendarModel.startOfDay(start)
    val e = CalendarModel.startOfDay(end)
    val endDate = Calendar.getInstance().apply { timeInMillis = end }
    val endText = "${(endDate.get(Calendar.MONTH) + 1).toString().padStart(2, '0')}-" +
        endDate.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
    return when {
        s == dayStart && e == dayStart && start == s && end - s >= DAY_MS - 2_000L -> "全天"
        s == dayStart && e == dayStart -> "${clockText(start)}–${clockText(end)}"
        s < dayStart && e == dayStart -> "截止 ${clockText(end)}"
        s == dayStart -> "${clockText(start)} 开始 至 $endText"
        else -> "至 $endText"
    }
}

/** 作业列表条目的截止说明；逾期按整天数计，已完成与无截止时间各自用固定文案。 */
private fun deadlineText(work: Work, bucket: HomeworkBucket, now: Long): String = when (bucket) {
    HomeworkBucket.OVERDUE -> {
        val days = ((CalendarModel.startOfDay(now) - CalendarModel.startOfDay(work.endTs ?: now)) / 86_400_000L).toInt()
        if (days > 1) "已逾期 $days 天" else "已逾期"
    }
    HomeworkBucket.DONE, HomeworkBucket.NO_DEADLINE -> ""
    else -> {
        val end = work.endTs ?: return ""
        val c = Calendar.getInstance().apply { timeInMillis = end }
        val mm = (c.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val dd = c.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        if (CalendarModel.startOfDay(end) == CalendarModel.startOfDay(now)) "今天 ${clockText(end)}"
        else "$mm-$dd ${clockText(end)} 截止"
    }
}

/** 日视图与作业列表共用的条目行：色点 + 标题 + 课程·时间，点击进详情。 */
@Composable
private fun WorkListRow(
    work: Work,
    timeText: String,
    doneGray: Boolean,
    timeColor: Color? = null,
    onClick: () -> Unit
) {
    val dimmed = work.isDone && doneGray
    val bg = parseHexColor(work.colorBg, Color(0xFF9E9E9E))
    val textAlpha = if (dimmed) 0.4f else 1f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SmoothRoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(if (dimmed) bg.copy(alpha = 0.25f) else bg, CircleShape)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                work.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    work.courseName,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = textAlpha)
                )
                if (timeText.isNotEmpty()) {
                    Text(
                        "  $timeText",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        color = (timeColor ?: MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = textAlpha)
                    )
                }
            }
        }
    }
}

/** 日视图与作业列表共用的卡片外壳：Radiant 用与月历同款的玻璃卡，其余主题用同款 Material 卡。 */
@Composable
private fun ScheduleCard(
    isRadiant: Boolean,
    pageBackdrop: Backdrop?,
    content: @Composable () -> Unit
) {
    if (isRadiant && pageBackdrop != null) {
        val shape = SmoothRoundedCornerShape(32.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp)
                .then(
                    if (LocalGlassEffectsReduced.current) {
                        Modifier.clip(shape).background(MaterialTheme.colorScheme.surface)
                    } else {
                        Modifier.liquidGlassSurface(
                            backdrop = pageBackdrop,
                            shape = shape,
                            surfaceColor = liquidGlassTint()
                        )
                    }
                )
                .padding(16.dp)
        ) {
            content()
        }
    } else {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Box(Modifier.padding(12.dp)) {
                content()
            }
        }
    }
}

/**
 * 卡内页头底座，固定 34dp（与 AppTitleIconButton 等高）：导航型页头与作业列表的统计行共用，
 * 三种视图的内容起点因此一致；定高也避免「今天」「本月」按钮出现时内容下跳。
 */
@Composable
private fun ScheduleCardHeader(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        content()
    }
}

/**
 * 导航型页头：◀ 居中的「文字 + 今 圆钮」 ▶。标题组叠层居中，不随两侧按钮宽度变化；
 * 跳转钮是和箭头同款的 AppTitleIconButton，只在离开当前时出现，日视图回到今天、月视图回到本月，都用「今」。
 */
@Composable
private fun ScheduleCardNavHeader(
    label: String,
    jumpLabel: String?,
    jumpDescription: String,
    prevDescription: String,
    nextDescription: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onJump: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
    ) {
        AppTitleIconButton(
            onClick = onPrev,
            modifier = Modifier.align(Alignment.CenterStart),
            contentDescription = prevDescription,
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft
        )
        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (jumpLabel != null) {
                Spacer(Modifier.width(6.dp))
                AppTitleIconButton(
                    onClick = onJump,
                    contentDescription = jumpDescription,
                ) {
                    Text(
                        jumpLabel,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        AppTitleIconButton(
            onClick = onNext,
            modifier = Modifier.align(Alignment.CenterEnd),
            contentDescription = nextDescription,
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight
        )
    }
    Spacer(Modifier.height(6.dp))
}

/** 月视图页头：◀ yyyy年M月 [今] ▶。 */
@Composable
private fun MonthCardHeader(
    year: Int,
    month: Int,
    onChangeMonth: (Int) -> Unit,
    onJumpThisMonth: () -> Unit
) {
    val now = Calendar.getInstance()
    val isThisMonth = now.get(Calendar.YEAR) == year && now.get(Calendar.MONTH) + 1 == month
    ScheduleCardNavHeader(
        label = "${year}年${month}月",
        jumpLabel = if (isThisMonth) null else "今",
        jumpDescription = "回到本月",
        prevDescription = "上个月",
        nextDescription = "下个月",
        onPrev = { onChangeMonth(-1) },
        onNext = { onChangeMonth(1) },
        onJump = onJumpThisMonth
    )
}

@Composable
private fun ScheduleDayContent(
    works: List<Work>,
    customEvents: List<CustomEvent>,
    showDone: Boolean,
    doneGray: Boolean,
    dayTs: Long,
    onChangeDay: (Int) -> Unit,
    onJumpToday: () -> Unit,
    onWorkClick: (Work) -> Unit,
    loggedIn: Boolean,
    onLogin: () -> Unit
) {
    val cal = remember(dayTs) { Calendar.getInstance().apply { timeInMillis = dayTs } }
    val isToday = CalendarModel.startOfDay(dayTs) == CalendarModel.startOfDay(System.currentTimeMillis())
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                var accumulated = 0f
                var started = false
                detectHorizontalDragGestures(
                    onDragStart = { accumulated = 0f },
                    onDragEnd = {
                        if (started) {
                            if (accumulated < -40f) onChangeDay(1)
                            else if (accumulated > 40f) onChangeDay(-1)
                        }
                    },
                    onDragCancel = {}
                ) { change, dragAmount ->
                    change.consume()
                    started = true
                    accumulated += dragAmount
                }
            }
    ) {
        ScheduleCardNavHeader(
            label = "${cal.get(Calendar.MONTH) + 1}月${cal.get(Calendar.DAY_OF_MONTH)}日 周${WEEKDAY_LABELS[cal.get(Calendar.DAY_OF_WEEK) - 1]}",
            jumpLabel = if (isToday) null else "今",
            jumpDescription = "回到今天",
            prevDescription = "前一天",
            nextDescription = "后一天",
            onPrev = { onChangeDay(-1) },
            onNext = { onChangeDay(1) },
            onJump = onJumpToday
        )

        AnimatedContent(
            targetState = dayTs,
            transitionSpec = {
                if (targetState > initialState) {
                    (slideInHorizontally { it } + fadeIn(tween(260))) togetherWith
                        (slideOutHorizontally { -it / 2 } + fadeOut(tween(220)))
                } else {
                    (slideInHorizontally { -it } + fadeIn(tween(260))) togetherWith
                        (slideOutHorizontally { it / 2 } + fadeOut(tween(220)))
                }
            },
            label = "dayContent"
        ) { ts ->
            val model = remember(ts, works, customEvents, showDone) {
                CalendarModel.buildDay(ts, works, customEvents, showDone)
            }
            // 长线任务默认折叠；切到别的日期重新折叠
            var showOngoing by remember(ts) { mutableStateOf(false) }
            val dayStart = CalendarModel.startOfDay(ts)
            Column {
                if (model.isEmpty) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (loggedIn) "这天没有安排" else "这天没有安排\n登录学习通同步作业列表",
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!loggedIn) {
                            Spacer(Modifier.height(12.dp))
                            LoginToXuexiaotongButton(onLogin = onLogin)
                        }
                    }
                } else {
                    // 自建日程与当日都为空：留出约一条日程的高度给出引导，下面照常接长线任务
                    if (model.sections.none { it.kind == DaySectionKind.EVENTS || it.kind == DaySectionKind.TODAY }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "这一天没有待处理日程，去新建或者看看长线任务吧~",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    model.sections.forEachIndexed { sectionIndex, section ->
                        if (sectionIndex > 0) Spacer(Modifier.height(12.dp))
                        val collapsible = section.kind == DaySectionKind.ONGOING
                        val expanded = !collapsible || showOngoing
                        // 标题行几何不随折叠变化：点击只切换下方条目的可见性
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SmoothRoundedCornerShape(12.dp))
                                .then(if (collapsible) Modifier.clickable { showOngoing = !showOngoing } else Modifier)
                                .padding(
                                    start = 10.dp, end = 10.dp,
                                    top = if (sectionIndex == 0) 0.dp else 6.dp, bottom = 6.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                section.kind.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "${section.items.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (collapsible) {
                                Spacer(Modifier.weight(1f))
                                Text(
                                    if (showOngoing) "收起" else "展开",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        AnimatedVisibility(
                            visible = expanded,
                            enter = expandVertically(),
                            exit = shrinkVertically()
                        ) {
                            Column {
                                section.items.forEachIndexed { index, work ->
                                    WorkListRow(
                                        work = work,
                                        timeText = dayTimeText(work, dayStart),
                                        doneGray = doneGray,
                                        onClick = { onWorkClick(work) }
                                    )
                                    if (index != section.items.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(horizontal = 10.dp),
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun HomeworkListTab(
    works: List<Work>,
    emptyText: String = "暂无作业",
    loginHint: String = "登录后同步作业列表",
    showDone: Boolean,
    doneGray: Boolean,
    onWorkClick: (Work) -> Unit,
    isRadiant: Boolean = false,
    pageBackdrop: Backdrop? = null,
    headerTopPadding: Dp = 102.dp,
    loggedIn: Boolean = true,
    onLogin: () -> Unit = {}
) {
    val groups = remember(works, showDone) { CalendarModel.buildHomework(works, showDone) }

    if (groups.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = if (isRadiant) headerTopPadding else 0.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                if (loggedIn) emptyText else loginHint,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!loggedIn) {
                Spacer(Modifier.height(12.dp))
                LoginToXuexiaotongButton(onLogin = onLogin)
            }
        }
        return
    }

    val now = System.currentTimeMillis()
    val overdue = groups.firstOrNull { it.bucket == HomeworkBucket.OVERDUE }?.items?.size ?: 0
    val done = groups.firstOrNull { it.bucket == HomeworkBucket.DONE }?.items?.size ?: 0
    val pending = groups.sumOf { group -> group.items.count { !it.isDone } }
    val trailingText: String? = when {
        overdue > 0 -> "逾期 $overdue"
        done > 0 -> "已完成 $done"
        else -> null
    }
    val trailingColor = if (overdue > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant

    // 与日视图同一张卡：同外壳、同 34dp 页头，内容起点一致
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = if (isRadiant) headerTopPadding else 0.dp, bottom = if (isRadiant) 108.dp else 60.dp)
    ) {
        item(key = "__homework__") {
            ScheduleCard(isRadiant = isRadiant, pageBackdrop = pageBackdrop) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ScheduleCardHeader {
                        Text(
                            "待完成 $pending 项",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (trailingText != null) {
                            Text(trailingText, style = MaterialTheme.typography.bodyMedium, color = trailingColor)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    // 组间留白、组内细分隔线
                    groups.forEachIndexed { groupIndex, group ->
                        if (groupIndex > 0) Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.padding(
                                start = 10.dp, end = 10.dp,
                                top = if (groupIndex == 0) 0.dp else 6.dp, bottom = 6.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                group.bucket.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (group.bucket == HomeworkBucket.OVERDUE) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "${group.items.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        group.items.forEachIndexed { index, work ->
                            WorkListRow(
                                work = work,
                                timeText = deadlineText(work, group.bucket, now),
                                doneGray = doneGray,
                                timeColor = if (group.bucket == HomeworkBucket.OVERDUE) {
                                    MaterialTheme.colorScheme.error
                                } else null
                            ) { onWorkClick(work) }
                            if (index != group.items.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

/* ==================== 课程进度标签页 ==================== */

@Composable
private fun CourseTab(
    progress: List<CourseProgress>,
    syncing: Boolean,
    syncMsg: com.ahu.ahutong.ui.screen.xuexiaotong.SyncProgress,
    showEmptyCourses: Boolean,
    loggedIn: Boolean,
    isRadiant: Boolean = false,
    pageBackdrop: Backdrop? = null,
    headerTopPadding: Dp = 102.dp,
    onLogin: () -> Unit = {}
) {
    val filtered = (if (showEmptyCourses) progress
    else progress.filter { it.totalCount > 0 })
        .distinctBy { Triple(it.courseId, it.clazzId, it.cpi) }

    if (filtered.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                if (loggedIn) "暂无课程进度，点击右上角同步获取"
                else "登录后同步课程进度",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!loggedIn) {
                Spacer(Modifier.height(12.dp))
                LoginToXuexiaotongButton(onLogin = onLogin)
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = if (isRadiant) {
                // Radiant：卡片自身左右各缩 6dp，列表两侧 6dp 留白；顶部避让为动态测量高度
                PaddingValues(start = 6.dp, end = 6.dp, top = headerTopPadding, bottom = 108.dp)
            } else {
                PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 72.dp)
            }
        ) {
            item(key = "__overview__") {
                CourseOverviewCard(list = filtered, isRadiant = isRadiant, pageBackdrop = pageBackdrop)
            }
            // 课程列表合并为一张卡片：行间细分隔线（设置页分组卡同款），不再每课一张分立卡
            item(key = "__courses__") {
                val rowsContent: @Composable () -> Unit = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        filtered.forEachIndexed { index, p ->
                            CourseCardContent(p)
                            if (index != filtered.lastIndex) {
                                androidx.compose.material3.HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                )
                            }
                        }
                    }
                }
                if (isRadiant && pageBackdrop != null && !LocalGlassEffectsReduced.current) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .liquidGlassSurface(
                                backdrop = pageBackdrop,
                                shape = SmoothRoundedCornerShape(32.dp),
                                surfaceColor = liquidGlassTint()
                            )
                    ) {
                        rowsContent()
                    }
                } else {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        )
                    ) {
                        rowsContent()
                    }
                }
            }
        }
    }
}

@Composable
private fun CourseCardContent(p: CourseProgress) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                p.name,
                modifier = Modifier.weight(1f),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (p.totalCount > 0) "${p.percent}%" else "暂无任务点",
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (p.totalCount > 0) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(3.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(p.percent / 100f)
                    .height(6.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (p.totalCount > 0) "已完成任务点 ${p.doneCount}/${p.totalCount}"
            else "暂无任务点",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CourseOverviewCard(list: List<CourseProgress>, isRadiant: Boolean = false, pageBackdrop: Backdrop? = null) {
    val totalDone = list.sumOf { it.doneCount }
    val totalAll = list.sumOf { it.totalCount }
    val percent = if (totalAll > 0) (totalDone * 100 / totalAll).coerceAtMost(100) else 0

    if (isRadiant && pageBackdrop != null && !LocalGlassEffectsReduced.current) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .liquidGlassSurface(
                    backdrop = pageBackdrop,
                    shape = SmoothRoundedCornerShape(32.dp),
                    surfaceColor = liquidGlassTint()
                )
        ) {
            CourseOverviewStatsRow(list, totalDone, totalAll, percent)
        }
    } else {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
    ) {
        CourseOverviewStatsRow(list, totalDone, totalAll, percent)
    }
    }
}

@Composable
private fun CourseOverviewStatsRow(
    list: List<CourseProgress>,
    totalDone: Int,
    totalAll: Int,
    percent: Int
) {
    Row(Modifier.padding(vertical = 16.dp)) {
        CourseOverviewStat(
            value = "${list.size}",
            label = "门课程",
            valueColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        CourseOverviewStat(
            value = "$percent%",
            label = "总进度",
            valueColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        CourseOverviewStat(
            value = if (totalAll > 0) "$totalDone/$totalAll" else "0/0",
            label = "已完成任务点",
            valueColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CourseOverviewStat(
    value: String,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor
        )
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * 跳学习通 App 打开作业详情页：走学习通官方分享回流 deep link（JumpActivity，exported+BROWSABLE），
 * 页面在学习通内打开、使用学习通自己的登录态（可作答）。未安装学习通只提示、不降级浏览器——
 * 用户点此按钮的意图就是进 App 操作，浏览器 H5 提交能力残缺。
 */
private fun openWorkInChaoxingApp(context: android.content.Context, work: Work) {
    // 跳该课程的作业列表页（用户最后自己点具体作业）。
    // 用票据跳转端点（getStuWorkAndExamSkipUrl）：普通课/镜像课通吃——
    // 直连 task-list 在镜像课上无票据会被服务端判「无效的用户」（见跳转方案文档 §7）。
    // classId 从本地课程缓存按 courseId 现查（Work 模型不存它，免动同步链路）。
    val clazzId = com.ahu.ahutong.data.xuexiaotong.Store.getCourses()
        .firstOrNull { it.courseId == work.courseId }?.clazzId
    if (clazzId.isNullOrEmpty()) {
        android.widget.Toast.makeText(
            context, "缺少课程班级信息，请先在课程页同步一次", android.widget.Toast.LENGTH_SHORT
        ).show()
        return
    }
    val ticketUrl = "https://mobilelearn.chaoxing.com/task/getStuWorkAndExamSkipUrl" +
        "?courseId=${work.courseId}&classId=$clazzId#INNER"
    val link = "chaoxingshareback://xuexitong.com/?sharebacktype=1" +
        "&title=" + java.net.URLEncoder.encode(work.courseName, "UTF-8") +
        "&url=" + java.net.URLEncoder.encode(ticketUrl, "UTF-8")
    // 深链全文进 logcat（tag=ChaoxingJump），供核对
    android.util.Log.i("ChaoxingJump", link)
    val intent = android.content.Intent(
        android.content.Intent.ACTION_VIEW,
        android.net.Uri.parse(link)
    ).apply {
        setPackage("com.chaoxing.mobile") // 钉死学习通：scheme 无 host 白名单，防抢注与选择器
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (intent.resolveActivity(context.packageManager) != null) {
        context.startActivity(intent)
    } else {
        android.widget.Toast.makeText(
            context, "未安装学习通 App", android.widget.Toast.LENGTH_SHORT
        ).show()
    }
}

/** 导览演示数据：仅用于界面渲染，不写入存储，也不参与提醒与 AI。 */
private fun demoTourWorks(): List<Work> {
    val base = Calendar.getInstance()
    fun dayAt(day: Int, hour: Int): Long = (base.clone() as Calendar).apply {
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, hour)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    fun work(
        id: String,
        courseId: String,
        course: String,
        title: String,
        startDay: Int,
        endDay: Int,
        status: String = "未交",
        colorBg: String,
        colorText: String
    ) = Work(
        workId = id,
        courseId = courseId,
        courseName = course,
        title = title,
        status = status,
        detailUrl = "https://mooc1.chaoxing.com/",
        startTs = dayAt(startDay, 8),
        endTs = dayAt(endDay, 23),
        colorBg = colorBg,
        colorText = colorText
    )
    return listOf(
        work("demo_1", "demo_c1", "高等数学", "第三章课后作业", 3, 5,
            colorBg = "#FFE8E0", colorText = "#C05621"),
        work("demo_2", "demo_c2", "大学物理", "实验报告", 4, 8,
            colorBg = "#E0F4F9", colorText = "#1E6FA3"),
        work("demo_3", "demo_c3", "大学英语", "章节测验", 5, 5, status = "已完成",
            colorBg = "#E9E4FD", colorText = "#5B45A8"),
        work("demo_4", "demo_c4", "线性代数", "习题集", 6, 6,
            colorBg = "#DDF5E4", colorText = "#276749"),
        work("demo_5", "demo_c5", "程序设计", "课程设计", 4, 18,
            colorBg = "#DFF7F2", colorText = "#157A6E"),
        work("demo_6", "demo_c3", "大学英语", "阅读笔记", 12, 12,
            colorBg = "#FDE4F0", colorText = "#8B4B93"),
        work("demo_7", "demo_c6", "软件工程", "小组项目", 12, 15,
            colorBg = "#FFF3D6", colorText = "#B7791F"),
        work("demo_8", "demo_c7", "大学化学", "实验预习", 14, 14, status = "已完成",
            colorBg = "#E8F1F8", colorText = "#35597A"),
        work("demo_9", "demo_c8", "马克思主义基本原理", "课程论文", 19, 25,
            colorBg = "#FFE2E5", colorText = "#B23A5E"),
        work("demo_10", "demo_c3", "大学英语", "听力练习", 22, 23,
            colorBg = "#F2E8DD", colorText = "#8A6B4A")
    )
}

private fun demoTourProgress(): List<CourseProgress> {
    val now = System.currentTimeMillis()
    return listOf(
        CourseProgress("demo_c1", "demo", "demo", "高等数学", 18, 30, 60, now),
        CourseProgress("demo_c2", "demo", "demo", "大学物理", 9, 20, 45, now)
    )
}
