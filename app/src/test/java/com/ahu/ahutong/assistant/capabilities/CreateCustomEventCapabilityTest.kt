package com.ahu.ahutong.assistant.capabilities

import com.ahu.ahutong.assistant.AssistantOutcome
import com.ahu.ahutong.data.xuexiaotong.CustomEvent
import com.google.gson.JsonObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CreateCustomEventCapabilityTest {

    private val saved = mutableListOf<List<CustomEvent>>()
    private var rescheduled = 0

    private fun capability(existing: List<CustomEvent> = emptyList()) = CreateCustomEventCapability(
        events = { existing },
        save = { saved += it },
        reschedule = { rescheduled++ },
        now = { 1_700_000_000_000L },
    )

    private fun args(vararg pairs: Pair<String, String>) = JsonObject().apply {
        pairs.forEach { (key, value) -> addProperty(key, value) }
    }

    @Test
    fun executeWithoutConfirmationIsRejected() = runBlocking {
        val outcome = capability().execute(args("title" to "组会", "date" to "2026-12-05"))

        assertEquals("confirmation_required", (outcome as AssistantOutcome.Failure).code)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun allDayEventSpansTheWholeDayAndReschedulesReminders() = runBlocking {
        val outcome = capability()
            .executeWithSecret(args("title" to "交材料", "date" to "2026-12-05"), null) as AssistantOutcome.Success

        val event = saved.single().single()
        val zone = ZoneId.systemDefault()
        assertEquals(
            LocalDate.of(2026, 12, 5).atTime(LocalTime.MIN).atZone(zone).toInstant().toEpochMilli(),
            event.startTs,
        )
        assertEquals(
            LocalDate.of(2026, 12, 5).atTime(LocalTime.of(23, 59, 59, 999_000_000)).atZone(zone).toInstant().toEpochMilli(),
            event.endTs,
        )
        assertEquals("2026-12-05", event.startDate)
        assertEquals("00:00", event.startTime)
        assertEquals("23:59", event.endTime)
        assertEquals("交材料", event.title)
        assertTrue(event.id.startsWith("event_"))
        assertEquals(1, rescheduled)
        assertTrue(outcome.answer.summary.contains("已添加日程：交材料"))
        assertEquals("xuexiaotong", outcome.answer.route)
    }

    @Test
    fun timedEventKeepsTheGivenTimes() = runBlocking {
        capability().executeWithSecret(
            args("title" to "组会", "date" to "2026-12-05", "time" to "14:00", "end_time" to "15:30"),
            null,
        )

        val event = saved.single().single()
        assertEquals("14:00", event.startTime)
        assertEquals("15:30", event.endTime)
        assertTrue(event.startTs < event.endTs)
    }

    @Test
    fun multiDayEventUsesTheGivenEndDate() = runBlocking {
        val detail = capability().describe(
            args("title" to "集训", "date" to "2026-12-05", "end_date" to "2026-12-07", "time" to "09:00")
        )

        assertEquals("集训 · 12月5日 09:00 至 12月7日 23:59", detail)
    }

    @Test
    fun keepsExistingEventsAndAppendsTheNewOne() = runBlocking {
        val existing = CustomEvent(id = "event_1", title = "旧日程")

        capability(listOf(existing)).executeWithSecret(args("title" to "新日程", "date" to "2026-12-05"), null)

        val list = saved.single()
        assertEquals(2, list.size)
        assertEquals("旧日程", list[0].title)
        assertEquals("新日程", list[1].title)
    }

    @Test
    fun rejectsInvalidArgumentsWithoutWriting() = runBlocking {
        suspend fun code(vararg pairs: Pair<String, String>): String =
            (capability().executeWithSecret(args(*pairs), null) as AssistantOutcome.Failure).code

        assertEquals("invalid_arguments", code("date" to "2026-12-05"))
        assertEquals("invalid_arguments", code("title" to "x", "date" to "12月5日"))
        assertEquals("invalid_arguments", code("title" to "x", "date" to "2026-12-05", "time" to "25:00"))
        assertEquals("invalid_arguments", code("title" to "x", "date" to "2026-12-05", "end_date" to "2026-12-04"))
        assertEquals("invalid_arguments", code("title" to "x".repeat(61), "date" to "2026-12-05"))
        assertTrue(saved.isEmpty())
        assertEquals(0, rescheduled)
    }

    @Test
    fun describeSummarisesWhatWillBeAdded() = runBlocking {
        val capability = capability()

        assertEquals(
            "组会 · 12月5日 14:00–15:30",
            capability.describe(args("title" to "组会", "date" to "2026-12-05", "time" to "14:00", "end_time" to "15:30")),
        )
        assertEquals("交材料 · 12月5日 全天", capability.describe(args("title" to "交材料", "date" to "2026-12-05")))
        assertEquals(null, capability.describe(args("title" to "坏数据", "date" to "明天")))
    }
}
