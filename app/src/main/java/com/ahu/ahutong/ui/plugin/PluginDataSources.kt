package com.ahu.ahutong.ui.plugin

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.plugin.PluginCardSnapshot
import com.ahu.ahutong.core.plugin.PluginChaoxingCourse
import com.ahu.ahutong.core.plugin.PluginChaoxingSnapshot
import com.ahu.ahutong.core.plugin.PluginCourse
import com.ahu.ahutong.core.plugin.PluginExam
import com.ahu.ahutong.core.plugin.PluginGrade
import com.ahu.ahutong.core.plugin.PluginHomework
import com.ahu.ahutong.core.plugin.PluginProfile
import com.ahu.ahutong.core.plugin.PluginTransaction
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.crawler.gmis.PostgraduateScheduleRepository
import com.ahu.ahutong.data.model.Card
import com.ahu.ahutong.data.model.Grade
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.core.common.AppEnvironmentHolder
import com.ahu.ahutong.data.recharge.analytics.merchantDisplayName
import com.ahu.ahutong.data.toAhuError
import com.ahu.ahutong.data.xuexiaotong.ChaoxingSyncService
import com.ahu.ahutong.data.xuexiaotong.Store
import com.ahu.ahutong.data.xuexiaotong.XuexiaotongSyncMode
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.security.GeneralSecurityException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.CancellationException

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface PluginChaoxingSyncEntryPoint {
    fun chaoxingSync(): ChaoxingSyncService
}

/** 三态结果：有数据 / 空 / 不可用（带原因）。拉取失败时若有过期缓存会一并带回并标 fromCache。 */
internal class PluginSnapshot<T>(val data: T?, val error: String?, val fromCache: Boolean, val fetchedAt: Long)

/**
 * 插件数据源：先缓存、过期才走宿主拉取链；续登失败走无感路径，只返回原因，不弹登录框。
 * 原生 service 与 H5 桥都从这里取，能力门控在调用方。
 */
internal object PluginDataSources {
    private const val STALE_MS = 10 * 60_000L
    private const val ERROR_RETRY_MS = 2 * 60_000L
    private const val CARD_DAYS = 90
    private const val CARD_PAGE_SIZE = 50

    private class State(val at: Long, val error: String?)

    private val states = ConcurrentHashMap<String, State>()

    suspend fun schedule(force: Boolean, owner: String): PluginSnapshot<List<PluginCourse>> {
        if (!AHUCache.canUseUndergraduateAcademics()) {
            val courses = PostgraduateScheduleRepository.instance.cachedCurrent(owner)?.timetable?.courses.orEmpty()
            return PluginSnapshot(courses.map { PluginCourse(it.name, it.location, it.weekday, it.startSection ?: 0) },
                null, true, 0L)
        }
        if (!shouldFetch("schedule", force)) return cached("schedule", scheduleCache())
        return try {
            (AHURepository.getSchedule(isRefresh = true) as? AhuResult.Failure)
                ?.let { return failed("schedule", it.error, scheduleCache()) }
            mark("schedule", null)
            fresh(scheduleCache())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failed("schedule", failure.toAhuError(), scheduleCache())
        }
    }

    private fun scheduleCache(): List<PluginCourse> = AHURepository.getCachedSchedule().orEmpty().map {
        PluginCourse(it.name.orEmpty(), it.location.orEmpty(), it.weekday ?: 0, it.startTime ?: 0)
    }

    suspend fun exams(force: Boolean, userId: String, userName: String): PluginSnapshot<List<PluginExam>> {
        if (!AHUCache.canUseUndergraduateAcademics()) return PluginSnapshot(null, "当前账号类型不支持", true, 0L)
        if (!shouldFetch("exams", force)) return cached("exams", examCache())
        return try {
            (AHURepository.getExamInfo(isRefresh = true, studentID = userId, studentName = userName) as? AhuResult.Failure)
                ?.let { return failed("exams", it.error, examCache()) }
            mark("exams", null)
            fresh(examCache())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failed("exams", failure.toAhuError(), examCache())
        }
    }

    private fun examCache(): List<PluginExam>? = AHUCache.getExamInfo()?.map {
        PluginExam(it.course.orEmpty(), it.time.orEmpty(), it.location.orEmpty())
    }

    suspend fun grades(force: Boolean, owner: String): PluginSnapshot<List<PluginGrade>> {
        if (!AHUCache.canUseUndergraduateAcademics()) {
            val records = listOfNotNull(AHUCache.getPostgraduateGrade(owner))
            return PluginSnapshot(gradeCache(records).takeIf { records.isNotEmpty() }, null, true, 0L)
        }
        if (!shouldFetch("grades", force)) return cached("grades", gradeCache(gradeRecords()))
        return try {
            (AHURepository.getGrade(isRefresh = true) as? AhuResult.Failure)
                ?.let { return failed("grades", it.error, gradeCache(gradeRecords())) }
            mark("grades", null)
            fresh(gradeCache(gradeRecords()))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            failed("grades", failure.toAhuError(), gradeCache(gradeRecords()))
        }
    }

    private fun gradeRecords(): List<Grade> = AHUCache.getPerProfileGrades().values.filterNotNull()

    private fun gradeCache(records: List<Grade>): List<PluginGrade> = records.flatMap { it.termGradeList.orEmpty() }.flatMap { term ->
        term.gradeList.orEmpty().map { course ->
            PluginGrade(term.schoolYear.orEmpty(), term.term.orEmpty(), course.course.orEmpty(),
                course.grade.orEmpty(), course.credit.orEmpty(), course.gradePoint.orEmpty())
        }
    }

