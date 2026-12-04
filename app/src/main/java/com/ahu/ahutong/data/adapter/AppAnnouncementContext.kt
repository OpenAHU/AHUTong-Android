package com.ahu.ahutong.data.adapter

import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.data.announcement.AnnouncementContext
import com.ahu.ahutong.data.preview.AnnouncementChannel
import javax.inject.Inject
import javax.inject.Singleton

/** 版本用 BuildConfig（-Prelease.versionCode 注入的那个值）；渠道每次读都重新判定，中途加入尝鲜后下一次拉取就走 preview。 */
@Singleton
class AppAnnouncementContext @Inject constructor() : AnnouncementContext {
    override val versionCode: Int get() = BuildConfig.VERSION_CODE
    override val channel: String get() = AnnouncementChannel.current()
}
