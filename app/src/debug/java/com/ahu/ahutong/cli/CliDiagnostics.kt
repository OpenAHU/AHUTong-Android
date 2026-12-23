package com.ahu.ahutong.cli

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.adapter.RepositoryElectricityDepositSource
import com.ahu.ahutong.data.crawler.api.jwxt.JwxtApi
import com.ahu.ahutong.data.crawler.fetchCurrentSemester
import com.ahu.ahutong.data.crawler.gmis.PostgraduateScheduleRepository
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.CampusDataItem
import com.ahu.ahutong.data.model.RoomSelectionInfo
import com.ahu.ahutong.data.notice.CampusNoticeRepository
import com.ahu.ahutong.data.notice.CampusNoticeSyncResult
import com.ahu.ahutong.data.recharge.ElectricityDepositSource
import com.ahu.ahutong.data.recharge.ElectricityOptionLevel
import com.ahu.ahutong.data.recharge.ElectricityOptionQuery
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.data.toAhuError
import kotlinx.coroutines.CancellationException

/** Debug-only, payload-free probes. Never infer online health from an old snapshot or UI summary. */
internal class CliDiagnostics(
    private val accountId: () -> String? = {
        SessionStore.currentUser()?.xh?.takeIf { SessionStore.isLoggedIn() }
    },
    private val demoMode: () -> Boolean = AHUCache::getMockData,
    private val schedule: suspend () -> AhuResult<Unit> = ::requestSchedule,
    private val notices: suspend (String) -> CampusNoticeSyncResult = CampusNoticeRepository::syncForDiagnostics,
    private val electricity: ElectricityDepositSource = RepositoryElectricityDepositSource(),
    private val now: () -> Long = System::currentTimeMillis
) {
    suspend fun execute(feature: String): Map<String, Any?> {
        val started = now()
        val result = linkedMapOf<String, Any?>(
            "schemaVersion" to 1, "feature" to feature,
            "scope" to when (feature) {
                "schedule" -> "current_account_schedule"
                "notices" -> "enabled_notice_sources"
                else -> "service_directory"
            },
            "status" to "unknown", "attempted" to false, "requestSucceeded" to false,
            "fromCache" to false, "sampleTarget" to emptyMap<String, String>(),
            "step" to "preconditions", "errorCode" to null, "startedAtMillis" to started
        )
        val account = accountId()?.takeIf(String::isNotBlank)
        when {
            demoMode() -> result["errorCode"] = "demo_mode"
            account == null -> result["errorCode"] = "not_logged_in"
            else -> try {
                when (feature) {
                    "schedule" -> {
                        result["sampleTarget"] = mapOf("kind" to "current_account_schedule")
                        result["step"] = "schedule"
                        result["attempted"] = true
                        when (val reply = schedule()) {
                            is AhuResult.Success -> result.succeeded()
                            is AhuResult.Failure -> result.failed(reply.error)
                        }
                    }
                    "notices" -> {
                        result["step"] = "source_sync"
                        // Only this awaited invocation's attempts count; snapshot contents never do.
                        val reply = notices(account)
                        if (reply.staleAccount) {
                            result["errorCode"] = "account_changed"
                        } else {
                            val tried = reply.attempts.filter { it.attempted }
                            val succeeded = tried.count { it.requestSucceeded }
                            result["attempted"] = tried.isNotEmpty()
                            result["requestSucceeded"] = tried.isNotEmpty() && succeeded == tried.size
                            result["status"] = when {
                                tried.isEmpty() -> "needs_setup"
                                succeeded == tried.size -> "ok"
                                succeeded > 0 -> "partial"
                                else -> "unavailable"
                            }
                            result["errorCode"] = when {
                                tried.isEmpty() -> "no_enabled_sources"
                                succeeded == tried.size -> null
                                succeeded > 0 -> "partial_failure"
                                else -> "source_failure"
                            }
                            result["sampleTarget"] = mapOf("sourceIds" to tried.map { it.sourceId })
                            result["sources"] = reply.attempts.map { attempt -> mapOf(
                                "sourceId" to attempt.sourceId,
                                "status" to if (!attempt.attempted) "not_applicable"
                                    else if (attempt.requestSucceeded) "ok" else "unavailable",
                                "attempted" to attempt.attempted,
                                "requestSucceeded" to attempt.requestSucceeded, "fromCache" to false,
                                "errorCode" to attempt.errorCode, "fetchedAt" to attempt.fetchedAt
                            ) }
                        }
                    }
                    "electricity" -> probeElectricity(result)
                    else -> result["errorCode"] = "unknown_feature"
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                result.failed(error.toAhuError())
            }
        }
        result["finishedAtMillis"] = now()
        return result
    }

    private suspend fun probeElectricity(result: MutableMap<String, Any?>) {
        val controller = electricity.selectedController()
        var selection = RoomSelectionInfo(null, null, null, null, controller)
        val target = linkedMapOf<String, String>("controller" to controller.displayName)
        result["sampleTarget"] = target

        suspend fun option(step: String, level: ElectricityOptionLevel): CampusDataItem? {
            result["step"] = step
            result["attempted"] = true
            return when (val reply = electricity.options(ElectricityOptionQuery(controller, selection, level))) {
                is AhuResult.Failure -> { result.failed(reply.error); null }
                is AhuResult.Success -> reply.value.firstOrNull { it.value.isNotBlank() && it.name.isNotBlank() }
                    .also { if (it == null) {
                        result["status"] = "needs_setup"
                        result["errorCode"] = "empty_directory"
                    } }
            }
        }

        // Directory IDs stay on the phone, and no save* method is called.
        if (controller.requiresCampus) {
            val campus = option("campuses", ElectricityOptionLevel.Initial) ?: return
            selection = selection.copy(campus = campus)
            target["campus"] = campus.name
        }
        val building = option("buildings", if (controller.requiresCampus) ElectricityOptionLevel.Buildings
            else ElectricityOptionLevel.Initial) ?: return
        selection = selection.copy(building = building)
        target["building"] = building.name
        val floor = option("floors", ElectricityOptionLevel.Floors) ?: return
        selection = selection.copy(floor = floor)
        target["floor"] = floor.name
        val room = option("rooms", ElectricityOptionLevel.Rooms) ?: return
        selection = selection.copy(room = room)
        target["room"] = room.name
        result["scope"] = "sample_room"
        result["step"] = "room"
        when (val reply = electricity.room(controller, selection)) {
            is AhuResult.Success -> result.succeeded() // Discard balance, account and all business fields.
            is AhuResult.Failure -> result.failed(reply.error)
        }
    }

    private fun MutableMap<String, Any?>.succeeded() {
        this["status"] = "ok"
        this["requestSucceeded"] = true
        this["errorCode"] = null
    }

    private fun MutableMap<String, Any?>.failed(error: AhuError) {
        this["requestSucceeded"] = false
        this["status"] = if (error is AhuError.Unknown) "unknown" else "unavailable"
        this["errorCode"] = when (error) {
            AhuError.Network -> "network"
            AhuError.Timeout -> "timeout"
            is AhuError.Unauthorized -> "unauthorized"
            is AhuError.ProtocolChanged -> "protocol_changed"
            is AhuError.Server -> "server_${error.code}"
            is AhuError.Unknown -> "unknown"
        }
    }
}

/** Use the existing authenticated HTTP protocol directly: no SDK/local-cache fallback or config gate. */
private suspend fun requestSchedule(): AhuResult<Unit> = try {
    if (AHUCache.canUseUndergraduateAcademics()) {
        val api = JwxtApi.API
        val semester = fetchCurrentSemester(api)
        val table = api.getCourse(semester.id, semester.id)
        checkNotNull(table.studentTableVms).forEach { checkNotNull(it.activities) }
    } else {
        PostgraduateScheduleRepository.instance.refresh(requireNotNull(SessionStore.currentUser()?.xh), null)
    }
    AhuResult.Success(Unit)
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    AhuResult.Failure(error.toAhuError())
}