    suspend fun card(force: Boolean): PluginSnapshot<PluginCardSnapshot> {
        if (!shouldFetch("card", force)) return cached("card", cardCache())
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val now = Date()
        val from = Date(now.time - CARD_DAYS * 86_400_000L)
        var failure: AhuError? = null
        var balance: String? = null
        var transactions: List<PluginTransaction>? = null
        try {
            when (val result = AHURepository.getCardMoney(preferRealtime = true)) {
                is AhuResult.Success -> balance = cardBalanceYuan(result.value)
                is AhuResult.Failure -> failure = result.error
            }
            when (val result = AHURepository.getBillPage(page = 1, size = CARD_PAGE_SIZE,
                timeFrom = format.format(from), timeTo = format.format(now))) {
                is AhuResult.Success -> transactions = result.value.records.orEmpty().map { record ->
                    PluginTransaction(
                        time = record.effectdateStr.orEmpty(),
                        merchant = merchantDisplayName(record.resume ?: record.toMerchant ?: record.turnoverType).orEmpty(),
                        amount = (if (record.typeFrom == "2") "-" else "") + yuan(record.tranamt),
                        balance = yuan(record.cardBalance)
                    )
                }
                is AhuResult.Failure -> if (failure == null) failure = result.error
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (exception: Exception) {
            failure = exception.toAhuError()
        }
        val fallback = cardCache()
        val snapshot = PluginCardSnapshot(balance.orEmpty(), transactions ?: emptyList())
        val error = failure ?: AhuError.Unknown("暂时无法获取")
        return when {
            failure == null && balance != null -> {
                mark("card", null)
                fresh(snapshot)
            }
            balance != null -> failed("card", error, snapshot)
            else -> failed("card", error, fallback)
        }
    }

    private fun cardCache(): PluginCardSnapshot? =
        AHUCache.getCardBalance()?.let { PluginCardSnapshot(String.format(Locale.US, "%.2f", it), emptyList()) }

    private fun cardBalanceYuan(card: Card): String? = card.balance?.let { String.format(Locale.US, "%.2f", it) }

    private fun yuan(cents: Long): String = String.format(Locale.US, "%.2f", cents / 100.0)

    suspend fun chaoxing(force: Boolean): PluginSnapshot<PluginChaoxingSnapshot> {
        if (shouldFetch("chaoxing", force)) {
            runCatching {
                EntryPointAccessors.fromApplication(AppEnvironmentHolder.context(), PluginChaoxingSyncEntryPoint::class.java)
                    .chaoxingSync().startWorksSync(XuexiaotongSyncMode.LITE)
            }
            mark("chaoxing", null)
        }
        val format = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        val snapshot = PluginChaoxingSnapshot(
            courses = Store.getCourses().filter { it.name.isNotBlank() }.map { PluginChaoxingCourse(it.name) },
            works = (Store.getChaoxingWorks() + Store.getRainWorks()).map { work ->
                PluginHomework(work.courseName, work.title,
                    work.endTs?.let { format.format(Date(it)) } ?: work.rawEnd.orEmpty(), work.status)
            }
        )
        return cached("chaoxing", snapshot)
    }

    suspend fun profile(pluginId: String, userId: String): PluginSnapshot<PluginProfile> {
        val info = runCatching { AHURepository.getStudentInfo().valueOrNull() }.getOrNull()
            ?: AHUCache.getStudentInfo()
        val name = SessionStore.currentUser()?.name?.takeIf { it.isNotBlank() }
            ?: info?.name?.takeIf { it.isNotBlank() }
            ?: return PluginSnapshot(null, "暂无个人信息", true, 0L)
        return PluginSnapshot(
            PluginProfile(name, info?.campus.orEmpty(), AHUCache.canUseUndergraduateAcademics(), pluginUserId(pluginId, userId)),
            null, true, 0L
        )
    }

    /** 同一插件同一账号稳定，不同插件之间不可关联。 */
    fun pluginUserId(pluginId: String, userId: String): String = try {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(pluginId.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        mac.doFinal("user:$userId".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    } catch (error: GeneralSecurityException) {
        throw IllegalStateException(error)
    }

    private fun shouldFetch(key: String, force: Boolean): Boolean {
        val state = states[key] ?: return true
        if (force) return true
        val window = if (state.error != null) ERROR_RETRY_MS else STALE_MS
        return System.currentTimeMillis() - state.at >= window
    }

    private fun mark(key: String, error: String?) {
        states[key] = State(System.currentTimeMillis(), error)
    }

    private fun <T> cached(key: String, data: T?): PluginSnapshot<T> =
        PluginSnapshot(data, states[key]?.error, true, states[key]?.at ?: 0L)

    private fun <T> fresh(data: T?): PluginSnapshot<T> = PluginSnapshot(data, null, false, System.currentTimeMillis())

    private fun <T> failed(key: String, error: AhuError, data: T?): PluginSnapshot<T> {
        val reason = reason(error)
        val fetchedAt = states[key]?.takeIf { it.error == null }?.at ?: 0L
        states[key] = State(System.currentTimeMillis(), reason)
        return PluginSnapshot(data, reason, true, fetchedAt)
    }

    private fun reason(error: AhuError): String = when (error) {
        AhuError.Network -> "网络连接失败"
        AhuError.Timeout -> "请求超时"
        is AhuError.Unauthorized -> "需要重新登录"
        is AhuError.ProtocolChanged -> "接口返回异常"
        is AhuError.Server -> if (error.code == 401) "需要重新登录" else "服务暂不可用"
        is AhuError.Unknown -> "暂时无法获取"
    }
}
