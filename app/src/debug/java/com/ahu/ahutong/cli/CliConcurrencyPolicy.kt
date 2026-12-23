package com.ahu.ahutong.cli

import com.google.gson.JsonObject

/** Audited queries only. READ/!write metadata alone does not prove concurrency safety. */
internal object CliConcurrencyPolicy {
    private val queries = setOf(
        "status", "get_schedule", "get_grades", "get_exams", "get_balance", "get_bills",
        "get_electricity", "get_attendance", "get_program_completion", "get_weather",
        "get_phone_book", "get_lost_found"
    )

    fun commands(): List<String> = queries.sorted()

    fun allows(request: JsonObject): Boolean {
        // Prepare, credentials, malformed/unknown protocol fields fail closed.
        if (request.keySet().any { it !in setOf("version", "command", "arguments") }) return false
        val command = request.get("command")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
        val version = request.get("version")?.takeIf { it.isJsonPrimitive }?.asJsonPrimitive
        return command?.isString == true && command.asString in queries &&
            version?.isNumber == true && version.toString() == "1" &&
            (!request.has("arguments") || request.get("arguments").isJsonObject)
    }
}
