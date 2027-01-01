package com.ahu.ahutong.ui.plugin

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PluginClassLoaderPolicyTest {
    @Test fun hostInternalsAreInvisibleToPluginsExceptTheContract() {
        // 插件自带的 pluginsdk / designsystem 类同名，但先在插件自己的 dex 里命中，不会走到这条回退规则。
        for (name in listOf(
            "com.ahu.ahutong.data.dao.SessionStore", "com.ahu.ahutong.data.security.SecureBoxStore",
            "com.ahu.ahutong.ui.plugin.PluginRegistry", "com.ahu.ahutong.AHUTongApp", "com.ahu.ahutong.",
            "com.ahu.ahutong.pluginsdk.PluginComposeActivity", "com.ahu.ahutong.ui.components.AppButton"
        )) assertTrue(PluginClassLoader.isHostInternalClass(name), name)
        for (name in listOf(
            "com.ahu.ahutong.core.plugin.PluginHostServices", "com.ahu.ahutong.core.plugin.AhuPlugin",
            "com.ahu.ahutong.core.plugin.PluginThemeStyle", "org.example.plugin.Entry"
        )) assertFalse(PluginClassLoader.isHostInternalClass(name), name)
    }

    @Test fun libraryNamespacesNeverFallBackToTheHost() {
        for (name in listOf(
            "androidx.compose.ui.platform.ComposeView", "kotlin.jvm.internal.Intrinsics",
            "kotlinx.coroutines.Dispatchers", "com.google.gson.Gson", "org.intellij.lang.annotations.Flow"
        )) assertTrue(PluginClassLoader.isLibraryClass(name), name)
        for (name in listOf(
            "org.example.plugin.Entry", "com.ahu.ahutong.core.plugin.AhuPlugin", "okhttp3.OkHttpClient", "coil.ImageLoader"
        )) assertFalse(PluginClassLoader.isLibraryClass(name), name)
    }
}
