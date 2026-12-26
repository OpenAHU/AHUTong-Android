package com.ahu.ahutong.data.network

import com.ahu.ahutong.data.crawler.net.SessionExpiryHook
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class CampusRustTransportTest {

    @Before
    fun setUp() {
        CampusRustTransportRegistry.reset()
    }

    @After
    fun tearDown() {
        CampusRustTransportRegistry.reset()
    }

    @Test
    fun `campus host policy matches all school hosts and excludes non-campus hosts`() {
        val allowed = listOf(
            "jw.ahu.edu.cn",
            "adwmh.ahu.edu.cn",
            "ycard.ahu.edu.cn",
            "one.ahu.edu.cn",
            "wvpn.ahu.edu.cn",
            "gmis.ahu.edu.cn",
            "kqcard.ahu.edu.cn",
            "mail.stu.ahu.edu.cn",
            "entryhz.qiye.163.com",
            "www.ahu.edu.cn",
            "ahu.edu.cn",
            "JW.AHU.EDU.CN."
        )
        allowed.forEach { host ->
            assertTrue("expected campus host: $host", CampusHostPolicy.isCampusHost(host))
        }

        val excluded = listOf(
            "127.0.0.1",
            "localhost",
            "openahu.org",
            "openahu.muxyang.com",
            "evil-ahu.edu.cn",
            "ahu.edu.cn.evil.com",
            "passport2.chaoxing.com",
            "changjiang.yuketang.cn",
            "api.deepseek.com"
        )
        excluded.forEach { host ->
            assertFalse("expected non-campus host: $host", CampusHostPolicy.isCampusHost(host))
        }
    }

    @Test
    fun `campus client routes school requests through Rust transport with cookie isolation`() {
        val sharedJar = InMemoryCookieJar()
        val isolatedJar = InMemoryCookieJar()
        val captured = mutableListOf<CampusTransportRequest>()

        CampusRustTransportRegistry.install(
            transport = CampusRustTransport { req ->
                captured += req
                CampusTransportResponse(
                    statusCode = 200,
                    finalUrl = req.url,
                    headers = listOf(
                        "Content-Type" to "application/json",
                        "Set-Cookie" to "SESSION=fresh123; Path=/; Secure; HttpOnly"
                    ),
                    body = """{"ok":true}""".toResponseBody("application/json".toMediaType())
                )
            },
            sharedCookieJarMatcher = { it === sharedJar }
        )

        val sharedClient = AhuHttp.plain(captureDiagnostics = false)
            .addNetworkInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("X-Requested-With", "XMLHttpRequest")
                        .build()
                )
            }
            .campusCookies(sharedJar)
            .buildCampus()

        sharedClient.newCall(Request.Builder().url("https://adwmh.ahu.edu.cn/xzxcard/yue").build())
            .execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("""{"ok":true}""", resp.body?.string())
            }

        assertEquals(1, captured.size)
        assertTrue(captured[0].syncSharedCookies)
        assertTrue(captured[0].headers.any { it.first == "X-Requested-With" && it.second == "XMLHttpRequest" })
        assertEquals(1, sharedJar.cookies.size)
        assertEquals("fresh123", sharedJar.cookies.first().value)

        // Isolated jar (e.g. StudentMail / GraduateWidget) never marks syncSharedCookies = true.
        val isolatedClient = AhuHttp.plain(captureDiagnostics = false)
            .cookieJar(isolatedJar)
            .buildCampus()
        isolatedClient.newCall(Request.Builder().url("https://mail.stu.ahu.edu.cn/js6/s").build())
            .execute().use { resp ->
                assertEquals(200, resp.code)
            }
        assertEquals(2, captured.size)
        assertFalse(captured[1].syncSharedCookies)
        assertEquals(1, isolatedJar.cookies.size)
    }

    @Test
    fun `campus client handles AutoLoginInterceptor 302 to CAS and TokenAuthenticator retry via Rust`() {
        val jar = InMemoryCookieJar()
        jar.cookies += Cookie.Builder()
            .name("JSESSIONID")
            .value("stale")
            .hostOnlyDomain("jw.ahu.edu.cn")
            .path("/")
            .build()
        val seenCookies = mutableListOf<String?>()
        val attempts = AtomicInteger(0)
        val refreshCount = AtomicInteger(0)

        CampusRustTransportRegistry.install(
            transport = CampusRustTransport { req ->
                seenCookies += req.headers.firstOrNull { it.first.equals("Cookie", ignoreCase = true) }?.second
                val attempt = attempts.incrementAndGet()
                if (attempt == 1) {
                    CampusTransportResponse(
                        statusCode = 302,
                        finalUrl = req.url,
                        headers = listOf("Location" to "https://one.ahu.edu.cn/cas/login?service=https://jw.ahu.edu.cn/student/home"),
                        body = ByteArray(0).toResponseBody(null)
                    )
                } else {
                    CampusTransportResponse(
                        statusCode = 200,
                        finalUrl = req.url,
                        headers = listOf("Content-Type" to "application/json"),
                        body = """{"weekIndex":5}""".toResponseBody("application/json".toMediaType())
                    )
                }
            },
            sharedCookieJarMatcher = { it === jar }
        )

        val hook = object : SessionExpiryHook {
            override suspend fun refresh(observedGeneration: Long): Boolean {
                refreshCount.incrementAndGet()
                jar.cookies.clear()
                jar.cookies += Cookie.Builder()
                    .name("JSESSIONID")
                    .value("fresh")
                    .hostOnlyDomain("jw.ahu.edu.cn")
                    .path("/")
                    .build()
                return true
            }

            override suspend fun onExpired(observedGeneration: Long) {
                fail("refresh succeeded; session must not expire")
            }
        }

        val client = AhuHttp.plain(captureDiagnostics = false)
            .campusAutoLogin(SessionRefreshCoordinator.Scope.ACADEMIC)
            .campusSessionRefresh(hook)
            .campusCookies(jar)
            .buildCampus()

        client.newCall(Request.Builder().url("https://jw.ahu.edu.cn/student/home/get-current-teach-week").build())
            .execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("""{"weekIndex":5}""", resp.body?.string())
            }

        assertEquals(2, attempts.get())
        assertEquals(1, refreshCount.get())
        assertEquals(listOf("JSESSIONID=stale", "JSESSIONID=fresh"), seenCookies)
    }

    @Test
    fun `campus client follows redirects and strips auth headers across origins`() {
        val seen = mutableListOf<CampusTransportRequest>()
        CampusRustTransportRegistry.install(
            transport = CampusRustTransport { req ->
                seen += req
                if (req.url == "https://jw.ahu.edu.cn/student/for-std/grade/sheet") {
                    CampusTransportResponse(
                        statusCode = 302,
                        finalUrl = req.url,
                        headers = listOf("Location" to "https://one.ahu.edu.cn/tp_up/view?m=up"),
                        body = ByteArray(0).toResponseBody(null)
                    )
                } else {
                    CampusTransportResponse(
                        statusCode = 200,
                        finalUrl = req.url,
                        headers = listOf("Content-Type" to "text/html"),
                        body = "ok".toResponseBody("text/html".toMediaType())
                    )
                }
            },
            sharedCookieJarMatcher = { false }
        )

        val client = AhuHttp.plain(captureDiagnostics = false, followRedirects = true).buildCampus()
        val req = Request.Builder()
            .url("https://jw.ahu.edu.cn/student/for-std/grade/sheet")
            .header("Authorization", "Bearer secret")
            .build()

        client.newCall(req).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals("https://one.ahu.edu.cn/tp_up/view?m=up", resp.request.url.toString())
            assertEquals("ok", resp.body?.string())
        }

        assertEquals(2, seen.size)
        assertTrue(seen[0].headers.any { it.first == "Authorization" })
        assertFalse(seen[1].headers.any { it.first == "Authorization" })
    }

    @Test
    fun `direct connection guard blocks campus requests when buildCampus was omitted`() {
        CampusRustTransportRegistry.install(
            transport = CampusRustTransport { error("should not be called without buildCampus") },
            sharedCookieJarMatcher = { false },
            requireRustForCampusHosts = true
        )

        val rawClient = AhuHttp.plain(captureDiagnostics = false).build()
        try {
            rawClient.newCall(Request.Builder().url("https://jw.ahu.edu.cn/student/home").build())
                .execute()
                .close()
            fail("Expected direct campus request without buildCampus() to be rejected")
        } catch (expected: IOException) {
            assertTrue(
                "unexpected error: ${expected.message}",
                expected.message?.contains("Direct Android HTTP connection to campus host") == true
            )
        }
    }

    @Test
    fun `non-campus localhost requests bypass Rust transport`() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("local-ok"))
        server.start()
        try {
            CampusRustTransportRegistry.install(
                transport = CampusRustTransport { error("localhost must not use campus transport") },
                sharedCookieJarMatcher = { false },
                requireRustForCampusHosts = true
            )

            val client = AhuHttp.plain(captureDiagnostics = false).buildCampus()
            client.newCall(Request.Builder().url(server.url("/health")).build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals("local-ok", resp.body?.string())
            }
        } finally {
            server.shutdown()
        }
    }

    private class InMemoryCookieJar : CookieJar {
        val cookies = mutableListOf<Cookie>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            this.cookies.addAll(cookies)
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> =
            cookies.filter { it.matches(url) }
    }
}
