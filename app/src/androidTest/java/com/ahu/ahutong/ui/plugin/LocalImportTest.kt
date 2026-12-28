package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalImportTest {
    private fun isolated(run: (Context) -> Unit) {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val key = "import-test-" + UUID.randomUUID()
        val root = File(base.cacheDir, key).apply { mkdirs() }
        val context = object : ContextWrapper(base) {
            override fun getFilesDir() = root
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(key, mode)
        }
        try {
            context.getSharedPreferences("ahup_gate", 0).edit().putBoolean("dev_mode", true).apply()
            run(context)
        } finally {
            base.deleteSharedPreferences(key)
            root.deleteRecursively()
        }
    }

    @Test fun unsignedLocalPageRequiresIntactApproval() = isolated { context ->
        val file = File(context.filesDir, "page.ahup")
        val raw = """{"id":"local.test","title":"Test","version":"1","format":4,"apiLevel":2,"entryClass":"declarative"}"""
        ZipOutputStream(file.outputStream()).use { out ->
            for ((name, data) in mapOf("manifest.json" to raw, "icon.png" to "icon",
                "page.json" to """{"rows":[{"type":"text","title":"Hello"}]}""")) {
                out.putNextEntry(ZipEntry(name))
                out.write(data.toByteArray())
                out.closeEntry()
            }
        }
        val candidate = AhupInstaller.inspect(context, Uri.fromFile(file))
        assertFalse(candidate.blocked)
        AhupInstaller.trustAndInstall(context, candidate)
        val spec = candidate.manifest
        AhupInstaller.verifiedContent(context, spec)
        val dir = File(context.filesDir, "ahup/${spec.id}")
        val distribution = File(dir, "distribution")
        distribution.writeText("online")
        assertTrue(runCatching { AhupInstaller.verifiedContent(context, spec) }.isFailure)
        assertTrue(AhupInstaller.inspect(context, Uri.fromFile(file)).blocked)
        assertTrue(distribution.delete())
        File(dir, "icon.png").writeText("changed")
        assertTrue(runCatching { AhupInstaller.verifiedContent(context, spec) }.isFailure)
    }

    @Test fun suppliedLocalPackageCanBeRediscoveredWithoutExecutingIt() = isolated { context ->
        val name = InstrumentationRegistry.getArguments().getString("localFixture")
        assumeNotNull(name)
        require(File(checkNotNull(name)).name == name)
        val file = File(context.getExternalFilesDir(null), name)
        val candidate = AhupInstaller.inspect(context, Uri.fromFile(file))
        assertFalse(candidate.blocked)
        AhupInstaller.trustAndInstall(context, candidate)
        val plugin = RuntimePluginLoader.loadAll(context).single() as PluginDescriptor
        assertEquals(candidate.manifest, plugin.manifest)
        assertTrue(candidate.apk.contentEquals(AhupInstaller.verifiedContent(context, plugin.manifest)))
        assertEquals(candidate.manifest.capabilities - restrictedLocalCapabilities, plugin.requestableCapabilities().map { it.name }.toSet())
    }
}
