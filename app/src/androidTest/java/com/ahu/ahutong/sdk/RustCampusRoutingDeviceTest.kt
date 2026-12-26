package com.ahu.ahutong.sdk

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ahu.ahutong.data.network.AhuHttp
import com.ahu.ahutong.data.network.CampusTransportRequest
import com.google.gson.JsonParser
import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the native Rust SDK campus routing pipeline on real Android hardware without requiring
 * user credentials or mutating campus account state.
 */
@RunWith(AndroidJUnit4::class)
class RustCampusRoutingDeviceTest {

    @Test
    fun rustBridgeStartsLoopbackServerExposesAllCampusEndpointsAndEnforcesDirectGuard() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertTrue("RustCampusBridge must be installed in AHUApplication", RustCampusBridge.isInstalled())
        assertTrue("ensureLocalServerReady must load libahutong_rs.so and start Axum server", RustCampusBridge.ensureLocalServerReady(ctx))
        assertTrue("Rust native library must be loaded", RustSDK.isNativeLoaded())

        val client = LocalServiceClient.getInstance()
        assertNotNull("LocalServiceClient must be initialized", client)

        runBlocking {
            assertTrue("Loopback /health must succeed", client!!.health())
            val endpointsJson = client.getEndpoints().getOrThrow()
            val root = JsonParser.parseString(endpointsJson).asJsonObject
            listOf(
                "jwxt", "evaluation", "one", "wvpn", "adwmh",
                "ycard", "gmis", "kqcard", "mail", "notice"
            ).forEach { group ->
                assertTrue("Expected Rust endpoint catalog group: $group", root.has(group))
            }
        }

        // Loopback /campus/execute must reject non-campus hosts inside Rust SDK.
        try {
            client!!.executeCampus(
                CampusTransportRequest(
                    method = "GET",
                    url = "https://example.com/",
                    headers = emptyList(),
                    body = null
                )
            )
            fail("Expected Rust /campus/execute to reject non-campus host")
        } catch (expected: IOException) {
            assertTrue(
                "Expected campus allowlist rejection, got: ${expected.message}",
                expected.message?.contains("non-campus", ignoreCase = true) == true
            )
        }

        // Direct Android OkHttp client without buildCampus() must be blocked for campus hosts.
        val plainClient = AhuHttp.plain(captureDiagnostics = false).build()
        try {
            plainClient.newCall(Request.Builder().url("https://jw.ahu.edu.cn/student/home").build())
                .execute()
                .close()
            fail("Expected CampusDirectConnectionGuard to block direct Android socket to jw.ahu.edu.cn")
        } catch (expected: IOException) {
            assertTrue(
                "Expected direct guard rejection, got: ${expected.message}",
                expected.message?.contains("Direct Android HTTP connection to campus host") == true
            )
        }

        // JNI v3 methods must be bound and enforce allowlist / cookie clearing cleanly.
        val jniRes = RustSDK.campusRequestSafe(
            """{"method":"GET","url":"https://example.com/","headers":[],"follow_redirects":false,"cookie_mode":"none","sync_shared_cookies":false,"timeout_ms":5000}""",
            null
        ).getOrThrow()
        assertTrue(
            "JNI v3 campusRequest must enforce campus host allowlist, got: $jniRes",
            jniRes.contains("non-campus", ignoreCase = true)
        )
        assertTrue(
            "JNI v3 clearCookiesForHost must be registered and succeed",
            RustSDK.clearCookiesForHostSafe("jw.ahu.edu.cn")
        )
    }
}
