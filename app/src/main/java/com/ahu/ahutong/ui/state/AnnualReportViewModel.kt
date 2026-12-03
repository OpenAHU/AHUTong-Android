package com.ahu.ahutong.ui.state

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.annualreport.AnnualPrivacyOptions
import com.ahu.ahutong.data.annualreport.AnnualReport
import com.ahu.ahutong.data.annualreport.AnnualReportAnalyzer
import com.ahu.ahutong.data.annualreport.AnnualReportCapsuleStore
import com.ahu.ahutong.data.annualreport.AnnualReportDataSource
import com.ahu.ahutong.data.annualreport.AnnualReportPoemGenerator
import com.ahu.ahutong.data.annualreport.AnnualReportPosterSection
import com.ahu.ahutong.data.annualreport.AnnualReportProgress
import com.ahu.ahutong.data.annualreport.AnnualReportSampleFactory
import com.ahu.ahutong.data.debug.DebugClock
import com.ahu.ahutong.ui.screen.annualreport.AnnualReportPosterExporter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AnnualReportPageKind {
    COVER,
    QUIZ,
    APP_USAGE,
    ACADEMIC,
    GRADE,
    CANTEEN,
    TIMELINE,
    DORM_LIFE,
    EFFORT,
    SPECIAL_MOMENT,
    PERSONA
}

