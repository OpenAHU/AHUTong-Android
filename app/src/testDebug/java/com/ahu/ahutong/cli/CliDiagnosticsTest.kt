package com.ahu.ahutong.cli

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.model.*
import com.ahu.ahutong.data.notice.*
import com.ahu.ahutong.data.recharge.*
import com.google.gson.Gson
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CliDiagnosticsTest {
    private fun diagnostics(
        account: String? = "test-account", demo: Boolean = false,
        schedule: suspend () -> AhuResult<Unit> = { AhuResult.Success(Unit) },
        notices: suspend (String) -> CampusNoticeSyncResult = { CampusNoticeSyncResult(null, generation = 1) },
        electricity: FakeElectricity = FakeElectricity()
    ) = CliDiagnostics({ account }, { demo }, schedule, notices, electricity, { 123L })

    @Test fun scheduleRequestSuccessDoesNotDependOnCoursesOrUiConfig() = runTest {
        var calls = 0
        val result = diagnostics(schedule = { calls++; AhuResult.Success(Unit) }).execute("schedule")
        assertEquals(1, calls)
        assertEquals("ok", result["status"])
        assertEquals(true, result["attempted"])
        assertEquals(true, result["requestSucceeded"])
        assertEquals(false, result["fromCache"])
        assertFalse(Gson().toJson(result).contains("test-account"))
        val failed = diagnostics(schedule = { AhuResult.Failure(AhuError.Network) }).execute("schedule")
        assertEquals("network", failed["errorCode"])
        assertEquals(false, failed["requestSucceeded"])
    }

    @Test fun demoAndMissingAccountNeverIssueProbes() = runTest {
        listOf(diagnostics(demo = true, schedule = { error("must not request") }),
            diagnostics(account = null, schedule = { error("must not request") })).forEach {
            val result = it.execute("schedule")
            assertEquals(false, result["attempted"])
            assertEquals(false, result["requestSucceeded"])
            assertEquals("unknown", result["status"])
        }
    }

    @Test fun noticesUseOnlyCurrentRunEvidenceAndReportPartialAndDisabledSources() = runTest {
        val result = diagnostics(notices = { account -> CampusNoticeSyncResult(
            CampusNoticeSnapshot(account), generation = 1, attempts = listOf(
                CampusNoticeSyncAttempt("university", true, true, fetchedAt = 123),
                CampusNoticeSyncAttempt("jwc", true, false, "timeout"),
                CampusNoticeSyncAttempt("college", false, false, "source_disabled")
            )) }).execute("notices")
        assertEquals("partial", result["status"])
        assertEquals(false, result["requestSucceeded"])
        val sources = result["sources"] as List<*>
        assertEquals("timeout", (sources[1] as Map<*, *>)["errorCode"])
        assertEquals("not_applicable", (sources[2] as Map<*, *>)["status"])
        val stale = diagnostics(notices = { CampusNoticeSyncResult(null, generation = 1, staleAccount = true) })
            .execute("notices")
        assertEquals("account_changed", stale["errorCode"])
        assertEquals(false, stale["requestSucceeded"])
    }

    @Test fun electricityUsesOnlyServiceIdsWithoutReadingOrSavingOriginalSelectionOrLeakingPayload() = runTest {
        val source = FakeElectricity()
        val result = diagnostics(electricity = source).execute("electricity")
        assertEquals(listOf(ElectricityOptionLevel.Initial, ElectricityOptionLevel.Buildings,
            ElectricityOptionLevel.Floors, ElectricityOptionLevel.Rooms), source.queries.map { it.level })
        assertEquals("id-Rooms", source.requestedRoom!!.room!!.value)
        assertEquals("id-Initial", source.requestedRoom!!.campus!!.value)
        assertEquals("ok", result["status"])
        assertEquals("sample_room", result["scope"])
        assertEquals("room", result["step"])
        val json = Gson().toJson(result)
        assertTrue(json.contains("name-Rooms"))
        assertFalse(json.contains("id-"))
        assertFalse(json.contains("PRIVATE"))
    }

    @Test fun directoryFailureEmptyDirectoryAndRoomFailureKeepExactStageAndScope() = runTest {
        val failed = diagnostics(electricity = FakeElectricity(failLevel = ElectricityOptionLevel.Floors))
            .execute("electricity")
        assertEquals("floors", failed["step"])
        assertEquals("service_directory", failed["scope"])
        assertEquals("network", failed["errorCode"])
        assertEquals(false, failed["requestSucceeded"])
        val empty = diagnostics(electricity = FakeElectricity(empty = true)).execute("electricity")
        assertEquals("campuses", empty["step"])
        assertEquals("empty_directory", empty["errorCode"])
        val roomFailure = diagnostics(electricity = FakeElectricity(failRoom = true)).execute("electricity")
        assertEquals("room", roomFailure["step"])
        assertEquals("sample_room", roomFailure["scope"])
        assertEquals("unauthorized", roomFailure["errorCode"])
        assertFalse(Gson().toJson(roomFailure).contains("PRIVATE"))
    }

    private class FakeElectricity(
        val failLevel: ElectricityOptionLevel? = null, val empty: Boolean = false, val failRoom: Boolean = false
    ) : ElectricityDepositSource {
        val queries = mutableListOf<ElectricityOptionQuery>()
        var requestedRoom: RoomSelectionInfo? = null
        override suspend fun options(query: ElectricityOptionQuery): AhuResult<List<CampusDataItem>> {
            queries += query
            if (query.level == failLevel) return AhuResult.Failure(AhuError.Network)
            return AhuResult.Success(if (empty) emptyList() else listOf(CampusDataItem("name-${query.level}", "id-${query.level}")))
        }
        override suspend fun room(controller: ElectricityController, selection: RoomSelectionInfo): AhuResult<ElectricityRoom> {
            requestedRoom = selection
            return if (failRoom) AhuResult.Failure(AhuError.Unauthorized("PRIVATE"))
            else AhuResult.Success(ElectricityRoom("PRIVATE balance", ElectricityRoomDetails(
                null, null, null, null, null, null, "PRIVATE account", null, null, null)))
        }
        override fun selectedController() = ElectricityController.C
        override fun roomSelection(): RoomSelectionInfo? = error("must not use the user's room")
        override fun saveController(controller: ElectricityController): Unit = error("write forbidden")
        override fun saveRoomSelection(selection: RoomSelectionInfo): Unit = error("write forbidden")
        override fun depositHistory(): List<ElectricityDepositHistoryItem> = error("not needed")
        override fun saveDepositHistory(history: List<ElectricityDepositHistoryItem>): Unit = error("write forbidden")
        override fun chargeInfo(): ElectricityChargeInfo? = error("not needed")
        override fun saveChargeInfo(info: ElectricityChargeInfo): Unit = error("write forbidden")
        override fun dormitoryInfo(): DormitoryInfo? = error("not needed")
        override suspend fun pay(payment: ElectricityPayment): AhuResult<RechargeReceipt> = error("write forbidden")
    }
}
