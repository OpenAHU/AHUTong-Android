package com.ahu.ahutong.di

import com.ahu.ahutong.data.annualreport.AnnualReportCapsuleStore
import com.ahu.ahutong.data.annualreport.AnnualReportDataSource
import com.ahu.ahutong.data.annualreport.AppAnnualReportCapsuleStore
import com.ahu.ahutong.data.annualreport.AppAnnualReportDataSource
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AnnualReportWiringModule {

    @Binds
    @Singleton
    abstract fun bindAnnualReportDataSource(
        implementation: AppAnnualReportDataSource
    ): AnnualReportDataSource

    @Binds
    @Singleton
    abstract fun bindAnnualReportCapsuleStore(
        implementation: AppAnnualReportCapsuleStore
    ): AnnualReportCapsuleStore
}
