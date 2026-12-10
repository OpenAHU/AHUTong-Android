package com.ahu.ahutong.data.announcement

import androidx.annotation.Keep

/**
 * `GET /api/announcements` 的响应。所有字段可空：Gson 反射赋值会绕过 Kotlin 判空，
 * 缺字段与服务端 null 都不能让构造参数炸掉。
 */
@Keep
data class AnnouncementsResponse(
    val serverTime: String? = null,
    val announcements: List<Announcement>? = null,
) {
    val items: List<Announcement> get() = announcements.orEmpty()
}

/** 一条公告。`body` 是纯文本，`\n` 换行；未知 `type` 按 `general` 展示。 */
@Keep
data class Announcement(
    val id: String? = null,
    val type: String? = null,
    val title: String? = null,
    val body: String? = null,
    val channels: List<String>? = null,
    val minVersionCode: Int? = null,
    val maxVersionCode: Int? = null,
    val startAt: String? = null,
    val endAt: String? = null,
    val updatedAt: String? = null,
    /** 重要公告：关闭前必须停留的秒数；空或 0 为普通公告。 */
    val minReadSeconds: Int? = null,
    val requireReadSeconds: Int? = null,
    val strictAck: Boolean? = null,
) {
    val effectiveReadSeconds: Int
        get() = (requireReadSeconds ?: minReadSeconds ?: 0).coerceIn(0, 120)

    val isStrictAck: Boolean
        get() = strictAck == true || type == "mandatory" || effectiveReadSeconds > 0
}
