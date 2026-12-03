package com.ahu.ahutong.data

import com.ahu.ahutong.data.crawler.api.jwxt.JwxtApi
import com.ahu.ahutong.data.crawler.model.jwxt.DateTimeSegmentCmd
import com.ahu.ahutong.data.crawler.model.jwxt.FreeRoom
import com.ahu.ahutong.data.crawler.model.jwxt.GetBuildingsResponse
import com.ahu.ahutong.data.crawler.model.jwxt.GetBuildingsResponseItem
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import com.ahu.ahutong.data.crawler.model.jwxt.GetFreeRoomsRequest
import com.ahu.ahutong.data.crawler.model.jwxt.GetFreeRoomsResponse
import com.ahu.ahutong.data.network.AppStatusReporting
import com.ahu.ahutong.data.network.StatusEndpoint
import kotlinx.coroutines.CancellationException

/**
 * 空闲教室的取数网关。
 *
 * R2 要求界面不得直接调用协议 API（应经数据层网关）——这两个教务端点原先写在
 * FreeClassroomViewModel 里。协议客户端换实现、或将来把 jwxt 协议抽成模块时，
 * 改的是这里，而不是界面。
 */
object FreeClassroomGateway {

    /**
     * 结果驱动的楼栋表：教务 get-buildings 已对在校生恒返回空列表（官方前端也去掉了楼栋筛选），
     * 改为发一次“全楼栋、1~13 节”的空闲教室查询，从结果的 building 信息聚合出楼栋；
     * 查询为空（如非考试周）时顺延到周日再试。虚拟房间占多数的兜底分类（线上/室外）会被过滤。
     */
    suspend fun buildingCatalog(campusId: Int): GetBuildingsResponse = report("buildingCatalog") {
        val today = LocalDate.now()
        val nextSunday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        for (date in listOf(today, nextSunday)) {
            val response = JwxtApi.API.getFreeRooms(
                GetFreeRoomsRequest(
                    buildingId = "",
                    campusId = campusId.toString(),
                    dateTimeSegmentCmd = DateTimeSegmentCmd(
                        endDateTime = date.toString(),
                        startDateTime = date.toString(),
                        units = (1..13).map(Int::toString)
                    )
                )
            )
            val derived = deriveBuildings(response.roomList)
            if (derived.isNotEmpty()) return@report derived
        }
        GetBuildingsResponse()
    }

    /** 按楼栋与时间段查空闲教室。 */
    suspend fun freeRooms(request: GetFreeRoomsRequest): GetFreeRoomsResponse = report("freeRooms") {
        JwxtApi.API.getFreeRooms(request)
    }

internal fun deriveBuildings(rooms: List<FreeRoom>): GetBuildingsResponse =
    GetBuildingsResponse().apply {
        rooms.groupBy { it.building.id }
            .mapNotNull { (_, group) ->
                val building = group.first().building
                val realRooms = group.count { !it.virtual }
                if (realRooms == 0 || realRooms * 2 < group.size) return@mapNotNull null
                GetBuildingsResponseItem(
                    code = building.code,
                    enabled = true,
                    id = building.id,
                    // 教务实际返回 nameEn=null，Gson 绕过 Kotlin 判空后这里不能透传
                    nameEn = "",
                    nameZh = building.nameZh
                )
            }
            .sortedBy { it.nameZh }
            .forEach(::add)
    }

    private suspend inline fun <T> report(action: String, block: () -> T): T {
        val startedAt = System.currentTimeMillis()
        return try {
            block().also {
                AppStatusReporting.reportCampusSuccess(
                    StatusEndpoint.AHU_JW,
                    action,
                    (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppStatusReporting.reportCampusThrowable(
                StatusEndpoint.AHU_JW,
                action,
                t,
                (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            )
            throw t
        }
    }
}

