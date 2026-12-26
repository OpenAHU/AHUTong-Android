package com.ahu.ahutong.feature.circle

import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginCapability
import java.util.ServiceLoader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CirclePluginTest {
    @Test fun serviceEntryCanAlsoBeConstructedByClassName() {
        val plugin = ServiceLoader.load(AhuPlugin::class.java, CirclePlugin::class.java.classLoader)
            .single { it.meta.id == "campus_circle" }
        val instance = Class.forName(plugin.javaClass.name).asSubclass(AhuPlugin::class.java).getConstructor().newInstance()
        assertNotSame(plugin, instance)
        assertEquals(plugin.meta, instance.meta)
        assertEquals(setOf(PluginCapability.NETWORK), instance.capabilities)
        assertTrue(instance is CirclePlugin)
    }

    @Test fun detailReturnsToItsListBeforeExitingThePlugin() {
        val item = CircleTopic("1", "", "", "", "", 0, 0, 0, false, false, "", emptyList())
        val navigation = CircleNavigation(initialHot = true)
        navigation.topic = item
        assertTrue(navigation.back())
        assertNull(navigation.topic)
        assertTrue(navigation.hot)
        assertTrue(navigation.back())
        assertFalse(navigation.hot)
        navigation.topic = item
        assertTrue(navigation.back())
        assertFalse(navigation.back())
    }
}
