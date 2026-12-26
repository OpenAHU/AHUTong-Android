package com.ahu.ahutong.ui.plugin

import android.content.ContextWrapper
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PluginDataCleanupTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    private class CleanupContext(private val appFiles: File) : ContextWrapper(null) {
        val deletedPreferences = mutableListOf<String>()
        override fun getFilesDir(): File = appFiles
        override fun deleteSharedPreferences(name: String): Boolean {
            deletedPreferences += name
            val preferences = File(appFiles.parentFile, "shared_prefs")
            File(preferences, "$name.xml").delete()
            File(preferences, "$name.xml.bak").delete()
            return true
        }
    }

    @Test fun uninstallClearsEveryAccountWithoutTouchingDottedIds() {
        val context = CleanupContext(temporaryFolder.newFolder("files"))
        val prefs = temporaryFolder.newFolder("shared_prefs")
        listOf("ahup.3.foo.a.storage", "ahup.3.foo.b.storage", "ahup.5.foo.a.b.storage").forEach {
            File(prefs, "$it.xml").writeText("<map/>")
        }
        cleanupPluginData(context, "foo")
        assertEquals(setOf("ahup.3.foo.a.storage", "ahup.3.foo.b.storage"), context.deletedPreferences.toSet())
        assertTrue(File(prefs, "ahup.5.foo.a.b.storage.xml").isFile)
    }

    @Test fun localCleanupExcludesOnlineInstallationsEvenWhenTheyAreOffCatalog() {
        val files = temporaryFolder.newFolder("files")
        val context = CleanupContext(files)
        for (id in listOf("manual", "online")) {
            val directory = File(files, "ahup/$id").apply { mkdirs() }
            File(directory, "manifest.json").writeText("{}")
            if (id == "online") {
                File(directory, "distribution").writeText("hash")
                File(directory, "versionCode").writeText("42")
            }
        }
        assertEquals(listOf("manual"), AhupGate.localPluginIds(context))
        assertEquals(42L, AhupInstaller.componentCode(context, "online"))
        assertEquals(null, AhupInstaller.componentCode(context, "manual"))
    }

    @Test fun interruptedUpdateRecoversOnlyWhenTargetIsMissing() {
        val files = temporaryFolder.newFolder("files")
        val context = CleanupContext(files)
        fun packageFile(path: String, text: String) = File(files, "$path/manifest.json").apply {
            parentFile.mkdirs()
            writeText(text)
        }
        packageFile("ahup_backup/org.example-demo", "old")
        packageFile("ahup_stage/org.example-demo", "incomplete")
        AhupInstaller.recover(context)
        val target = File(files, "ahup/org.example-demo/manifest.json")
        assertEquals("old", target.readText())
        assertFalse(File(files, "ahup_stage").exists())
        target.writeText("new")
        packageFile("ahup_backup/org.example-demo", "old")
        AhupInstaller.recover(context)
        assertEquals("new", target.readText())
        AhupInstaller.uninstall(context, "org.example-demo")
        AhupInstaller.recover(context)
        assertTrue(AhupInstaller.installedIds(context).isEmpty())
    }

    @Test fun uninstallKeepsOtherPluginsWithTheSameIdPrefix() {
        val files = temporaryFolder.newFolder("files")
        val preferences = temporaryFolder.newFolder("shared_prefs")
        listOf("plugin_foo.xml", "plugin_foo__storage.xml", "plugin_foo__settings.xml",
            "plugin_foobar.xml", "plugin_foobar__storage.xml", "unrelated.xml").forEach {
            File(preferences, it).writeText("<map/>")
        }
        val removedData = File(files, "ahup_plugins/foo/files/data").apply {
            parentFile.mkdirs()
            writeText("foo")
        }
        val preservedData = File(files, "ahup_plugins/foobar/files/data").apply {
            parentFile.mkdirs()
            writeText("foobar")
        }
        val context = CleanupContext(files)

        cleanupPluginData(context, "foo")

        assertEquals(setOf("plugin_foo", "plugin_foo__storage", "plugin_foo__settings"),
            context.deletedPreferences.toSet())
        assertFalse(removedData.exists())
        assertTrue(preservedData.exists())
        assertEquals(setOf("plugin_foobar.xml", "plugin_foobar__storage.xml", "unrelated.xml"),
            preferences.listFiles().orEmpty().map { it.name }.toSet())
    }

    @Test fun backupFilesUseThePlatformDeletionApiOnceForEachPreferenceName() {
        val files = temporaryFolder.newFolder("files")
        val preferences = temporaryFolder.newFolder("shared_prefs")
        listOf("plugin_foo.xml.bak", "plugin_foo__storage.xml", "plugin_foo__storage.xml.bak",
            "plugin_foobar.xml.bak", "plugin_foo_notes.xml").forEach {
            File(preferences, it).writeText("<map/>")
        }
        val context = CleanupContext(files)

        cleanupPluginData(context, "foo")

        assertEquals(setOf("plugin_foo", "plugin_foo__storage"), context.deletedPreferences.toSet())
        assertEquals(2, context.deletedPreferences.size)
        assertEquals(setOf("plugin_foobar.xml.bak", "plugin_foo_notes.xml"),
            preferences.listFiles().orEmpty().map { it.name }.toSet())
    }
}
