package com.ahu.ahutong.ui.plugin

import com.ahu.ahutong.core.plugin.PluginHostServices
import com.ahu.ahutong.core.plugin.PluginThemeStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PluginThemeStyleTest {
    @Test fun liquidGlassThemesAreTheTwoGlassStyles() {
        assertTrue(PluginThemeStyle(uiTheme = "liquid_glass").usesLiquidGlass)
        assertTrue(PluginThemeStyle(uiTheme = "radiant_ui").usesLiquidGlass)
        assertFalse(PluginThemeStyle(uiTheme = "material").usesLiquidGlass)
        assertFalse(PluginThemeStyle(uiTheme = "miuix").usesLiquidGlass)
        assertFalse(PluginThemeStyle(uiTheme = "something_new").usesLiquidGlass)
    }

    @Test fun defaultsAreMaterialFollowingSystemWithTheDefaultColor() {
        val style = PluginThemeStyle()
        assertEquals("material", style.uiTheme)
        assertEquals("follow_system", style.themeMode)
        assertEquals("default", style.themeColorHex)
        assertFalse(style.hapticFeedback)
    }

    @Test fun hostsThatDoNotOverrideThemeStyleFallBackToTheContractDefault() {
        val legacyHost = object : PluginHostServices {
            override val pluginContext get() = error("unused")
            override fun http() = error("unused")
            override fun storage() = error("unused")
            override fun secureStorage() = error("unused")
            override fun filesDir() = error("unused")
            override fun camera() = error("unused")
            override fun pickImage(callback: com.ahu.ahutong.core.plugin.PluginUriCallback) = Unit
            override fun close() = Unit
            override val lifecycle get() = error("unused")
            override fun themeTokens() = error("unused")
        }
        assertEquals(PluginThemeStyle(), legacyHost.themeStyle())
    }
}
