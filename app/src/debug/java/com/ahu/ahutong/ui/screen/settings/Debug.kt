package com.ahu.ahutong.ui.screen.settings

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.canteen.CanteenGateway
import com.ahu.ahutong.data.recharge.analytics.CanteenLabelCandidate
import com.ahu.ahutong.data.crawler.manager.CookieManager
import com.ahu.ahutong.data.crawler.manager.TokenManager
import com.ahu.ahutong.data.session.AcademicRenewalDebugProbe
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.debug.DebugClock
import com.ahu.ahutong.data.annualreport.AnnualReportPackageManager
import com.ahu.ahutong.ui.screen.main.DebugBadgeState
import com.ahu.ahutong.ui.screen.main.home.AnnualReportEntry
import com.ahu.ahutong.ui.screen.main.home.BirthdayMode
import com.ahu.ahutong.data.gray.GrayFeatureState
import com.ahu.ahutong.data.gray.GrayOverride
import com.ahu.ahutong.data.gray.GrayReleaseManager
import com.ahu.ahutong.data.mock.MockScenarioController
import com.ahu.ahutong.notification.CourseReminderScheduler
import com.ahu.ahutong.ui.components.AppDialog
import com.ahu.ahutong.ui.components.AppDialogAction
import com.ahu.ahutong.ui.components.AppDialogActionStyle
import com.ahu.ahutong.ui.components.LiquidToggle
import com.ahu.ahutong.ui.components.AppPageHeader
import com.ahu.ahutong.ui.components.LocalAppUiTheme
import com.ahu.ahutong.ui.components.appLiquidGlassSceneBackground
import com.ahu.ahutong.ui.components.appLiquidGlassSurface
import com.ahu.ahutong.ui.plugin.ComponentCatalog
import com.ahu.ahutong.ui.plugin.DebugCatalogSource
import com.ahu.ahutong.ui.plugin.PluginRegistry
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import com.ahu.ahutong.ui.screen.main.home.recallLine
import com.ahu.ahutong.ui.screen.main.home.terminalLine
import com.ahu.ahutong.ui.screen.setup.OnboardingState
import com.ahu.ahutong.ui.shape.SmoothRoundedCornerShape
import com.ahu.ahutong.ui.state.DiscoveryViewModel
import com.ahu.ahutong.ui.state.ScheduleViewModel
import com.kyant.backdrop.backdrops.rememberCanvasBackdrop
import com.kyant.monet.a1
import com.kyant.monet.n1
import com.kyant.monet.withNight
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun Debug(
    scheduleViewModel: ScheduleViewModel = viewModel(),
    discoveryViewModel: DiscoveryViewModel = viewModel(),
    onGrayStateChanged: () -> Unit = {},
    onReplayOnboarding: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val formatter = remember { DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm") }
    val cardColor = 100.n1 withNight 20.n1
    val subCardColor = 96.n1 withNight 16.n1
    val primaryButtonColor = 90.a1 withNight 85.a1
    val secondaryTextColor = 50.n1 withNight 78.n1
    val jsonEditorTextColor = Color.Black withNight Color.White
    val backdrop = rememberCanvasBackdrop { drawRect(cardColor) }
    val clipboard = LocalClipboardManager.current

    var mockedData by remember { mutableStateOf(AHUCache.getMockData()) }
    val mockScenarios = remember { MockScenarioController.scenarios() }
    val editableEndpoints = remember { MockScenarioController.editableEndpoints() }
    var activeScenarioId by remember { mutableStateOf(MockScenarioController.activeScenarioId()) }
    var scenarioDiagnostics by remember { mutableStateOf(MockScenarioController.activeDiagnostics()) }
    var scenarioIssues by remember { mutableStateOf(MockScenarioController.activeValidationIssues()) }
    var selectedEndpointKey by remember {
        mutableStateOf(editableEndpoints.firstOrNull()?.key.orEmpty())
    }
    var endpointText by remember(selectedEndpointKey) {
        mutableStateOf(MockScenarioController.endpointText(selectedEndpointKey))
    }
    var endpointError by remember { mutableStateOf<String?>(null) }
    var overrideCount by remember { mutableStateOf(MockScenarioController.overriddenEndpointCount()) }
    var mockTimeEnabled by remember { mutableStateOf(DebugClock.isMocked()) }
    var birthdayForced by remember { mutableStateOf(BirthdayMode.isDebugForced()) }
    var annualForced by remember { mutableStateOf(AnnualReportEntry.debugForced) }
    var badgeHidden by remember { mutableStateOf(DebugBadgeState.hidden) }
    var manifestUrlInput by remember { mutableStateOf(AnnualReportPackageManager.debugManifestUrl(context)) }
    var effectiveTimeText by remember { mutableStateOf(formatter.format(DebugClock.nowLocalDateTime())) }
    var graySectionUnlockTapCount by remember { mutableStateOf(0) }
    val graySectionVisible = graySectionUnlockTapCount >= 8
    var grayStates by remember { mutableStateOf(GrayReleaseManager.localStates(context)) }
    var mockTimeInput by remember {
        mutableStateOf(
            AHUCache.getMockCurrentTimeMillis()?.let {
                formatter.format(
                    LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(it),
                        ZoneId.systemDefault()
                    )
                )
            }.orEmpty()
        )
    }
    val refreshGrayStates = {
        scope.launch {
            grayStates = GrayReleaseManager.states(context)
        }
    }

    LaunchedEffect(graySectionVisible) {
        if (graySectionVisible) {
            refreshGrayStates()
        }
    }

    val applyEffectiveTime: (Long?) -> Unit = { millis ->
        mockTimeEnabled = millis != null
        effectiveTimeText = formatter.format(
            millis?.let {
                LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault())
            } ?: DebugClock.nowLocalDateTime()
        )
    }

    val shiftMockTime: (Long) -> Unit = { days ->
        val baseMillis = AHUCache.getMockCurrentTimeMillis() ?: DebugClock.nowDate().time
        val shiftedMillis = baseMillis + days * 24L * 60L * 60L * 1000L
        AHUCache.saveMockCurrentTimeMillis(shiftedMillis)
        mockTimeInput = formatter.format(
            LocalDateTime.ofInstant(Instant.ofEpochMilli(shiftedMillis), ZoneId.systemDefault())
        )
        scheduleViewModel.loadConfig()
        applyEffectiveTime(shiftedMillis)
        Toast.makeText(context, "已调整 mock 时间", Toast.LENGTH_SHORT).show()
    }
    val refreshMockEndpoint: (String?) -> Unit = { endpointKey ->
        val refreshSchedule = {
            scheduleViewModel.loadConfig()
            scheduleViewModel.refreshSchedule(isRefresh = true)
        }
        val refreshNextSchedule = {
            scheduleViewModel.refreshNextSchedule(isRefresh = true)
        }
        val refreshHome = {
            discoveryViewModel.loadActivityBean()
        }
        when (endpointKey) {
            null -> {
                refreshSchedule()
                refreshNextSchedule()
                refreshHome()
            }
            "current_schedule" -> refreshSchedule()
            "next_schedule" -> refreshNextSchedule()
            "card_money", "bathrooms" -> refreshHome()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .appLiquidGlassSceneBackground(96.n1 withNight 10.n1)
            .verticalScroll(rememberScrollState())
            .systemBarsPadding()
            .padding(bottom = 80.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Column(
            modifier = Modifier
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    if (!graySectionVisible) {
                        graySectionUnlockTapCount += 1
                    }
                }
                .padding(horizontal = 8.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (LocalAppUiTheme.current.usesLiquidGlass) {
                Text(
                    text = "Debug",
                    style = MaterialTheme.typography.headlineLarge
                )
            } else {
                AppPageHeader(title = "Debug", onBack = onBack, horizontalPadding = 0.dp, verticalPadding = 0.dp)
            }
            Text(
                text = "调试网络、时间和缓存状态。当前时间模拟会影响首页、课表和小组件。",
                color = secondaryTextColor,
                style = MaterialTheme.typography.bodyLarge
            )
        }

        if (onReplayOnboarding != null) {
            DebugSection(
                title = "首次引导",
                subtitle = "只重置引导完成标记，不清除登录、设置与缓存",
                cardColor = cardColor
            ) {
                DebugActionRow(
                    title = "重播首次引导",
                    subtitle = "从欢迎页重新走一遍四页引导",
                    onClick = {
                        OnboardingState.startReplay()
                        onReplayOnboarding()
                    }
                )
            }
        }

        if (graySectionVisible) {
            DebugSection(
                title = "灰度测试",
                subtitle = "优先读取服务端配置，失败时按账号或设备本地兜底；Debug 可覆盖单个灰度的启用状态",
                cardColor = cardColor
            ) {
                grayStates.forEach { state ->
                    DebugGrayFeatureCard(
                        state = state,
                        subCardColor = subCardColor,
                        primaryButtonColor = primaryButtonColor,
                        secondaryTextColor = secondaryTextColor,
                        onOverrideSelected = { override ->
                            GrayReleaseManager.setOverride(state.feature, override)
                            refreshGrayStates()
                            onGrayStateChanged()
                            Toast.makeText(
                                context,
                                "${state.feature.title}：${override.label}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                }
            }
        }

        DebugSection(
            title = "数据源",
            subtitle = "切换本地 mock 数据源和业务场景",
            cardColor = cardColor
        ) {
            DebugToggleRow(
                title = "使用 mock 数据",
                subtitle = if (mockedData) "当前为模拟数据源" else "当前为真实数据源",
                checked = mockedData,
                backdrop = backdrop,
                onCheckedChange = {
                    mockedData = it
                    AHUCache.setMockData(it)
                    AHURepository.initializeDataSource(it)
                    AHUCache.clearMockCurrentTimeMillis()
                    if (it) {
                        refreshMockEndpoint(null)
                    }
                    Toast.makeText(
                        context,
                        if (it) "已开启 mock 数据" else "已关闭 mock 数据",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
            if (mockedData) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SmoothRoundedCornerShape(20.dp))
                        .background(subCardColor)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Mock 场景",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = mockScenarios.firstOrNull { it.id == activeScenarioId }?.subtitle
                            ?: "选择一个调试场景",
                        color = secondaryTextColor,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "已手动覆盖 $overrideCount 个数据端点",
                        color = secondaryTextColor,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                mockScenarios.forEach { scenario ->
                    DebugActionRow(
                        title = "${scenario.title} · ${scenario.badge}",
                        subtitle = scenario.subtitle,
                        selected = scenario.id == activeScenarioId,
                        onClick = {
                            val selected = MockScenarioController.selectScenario(scenario.id)
                            activeScenarioId = selected.id
                            scenarioDiagnostics = MockScenarioController.activeDiagnostics()
                            scenarioIssues = MockScenarioController.activeValidationIssues()
                            endpointText = MockScenarioController.endpointText(selectedEndpointKey)
                            endpointError = null
                            mockedData = true
                            AHUCache.setMockData(true)
                            AHURepository.initializeDataSource(true)
                            refreshMockEndpoint(null)
                            Toast.makeText(
                                context,
                                "已切换 Mock 场景：${selected.title}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    )
                }
                DebugActionRow(
                    title = "恢复默认场景",
                    subtitle = "切回标准在校生，并继续使用 mock 数据源",
                    onClick = {
                        val selected = MockScenarioController.resetScenario()
                        activeScenarioId = selected.id
                        scenarioDiagnostics = MockScenarioController.activeDiagnostics()
                        scenarioIssues = MockScenarioController.activeValidationIssues()
                        endpointText = MockScenarioController.endpointText(selectedEndpointKey)
                        endpointError = null
                        mockedData = true
                        AHUCache.setMockData(true)
                        AHURepository.initializeDataSource(true)
                        refreshMockEndpoint(null)
                        Toast.makeText(context, "已恢复默认 Mock 场景", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }

        if (mockedData) {
            DebugSection(
                title = "爬虫数据编辑",
                subtitle = "选择一个爬虫数据端点，手动编辑 JSON；未保存时默认使用当前场景模板数据",
                cardColor = cardColor
            ) {
                editableEndpoints.forEach { endpoint ->
                    DebugActionRow(
                        title = endpoint.title + if (MockScenarioController.endpointHasOverride(endpoint.key)) " · 已覆盖" else "",
                        subtitle = endpoint.subtitle,
                        selected = selectedEndpointKey == endpoint.key,
                        onClick = {
                            selectedEndpointKey = endpoint.key
                            endpointText = MockScenarioController.endpointText(endpoint.key)
                            endpointError = null
                        }
                    )
                }
                OutlinedTextField(
                    value = endpointText,
                    onValueChange = {
                        endpointText = it
                        endpointError = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(
                            editableEndpoints.firstOrNull { it.key == selectedEndpointKey }?.title
                                ?: "Mock 数据"
                        )
                    },
                    minLines = 8,
                    maxLines = 18,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = jsonEditorTextColor
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = jsonEditorTextColor,
                        unfocusedTextColor = jsonEditorTextColor,
                        disabledTextColor = jsonEditorTextColor.copy(alpha = 0.38f),
                        errorTextColor = MaterialTheme.colorScheme.onErrorContainer,
                        focusedLabelColor = MaterialTheme.colorScheme.primary,
                        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        disabledLabelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                        errorLabelColor = MaterialTheme.colorScheme.error,
                        focusedContainerColor = 98.n1 withNight 12.n1,
                        unfocusedContainerColor = 98.n1 withNight 12.n1,
                        disabledContainerColor = 96.n1 withNight 16.n1,
                        errorContainerColor = MaterialTheme.colorScheme.errorContainer,
                        cursorColor = MaterialTheme.colorScheme.primary,
                        errorCursorColor = MaterialTheme.colorScheme.error,
                        focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                        unfocusedIndicatorColor = MaterialTheme.colorScheme.outline,
                        disabledIndicatorColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.38f),
                        errorIndicatorColor = MaterialTheme.colorScheme.error
                    )
                )
                endpointError?.let {
                    DebugInfoRow(text = it, warning = true)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DebugActionButton(
                        text = "保存覆盖",
                        modifier = Modifier.weight(1f),
                        primary = true,
                        containerColor = primaryButtonColor,
                        onClick = {
                            val error = MockScenarioController.saveEndpointText(
                                selectedEndpointKey,
                                endpointText
                            )
                            if (error == null) {
                                endpointError = null
                                overrideCount = MockScenarioController.overriddenEndpointCount()
                                scenarioDiagnostics = MockScenarioController.activeDiagnostics()
                                scenarioIssues = MockScenarioController.activeValidationIssues()
                                refreshMockEndpoint(selectedEndpointKey)
                                Toast.makeText(context, "已保存 Mock 数据覆盖", Toast.LENGTH_SHORT).show()
                            } else {
                                endpointError = error
                            }
                        }
                    )
                    DebugActionButton(
                        text = "重置此项",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            endpointText = MockScenarioController.resetEndpointText(selectedEndpointKey)
                            endpointError = null
                            overrideCount = MockScenarioController.overriddenEndpointCount()
                            refreshMockEndpoint(selectedEndpointKey)
                            Toast.makeText(context, "已恢复此项默认数据", Toast.LENGTH_SHORT).show()
                        }
                    )
                    DebugActionButton(
                        text = "清空全部覆盖",
                        modifier = Modifier.weight(1f),
                        onClick = {
                            MockScenarioController.resetAllEndpointText()
                            endpointText = MockScenarioController.endpointText(selectedEndpointKey)
                            endpointError = null
                            overrideCount = MockScenarioController.overriddenEndpointCount()
                            refreshMockEndpoint(null)
                            Toast.makeText(context, "已清空全部 Mock 覆盖", Toast.LENGTH_SHORT).show()
                        }
                    )
                }
            }

            DebugSection(
                title = "场景诊断",
                subtitle = "当前 Mock 场景的数据覆盖、边界和校验结果",
                cardColor = cardColor
            ) {
                scenarioDiagnostics.forEach {
                    DebugInfoRow(text = it)
                }
                if (scenarioIssues.isEmpty()) {
                    DebugInfoRow(text = "校验：未发现场景数据问题")
                } else {
                    scenarioIssues.forEach {
                        DebugInfoRow(text = "校验：$it", warning = true)
                    }
                }
            }
        }

        DebugSection(
            title = "生日祝福",
            subtitle = "忽略档案日期，强制验证祝福态与烟花背景",
            cardColor = cardColor
        ) {
            DebugToggleRow(
                title = "强制生日祝福",
                subtitle = if (birthdayForced) "已强制开启，冷启动/退出后仍按强制状态" else "按学籍档案里的公历生日判断",
                checked = birthdayForced,
                backdrop = backdrop,
                onCheckedChange = {
                    birthdayForced = it
                    BirthdayMode.setDebugForced(it)
                }
            )
        }

        DebugSection(
            title = "年度报告",
            subtitle = "主页顶栏的年报入口胶囊，正式由云控 annual_report 下发",
            cardColor = cardColor
        ) {
            DebugToggleRow(
                title = "强制年报入口",
                subtitle = if (annualForced) "已强制开启，重启后恢复按云控判断" else "云控未下发时入口隐藏",
                checked = annualForced,
                backdrop = backdrop,
                onCheckedChange = {
                    annualForced = it
                    AnnualReportEntry.debugForced = it
                }
            )
            OutlinedTextField(
                value = manifestUrlInput,
                onValueChange = { manifestUrlInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("在线包清单 URL（调试）") },
                singleLine = true
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DebugActionButton(
                    text = "保存",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        AnnualReportPackageManager.setDebugManifestUrl(context, manifestUrlInput)
                        manifestUrlInput = AnnualReportPackageManager.debugManifestUrl(context)
                        Toast.makeText(context, "已保存，重进年报生效", Toast.LENGTH_SHORT).show()
                    }
                )
                DebugActionButton(
                    text = "清除",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        AnnualReportPackageManager.setDebugManifestUrl(context, null)
                        manifestUrlInput = ""
                        Toast.makeText(context, "已清除", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }

        DebugSection(
            title = "调试标识",
            subtitle = "主页标题栏的红色 DEBUG 徽标",
            cardColor = cardColor
        ) {
            DebugToggleRow(
                title = "隐藏 DEBUG 徽标",
                subtitle = if (badgeHidden) "已隐藏，重启后恢复显示" else "截屏或录屏前可暂时隐藏",
                checked = badgeHidden,
                backdrop = backdrop,
                onCheckedChange = {
                    badgeHidden = it
                    DebugBadgeState.hidden = it
                }
            )
        }

        DebugSection(
            title = "时间模拟",
            subtitle = "按本地学期起始日期推算当前周",
            cardColor = cardColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SmoothRoundedCornerShape(20.dp))
                    .background(subCardColor)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (mockTimeEnabled) "Mock 当前时间已启用" else "Mock 当前时间未启用",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = effectiveTimeText,
                    color = 20.n1 withNight 90.n1,
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = if (mockTimeEnabled) "服务端周次校准已暂停，当前周完全按本地日期推算" else "未启用时仍会按需要走服务端校准",
                    color = secondaryTextColor,
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            OutlinedTextField(
                value = mockTimeInput,
                onValueChange = { mockTimeInput = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("yyyy-MM-dd HH:mm") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface
                ),
                colors = TextFieldDefaults.colors(
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    focusedLabelColor = MaterialTheme.colorScheme.primary,
                    unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    focusedContainerColor = subCardColor,
                    unfocusedContainerColor = subCardColor,
                    disabledContainerColor = subCardColor,
                    cursorColor = MaterialTheme.colorScheme.primary
                )
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DebugActionButton(
                    text = "-5天",
                    modifier = Modifier.weight(1f),
                    onClick = { shiftMockTime(-5) }
                )
                DebugActionButton(
                    text = "+3天",
                    modifier = Modifier.weight(1f),
                    onClick = { shiftMockTime(3) }
                )
                DebugActionButton(
                    text = "+7天",
                    modifier = Modifier.weight(1f),
                    onClick = { shiftMockTime(7) }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DebugActionButton(
                    text = "应用时间",
                    modifier = Modifier.weight(1f),
                    primary = true,
                    containerColor = primaryButtonColor,
                    onClick = {
                        val value = runCatching {
                            LocalDateTime.parse(mockTimeInput, formatter)
                                .atZone(ZoneId.systemDefault())
                                .toInstant()
                                .toEpochMilli()
                        }.getOrNull()

                        if (value == null) {
                            Toast.makeText(
                                context,
                                "时间格式错误，示例：2026-03-11 14:30",
                                Toast.LENGTH_SHORT
                            ).show()
                            return@DebugActionButton
                        }

                        AHUCache.saveMockCurrentTimeMillis(value)
                        scheduleViewModel.loadConfig()
                        applyEffectiveTime(value)
                        Toast.makeText(context, "已应用 mock 时间", Toast.LENGTH_SHORT).show()
                    }
                )
                DebugActionButton(
                    text = "填入现在",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        mockTimeInput = formatter.format(DebugClock.nowLocalDateTime())
                    }
                )
                DebugActionButton(
                    text = "恢复系统时间",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        AHUCache.clearMockCurrentTimeMillis()
                        scheduleViewModel.loadConfig()
                        applyEffectiveTime(null)
                        Toast.makeText(context, "已恢复系统时间", Toast.LENGTH_SHORT).show()
                    }
                )
            }
        }

        DebugSection(
            title = "维护",
            subtitle = "清理登录和缓存状态",
            cardColor = cardColor
        ) {
            DebugActionRow(
                title = "清除 Adwmh Cookie",
                subtitle = "只清理智慧安大相关 Cookie",
                onClick = {
                    CookieManager.cookieJar.clearCookiesForUrl("https://adwmh.ahu.edu.cn/")
                    Toast.makeText(context, "已清除 Adwmh Cookie", Toast.LENGTH_SHORT).show()
                }
            )
            DebugActionRow(
                title = "清除所有 Cookie 和 Token",
                subtitle = "保留其他本地缓存，重置登录态调试环境",
                onClick = {
                    CookieManager.cookieJar.clear()
                    TokenManager.clear()
                    CookieManager.cookieJar.logAllCookies()
                    Log.d("Debug", "Token available=${TokenManager.getToken() != null}; value suppressed")
                    Toast.makeText(context, "已清除所有 Cookie 和 Token", Toast.LENGTH_SHORT).show()
                }
            )
            DebugActionRow(
                title = "清除缓存",
                subtitle = "包含课表、周次、mock 时间和本地持久化数据",
                onClick = {
                    AHUCache.clearAll()
                    applyEffectiveTime(null)
                    mockTimeInput = ""
                    mockedData = false
                    refreshGrayStates()
                    onGrayStateChanged()
                    Toast.makeText(context, "已清除缓存", Toast.LENGTH_SHORT).show()
                }
            )
        }

        DebugSection(
            title = "插件",
            subtitle = "目录源与自动安装标记，仅调试包",
            cardColor = cardColor
        ) {
            var catalogBase by remember { mutableStateOf(DebugCatalogSource.base() ?: "") }
            var showCatalogSource by remember { mutableStateOf(false) }
            DebugActionRow(
                title = "目录源（调试）",
                subtitle = DebugCatalogSource.base()?.let { it.toHttpUrl().host } ?: "正式",
                onClick = {
                    catalogBase = DebugCatalogSource.base() ?: ""
                    showCatalogSource = true
                }
            )
            if (showCatalogSource) {
                AppDialog(
                    title = "目录源（调试）",
                    onDismiss = { showCatalogSource = false },
                    actions = listOf(
                        AppDialogAction(label = "恢复默认", style = AppDialogActionStyle.Neutral, onClick = {
                            DebugCatalogSource.set(null)
                            ComponentCatalog.invalidate()
                            catalogBase = ""
                            showCatalogSource = false
                        }),
                        AppDialogAction(label = "保存", enabled = catalogBase.isBlank() || catalogBase.toHttpUrlOrNull() != null, onClick = {
                            DebugCatalogSource.set(catalogBase)
                            ComponentCatalog.invalidate()
                            showCatalogSource = false
                        })
                    )
                ) {
                    OutlinedTextField(
                        value = catalogBase,
                        onValueChange = { catalogBase = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text("例如 http://127.0.0.1:8787") }
                    )
                }
            }
            DebugActionRow(
                title = "清除已卸载标记（调试）",
                subtitle = "清掉后目录里的自动组件会再次自动安装，并立即重新同步",
                onClick = {
                    scope.launch {
                        val cleared = PluginRegistry.clearUninstalledMarkers(context)
                        val synced = PluginRegistry.syncCatalog(context, force = true)
                        Toast.makeText(context, when {
                            !synced -> "部分插件未能同步"
                            cleared > 0 -> "已清除 $cleared 个已卸载标记，已重新同步"
                            else -> "没有已卸载标记，已重新同步"
                        }, Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        DebugSection(
            title = "课表续登",
            subtitle = "伪装登录失效，走与线上一模一样的静默续登链路（401 → 清 Cookie → 续期 → 重试）。" +
                "探针只读 Cookie 名和结局，不显示 Cookie 值和密码。",
            cardColor = cardColor
        ) {
            var renewRunning by remember { mutableStateOf(false) }
            var renewLines by remember { mutableStateOf(emptyList<String>()) }
            var renewTick by remember { mutableIntStateOf(0) }
            var renewCoordinator by remember { mutableStateOf("协调器：读取中") }
            var renewHistory by remember { mutableStateOf(emptyList<String>()) }
            LaunchedEffect(renewTick) {
                renewCoordinator = AcademicRenewalDebugProbe.coordinatorSummary()
                renewHistory = AcademicRenewalDebugProbe.recentRenewals().takeLast(3)
            }
            // Runs accumulate while the page stays open, so several taps can be copied at once.
            val runRenewal: (AcademicRenewalDebugProbe.Scenario) -> Unit = { scenario ->
                if (!renewRunning) {
                    renewRunning = true
                    scope.launch {
                        val run = AcademicRenewalDebugProbe.run(scenario)
                        val stamp = SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Date())
                        renewLines = renewLines + "［$stamp ${scenario.label}］" + run
                        renewRunning = false
                        renewTick++
                    }
                }
            }

            DebugInfoRow(text = AcademicRenewalDebugProbe.accountSummary)
            DebugInfoRow(text = AcademicRenewalDebugProbe.cookieSummary)
            DebugInfoRow(text = renewCoordinator)
            renewHistory.forEach { DebugInfoRow(text = "近 10 分钟：$it") }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DebugActionButton(
                    text = if (renewRunning) "执行中…" else "① 教务会话失效",
                    modifier = Modifier.weight(1f),
                    primary = true,
                    containerColor = primaryButtonColor,
                    onClick = { runRenewal(AcademicRenewalDebugProbe.Scenario.PORTAL_EXPIRED) }
                )
                DebugActionButton(
                    text = "② 全部失效",
                    modifier = Modifier.weight(1f),
                    onClick = { runRenewal(AcademicRenewalDebugProbe.Scenario.ALL_EXPIRED) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DebugActionButton(
                    text = "③ 脏 Cookie",
                    modifier = Modifier.weight(1f),
                    onClick = { runRenewal(AcademicRenewalDebugProbe.Scenario.DIRTY_COOKIES) }
                )
                DebugActionButton(
                    text = "④ 直接静默续期",
                    modifier = Modifier.weight(1f),
                    onClick = { runRenewal(AcademicRenewalDebugProbe.Scenario.DIRECT) }
                )
            }
            DebugActionButton(
                text = "⑤ 错误密码探针",
                modifier = Modifier.fillMaxWidth(),
                onClick = { runRenewal(AcademicRenewalDebugProbe.Scenario.WRONG_PASSWORD) }
            )
            DebugInfoRow(
                text = "⑤ 每点一次都会向统一认证提交一次错误密码，连续多点可能触发校方锁定，点一次看结果即可。",
                warning = true
            )
            renewLines.forEach { DebugInfoRow(text = it) }
            DebugActionButton(
                text = "复制结果",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    clipboard.setText(
                        AnnotatedString(
                            AcademicRenewalDebugProbe.report(
                                state = listOf(
                                    AcademicRenewalDebugProbe.accountSummary,
                                    AcademicRenewalDebugProbe.cookieSummary,
                                    renewCoordinator
                                ),
                                history = renewHistory,
                                lastRun = renewLines
                            )
                        )
                    )
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                }
            )
        }

        DebugSection(
            title = "必吃榜上传自检",
            subtitle = "走与真实上传完全相同的链路（拉近 30 天账单 → 正餐过滤 → 分批上传 → 挑补标注候选）。" +
                "上传是静默的，失败只写 logcat，所以需要这个按钮给答案。",
            cardColor = cardColor
        ) {
            var running by remember { mutableStateOf(false) }
            var lines by remember { mutableStateOf(emptyList<String>()) }

            DebugActionButton(
                text = if (running) "上传中…" else "跑一次上传",
                modifier = Modifier.fillMaxWidth(),
                primary = true,
                containerColor = primaryButtonColor,
                onClick = {
                    if (!running) {
                        running = true
                        lines = emptyList()
                        scope.launch {
                            val sync = withContext(Dispatchers.IO) {
                                // 自检忽略「已处理的顿」，好让同一个候选能反复跑
                                CanteenGateway.uploadRecentBills(handledMeals = emptySet())
                            }
                            lines = if (sync.ok) {
                                listOf(
                                    "① 拉账单：成功，${sync.fetched} 笔原始流水",
                                    "② 正餐过滤后上传：${sync.uploaded} 笔，HTTP " +
                                        if (sync.uploadOk) "成功" else "失败（看 logcat 状态码）",
                                    "③ 补标注候选：" + (
                                        // 复用卡片同一套文案，所见即卡片所示
                                        sync.ask?.let { "${it.terminalLine()} — ${it.recallLine()}" }
                                            ?: "无（窗口都已收录，或 24h 内没有未收录正餐）"
                                        ),
                                    "结论：链路通。服务端是否真落库，去后台「上传链路监控」看你这条出口 IP 的包",
                                )
                            } else {
                                listOf(
                                    "① 拉账单：失败（原地重试 3 次仍失败）",
                                    "结论：链路断了。先确认学习通已登录、网络可用；细节看 logcat 的 CanteenGateway",
                                )
                            }
                            running = false
                        }
                    }
                }
            )

            DebugActionButton(
                text = "发一条测试上报（进后台待审，可拒绝）",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (!running) {
                        running = true
                        lines = emptyList()
                        scope.launch {
                            val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())
                            val probe = CanteenLabelCandidate(
                                terminal = "__DEV_SELFTEST__",
                                ts = ts,
                                dayLabel = "今天",
                                dayPart = "自检",
                                amountCents = 0,
                                canteen = "自检",
                                floor = null,
                                merchant = "开发者自检上报（可在后台拒绝）",
                                sampleCount = 1
                            )
                            // 每次点都换一个匿名 token：自检的意义就是"看得出这一次点到了"。
                            // 固定 token 会被去重台账吞掉——后台一个字节都不会变，看着像没生效。
                            val ok = withContext(Dispatchers.IO) {
                                CanteenGateway.reportWindow(
                                    probe,
                                    "自检窗口",
                                    java.util.UUID.randomUUID().toString()
                                )
                            }
                            lines = listOf(
                                if (ok) {
                                    "测试上报成功（204）：后台「上报」页签默认就显示全部，应能看到 __DEV_SELFTEST__" +
                                        "（每点一次「上报人数」+1，看完拒绝或删掉即可）"
                                } else {
                                    "测试上报失败：多半是写入 key 没配或网络不通（看 logcat 状态码）"
                                }
                            )
                            running = false
                        }
                    }
                }
            )

            lines.forEach { DebugInfoRow(text = it) }
        }

        DebugSection(
            title = "通知测试",
            subtitle = "独立预约测试通知，不影响正式的下一次课前提醒；岛卡测试需先在设置页开启实验开关",
            cardColor = cardColor
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DebugActionButton(
                    text = "10 秒后模拟提醒",
                    modifier = Modifier.weight(1f),
                    primary = true,
                    containerColor = primaryButtonColor,
                    onClick = {
                        CourseReminderScheduler.scheduleDebugReminder(context, 1)
                        Toast.makeText(context, "已预约 10 秒后测试通知", Toast.LENGTH_SHORT).show()
                    }
                )
                DebugActionButton(
                    text = "50 秒后模拟提醒",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        CourseReminderScheduler.scheduleDebugReminder(context, 5)
                        Toast.makeText(context, "已预约 50 秒后测试通知", Toast.LENGTH_SHORT).show()
                    }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DebugActionButton(
                    text = "模拟3分钟岛卡",
                    modifier = Modifier.weight(1f),
                    containerColor = primaryButtonColor,
                    onClick = {
                        val nextCourseName =
                            CourseReminderScheduler.scheduleDebugNextCourseInThreeMinutes(context)
                        if (nextCourseName == null) {
                            Toast.makeText(
                                context,
                                "未找到下一节课，请先刷新课表并确认当前周有课",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                "已预约：3分钟后上《$nextCourseName》",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
                DebugActionButton(
                    text = "50 秒后模拟岛卡",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        CourseReminderScheduler.scheduleDebugLiveUpdateReminder(context, 5)
                        Toast.makeText(
                            context,
                            "已预约岛卡测试，50 秒后触发并显示 3 分钟倒计时",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                )
            }
        }
    }
}

@Composable
private fun DebugGrayFeatureCard(
    state: GrayFeatureState,
    subCardColor: Color,
    primaryButtonColor: Color,
    secondaryTextColor: Color,
    onOverrideSelected: (GrayOverride) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SmoothRoundedCornerShape(20.dp))
            .background(subCardColor)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = state.feature.title,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = state.feature.description,
            color = secondaryTextColor,
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = "当前：${if (state.enabled) "开启" else "关闭"} · ${state.reason} · ${state.sourceLabel()} · 比例 ${state.rolloutPercentage}% · 分桶 ${state.bucket}",
            color = secondaryTextColor,
            style = MaterialTheme.typography.bodyMedium
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GrayOverrideButton(
                text = "跟随",
                selected = state.override == GrayOverride.FollowRollout,
                primaryButtonColor = primaryButtonColor,
                onClick = { onOverrideSelected(GrayOverride.FollowRollout) },
                modifier = Modifier.weight(1f)
            )
            GrayOverrideButton(
                text = "强开",
                selected = state.override == GrayOverride.ForceEnabled,
                primaryButtonColor = primaryButtonColor,
                onClick = { onOverrideSelected(GrayOverride.ForceEnabled) },
                modifier = Modifier.weight(1f)
            )
            GrayOverrideButton(
                text = "强关",
                selected = state.override == GrayOverride.ForceDisabled,
                primaryButtonColor = primaryButtonColor,
                onClick = { onOverrideSelected(GrayOverride.ForceDisabled) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

private fun GrayFeatureState.sourceLabel(): String =
    when (source) {
        GrayFeatureState.REMOTE_SOURCE -> "服务端"
        GrayFeatureState.DEBUG_SOURCE -> "Debug"
        else -> "本地兜底"
    }

@Composable
private fun GrayOverrideButton(
    text: String,
    selected: Boolean,
    primaryButtonColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    DebugActionButton(
        text = text,
        modifier = modifier,
        primary = selected,
        containerColor = if (selected) primaryButtonColor else (92.n1 withNight 24.n1),
        onClick = onClick
    )
}

@Composable
private fun DebugSection(
    title: String,
    subtitle: String,
    cardColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = SmoothRoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .appLiquidGlassSurface(
                shape = shape,
                fallbackColor = cardColor
            )
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall
            )
            Text(
                text = subtitle,
                color = 50.n1 withNight 78.n1,
                style = MaterialTheme.typography.bodyMedium
            )
            content()
        }
    )
}

@Composable
private fun DebugToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    backdrop: com.kyant.backdrop.Backdrop,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SmoothRoundedCornerShape(20.dp))
            .background(96.n1 withNight 16.n1)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = subtitle,
                color = 50.n1 withNight 78.n1,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        LiquidToggle(
            selected = { checked },
            onSelect = onCheckedChange,
            backdrop = backdrop,
            toggleOnTap = false
        )
    }
}

@Composable
private fun DebugActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    containerColor: Color = if (primary) 90.a1 withNight 85.a1 else 96.n1 withNight 16.n1
) {
    Row(
        modifier = modifier
            .clip(SmoothRoundedCornerShape(18.dp))
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = if (primary) 0.n1 else Color.Unspecified,
            fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.titleSmall
        )
    }
}

@Composable
private fun DebugActionRow(
    title: String,
    subtitle: String,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SmoothRoundedCornerShape(20.dp))
            .background(if (selected) 88.a1 withNight 35.a1 else 96.n1 withNight 16.n1)
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = subtitle,
            color = 50.n1 withNight 78.n1,
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun DebugInfoRow(
    text: String,
    warning: Boolean = false
) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .clip(SmoothRoundedCornerShape(16.dp))
            .background(if (warning) 90.a1 withNight 35.a1 else 96.n1 withNight 16.n1)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        color = if (warning) 0.n1 else Color.Unspecified,
        style = MaterialTheme.typography.bodyMedium
    )
}
