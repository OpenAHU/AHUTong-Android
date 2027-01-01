package com.ahu.ahutong.ui.plugin

import dalvik.system.DexClassLoader
import java.net.URL
import java.util.Enumeration

/**
 * 插件类加载器（方案 A：插件自带全部依赖）。
 *
 * 三类解析规则：
 * 1. 契约 `com.ahu.ahutong.core.plugin.*` **必须来自宿主** —— 否则 `instance is AhuPlugin` 恒为 false；
 * 2. JDK / Android framework / org.json 走引导类加载器（插件 APK 里本来也没有）；
 * 3. 其余一律 **child-first** —— 插件自带的 Compose / Kotlin / okhttp 优先，避免与宿主那份混用。
 *
 * 找不到时回退父加载器，作为"插件漏打某个类"的容错。
 */
internal class PluginClassLoader(
    apkPath: String,
    nativeLibDir: String?,
    parent: ClassLoader
) : DexClassLoader(apkPath, null, nativeLibDir, parent) {

    override fun loadClass(name: String, resolve: Boolean): Class<*> {
        if (isContractClass(name) || isBootClass(name)) {
            return super.loadClass(name, resolve)
        }

        findLoadedClass(name)?.let { loaded ->
            if (resolve) resolveClass(loaded)
            return loaded
        }

        return try {
            val c = findClass(name)
            if (resolve) resolveClass(c)
            c
        } catch (_: ClassNotFoundException) {
            // 库命名空间不回退：插件没带的类绑到宿主同名类，只会让一个类名对应两个运行时类型。
            // 宿主内部类也不回退：插件只能看见契约（上面的 isContractClass）、自己的类和 boot 类，
            // 否则一句反射就能摸到宿主的会话和凭据，“能力检查”就只剩告知作用。
            if (isLibraryClass(name) || isHostInternalClass(name)) throw ClassNotFoundException(name)
            super.loadClass(name, resolve)
        }
    }

    // getResources 会聚合父加载器的条目：宿主 META-INF/services 里被 R8 改名过的提供者会被
    // 当成插件侧的实现类实例化，抛出的 ServiceConfigurationError 还会盖掉真正的异常。
    override fun getResources(name: String): Enumeration<URL> =
        if (name.startsWith(SERVICES_PREFIX)) findResources(name) else super.getResources(name)

    override fun getResource(name: String): URL? =
        if (name.startsWith(SERVICES_PREFIX)) findResource(name) else super.getResource(name)

    private fun isContractClass(name: String): Boolean = name.startsWith(CONTRACT_PREFIX)

    private fun isBootClass(name: String): Boolean = BOOT_PREFIXES.any(name::startsWith)

    companion object {
        const val CONTRACT_PREFIX = "com.ahu.ahutong.core.plugin."
        const val SERVICES_PREFIX = "META-INF/services/"

        private val BOOT_PREFIXES = listOf(
            "java.", "javax.", "android.", "dalvik.",
            "org.json.", "org.xmlpull.", "libcore.", "sun."
        )

        private val LIBRARY_PREFIXES = listOf(
            "androidx.", "kotlin.", "kotlinx.", "com.google.", "org.jetbrains.", "org.intellij."
        )

        fun isLibraryClass(name: String): Boolean = LIBRARY_PREFIXES.any(name::startsWith)

        /** 宿主自己的类，契约除外；插件侧一律不可见。 */
        fun isHostInternalClass(name: String): Boolean =
            name.startsWith(HOST_PREFIX) && !name.startsWith(CONTRACT_PREFIX)
        const val HOST_PREFIX = "com.ahu.ahutong."
    }
}
