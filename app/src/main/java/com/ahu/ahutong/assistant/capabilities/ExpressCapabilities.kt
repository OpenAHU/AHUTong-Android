package com.ahu.ahutong.assistant.capabilities

import com.ahu.ahutong.assistant.AssistantAnswer
import com.ahu.ahutong.assistant.AssistantCapability
import com.ahu.ahutong.assistant.AssistantCapabilitySpec
import com.ahu.ahutong.assistant.AssistantCard
import com.ahu.ahutong.assistant.AssistantCardItem
import com.ahu.ahutong.assistant.AssistantCardStat
import com.ahu.ahutong.assistant.AssistantOutcome
import com.ahu.ahutong.assistant.AssistantSensitivity
import com.ahu.ahutong.data.express.ExpressPickup
import com.ahu.ahutong.data.express.ExpressStore
import com.google.gson.JsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 只读：把本机已识别的取件码交给智能体问询（取件码、取件点、快递公司、短信时间）。 */
class QueryExpressPickupsCapability(
    private val load: () -> List<ExpressPickup> = { ExpressStore.all() },
    private val now: () -> Long = System::currentTimeMillis,
) : AssistantCapability {

    override val spec = AssistantCapabilitySpec(
        id = "query_express_pickups",
        title = "查询快递取件码",
        description = "查询本机已识别的全部快递取件码（来自取件短信，点「确认取件」后删除）。返回取件码、取件点、快递公司与短信时间；无参数。",
        parameters = schema(),
        sensitivity = AssistantSensitivity.PUBLIC,
        source = "取件短信",
        openRoute = "express_pickup",
    )

    override suspend fun execute(arguments: JsonObject): AssistantOutcome {
        val records = load().sortedByDescending { it.receivedAt }
        if (records.isEmpty()) {
            return AssistantOutcome.Success(
                AssistantAnswer(summary = "本机还没有识别到取件码", route = spec.openRoute)
            )
        }
        val groups = records.groupBy { it.station.ifBlank { "未识别取件点" } }
        val lines = groups.entries.sortedByDescending { (_, list) -> list.maxOf { it.receivedAt } }
            .flatMap { (station, list) ->
                list.map { record ->
                    "${record.code}  $station${record.carrier.takeIf { it.isNotBlank() }?.let { "  $it" }.orEmpty()}  ${formatTime(record.receivedAt)}"
                }
            }
        return AssistantOutcome.Success(
            AssistantAnswer(
                summary = "共 ${records.size} 个取件码，分布在 ${groups.size} 个取件点",
                lines = lines,
                route = spec.openRoute,
                fetchedAt = now(),
                card = AssistantCard(
                    kind = "express_pickups",
                    headline = records.size.toString(),
                    headlinePrefix = "取件码",
                    subtitle = "${groups.size} 个取件点",
                    stats = listOf(AssistantCardStat("取件点", groups.size.toString())),
                    items = records.map { record ->
                        AssistantCardItem(
                            title = record.code,
                            subtitle = record.station.ifBlank { "未识别取件点" },
                            value = formatTime(record.receivedAt),
                            status = record.carrier.takeIf { it.isNotBlank() },
                            group = record.station.ifBlank { "未识别取件点" },
                        )
                    },
                ),
            )
        )
    }

    private fun formatTime(millis: Long): String =
        SimpleDateFormat("M月d日 HH:mm", Locale.CHINA).format(Date(millis))
}
