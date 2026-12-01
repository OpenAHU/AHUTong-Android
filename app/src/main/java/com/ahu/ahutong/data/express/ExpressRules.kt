package com.ahu.ahutong.data.express

import android.content.Context
import com.ahu.ahutong.R
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 取件码识别规则。全部是数据，不写在代码里：
 * 取件码别名按优先级排列（命中即停），驿站用句式提取，状态黑名单过滤非取件短信。
 */
@Serializable
data class ExpressRules(
    val codeKeys: List<String>,
    val addressKeys: List<String>,
    val companyKeys: List<String>,
    val stationPatterns: List<String>,
    val expressSignals: List<String>,
    val statusBlacklist: List<String>,
    val carriers: List<String>,
    val stationSuffixes: List<String>,
    val stopWords: List<String>,
    val stationVerbs: List<String> = emptyList(),
    val fallbackCodePatterns: List<String> = emptyList(),
    val dedupeWindowMs: Long = 86_400_001L,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        @Volatile
        private var cached: ExpressRules? = null

        fun fromJson(text: String): ExpressRules = json.decodeFromString(text)

        fun load(context: Context): ExpressRules = cached ?: fromJson(
            context.resources.openRawResource(R.raw.express_rules).bufferedReader().use { it.readText() }
        ).also { cached = it }
    }
}
