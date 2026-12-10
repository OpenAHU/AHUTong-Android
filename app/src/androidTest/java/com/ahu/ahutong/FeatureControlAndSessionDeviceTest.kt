package com.ahu.ahutong

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ahu.ahutong.core.common.FeatureControlDecision
import com.ahu.ahutong.core.common.FeatureControlHolder
import com.ahu.ahutong.core.common.FeatureControlKeys
import com.ahu.ahutong.data.announcement.Announcement
import com.ahu.ahutong.data.api.AHUCookieJar
import com.ahu.ahutong.data.config.FeatureControlManager
import com.ahu.ahutong.data.config.StartupConfigSync
import com.ahu.ahutong.sdk.RustSDK
import com.franmontiel.persistentcookiejar.cache.SetCookieCache
import com.franmontiel.persistentcookiejar.persistence.CookiePersistor
import okhttp3.Cookie
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FeatureControlAndSessionDeviceTest {

    @After
    fun tearDown() {
        FeatureControlHolder.update(emptyMap())
    }

    @Test
    fun mandatoryAnnouncementContractEnforcesSecondsAndStrictAck() {
        val mandatory = Announcement(
            id = "20261210-abc123",
            type = "mandatory",
            title = "测试强制公告",
            body = "必须完整阅读后才能关闭",
            requireReadSeconds = 8,
            strictAck = false,
        )
        assertEquals(8, mandatory.effectiveReadSeconds)
        assertTrue(mandatory.isStrictAck)

        val general = Announcement(
            id = "20261210-def456",
            type = "general",
            title = "一般公告",
            body = "可自由关闭",
            requireReadSeconds = 0,
            strictAck = false,
        )
        assertEquals(0, general.effectiveReadSeconds)
        assertFalse(general.isStrictAck)
    }

    @Test
    fun featureControlRestoresPersistedSnapshotOfflineAndDefaultsEnabled() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ctx.getSharedPreferences("feature_control_cache", Context.MODE_PRIVATE)
        prefs.edit()
            .putString(
                "snapshot_json",
                """{"updatedAt":"2026-12-10T12:00:00Z","features":{"card_recharge":{"enabled":false,"reason":"一卡通临时维护"},"electricity_pay":{"enabled":false,"reason":"电控升级中"}}}"""
            )
            .commit()

        FeatureControlHolder.update(emptyMap())
        FeatureControlManager.loadCached(ctx)

        assertFalse(FeatureControlHolder.isEnabled(FeatureControlKeys.CARD_RECHARGE))
        assertEquals("一卡通临时维护", FeatureControlHolder.decision(FeatureControlKeys.CARD_RECHARGE).displayReason())
        assertFalse(FeatureControlHolder.isEnabled(FeatureControlKeys.ELECTRICITY_PAY))
        assertEquals("电控升级中", FeatureControlHolder.decision(FeatureControlKeys.ELECTRICITY_PAY).displayReason())
        // Unconfigured features default to enabled
        assertTrue(FeatureControlHolder.isEnabled(FeatureControlKeys.NETWORK_RECHARGE))
        assertTrue(FeatureControlHolder.isEnabled(FeatureControlKeys.BATHROOM_DEPOSIT))

        prefs.edit().clear().commit()
    }

    @Test
    fun cookieJarDeduplicatesHostOnlyAndDomainCookies() {
        val inMemory = mutableListOf<Cookie>()
        val persistor = object : CookiePersistor {
            override fun loadAll(): MutableList<Cookie> = inMemory.toMutableList()
            override fun saveAll(cookies: MutableCollection<Cookie>) { inMemory.addAll(cookies) }
            override fun removeAll(cookies: MutableCollection<Cookie>) { inMemory.removeAll(cookies.toSet()) }
            override fun clear() { inMemory.clear() }
        }
        val jar = AHUCookieJar(SetCookieCache(), persistor)
        val url = "https://jw.ahu.edu.cn/student/home".toHttpUrl()

        val hostOnly = Cookie.Builder()
            .name("JSESSIONID")
            .value("OLD_SESSION")
            .hostOnlyDomain("jw.ahu.edu.cn")
            .path("/")
            .build()
        jar.saveFromResponse(url, listOf(hostOnly))

        val domainCookie = Cookie.Builder()
            .name("JSESSIONID")
            .value("NEW_SESSION")
            .domain("jw.ahu.edu.cn")
            .path("/")
            .build()
        jar.addCookie(domainCookie)

        val loaded = jar.loadForRequest(url)
        assertEquals(1, loaded.size)
        assertEquals("NEW_SESSION", loaded.first().value)
    }

    @Test
    fun rustSdkLoadsOnDeviceAndStartupSyncDecodesCertDigest() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        RustSDK.loadLibrary(ctx)
        assertTrue(RustSDK.isNativeLoaded())
        assertEquals(64, StartupConfigSync.expectedCertDigestHex().length)
        assertTrue(BuildConfig.DEBUG)
    }
}
