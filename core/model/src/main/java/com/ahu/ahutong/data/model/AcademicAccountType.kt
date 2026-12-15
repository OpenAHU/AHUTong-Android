package com.ahu.ahutong.data.model

enum class AcademicAccountType { UNDERGRADUATE, POSTGRADUATE }

/** One policy shared by navigation, home shortcuts and background academic work. */
object AcademicFeatureAccess {
    // Schedule and grades are shared destinations backed by GMIS for graduates.
    val undergraduateRoutes = setOf("exam", "exam_prediction", "evaluation", "free_classroom", "info")
    val postgraduateHiddenRoutes = undergraduateRoutes + "xuexiaotong"

    fun allowsRoute(type: AcademicAccountType?, route: String?): Boolean =
        type != AcademicAccountType.POSTGRADUATE ||
            route?.substringBefore('?') !in postgraduateHiddenRoutes
}
