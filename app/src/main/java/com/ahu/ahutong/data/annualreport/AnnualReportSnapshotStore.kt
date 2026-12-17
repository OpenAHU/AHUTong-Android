package com.ahu.ahutong.data.annualreport

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 聚合结果的本地快照：`filesDir/annual_report/<年份>-<档案>.json`，当天有效。
 *
 * 里面是本人的消费与考勤统计：不写日志；应用的 allowBackup 已全局关闭，不会进备份。
 */
@Singleton
class AnnualReportSnapshotStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true }

    private fun file(year: Int, profileKey: String): File =
        File(File(context.filesDir, DIRECTORY), "$year-${profileKey.replace(unsafeChars, "_")}.json")

    fun read(year: Int, profileKey: String, today: LocalDate): AnnualReportPayload? {
        val text = runCatching { file(year, profileKey).takeIf(File::exists)?.readText() }.getOrNull() ?: return null
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        // 口径变了，当天的旧快照也作废
        val version = root["version"]?.jsonPrimitive?.content?.toIntOrNull()
        if (version != FORMAT_VERSION) return null
        val savedAt = runCatching { LocalDate.parse(root["savedAt"]?.jsonPrimitive?.content) }.getOrNull()
        if (savedAt != today) return null
        val payload = runCatching { json.decodeFromJsonElement(AnnualReportPayload.serializer(), root["payload"]!!) }.getOrNull()
        return payload
    }

    fun write(year: Int, profileKey: String, payload: AnnualReportPayload, today: LocalDate) {
        val target = file(year, profileKey)
        val body = JsonObject(
            mapOf(
                "version" to JsonPrimitive(FORMAT_VERSION),
                "savedAt" to JsonPrimitive(today.toString()),
                "payload" to AnnualReportJson.json.encodeToJsonElement(AnnualReportPayload.serializer(), payload)
            )
        )
        runCatching {
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, target.name + ".tmp")
            temp.writeText(body.toString())
            if (!temp.renameTo(target)) {
                target.delete()
                temp.renameTo(target)
            }
        }
    }

    private companion object {
        const val DIRECTORY = "annual_report"
        /** 聚合口径每次变动加一，旧快照随之作废。 */
        const val FORMAT_VERSION = 7
        val unsafeChars = Regex("[^A-Za-z0-9._-]")
    }
}
