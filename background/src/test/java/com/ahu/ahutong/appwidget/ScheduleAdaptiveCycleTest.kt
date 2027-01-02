package com.ahu.ahutong.appwidget

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ScheduleAdaptiveCycleTest {

    @Test
    fun `nextCyclicCourseIndex loops cleanly from last item back to zero`() {
        assertEquals(1, ScheduleAdaptiveWidgetProvider.nextCyclicCourseIndex(0, 3))
        assertEquals(2, ScheduleAdaptiveWidgetProvider.nextCyclicCourseIndex(1, 3))
        assertEquals(0, ScheduleAdaptiveWidgetProvider.nextCyclicCourseIndex(2, 3))
        assertEquals(0, ScheduleAdaptiveWidgetProvider.nextCyclicCourseIndex(0, 1))
        assertEquals(0, ScheduleAdaptiveWidgetProvider.nextCyclicCourseIndex(0, 0))
    }

    @Test
    fun `normalizeCourseIndex handles out-of-range and negative persisted values`() {
        assertEquals(0, ScheduleAdaptiveWidgetProvider.normalizeCourseIndex(0, 3))
        assertEquals(2, ScheduleAdaptiveWidgetProvider.normalizeCourseIndex(5, 3))
        assertEquals(2, ScheduleAdaptiveWidgetProvider.normalizeCourseIndex(-1, 3))
        assertEquals(0, ScheduleAdaptiveWidgetProvider.normalizeCourseIndex(7, 1))
    }

    @Test
    fun `electricity widget rendering failure does not starve schedule widgets`() = runBlocking {
        var glanceRendered = false
        var adaptiveRendered = false
        val failures = mutableListOf<String>()
        assertFalse(
            renderWidgetStyles(
                glance = { glanceRendered = true },
                adaptive = { adaptiveRendered = true },
                electricity = { throw IllegalStateException("fixture electricity failure") },
                onFailure = { style, _ -> failures += style }
            )
        )
        assertTrue(glanceRendered)
        assertTrue(adaptiveRendered)
        assertEquals(listOf("electricity"), failures)
    }
}
