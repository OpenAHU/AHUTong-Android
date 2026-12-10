package com.ahu.ahutong.data.server.model

import androidx.annotation.Keep

@Keep
data class FeatureControlItemDto(
    val enabled: Boolean? = null,
    val reason: String? = null,
)

@Keep
data class FeatureControlResponse(
    val updatedAt: String? = null,
    val features: Map<String, FeatureControlItemDto>? = null,
)

@Keep
data class AppIntegrityResponse(
    val updatedAt: String? = null,
    val minVersionCode: Int? = null,
    val versions: Map<String, List<String>>? = null,
)
