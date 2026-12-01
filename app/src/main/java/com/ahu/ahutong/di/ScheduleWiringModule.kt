package com.ahu.ahutong.di

import android.content.Context
import com.ahu.ahutong.data.schedule.ScheduleCalendarSync
import com.ahu.ahutong.data.schedule.ScheduleSource
import com.ahu.ahutong.data.schedule.ScheduleReadModel
import com.ahu.ahutong.data.schedule.ScheduleSharePort
import com.ahu.ahutong.data.schedule.SharedScheduleStore
import com.ahu.ahutong.data.schedule.ScheduleHolidaySource
import com.ahu.ahutong.data.schedule.CustomCourseStore
import com.ahu.ahutong.data.calendar.RepositoryScheduleHolidaySource
import com.ahu.ahutong.data.schedule.WidgetScheduleReadModel
import com.ahu.ahutong.appwidget.AppWidgetScheduleReadModel
import com.ahu.ahutong.ui.state.CacheScheduleReadModel
import com.ahu.ahutong.ui.state.RepositoryCustomCourseStore
import com.ahu.ahutong.data.schedule.ScheduleWeekConfig
import com.ahu.ahutong.ui.state.RepositoryScheduleSource
import com.ahu.ahutong.ui.state.RepositoryScheduleSharePort
import com.ahu.ahutong.ui.state.RepositoryScheduleWeekConfig
import com.ahu.ahutong.ui.state.RepositorySharedScheduleStore
import com.ahu.ahutong.ui.state.ScheduleDispatcher
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * 课表 feature 的接线：端口在 :data:schedule，实现留在 :app（仓库、教务协议、缓存）。
 *
 * 只有组合根同时认识两边——课表的 ViewModel 因此看不见协议客户端，也看不见缓存键。
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ScheduleWiringModule {

    @Binds
    @Singleton
    abstract fun bindScheduleSource(implementation: RepositoryScheduleSource): ScheduleSource

    @Binds
    @Singleton
    abstract fun bindScheduleHolidaySource(
        implementation: RepositoryScheduleHolidaySource
    ): ScheduleHolidaySource

    @Binds
    @Singleton
    abstract fun bindScheduleWeekConfig(
        implementation: RepositoryScheduleWeekConfig
    ): ScheduleWeekConfig

    @Binds
    @Singleton
    abstract fun bindCustomCourseStore(
        implementation: RepositoryCustomCourseStore
    ): CustomCourseStore

    /** 课前提醒继续使用原有本科只读事实。 */
    @Binds
    @Singleton
    abstract fun bindScheduleReadModel(implementation: CacheScheduleReadModel): ScheduleReadModel

    @Binds
    @Singleton
    abstract fun bindScheduleSharePort(
        implementation: RepositoryScheduleSharePort
    ): ScheduleSharePort

    @Binds
    @Singleton
    abstract fun bindSharedScheduleStore(
        implementation: RepositorySharedScheduleStore
    ): SharedScheduleStore

    @Binds
    @Singleton
    abstract fun bindWidgetScheduleReadModel(implementation: AppWidgetScheduleReadModel): WidgetScheduleReadModel

    companion object {
        @Provides
        @Singleton
        fun provideScheduleCalendarSync(@ApplicationContext context: Context): ScheduleCalendarSync =
            ScheduleCalendarSync(context)

        @Provides
        @ScheduleDispatcher
        fun provideScheduleDispatcher(): CoroutineDispatcher = Dispatchers.IO
    }
}
