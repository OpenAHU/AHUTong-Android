package com.ahu.ahutong.ui.plugin

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class H5PluginPackageTest {
    private val h5 = AhupManifest(
        "web", "Web", "", 0L, "1.0.0", "author", "h5", "icon.png",
        setOf("SCHEDULE_READ"), "sig", 4, 2, "2", "fingerprint", "cert"
    )

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, bytes) ->
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
    }.toByteArray()

    @Test fun h5ManifestUsesZipPayloadAndKeepsNativeCapabilityRules() {
        assertTrue(h5.h5)
        assertEquals("h5.zip", h5.contentFile)
        assertFalse(h5.declarative)
        h5.copy(capabilities = setOf("CARD_READ", "NETWORK"), domains = setOf("api.example.org")).validate()
        assertFails { h5.copy(format = 3, apiLevel = 1).validate() }
        assertFails { h5.copy(capabilities = setOf("NETWORK")).validate() }
    }

    @Test fun privacyCapabilitiesAreOfficialOnlyAndNeverDeclarative() {
        val privacy = setOf("EXAM_READ", "GRADE_READ", "CARD_READ", "CHAOXING_READ", "PROFILE_READ")
        assertEquals(privacy, restrictedLocalCapabilities)
        h5.copy(capabilities = privacy).validate()
        for (cap in privacy) assertFails { h5.copy(entryClass = "declarative", capabilities = setOf(cap)).validate() }
    }

    @Test fun packageRequiresRootIndexAndSafePaths() {
        val ok = zip("index.html" to "<html></html>".toByteArray(), "assets/app.js" to "x".toByteArray())
        assertEquals(2, H5Package.validate(ok).entries)
        assertFails { H5Package.validate(zip("pages/index.html" to "<html></html>".toByteArray())) }
        assertFails { H5Package.validate(zip("index.html" to "a".toByteArray(), "../x" to "b".toByteArray())) }
        assertFails { H5Package.validate(zip("index.html" to "a".toByteArray(), "/etc/passwd" to "b".toByteArray())) }
        assertFails { H5Package.validate(zip("index.html" to "a".toByteArray(), "a\\b" to "b".toByteArray())) }
        assertFails { H5Package.validate(zip("index.html" to "a".toByteArray(), "index.html" to "a".toByteArray())) }
        assertFails { H5Package.validate(zip("index.html" to "a".toByteArray(), "a//b" to "b".toByteArray())) }
    }

    @Test fun extractWritesReadOnlyFilesInsideTarget() {
        val dir = Files.createTempDirectory("h5").toFile()
        try {
            H5Package.extract(zip("index.html" to "<p>hi</p>".toByteArray(), "a/b.txt" to "b".toByteArray()), dir)
            assertEquals("<p>hi</p>", File(dir, "index.html").readText())
            assertEquals("b", File(dir, "a/b.txt").readText())
            assertFalse(File(dir, "index.html").canWrite())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun installerReadsH5Payload() {
        val bytes = zip(
            "manifest.json" to "{}".toByteArray(),
            "h5.zip" to zip("index.html" to "x".toByteArray()),
            "icon.png" to ByteArray(1)
        )
        assertEquals(setOf("manifest.json", "h5.zip", "icon.png"), AhupInstaller.readZip(bytes.inputStream()).keys)
        assertFails { AhupInstaller.readZip(zip("manifest.json" to "{}".toByteArray(), "h5.apk" to ByteArray(1)).inputStream()) }
    }

    @Test fun pseudonymousIdIsStablePerPluginAndDiffersAcrossPluginsAndAccounts() {
        val a = PluginDataSources.pluginUserId("plugin.a", "2023001")
        assertEquals(a, PluginDataSources.pluginUserId("plugin.a", "2023001"))
        assertNotEquals(a, PluginDataSources.pluginUserId("plugin.b", "2023001"))
        assertNotEquals(a, PluginDataSources.pluginUserId("plugin.a", "2023002"))
        assertEquals(64, a.length)
        assertFalse(a.contains("2023001"))
    }
}
