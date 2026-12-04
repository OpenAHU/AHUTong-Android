package com.ahu.ahutong.di

import com.ahu.ahutong.data.adapter.AhuTongAnnouncementSource
import com.ahu.ahutong.data.adapter.AppAnnouncementContext
import com.ahu.ahutong.data.adapter.SettingsAnnouncementReadStore
import com.ahu.ahutong.data.announcement.AnnouncementChecker
import com.ahu.ahutong.data.announcement.AnnouncementContext
import com.ahu.ahutong.data.announcement.AnnouncementReadStore
import com.ahu.ahutong.data.announcement.AnnouncementSource
import com.ahu.ahutong.data.announcement.DefaultAnnouncementChecker
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 公告的接线：端口在 :data:announcement，HTTP 与已读存储的实现留在 :app。 */
@Module
@InstallIn(SingletonComponent::class)
abstract class AnnouncementWiringModule {

    @Binds
    @Singleton
    abstract fun bindAnnouncementSource(implementation: AhuTongAnnouncementSource): AnnouncementSource

    @Binds
    @Singleton
    abstract fun bindAnnouncementReadStore(implementation: SettingsAnnouncementReadStore): AnnouncementReadStore

    @Binds
    @Singleton
    abstract fun bindAnnouncementChecker(implementation: DefaultAnnouncementChecker): AnnouncementChecker

    @Binds
    @Singleton
    abstract fun bindAnnouncementContext(implementation: AppAnnouncementContext): AnnouncementContext
}
