package com.ahu.ahutong.testing

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.model.ElectricityController
import com.ahu.ahutong.data.model.RoomSelectionInfo
import com.ahu.ahutong.data.recharge.ElectricityUsageHistory
import com.ahu.ahutong.data.recharge.ElectricityUsageSnapshot
import com.ahu.ahutong.data.recharge.ElectricityUsageSource
import java.time.LocalDate

class FakeElectricityUsageSource : ElectricityUsageSource {
    val historyCalls = mutableListOf<Pair<ElectricityController, RoomSelectionInfo>>()
    val historyRanges = mutableListOf<Pair<LocalDate, LocalDate>>()
    var historyHandler: (suspend () -> AhuResult<ElectricityUsageHistory>)? = null
    var historyResult: AhuResult<ElectricityUsageHistory> = AhuResult.Success(
        ElectricityUsageHistory(emptyList(), LocalDate.now().minusDays(30), LocalDate.now().minusDays(1))
    )

    override suspend fun snapshot(
        controller: ElectricityController,
        selection: RoomSelectionInfo,
        asOf: LocalDate
    ): AhuResult<ElectricityUsageSnapshot> = AhuResult.Failure(AhuError.Unknown("unused"))

    override suspend fun history(
        controller: ElectricityController,
        selection: RoomSelectionInfo,
        startDate: LocalDate,
        endDate: LocalDate
    ): AhuResult<ElectricityUsageHistory> {
        historyCalls += controller to selection
        historyRanges += startDate to endDate
        return historyHandler?.invoke() ?: historyResult
    }
}
