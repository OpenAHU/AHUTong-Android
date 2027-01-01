package com.ahu.ahutong.ui.plugin

import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PluginNetworkPolicyTest {
    private val jzh = setOf("http://ykt.hfue.edu.cn:8020")
    private val mixed = setOf("v3-api.china-qzxy.cn", "http://ykt.hfue.edu.cn:8020")

    @Test fun hostnamesMeanHttpsOnly() {
        assertTrue(PluginNetworkPolicy.allows("https://v3-api.china-qzxy.cn/user/login".toHttpUrl(), mixed))
        assertFalse(PluginNetworkPolicy.allows("http://v3-api.china-qzxy.cn/user/login".toHttpUrl(), mixed))
        assertFalse(PluginNetworkPolicy.allows("https://v3-api.china-qzxy.cn:8443/".toHttpUrl(), mixed))
    }

    @Test fun cleartextOriginsAreExactHostAndPort() {
        assertTrue(PluginNetworkPolicy.allows("http://ykt.hfue.edu.cn:8020/berserker-auth/oauth/token".toHttpUrl(), jzh))
        assertFalse(PluginNetworkPolicy.allows("http://ykt.hfue.edu.cn/".toHttpUrl(), jzh))
        assertFalse(PluginNetworkPolicy.allows("http://ykt.hfue.edu.cn:8021/".toHttpUrl(), jzh))
        assertFalse(PluginNetworkPolicy.allows("http://other.hfue.edu.cn:8020/".toHttpUrl(), jzh))
    }

    @Test fun cleartextOnlyManifestDoesNotUnlockOtherHttpsHosts() {
        assertFalse(PluginNetworkPolicy.allows("https://evil.example.com/".toHttpUrl(), jzh))
        assertFalse(PluginNetworkPolicy.allows("https://ykt.hfue.edu.cn:8020/".toHttpUrl(), jzh))
    }

    @Test fun builtinWithoutManifestKeepsHttpsOnly() {
        assertTrue(PluginNetworkPolicy.allows("https://anything.example.org/x".toHttpUrl(), null))
        assertFalse(PluginNetworkPolicy.allows("http://anything.example.org/x".toHttpUrl(), null))
    }

    @Test fun userinfoAndOtherSchemesAreRejected() {
        assertFalse(PluginNetworkPolicy.allows("https://user:pw@v3-api.china-qzxy.cn/".toHttpUrl(), mixed))
    }

    @Test fun entriesAreValidatedAndDescribed() {
        assertTrue(PluginNetworkPolicy.isValidEntry("api.example.org"))
        assertTrue(PluginNetworkPolicy.isValidEntry("http://ykt.hfue.edu.cn:8020"))
        assertTrue(PluginNetworkPolicy.isValidEntry("http://ykt.hfue.edu.cn"))
        assertFalse(PluginNetworkPolicy.isValidEntry("https://ykt.hfue.edu.cn"))
        assertFalse(PluginNetworkPolicy.isValidEntry("http://ykt.hfue.edu.cn:8020/path"))
        assertFalse(PluginNetworkPolicy.isValidEntry("HTTP://ykt.hfue.edu.cn"))
        assertEquals("ykt.hfue.edu.cn:80", PluginNetworkPolicy.cleartextOrigin("http://ykt.hfue.edu.cn"))
        assertEquals(
            listOf("v3-api.china-qzxy.cn", "ykt.hfue.edu.cn:8020（明文 HTTP）"),
            PluginNetworkPolicy.describe(mixed)
        )
    }

    @Test fun pluginContentTypeWinsOverTheJsonDefault() {
        assertEquals("application/x-www-form-urlencoded; charset=utf-8",
            pluginBodyMediaType(mapOf("content-type" to "application/x-www-form-urlencoded; charset=utf-8"))?.toString())
        assertEquals(null, pluginBodyMediaType(mapOf("Accept" to "application/json")))
        assertEquals(null, pluginBodyMediaType(mapOf("Content-Type" to "not a media type")))
    }

    @Test fun manifestAcceptsCleartextOrigins() {
        AhupManifest(
            "sample", "Sample", "Summary", 0L, "1.0", "author", "org.example.SamplePlugin", "icon.png",
            setOf("NETWORK", "PLUGIN_STORAGE"), "sig", 4, 2, "2", "fingerprint", "cert",
            domains = jzh
        ).validate()
    }
}
