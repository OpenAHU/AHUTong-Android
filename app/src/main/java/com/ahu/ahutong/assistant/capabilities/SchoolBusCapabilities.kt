package com.ahu.ahutong.assistant.capabilities

import com.ahu.ahutong.assistant.AssistantAnswer
import com.ahu.ahutong.assistant.AssistantCapability
import com.ahu.ahutong.assistant.AssistantCapabilitySpec
import com.ahu.ahutong.assistant.AssistantCard
import com.ahu.ahutong.assistant.AssistantCardItem
import com.ahu.ahutong.assistant.AssistantOutcome
import com.ahu.ahutong.assistant.AssistantSensitivity
import com.ahu.ahutong.data.schoolbus.SchoolBusLine
import com.ahu.ahutong.data.schoolbus.SchoolBusPlanner
import com.google.gson.JsonObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** 只读：按起点/终点检索校车班次；两个参数都给时只返回可坐班次，否则列出全部。 */
class QuerySchoolBusCapability(
    private val load: suspend () -> List<SchoolBusLine>,
    private val nowMinutes: () -> Int = { LocalTime.now().let { it.hour * 60 + it.minute } },
    private val weekend: () -> Boolean = {
        LocalDate.now().dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
    },
) : AssistantCapability {

    override val spec = AssistantCapabilitySpec(
        id = "query_school_bus",
        title = "查询校车班次",
        description = "查询校内校车时刻表。参数 origin/destination 为校区名（磬苑、龙河、金寨路、江淮）；两个都给时返回从 origin 到 destination 的班次（含起点为途经点的班次），否则返回全部班次。途经上车的时间只能给出发车时间。",
        parameters = schema(
            "origin" to stringProp("起点校区", CAMPUS_HINT),
            "destination" to stringProp("终点校区", CAMPUS_HINT),
        ),
        sensitivity = AssistantSensitivity.PUBLIC,
        source = "智慧安大校车时刻表",
        openRoute = "school_bus",
    )

    override suspend fun execute(arguments: JsonObject): AssistantOutcome {
        val lines = load()
        if (lines.isEmpty()) {
            return AssistantOutcome.Success(AssistantAnswer(summary = "没有拿到校车班次", route = spec.openRoute))
        }
        val campuses = SchoolBusPlanner.campuses(lines)
        val origin = arguments.string("origin")?.takeIf { it.isNotBlank() }
        val destination = arguments.string("destination")?.takeIf { it.isNotBlank() }
        val unknown = listOfNotNull(origin, destination).filter { it !in campuses }
        if (unknown.isNotEmpty()) {
            return AssistantOutcome.Success(
                AssistantAnswer(
                    summary = "没有「${unknown.joinToString("、")}」这个校区，可选：${campuses.joinToString("、")}",
                    route = spec.openRoute
                )
            )
        }
        val matches = SchoolBusPlanner.matches(lines, origin, destination, nowMinutes(), weekend())
        val answer = if (origin != null && destination != null) {
            if (matches.isEmpty()) {
                AssistantAnswer(summary = "$origin 到 $destination 没有班次", route = spec.openRoute)
            } else {
                AssistantAnswer(
                    summary = "$origin 到 $destination 共 ${matches.size} 班",
                    lines = matches.map { m ->
                        "${m.line.departureTime}  ${m.line.chain.joinToString("›")}  " +
                            listOf(m.boardedAt, m.line.lineName, m.line.stopRule).filter(String::isNotBlank).joinToString("  ") +
                            if (m.greyed) "  已过或当日停开" else ""
                    },
                    route = spec.openRoute,
                    card = AssistantCard(
                        kind = "school_bus",
                        headline = matches.size.toString(),
                        headlinePrefix = "班次",
                        subtitle = "$origin → $destination",
                        items = matches.map { m ->
                            AssistantCardItem(
                                title = m.line.departureTime,
                                subtitle = m.line.chain.joinToString("›"),
                                value = m.boardedAt,
                                status = listOf(m.line.lineName, m.line.stopRule).filter(String::isNotBlank).joinToString("  ")
                                    .ifBlank { null },
                            )
                        },
                    ),
                )
            }
        } else {
            val groups = lines.groupBy { it.chain.first() }
            AssistantAnswer(
                summary = "共 ${lines.size} 班，${groups.size} 个发车校区",
                lines = groups.flatMap { (campus, list) ->
                    list.sortedBy { it.departMinutes }.map { "${it.departureTime}  ${it.chain.joinToString("›")}  从${campus}发车" }
                },
                route = spec.openRoute,
                card = AssistantCard(
                    kind = "school_bus",
                    headline = lines.size.toString(),
                    headlinePrefix = "班次",
                    subtitle = "按发车时间排列",
                    items = lines.sortedBy { it.departMinutes }.map { line ->
                        AssistantCardItem(
                            title = line.departureTime,
                            subtitle = line.chain.joinToString("›"),
                            status = listOf(line.lineName, line.stopRule).filter(String::isNotBlank).joinToString("  ").ifBlank { null },
                            group = line.chain.first(),
                        )
                    },
                ),
            )
        }
        return AssistantOutcome.Success(answer)
    }

    private fun JsonObject.string(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString

    private companion object {
        val CAMPUS_HINT = listOf("磬苑", "龙河", "金寨路", "江淮")
    }
}
