package com.ahu.ahutong.data.crawler.login

import com.ahu.ahutong.data.api.AHUCookieJar
import com.franmontiel.persistentcookiejar.cache.SetCookieCache
import com.franmontiel.persistentcookiejar.persistence.CookiePersistor
import kotlin.test.Test
import kotlin.test.assertEquals
import okhttp3.Cookie

class AcademicPortalCookiesTest {

    private class MemoryPersistor : CookiePersistor {
        private val cookies = mutableMapOf<String, Cookie>()
        override fun loadAll(): List<Cookie> = cookies.values.toList()
        override fun saveAll(cookies: Collection<Cookie>) {
            cookies.forEach { this.cookies[key(it)] = it }
        }
        override fun removeAll(cookies: Collection<Cookie>) {
            cookies.forEach { this.cookies.remove(key(it)) }
        }
        override fun clear() = cookies.clear()
        private fun key(cookie: Cookie) = "${cookie.name}|${cookie.domain}|${cookie.path}"
    }

    private fun jar() = AHUCookieJar(SetCookieCache(), MemoryPersistor())

    private fun cookie(host: String, name: String, path: String) = Cookie.Builder().name(name).value("v")
        .hostOnlyDomain(host).path(path).secure().expiresAt(System.currentTimeMillis() + 60_000L).build()

    private fun names(jar: AHUCookieJar) =
        jar.allCookies.map { "${it.domain}${it.path}:${it.name}" }.toSet()

    @Test
    fun `a host root url never reaches cookies stored under a deeper path`() {
        val jar = jar()
        jar.addCookie(cookie(AcademicPortalCookies.CAS_HOST, "CASTGC", "/cas"))
        jar.addCookie(cookie(AcademicPortalCookies.CAS_HOST, "Language", "/"))
        jar.addCookie(cookie(AcademicPortalCookies.UNDERGRADUATE_HOST, "__pstsid__", "/student"))

        jar.clearCookiesForUrl("https://${AcademicPortalCookies.CAS_HOST}/")
        jar.clearCookiesForUrl("https://${AcademicPortalCookies.UNDERGRADUATE_HOST}/")

        assertEquals(
            setOf(
                "${AcademicPortalCookies.CAS_HOST}/cas:CASTGC",
                "${AcademicPortalCookies.UNDERGRADUATE_HOST}/student:__pstsid__"
            ),
            names(jar)
        )
    }

    @Test
    fun `clear drops every cookie of one host whatever its path and spares the others`() {
        val jar = jar()
        listOf(
            cookie(AcademicPortalCookies.UNDERGRADUATE_HOST, "SESSION", "/"),
            cookie(AcademicPortalCookies.UNDERGRADUATE_HOST, "__pstsid__", "/student"),
            cookie(AcademicPortalCookies.CAS_HOST, "CASTGC", "/cas"),
            cookie(AcademicPortalCookies.CAS_HOST, "JSESSIONID", "/cas/login"),
            cookie(AcademicPortalCookies.CAS_HOST, "Language", "/"),
            cookie(AcademicPortalCookies.GMIS_HOST, "ASP.NET_SessionId", "/gmis5"),
            cookie("adwmh.ahu.edu.cn", "JSESSIONID", "/")
        ).forEach(jar::addCookie)

        AcademicPortalCookies.clear(AcademicPortalCookies.UNDERGRADUATE_HOST, jar)

        assertEquals(
            setOf(
                "${AcademicPortalCookies.CAS_HOST}/cas:CASTGC",
                "${AcademicPortalCookies.CAS_HOST}/cas/login:JSESSIONID",
                "${AcademicPortalCookies.CAS_HOST}/:Language",
                "${AcademicPortalCookies.GMIS_HOST}/gmis5:ASP.NET_SessionId",
                "adwmh.ahu.edu.cn/:JSESSIONID"
            ),
            names(jar)
        )

        AcademicPortalCookies.clear(AcademicPortalCookies.CAS_HOST, jar)
        AcademicPortalCookies.clear(AcademicPortalCookies.GMIS_HOST, jar)
        assertEquals(setOf("adwmh.ahu.edu.cn/:JSESSIONID"), names(jar))

        // An empty host is a no-op, so a retry may clear again safely.
        AcademicPortalCookies.clear(AcademicPortalCookies.CAS_HOST, jar)
        assertEquals(setOf("adwmh.ahu.edu.cn/:JSESSIONID"), names(jar))
    }
}
