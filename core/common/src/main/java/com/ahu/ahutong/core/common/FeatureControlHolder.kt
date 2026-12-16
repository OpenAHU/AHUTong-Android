package com.ahu.ahutong.core.common

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object FeatureControlKeys {
    const val CARD_RECHARGE = "card_recharge"
    const val ELECTRICITY_PAY = "electricity_pay"
    const val BATHROOM_DEPOSIT = "bathroom_deposit"
    const val NETWORK_RECHARGE = "network_recharge"
    const val CAMPUS_BILLING = "campus_billing"
    const val TEACHING_EVALUATION = "teaching_evaluation"
    const val AI_ASSISTANT = "ai_assistant"
    /** 年度报告入口：上线前云端不下发这个键，入口隐藏；下发 true 才显示。 */
    const val ANNUAL_REPORT = "annual_report"
}

data class FeatureControlDecision(
    val enabled: Boolean = true,
    val reason: String = "",
) {
    fun displayReason(): String = reason.trim().ifEmpty { "该功能暂不可用，请稍后再试" }
}

/**
 * Process-wide cloud feature switch holder (circuit breaker).
 * Defaults to enabled for any unconfigured key; backed by persisted snapshot on startup.
 */
object FeatureControlHolder {
    private val _switches = MutableStateFlow<Map<String, FeatureControlDecision>>(emptyMap())
    val switches: StateFlow<Map<String, FeatureControlDecision>> = _switches.asStateFlow()

    fun update(next: Map<String, FeatureControlDecision>) {
        _switches.value = next
    }

    fun decision(key: String): FeatureControlDecision {
        return _switches.value[key] ?: FeatureControlDecision(enabled = true)
    }

    fun isEnabled(key: String): Boolean = decision(key).enabled
}
