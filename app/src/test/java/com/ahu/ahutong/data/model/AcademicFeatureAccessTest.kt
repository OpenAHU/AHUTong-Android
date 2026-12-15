package com.ahu.ahutong.data.model

import com.ahu.ahutong.ui.screen.main.home.HomeWidgetRegistry
import org.junit.Assert.*
import org.junit.Test

class AcademicFeatureAccessTest {
    @Test fun graduateCannotOpenAnyUndergraduateAcademicRoute() {
        for (route in listOf("exam", "exam_prediction", "evaluation", "free_classroom", "info")) {
            assertFalse(route, AcademicFeatureAccess.allowsRoute(AcademicAccountType.POSTGRADUATE, route))
            assertFalse(route, AcademicFeatureAccess.allowsRoute(AcademicAccountType.POSTGRADUATE, "$route?source=deeplink"))
            assertTrue(route, AcademicFeatureAccess.allowsRoute(AcademicAccountType.UNDERGRADUATE, route))
        }
    }

    @Test fun sharedCampusServicesRemainAvailable() {
        for (route in listOf("home", "schedule", "grade", "tools", "settings", "bathroom_deposit", "electricity_pay",
            "card_balance_deposit", "network_recharge", "lost_found", "phone_book", "weather",
            "school_calendar", "repository")) {
            assertTrue(route, AcademicFeatureAccess.allowsRoute(AcademicAccountType.POSTGRADUATE, route))
        }
    }

    @Test fun graduateCannotOpenChaoxingButUndergraduateCan() {
        assertFalse(AcademicFeatureAccess.allowsRoute(AcademicAccountType.POSTGRADUATE, "xuexiaotong"))
        assertFalse(AcademicFeatureAccess.allowsRoute(AcademicAccountType.POSTGRADUATE, "xuexiaotong?source=deeplink"))
        assertTrue(AcademicFeatureAccess.allowsRoute(AcademicAccountType.UNDERGRADUATE, "xuexiaotong"))
    }

    @Test fun allHomeThemesAndWidgetLibrariesExcludeUndergraduateShortcuts() {
        val graduate = HomeWidgetRegistry.availableWidgets(undergraduateEnabled = false)
        assertTrue(graduate.none { it.route in AcademicFeatureAccess.postgraduateHiddenRoutes })
        assertTrue(graduate.any { it.route == "bathroom_deposit" })
        assertTrue(graduate.any { it.route == "grade" })
        val undergraduate = HomeWidgetRegistry.availableWidgets(undergraduateEnabled = true)
        assertTrue(undergraduate.any { it.route == "grade" })
        assertTrue(undergraduate.any { it.route == "exam" })
    }
}