@HiltViewModel
class AnnualReportViewModel internal constructor(
    private val dataSource: AnnualReportDataSource,
    private val capsuleStore: AnnualReportCapsuleStore,
    private val computeDispatcher: CoroutineDispatcher
) : ViewModel() {

    @Inject
    constructor(
        dataSource: AnnualReportDataSource,
        capsuleStore: AnnualReportCapsuleStore
    ) : this(dataSource, capsuleStore, Dispatchers.Default)

    sealed interface UiState {
        data class Loading(
            val progress: AnnualReportProgress = AnnualReportProgress(0, 7, "正在准备你的安大通年度报告…")
        ) : UiState

        data class Error(val message: String) : UiState

        data class Ready(
            val report: AnnualReport,
            val pages: List<AnnualReportPageKind>,
            val availablePosterSections: List<AnnualReportPosterSection>,
            val excludedPosterSections: Set<AnnualReportPosterSection> = emptySet(),
            val selectedQuizOption: Int? = null,
            val privacy: AnnualPrivacyOptions = AnnualPrivacyOptions(),
            val savedCapsule: String? = null,
            val lastYearCapsule: String? = null,
            val aiPoem: String? = null,
            val generatingPoem: Boolean = false,
            val exportingPoster: Boolean = false,
            val noticeMessage: String? = null
        ) : UiState
    }

    private val _state = MutableStateFlow<UiState>(UiState.Loading())
    val state: StateFlow<UiState> = _state.asStateFlow()

    val reportYear: Int get() = DebugClock.nowLocalDate().year

    init {
        load(forceRefresh = false)
    }

    fun load(forceRefresh: Boolean = false) {
        val year = reportYear
        _state.value = UiState.Loading(
            AnnualReportProgress(0, 7, if (forceRefresh) "正在重新汇总全年数据…" else "正在准备你的 $year 安大通年度报告…")
        )
        viewModelScope.launch {
            val collected = dataSource.collect(
                year = year,
                forceRefresh = forceRefresh,
                onProgress = { step ->
                    _state.value = UiState.Loading(step)
                }
            )
            when (collected) {
                is AhuResult.Failure -> {
                    _state.value = UiState.Error(collected.error.toDisplayMessage())
                }
                is AhuResult.Success -> {
                    val report = withContext(computeDispatcher) {
                        AnnualReportAnalyzer.analyze(collected.value)
                    }
                    val savedCapsule = runCatching { capsuleStore.loadCapsule(year) }.getOrNull()
                    val lastYearCapsule = runCatching { capsuleStore.loadLastYearCapsule(year) }.getOrNull()
                    _state.value = UiState.Ready(
                        report = report,
                        pages = resolvePages(report),
                        availablePosterSections = resolvePosterSections(report),
                        savedCapsule = savedCapsule,
                        lastYearCapsule = lastYearCapsule
                    )
                }
            }
        }
    }

    fun loadSamplePreview() {
        val today = DebugClock.nowLocalDate()
        val year = today.year
        viewModelScope.launch {
            val sample = withContext(computeDispatcher) {
                AnnualReportAnalyzer.analyze(AnnualReportSampleFactory.create(year, today))
            }
            val savedCapsule = runCatching { capsuleStore.loadCapsule(year) }.getOrNull()
            val lastYearCapsule = runCatching { capsuleStore.loadLastYearCapsule(year) }.getOrNull()
            _state.value = UiState.Ready(
                report = sample,
                pages = resolvePages(sample),
                availablePosterSections = resolvePosterSections(sample),
                savedCapsule = savedCapsule,
                lastYearCapsule = lastYearCapsule,
                noticeMessage = "已切换为样例数据预览"
            )
        }
    }

    fun selectQuizOption(index: Int) {
        _state.update { current ->
            if (current is UiState.Ready && current.selectedQuizOption == null) {
                current.copy(selectedQuizOption = index)
            } else current
        }
    }

    fun toggleHideIdentity() {
        _state.update { current ->
            if (current is UiState.Ready) {
                current.copy(privacy = current.privacy.copy(hideIdentity = !current.privacy.hideIdentity))
            } else current
        }
    }

    fun toggleHideMoney() {
        _state.update { current ->
            if (current is UiState.Ready) {
                current.copy(privacy = current.privacy.copy(hideMoney = !current.privacy.hideMoney))
            } else current
        }
    }

    fun toggleHideGrade() {
        _state.update { current ->
            if (current is UiState.Ready) {
                current.copy(privacy = current.privacy.copy(hideGrade = !current.privacy.hideGrade))
            } else current
        }
    }

    fun togglePosterSection(section: AnnualReportPosterSection) {
        _state.update { current ->
            if (current !is UiState.Ready) return@update current
            val nextExcluded = if (section in current.excludedPosterSections) {
                current.excludedPosterSections - section
            } else {
                val remaining = current.availablePosterSections.count { it !in current.excludedPosterSections && it != section }
                if (remaining == 0) {
                    return@update current.copy(noticeMessage = "至少保留一个模块才能生成海报")
                }
                current.excludedPosterSections + section
            }
            current.copy(excludedPosterSections = nextExcluded)
        }
    }

    fun saveCapsule(message: String) {
        val current = _state.value as? UiState.Ready ?: return
        val year = current.report.year
        viewModelScope.launch {
            runCatching { capsuleStore.saveCapsule(year, message) }
                .onSuccess {
                    val trimmed = message.trim().takeIf { it.isNotEmpty() }
                    _state.update { state ->
                        if (state is UiState.Ready) {
                            state.copy(
                                savedCapsule = trimmed,
                                noticeMessage = if (trimmed != null) "已封存至本机时空胶囊，明年拆封" else "已清空今年胶囊留言"
                            )
                        } else state
                    }
                }
                .onFailure {
                    _state.update { state ->
                        if (state is UiState.Ready) state.copy(noticeMessage = "保存失败，请稍后重试") else state
                    }
                }
        }
    }

    fun generateAiPoem() {
        val current = _state.value as? UiState.Ready ?: return
        if (current.generatingPoem) return
        _state.value = current.copy(generatingPoem = true, noticeMessage = null)
        viewModelScope.launch {
            val res = AnnualReportPoemGenerator.generate(current.report)
            _state.update { state ->
                if (state is UiState.Ready) {
                    when (res) {
                        is AnnualReportPoemGenerator.Result.Success -> state.copy(
                            aiPoem = res.text,
                            generatingPoem = false
                        )
                        AnnualReportPoemGenerator.Result.NotConfigured -> state.copy(
                            generatingPoem = false,
                            noticeMessage = "请先在「设置 - AI 助手」配置模型后再生成寄语"
                        )
                        is AnnualReportPoemGenerator.Result.Failed -> state.copy(
                            generatingPoem = false,
                            noticeMessage = res.message
                        )
                    }
                } else state
            }
        }
    }

    fun exportPoster(context: Context, accentColorInt: Int) {
        val current = _state.value as? UiState.Ready ?: return
        if (current.exportingPoster) return
        val included = current.availablePosterSections
            .filterNot { it in current.excludedPosterSections }
            .toSet()
        _state.value = current.copy(exportingPoster = true, noticeMessage = null)
        viewModelScope.launch {
            val result = AnnualReportPosterExporter.saveToGallery(
                context = context,
                report = current.report,
                privacy = current.privacy,
                accentColorInt = accentColorInt,
                includedSections = included,
                aiPoem = current.aiPoem
            )
            _state.update { state ->
                if (state is UiState.Ready) {
                    state.copy(
                        exportingPoster = false,
                        noticeMessage = result.fold(
                            onSuccess = { "已保存完整长图海报到相册 Pictures/AHUTong" },
                            onFailure = { "保存海报失败，请稍后重试" }
                        )
                    )
                } else state
            }
        }
    }

    fun consumeNotice() {
        _state.update { current ->
            if (current is UiState.Ready && current.noticeMessage != null) {
                current.copy(noticeMessage = null)
            } else current
        }
    }

    private fun resolvePages(report: AnnualReport): List<AnnualReportPageKind> = buildList {
        add(AnnualReportPageKind.COVER)
        if (report.quizPrompt != null) add(AnnualReportPageKind.QUIZ)
        if (report.appUsageCard != null) add(AnnualReportPageKind.APP_USAGE)
        if (report.academicCard != null || report.attendanceCard != null) add(AnnualReportPageKind.ACADEMIC)
        if (report.gradeCard != null) add(AnnualReportPageKind.GRADE)
        if (report.canteenCard != null) add(AnnualReportPageKind.CANTEEN)
        if (report.timelineCard != null) add(AnnualReportPageKind.TIMELINE)
        if (report.dormLifeCard != null) add(AnnualReportPageKind.DORM_LIFE)
        if (report.effortCard != null) add(AnnualReportPageKind.EFFORT)
        if (report.specialMomentCard != null) add(AnnualReportPageKind.SPECIAL_MOMENT)
        add(AnnualReportPageKind.PERSONA)
    }

    private fun resolvePosterSections(report: AnnualReport): List<AnnualReportPosterSection> = buildList {
        add(AnnualReportPosterSection.COVER)
        if (report.appUsageCard != null) add(AnnualReportPosterSection.APP_USAGE)
        if (report.academicCard != null || report.attendanceCard != null) add(AnnualReportPosterSection.ACADEMIC)
        if (report.gradeCard != null) add(AnnualReportPosterSection.GRADE)
        if (report.canteenCard != null) add(AnnualReportPosterSection.CANTEEN)
        if (report.timelineCard != null) add(AnnualReportPosterSection.TIMELINE)
        if (report.dormLifeCard != null) add(AnnualReportPosterSection.DORM_LIFE)
        if (report.effortCard != null) add(AnnualReportPosterSection.EFFORT)
        if (report.specialMomentCard != null) add(AnnualReportPosterSection.SPECIAL_MOMENT)
        add(AnnualReportPosterSection.PERSONA)
    }

    private fun AhuError.toDisplayMessage(): String = when (this) {
        is AhuError.Network -> "网络连接异常，请检查网络后重试"
        is AhuError.Timeout -> "数据加载超时，请稍后重试"
        is AhuError.Unauthorized -> "校园登录态已失效，请重新登录"
        is AhuError.ProtocolChanged -> "校内接口格式变动，暂无法汇总"
        is AhuError.Server -> message.ifBlank { "服务暂不可用（$code）" }
        is AhuError.Unknown -> message.ifBlank { "年度报告生成失败" }
    }
}
