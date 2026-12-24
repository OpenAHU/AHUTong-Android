package com.ahu.ahutong.data.dao

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HomeWidgetDefaultsTest {
    @Test fun `new user classic layout keeps existing entries and pins locker pickup`() {
        assertEquals(8, HomeWidgetDefaults.classic.size)
        assertEquals(listOf("bathroom", "electricity", "locker_pickup"), HomeWidgetDefaults.classic.take(3))
        assertTrue(HomeWidgetDefaults.classic.drop(3).all { it == null })
    }

    @Test fun `radiant default includes locker pickup exactly once within seven slots`() {
        assertEquals(7, HomeWidgetDefaults.radiant.size)
        assertEquals("locker_pickup", HomeWidgetDefaults.radiant.last())
        assertEquals(1, HomeWidgetDefaults.radiant.count { it == HomeWidgetDefaults.LOCKER_WIDGET_ID })
    }
}
