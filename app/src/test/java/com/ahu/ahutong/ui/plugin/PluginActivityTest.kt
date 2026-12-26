package com.ahu.ahutong.ui.plugin

import android.content.ContextWrapper
import android.os.Bundle
import android.view.View
import com.ahu.ahutong.core.plugin.PluginActivity
import com.ahu.ahutong.core.plugin.PluginCapability
import com.ahu.ahutong.core.plugin.PluginIcon
import com.ahu.ahutong.core.plugin.PluginLifecycleObserver
import com.ahu.ahutong.core.plugin.PluginMeta
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PluginActivityTest {
    class TestPage : PluginActivity() {
        override val meta = PluginMeta("sample", "Sample", "", PluginIcon.Resource(1), 0, "1", "test")
        override val capabilities = emptySet<PluginCapability>()
        val events = mutableListOf<String>()

        override fun onCreate(savedInstanceState: Bundle?) {
            events.add("create")
            setContentView(View(context))
        }
        override fun onStart() { events.add("start") }
        override fun onResume() { events.add("resume") }
        override fun onPause() { events.add("pause") }
        override fun onStop() { events.add("stop") }
        override fun onDestroy() { events.add("destroy") }
        override fun onBackPressed(): Boolean {
            events.add("back")
            return true
        }
    }

    private val manifest = AhupManifest(
        "sample", "Sample", "", 0L, "2", "test", TestPage::class.java.name, "icon.png",
        emptySet(), "sig", 4, 2, "2", "fingerprint", "cert"
    )

    @Test fun runtimePackagesCannotReplaceBuiltInEntries() {
        val builtin = TestPage()
        val update = PluginDescriptor(manifest, builtin.meta, "install1", "digest", 2)
        assertSame(builtin, mergePluginSources(listOf(builtin), listOf(update)).single())
        assertSame(update, mergePluginSources(emptyList(), listOf(update)).single())
        assertFalse(update.accessKey("alice") == builtin.accessKey("alice"))
        assertFalse(update.accessKey("alice") == update.accessKey("bob"))
        assertFalse(update.accessKey("alice") == PluginDescriptor(manifest, builtin.meta, "install2", null).accessKey("alice"))
    }

    @Test fun bothPackagingModesCreateFreshInstancesAndValidateCapabilities() {
        val builtin = TestPage()
        val runtime = PluginDescriptor(manifest, builtin.meta, "install1", null)
        val first = RuntimePluginLoader.newPluginInstance(TestPage::class.java, builtin)
        val second = RuntimePluginLoader.newPluginInstance(TestPage::class.java, runtime)
        assertNotSame(builtin, first)
        assertNotSame(first, second)
        assertEquals(first.javaClass, second.javaClass)
        val mismatch = PluginDescriptor(manifest.copy(capabilities = setOf("CAMERA")), builtin.meta, "install1", null)
        assertFailsWith<IllegalStateException> { RuntimePluginLoader.newPluginInstance(TestPage::class.java, mismatch) }
    }

    @Test fun lateCreateCatchesUpAndDisposeBalancesLifecycleExactlyOnce() {
        val page = TestPage()
        val context = ContextWrapper(null)
        val host = PluginHostServicesImpl(context, page, {}, { error("unused") })
        host.dispatchResume()
        page.createContentView(context, host)
        host.dispatchResume()
        host.lifecycle.addObserver(page)
        assertFailsWith<IllegalStateException> { page.createContentView(context, host) }
        assertEquals(listOf("create", "start", "resume"), page.events)
        val child = object : PluginLifecycleObserver {
            override fun onBackPressed() = true
        }
        host.lifecycle.addObserver(child)
        assertTrue(host.dispatchBack())
        assertFalse("back" in page.events)
        host.lifecycle.removeObserver(child)
        assertTrue(host.dispatchBack())
        host.dispatchPause()
        host.dispatchResume()
        host.release(page)
        host.release(page)
        host.dispatchStart()
        assertFalse(host.dispatchBack())
        assertEquals(listOf("create", "start", "resume", "back", "pause", "resume", "pause", "stop", "destroy"), page.events)
    }

    @Test fun savedStateAcceptsOnlySmallValueTypes() {
        listOf("feed", 42, 17L, 1.1f, 2.3, false).forEach { assertTrue(isPluginStateValue(it)) }
        listOf(null, TestPage(), mutableListOf("x"), ByteArray(1)).forEach { assertFalse(isPluginStateValue(it)) }
    }
}
