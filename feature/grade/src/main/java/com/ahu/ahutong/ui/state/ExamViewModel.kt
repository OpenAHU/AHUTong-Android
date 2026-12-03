package com.ahu.ahutong.ui.state

import com.ahu.ahutong.core.designsystem.RefreshState
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ahu.ahutong.data.grade.ExamCourseCodeSource
import com.ahu.ahutong.data.grade.ExamPredictionMatcher
import com.ahu.ahutong.data.grade.ExamPredictionRefreshPolicy
import com.ahu.ahutong.data.grade.ExamPredictionSnapshot
import com.ahu.ahutong.data.grade.ExamPredictionSource
import com.ahu.ahutong.data.grade.ExamSource
import com.ahu.ahutong.data.grade.PredictedExam
import com.ahu.ahutong.data.model.GradeStudentProfile
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.model.ExamTimeRange
import com.ahu.ahutong.data.schedule.ScheduleCalendarSync
import com.ahu.ahutong.data.schedule.ScheduleReadModel
import com.ahu.ahutong.ext.launchSafe
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.common.map
import com.ahu.ahutong.core.common.toUserMessage
import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.data.session.SessionIdentity
import com.ahu.ahutong.personalization.action.AppActionId
import com.ahu.ahutong.personalization.context.ExamDistanceBucket
import com.ahu.ahutong.personalization.recorder.BehaviorRecorder
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDateTime
import javax.inject.Inject
import javax.inject.Qualifier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GradeDispatcher

internal object ExamRefreshPolicy {
    const val AUTO_REFRESH_INTERVAL_MS = 5 * 60 * 1_000L

    fun shouldRefresh(cachedAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        return cachedAtMillis <= 0L ||
            nowMillis < cachedAtMillis ||
            nowMillis - cachedAtMillis >= AUTO_REFRESH_INTERVAL_MS
    }
}

internal fun List<Exam>.hasSameExamContents(other: List<Exam>): Boolean {
    if (size != other.size) return false
    return indices.all { index ->
        val left = this[index]
        val right = other[index]
        left.course == right.course &&
            left.location == right.location &&
            left.time == right.time &&
            left.seatNum == right.seatNum &&
            left.finished == right.finished &&
            left.studentProfile == right.studentProfile
    }
}

/** 未结束且尚未结束时间的个人考试；旧学期的考试全部算“无未结束排考”。 */
internal fun Exam.isUpcoming(now: LocalDateTime = LocalDateTime.now()): Boolean {
    if (finished == true) return false
    val range = ExamTimeRange.parse(time) ?: return true
    return !range.end.isBefore(now)
}

