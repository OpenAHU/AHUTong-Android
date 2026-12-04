package com.ahu.ahutong.data.preview

/** 公告渠道与更新检查同一口径：服务端确认加入尝鲜、且当前账号就是那个 subject → preview，否则 stable。 */
object AnnouncementChannel {
    fun current(): String {
        val subject = EarlyAccessManager.eligibleUpdateSubject()
            ?.takeIf { it == CurrentEarlyAccessIdentity.current().subject }
        return if (subject != null) CHANNEL_PREVIEW else CHANNEL_STABLE
    }

    const val CHANNEL_STABLE = "stable"
    const val CHANNEL_PREVIEW = "preview"
}
