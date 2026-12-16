package com.ahu.ahutong.data.annualreport

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 模型必须和契约样例严丝合缝。版本 1 的三份联调数据：读进来后，样例里的每个键都原样写回
 * （版本 2 只增不改，新键不在样例里，属于预期）。
 */
class AnnualReportPayloadJsonTest {

    private val lenient = Json { ignoreUnknownKeys = false }

    private fun resource(name: String): String =
        javaClass.getResourceAsStream("/$name")!!.bufferedReader(Charsets.UTF_8).readText()

    /** 契约里 0 与 0.0 是同一个数：比较前把所有数字统一成去掉尾零的十进制。 */
    private fun canonical(element: JsonElement): JsonElement = when (element) {
        is JsonObject -> JsonObject(element.mapValues { canonical(it.value) })
        is JsonArray -> JsonArray(element.map(::canonical))
        is JsonPrimitive ->
            if (element.isString || element is JsonNull || element.booleanOrNull != null) element
            else JsonPrimitive(element.content.toBigDecimal().stripTrailingZeros().toPlainString())
    }

    /** [expected] 的每个键都要在 [actual] 里以相同的值出现；对象递归，数组逐项。 */
    private fun assertContains(expected: JsonElement, actual: JsonElement, path: String) {
        when (expected) {
            is JsonObject -> {
                assertTrue(actual is JsonObject, "$path 应为对象")
                for ((key, value) in expected) {
                    val found = actual[key]
                    assertTrue(found != null, "$path.$key 缺失")
                    assertContains(value, found, "$path.$key")
                }
            }
            is JsonArray -> {
                assertTrue(actual is JsonArray, "$path 应为数组")
                assertEquals(expected.size, actual.size, "$path 的长度")
                expected.indices.forEach { assertContains(expected[it], actual[it], "$path[$it]") }
            }
            else -> assertEquals(expected, actual, path)
        }
    }

    @Test
    fun `every key of the three v1 mock payloads survives a round trip`() {
        for (name in listOf("mock-normal.json", "mock-empty.json", "mock-extreme.json")) {
            val original = canonical(lenient.parseToJsonElement(resource(name)))

            val payload = AnnualReportJson.decode(resource(name))
            assertEquals(1, payload.schemaVersion, name)
            val encoded = canonical(lenient.parseToJsonElement(AnnualReportJson.encode(payload)))

            assertContains(original, encoded, name)
        }
    }

    @Test
    fun `an empty report carries every v1 value of the empty mock plus the new null objects`() {
        val encoded = canonical(lenient.parseToJsonElement(AnnualReportJson.encode(AnnualReportBuilder(2026).build())))
            as JsonObject

        // 版本号必然不同，其余 v1 键值逐一保留
        val expected = JsonObject(canonical(lenient.parseToJsonElement(resource("mock-empty.json"))) as JsonObject).toMutableMap()
        expected.remove("schemaVersion")
        assertContains(JsonObject(expected), encoded, "payload")
        assertEquals(JsonNull, encoded["activity"])
        assertEquals(JsonNull, encoded["fullestDay"])
        assertEquals(JsonNull, encoded["wallet"])
        assertEquals(JsonNull, encoded["dinner"])
        assertEquals(JsonNull, encoded["classDays"])
        assertEquals(JsonNull, encoded["personaCode"])
        assertEquals(2, (encoded["schemaVersion"] as JsonPrimitive).content.toInt())
    }

    @Test
    fun `the payload carries exactly the keys of schema version 2`() {
        val keys = (lenient.parseToJsonElement(AnnualReportJson.encode(AnnualReportBuilder(2026).build())) as JsonObject).keys

        assertEquals(
            setOf(
                "schemaVersion", "year", "timezone", "scenes", "coverage", "missingSources", "persona",
                "bill", "meals", "breakfast", "breakfastEarly", "extremes", "window", "exam", "attendance", "punch",
                "timetable", "activity", "fullestDay", "wallet", "dinner", "classDays", "personaCode"
            ),
            keys
        )
    }
}
