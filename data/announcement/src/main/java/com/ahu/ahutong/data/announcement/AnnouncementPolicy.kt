package com.ahu.ahutong.data.announcement

import java.time.Instant
import java.time.OffsetDateTime

/**
 * 公告的可见性与已读规则，全是纯函数。服务端已按「已发布 + 时间窗 + 版本区间 + 渠道」
 * 过滤过一遍，这里是第二道；任何解析不了的条目都不显示（宁漏不错）。
 */
object AnnouncementPolicy {

    /** 强制阅读时长的上限：服务端误填也不能把用户锁在弹窗里。 */
    const val MAX_REQUIRED_READ_SECONDS = 30

    /** 重要公告关闭前必须读完的秒数；0 表示随时可关。 */
    fun requiredReadSeconds(announcement: Announcement): Int =
        (announcement.minReadSeconds ?: 0).coerceIn(0, MAX_REQUIRED_READ_SECONDS)

    /**
     * 当前可见的公告，按 `startAt` 倒序。
     * [nowServer] 由服务端时间推算（见 [nowServer]），不信手机时钟。
     */
    fun visible(
        items: List<Announcement>,
        versionCode: Int,
        channel: String,
        nowServer: Instant,
    ): List<Announcement> = items
        .filter { announcement ->
            val start = parse(announcement.startAt) ?: return@filter false
            if (announcement.id.isNullOrBlank()) return@filter false
            if (announcement.channels?.contains(channel) != true) return@filter false
            val min = announcement.minVersionCode
            val max = announcement.maxVersionCode
            if (min != null && versionCode < min) return@filter false
            if (max != null && versionCode > max) return@filter false
            if (start > nowServer) return@filter false
            val end = announcement.endAt
            if (end != null) {
                val endInstant = parse(end) ?: return@filter false
                if (endInstant <= nowServer) return@filter false
            }
            true
        }
        .sortedWith(compareByDescending<Announcement> { parse(it.startAt) ?: Instant.MIN })

    /** 最新一条未读；全部已读或没有可见公告时为 null。 */
    fun latestUnread(
        items: List<Announcement>,
        versionCode: Int,
        channel: String,
        nowServer: Instant,
        readIds: Set<String>,
    ): Announcement? =
        visible(items, versionCode, channel, nowServer).firstOrNull { it.id !in readIds }

    /**
     * 展示 [shown] 之后应当标记为已读的 id 集合：它自己，加上所有不比它新的可见公告——
     * 否则旧的未读会在之后一次次启动里逐条往外冒。
     */
    fun readIdsAfterShowing(
        shown: Announcement,
        visible: List<Announcement>,
        readIds: Set<String>,
    ): Set<String> {
        val shownStart = parse(shown.startAt) ?: Instant.MIN
        val older = visible
            .filter { (parse(it.startAt) ?: Instant.MIN) <= shownStart }
            .mapNotNull { it.id }
        return readIds + older + listOfNotNull(shown.id)
    }

    /** ISO-8601 带时区；同时接受 `+00:00` 与 `Z`。 */
    fun parse(value: String?): Instant? =
        value?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

    /**
     * 拉取后任意时刻的服务端时间：`serverTime` 加上拉取到现在经过的墙上时间。
     * `serverTime` 解析不了就退回 [fallback]（本机时钟）。
     */
    fun nowServer(serverTime: String?, fetchedAtMillis: Long, nowMillis: Long, fallback: Instant): Instant =
        parse(serverTime)
            ?.plusMillis((nowMillis - fetchedAtMillis).coerceAtLeast(0L))
            ?: fallback
}
