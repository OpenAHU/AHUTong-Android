package com.ahu.ahutong.data.security

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NetworkSecurityConfigTest {
    @Test
    fun `cleartext is limited to the loopback bridge card upstream and eportal`() {
        val xml = File(repositoryRoot(), "app/src/main/res/xml/network_security_config.xml")
            .readText()

        assertTrue(xml.contains("<base-config cleartextTrafficPermitted=\"false\""))
        assertEquals(3, Regex("<domain-config cleartextTrafficPermitted=\"true\"").findAll(xml).count())
        assertTrue(xml.contains(">127.0.0.1</domain>"))
        assertTrue(xml.contains(">localhost</domain>"))
        // 必吃榜已切到 https://inchangejiang.cn，不再保留 IP 明文放行。
        assertFalse(xml.contains(">121.37.174.199</domain>"))
        // 金寨路校区一卡通上游只有明文 HTTP，插件经宿主网络栈访问。
        assertTrue(xml.contains(">ykt.hfue.edu.cn</domain>"))
        // Dr.COM ePortal 只有明文 HTTP（172.16.253.3:803），校园网认证直连它。
        assertTrue(xml.contains(">172.16.253.3</domain>"))
    }

    @Test
    fun `query credentials never use the HTTP logging client`() {
        val source = File(
            repositoryRoot(),
            "app/src/main/java/com/ahu/ahutong/data/adapter/RepositoryNetworkRechargeSource.kt"
        ).readText()

        assertTrue(source.contains("YcardApi.loginRedirectClient.newCall(request)"))
        assertFalse(source.contains("YcardApi.okHttpClient.newBuilder()"))
    }

    @Test
    fun `the internal APK fallback is exposed only from its update directory`() {
        val paths = File(repositoryRoot(), "app/src/main/res/xml/file_paths.xml").readText()
        val directory = File(
            repositoryRoot(),
            "app/src/main/java/com/ahu/ahutong/data/adapter/AppApkDirectory.kt"
        ).readText()

        assertTrue(paths.contains("<files-path name=\"update_files\" path=\"updates/\""))
        assertTrue(directory.contains("File(context.filesDir, \"updates\")"))
        assertFalse(paths.contains("<files-path name=\"internal_files\" path=\".\""))
    }

    private fun repositoryRoot(): File {
        val userDirectory = requireNotNull(System.getProperty("user.dir"))
        return generateSequence(File(userDirectory)) { it.parentFile }
            .first { File(it, "app/src/main/res").isDirectory }
    }
}
