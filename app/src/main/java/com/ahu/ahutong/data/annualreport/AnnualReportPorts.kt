package com.ahu.ahutong.data.annualreport

import com.ahu.ahutong.core.common.AhuResult

interface AnnualReportDataSource {
    suspend fun collect(
        year: Int,
        forceRefresh: Boolean = false,
        onProgress: (AnnualReportProgress) -> Unit = {}
    ): AhuResult<AnnualReportSourceInput>
}

interface AnnualReportCapsuleStore {
    suspend fun loadCapsule(year: Int): String?
    suspend fun saveCapsule(year: Int, message: String)
    suspend fun loadLastYearCapsule(currentYear: Int): String? = loadCapsule(currentYear - 1)
}
