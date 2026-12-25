package com.ahu.ahutong.sdk

import com.ahu.ahutong.data.network.CampusCookieMode
import com.ahu.ahutong.data.network.CampusTransportRequest
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LocalServiceCampusExecuteTest {

    @Test
    fun `executeCampus sends encoded metadata and preserves binary body and multi-value headers`() {
        val server = MockWebServer()
        val respHeadersJson = JsonArray().apply {
            add(JsonArray().apply { add("Content-Type"); add("image/jpeg") })
            add(JsonArray().apply { add("Set-Cookie"); add("A=1; Path=/") })
            add(JsonArray().apply { add("Set-Cookie"); add("B=2; Path=/student") })
        }.toString()
        val binaryPayload = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x00, 0x42)

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("X-AHUTong-Campus-Status", "200")
                .addHeader(
                    "X-AHUTong-Campus-Url",
                    Base64.getEncoder().encodeToString("https://adwmh.ahu.edu.cn/remind/authcode".toByteArray(StandardCharsets.UTF_8))
                )
                .addHeader(
                    "X-AHUTong-Campus-Headers",
                    Base64.getEncoder().encodeToString(respHeadersJson.toByteArray(StandardCharsets.UTF_8))
                )
                .addHeader("X-AHUTong-Campus-Content-Length", binaryPayload.size.toString())
                .setBody(Buffer().write(binaryPayload))
        )
        server.start()
        try {
            val client = LocalServiceClient(server.url("").toString().trimEnd('/'), "tok-123")
            val response = client.executeCampus(
                CampusTransportRequest(
                    method = "POST",
                    url = "https://adwmh.ahu.edu.cn/remind/authcode",
                    headers = listOf("X-Requested-With" to "XMLHttpRequest"),
                    body = "abc".toRequestBody("text/plain".toMediaType()),
                    followRedirects = false,
                    cookieMode = CampusCookieMode.STATELESS,
                    syncSharedCookies = true,
                    readTimeoutMs = 15_000L
                )
            )

            assertEquals(200, response.statusCode)
            assertEquals("https://adwmh.ahu.edu.cn/remind/authcode", response.finalUrl)
            assertEquals("image/jpeg", response.body.contentType()?.toString())
            assertEquals(binaryPayload.size.toLong(), response.body.contentLength())
            assertArrayEquals(binaryPayload, response.body.use { it.bytes() })
            val setCookies = response.headers.filter { it.first == "Set-Cookie" }
            assertEquals(2, setCookies.size)

            val recorded = server.takeRequest()
            assertEquals("/campus/execute", recorded.path)
            assertEquals("tok-123", recorded.getHeader("X-AHUTONG-TOKEN"))
            assertEquals("abc", recorded.body.readUtf8())
            val metaB64 = recorded.getHeader("X-AHUTong-Campus-Request")!!
            val meta = JsonParser.parseString(
                String(Base64.getDecoder().decode(metaB64), StandardCharsets.UTF_8)
            ).asJsonObject
            assertEquals("POST", meta.get("method").asString)
            assertEquals("https://adwmh.ahu.edu.cn/remind/authcode", meta.get("url").asString)
            assertEquals("stateless", meta.get("cookie_mode").asString)
            assertTrue(meta.get("sync_shared_cookies").asBoolean)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `executeCampus maps Rust timeout errors to SocketTimeoutException`() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody("""{"error":"campus request failed for jw.ahu.edu.cn: operation timed out"}""")
        )
        server.start()
        try {
            val client = LocalServiceClient(server.url("").toString().trimEnd('/'), "tok-123")
            try {
                client.executeCampus(
                    CampusTransportRequest(
                        method = "GET",
                        url = "https://jw.ahu.edu.cn/student/home",
                        headers = emptyList(),
                        body = null
                    )
                )
                fail("Expected SocketTimeoutException")
            } catch (expected: SocketTimeoutException) {
                assertTrue(expected.message?.contains("timed out") == true)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `executeCampus maps non-timeout Rust errors to IOException`() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(500)
                .setBody("""{"error":"non-campus host rejected by Rust SDK: example.com"}""")
        )
        server.start()
        try {
            val client = LocalServiceClient(server.url("").toString().trimEnd('/'), "tok-123")
            try {
                client.executeCampus(
                    CampusTransportRequest(
                        method = "GET",
                        url = "https://example.com/",
                        headers = emptyList(),
                        body = null
                    )
                )
                fail("Expected IOException")
            } catch (expected: IOException) {
                assertTrue(expected.message?.contains("non-campus host") == true)
            }
        } finally {
            server.shutdown()
        }
    }
}
