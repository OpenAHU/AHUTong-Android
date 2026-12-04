package com.ahu.ahutong.data.announcement

import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.core.common.AhuError
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 预测数据出站端口同款：实现在 :app，HTTP 细节不进 :data。 */
interface AnnouncementSource {
    suspend fun fetch(versionCode: Int, channel: String): AhuResult<AnnouncementsResponse>
}

/** 已读 id 集合的读写；key 用公告 id，关闭弹窗即写入。 */
interface AnnouncementReadStore {
    suspend fun readIds(): Set<String>
    suspend fun saveReadIds(ids: Set<String>)
}

/** 本机版本与渠道由 :app 给出：versionCode 用 BuildConfig，渠道与更新检查同口径。 */
interface AnnouncementContext {
    val versionCode: Int
    val channel: String
}

sealed interface AnnouncementCheck {
    /** 有一条要弹的公告；[visible] 是本次全部可见公告，关闭时用来把更旧的一并标记已读。 */
    data class Pending(val announcement: Announcement, val visible: List<Announcement>) : AnnouncementCheck
    data object None : AnnouncementCheck
}

interface AnnouncementChecker {
    /** 最近一次成功拉取后仍可见的公告，按 startAt 倒序；没拉过为空，拉取失败不改动它。 */
    val visible: StateFlow<List<Announcement>>

    /** 拉一次并刷新 [visible]；失败只返回错误，保留上一次的集合。 */
    suspend fun refresh(): AhuResult<List<Announcement>>

    /** 启动弹窗用：刷新后挑出最新未读。 */
    suspend fun check(): AhuResult<AnnouncementCheck>

    /** 关闭弹窗后调用：把该公告及更旧的可见公告标记为已读。 */
    suspend fun markRead(pending: AnnouncementCheck.Pending)
}

/**
 * 时间基准用服务端的 serverTime（策略里推算），墙上时钟只做兜底，
 * 所以只注入一个 lambda，测试里可以固定。
 */
class DefaultAnnouncementChecker @Inject constructor(
    private val context: AnnouncementContext,
    private val source: AnnouncementSource,
    private val readStore: AnnouncementReadStore,
) : AnnouncementChecker {

    private val nowMillis: () -> Long = System::currentTimeMillis
    private val mutableVisible = MutableStateFlow<List<Announcement>>(emptyList())
    override val visible: StateFlow<List<Announcement>> = mutableVisible.asStateFlow()

    override suspend fun refresh(): AhuResult<List<Announcement>> {
        val fetchedAt = nowMillis()
        val response = when (val result = source.fetch(context.versionCode, context.channel)) {
            is AhuResult.Failure -> return result
            is AhuResult.Success -> result.value
        }
        if (response.announcements == null) {
            return AhuResult.Failure(AhuError.ProtocolChanged("announcements missing"))
        }
        val nowMillisNow = nowMillis()
        val nowServer = AnnouncementPolicy.nowServer(
            serverTime = response.serverTime,
            fetchedAtMillis = fetchedAt,
            nowMillis = nowMillisNow,
            fallback = Instant.ofEpochMilli(nowMillisNow),
        )
        val visible = AnnouncementPolicy.visible(response.items, context.versionCode, context.channel, nowServer)
        mutableVisible.value = visible
        return AhuResult.Success(visible)
    }

    override suspend fun check(): AhuResult<AnnouncementCheck> {
        val visible = when (val result = refresh()) {
            is AhuResult.Failure -> return result
            is AhuResult.Success -> result.value
        }
        val readIds = readStore.readIds()
        val latest = visible.firstOrNull { it.id !in readIds }
        return AhuResult.Success(
            if (latest == null) AnnouncementCheck.None else AnnouncementCheck.Pending(latest, visible)
        )
    }

    override suspend fun markRead(pending: AnnouncementCheck.Pending) {
        val ids = AnnouncementPolicy.readIdsAfterShowing(pending.announcement, pending.visible, readStore.readIds())
        readStore.saveReadIds(ids)
    }
}
