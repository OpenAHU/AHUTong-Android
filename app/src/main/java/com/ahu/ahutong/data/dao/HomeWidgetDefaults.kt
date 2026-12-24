package com.ahu.ahutong.data.dao

/** Defaults only; a saved per-account slot layout always takes precedence. */
internal object HomeWidgetDefaults {
    const val NOTICE_WIDGET_ID = "campus_notices"

    /** 旧首页固定位（2026-10-07 曾由校园通知替换为必吃榜，2026-12-25 起默认位改为外卖取餐；保留给迁移识别）。 */
    const val PINNED_WIDGET_ID = "canteen_ranking"
    const val LOCKER_WIDGET_ID = "locker_pickup"

    val classic: List<String?> = listOf(
        "bathroom", "electricity", LOCKER_WIDGET_ID
    ) + List(5) { null }

    val radiant: List<String?> = listOf(
        "electricity", "bathroom", "grade", "exam",
        "weather", "network_recharge", LOCKER_WIDGET_ID
    )
}