@HiltViewModel
class ExamViewModel @Inject constructor(
    private val exams: ExamSource,
    private val session: SessionIdentity,
    private val behavior: BehaviorRecorder,
    @GradeDispatcher private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val calendarSync: ScheduleCalendarSync? = null,
    private val predictions: ExamPredictionSource? = null,
    private val schedule: ScheduleReadModel? = null,
    private val courseCodes: ExamCourseCodeSource? = null
) : ViewModel() {
    val studentProfiles = MutableStateFlow<List<GradeStudentProfile>>(emptyList())
    val data = MutableLiveData<AhuResult<List<Exam>>>()

    /** mock 场景被刷新过几次（0 = 从未）：界面据此重新拉一次。 */
    val mockRefreshRevisions = exams.mockRefreshRevisions()

    /** 调试用的假数据开关：为真时不必登录也能看到考试。 */
    val usesMockData: Boolean get() = exams.usesMockData()

    /** 用户手动刷新考试：界面只发出意图，上报由这里负责（见 BehaviorRecorder）。 */
    fun onManualRefresh() = behavior.recordOrganicAction(AppActionId.MANUAL_REFRESH_EXAM)

    /** 界面看到下一场考试在这个距离内。 */
    fun onExamDistance(bucket: ExamDistanceBucket) = behavior.recordExamDistance(bucket)
    val isLoading = MutableStateFlow<Boolean?>(null)
    val errorMessage = MutableStateFlow<String?>(null)

    /** 个人排考为空时的预测考试；见 [ExamPredictionUiState]。 */
    val prediction = MutableStateFlow(ExamPredictionUiState())
    private var predictionJob: Job? = null

    private val _refreshState = MutableStateFlow(RefreshState.IDLE)
    val refreshState = _refreshState.asStateFlow()

    // 防止重复刷新
    private var refreshJob: Job? = null
    private var snapshotOwner: Triple<String?, Boolean, Boolean>? = null

    private fun currentOwner() = Triple(session.currentUser()?.xh, session.isLoggedIn(), exams.usesMockData())

    fun belongsToCurrentSession(): Boolean = snapshotOwner == currentOwner()

    fun loadExam(isRefresh: Boolean = false) {
        // 上一次加载被取消/异常退出时标志会卡住；不修掉的话后续非刷新入口会被永久早退。
        if (refreshJob?.isActive != true) {
            if (isLoading.value == true) isLoading.value = false
            if (_refreshState.value == RefreshState.LOADING) _refreshState.value = RefreshState.IDLE
        }
        // 正在刷新中则忽略新请求。必须先于取消判断：否则会取消在途刷新后直接返回，
        // 留下 LOADING 状态且再无任务负责复位。
        if (_refreshState.value == RefreshState.LOADING) return
        if (refreshJob?.isActive == true) {
            if (!isRefresh) return
            refreshJob?.cancel()
        }
        // 首次自动后台加载也跳过重复
        if (!isRefresh && isLoading.value == true) return

        refreshJob = viewModelScope.launchSafe {
            val user = withContext(ioDispatcher) { session.currentUser() }
            val owner = Triple(user?.xh, session.isLoggedIn(), exams.usesMockData())
            fun ownerIsCurrent() = owner == currentOwner()
            if (!ownerIsCurrent()) return@launchSafe
            if (snapshotOwner != owner) {
                snapshotOwner = owner
                data.value = null
                studentProfiles.value = emptyList()
                prediction.value = ExamPredictionUiState()
            }
            if (user == null && !exams.usesMockData()) {
                data.value = AhuResult.Failure(AhuError.Unauthorized("账户未登录"))
                errorMessage.value = "账户未登录"
                return@launchSafe
            }

            // 1. 优先展示缓存数据，首屏秒出
            val (cached, cachedAt) = withContext(ioDispatcher) {
                exams.cachedExams() to exams.cachedAt()
            }
            if (!ownerIsCurrent()) return@launchSafe
            val cachedProfiles = withContext(ioDispatcher) { exams.cachedProfiles() }
            if (!ownerIsCurrent()) return@launchSafe
            studentProfiles.value = cachedProfiles
            val hasCachedSnapshot = cachedAt > 0L
            if ((!isRefresh || data.value == null) && (cached.isNotEmpty() || hasCachedSnapshot)) {
                data.value = AhuResult.Success(cached)
            }
            if (cached.any { it.isUpcoming() }) clearPrediction()
            if (cached.none { it.isUpcoming() } && user != null && owner.second && !owner.third) {
                loadPrediction()
            }

            if (!isRefresh && !ExamRefreshPolicy.shouldRefresh(cachedAt)) {
                isLoading.value = false
                errorMessage.value = null
                if (user != null && owner.second && !owner.third) calendarSync?.syncExams(cached, ::ownerIsCurrent)
                if (cached.none { it.isUpcoming() } && user != null && owner.second && !owner.third) {
                    loadPrediction()
                }
                return@launchSafe
            }

            // Refresh feedback starts immediately; never delay the actual request for animation.
            if (isRefresh) {
                _refreshState.value = RefreshState.LOADING
            }

            // 仅无缓存时显示全屏加载动画
            if (!hasCachedSnapshot && cached.isEmpty()) {
                isLoading.value = true
            }
            errorMessage.value = null

            val result = exams.fetchExams(
                isRefresh = true,
                studentId = user?.xh ?: "mock-student",
                studentName = user?.name ?: "Mock 用户"
            )
            if (!ownerIsCurrent()) {
                isLoading.value = false
                _refreshState.value = RefreshState.IDLE
                return@launchSafe
            }

            if (result.isSuccess) {
                val newExams = result.valueOrNull().orEmpty()
                val updatedProfiles = withContext(ioDispatcher) { exams.cachedProfiles() }
                if (!ownerIsCurrent()) {
                    isLoading.value = false
                    _refreshState.value = RefreshState.IDLE
                    return@launchSafe
                }
                studentProfiles.value = updatedProfiles

                // 与缓存比对，有差异才更新 UI
                if (!hasCachedSnapshot || !cached.hasSameExamContents(newExams)) {
                    data.value = AhuResult.Success(newExams)
                }

                // Keep acknowledgement visible without holding up data delivery or navigation.
                if (isRefresh) {
                    _refreshState.value = RefreshState.UPDATED
                    viewModelScope.launch {
                        delay(700)
                        if (_refreshState.value == RefreshState.UPDATED) {
                            _refreshState.value = RefreshState.IDLE
                        }
                    }
                }
                if (user != null && owner.second && !owner.third) calendarSync?.syncExams(newExams, ::ownerIsCurrent)
                if (newExams.none { it.isUpcoming() } && user != null && owner.second && !owner.third) {
                    loadPrediction()
                } else if (newExams.any { it.isUpcoming() }) {
                    clearPrediction()
                }
            } else {
                // 网络失败：手动刷新时立即恢复 IDLE
                if (isRefresh) {
                    _refreshState.value = RefreshState.IDLE
                }
                if (cached.isEmpty()) data.value = result
                errorMessage.value = result.errorOrNull()?.toUserMessage() ?: "获取考试信息失败"
                if (cached.none { it.isUpcoming() } && user != null && owner.second && !owner.third) {
                    loadPrediction()
                }
            }

            isLoading.value = false
        }
    }

    /** 个人排考为空：用服务端聚合的考场占用与本人课表课程号推断考试日。 */
    /**
     * 进入页面的独立入口：缓存里没有“确认排考”时，有预测值就上屏。
     * 与考试接口的加载状态、成功与否解耦。
     */
    fun loadPrediction() {
        val predictionSource = predictions ?: return
        val scheduleModel = schedule ?: return
        val codeSource = courseCodes ?: return
        if (predictionJob?.isActive == true) return
        val owner = currentOwner()
        predictionJob = viewModelScope.launchSafe {
            fun ownerIsCurrent() = owner == currentOwner()
            if (owner.first == null || !owner.second || owner.third) {
                resetPrediction()
                return@launchSafe
            }
            val cachedExams = withContext(ioDispatcher) { exams.cachedExams() }
            if (cachedExams.any { it.isUpcoming() }) {
                resetPrediction()
                return@launchSafe
            }
            // 冷启动时学期键可能还没就绪；短暂等待，避免本次机会被直接浪费。
            var semester = withContext(ioDispatcher) { scheduleModel.cachedSemesterKey()?.raw }
            var waits = 0
            while (semester.isNullOrBlank() && waits < 3) {
                delay(1_500)
                waits += 1
                semester = withContext(ioDispatcher) { scheduleModel.cachedSemesterKey()?.raw }
            }
            val semesterRaw = semester ?: return@launchSafe
            if (semesterRaw.isBlank()) return@launchSafe
            var ownCourses = withContext(ioDispatcher) { codeSource.courses(semesterRaw) }
            if (ownCourses.isEmpty()) {
                delay(1_500)
                ownCourses = withContext(ioDispatcher) { codeSource.courses(semesterRaw) }
            }
            if (ownCourses.isEmpty()) return@launchSafe
            if (!ownerIsCurrent()) return@launchSafe

            publishPrediction(
                snapshot = withContext(ioDispatcher) { predictionSource.cached() },
                semester = semesterRaw,
                ownCourses = ownCourses
            )
            if (!ExamPredictionRefreshPolicy.shouldRefresh(predictionSource.cachedAt())) return@launchSafe

            prediction.value = prediction.value.copy(loading = true)
            val result = predictionSource.fetch()
            if (!ownerIsCurrent()) return@launchSafe
            val snapshot = result.valueOrNull()
            if (snapshot != null) {
                publishPrediction(snapshot, semesterRaw, ownCourses)
            } else {
                prediction.value = prediction.value.copy(loading = false)
            }
        }
    }

    private fun publishPrediction(
        snapshot: ExamPredictionSnapshot?,
        semester: String,
        ownCourses: List<com.ahu.ahutong.data.grade.OwnCourse>
    ) {
        val items: List<PredictedExam> = ExamPredictionMatcher.match(snapshot, semester, ownCourses)
        prediction.value = ExamPredictionUiState(
            visible = items.isNotEmpty(),
            loading = false,
            items = items,
            windowStart = snapshot?.window?.start,
            windowEnd = snapshot?.window?.end,
            generatedAt = snapshot?.generatedAt,
            incomplete = snapshot?.complete == false
        )
    }

    private fun resetPrediction() {
        prediction.value = ExamPredictionUiState()
    }

    private fun clearPrediction() {
        predictionJob?.cancel()
        predictionJob = null
        resetPrediction()
    }
}
