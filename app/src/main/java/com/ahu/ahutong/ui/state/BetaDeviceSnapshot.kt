package com.ahu.ahutong.ui.state

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.view.autofill.AutofillManager
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.core.common.FeatureControlHolder
import com.ahu.ahutong.core.plugin.PLUGIN_API_LEVEL
import com.ahu.ahutong.data.AHURepository
import com.ahu.ahutong.data.crawler.gmis.PostgraduateScheduleRepository
import com.ahu.ahutong.data.crawler.manager.TokenManager
import com.ahu.ahutong.data.crawler.net.SessionRefreshCoordinator
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.model.AcademicAccountType
import com.ahu.ahutong.data.network.CampusRustTransportRegistry
import com.ahu.ahutong.data.preview.CurrentEarlyAccessIdentity
import com.ahu.ahutong.data.session.SecureCredentialVault
import com.ahu.ahutong.data.session.SessionStore
import com.ahu.ahutong.sdk.LocalServiceClient
import com.ahu.ahutong.sdk.RustCampusBridge
import com.ahu.ahutong.sdk.RustSDK
import com.ahu.ahutong.ui.plugin.AhupGate
import com.ahu.ahutong.ui.plugin.AhupInstaller
import com.ahu.ahutong.ui.plugin.ComponentCatalog
import com.ahu.ahutong.ui.plugin.PluginDescriptor
import com.ahu.ahutong.ui.plugin.PluginRegistry
import com.ahu.ahutong.ui.plugin.RuntimePluginLoader
import io.sentry.Sentry
import java.time.Instant

/** Local-only. No probes, permission requests, service refreshes or identifiers. */
internal fun betaDeviceSnapshot(context: Context): Map<String, List<Pair<String, String>>> {
    val identity = CurrentEarlyAccessIdentity.current()
    val sections = linkedMapOf<String, List<Pair<String, String>>>()
    fun section(title: String, content: MutableList<Pair<String, String>>.() -> Unit) {
        val rows = mutableListOf<Pair<String, String>>()
        try {
            rows.content()
        } catch (_: Exception) {
            rows += "Status" to "Unavailable"
        }
        sections[title] = rows
    }
    fun Boolean.flag() = if (this) "Yes" else "No"
    fun Long.mib() = "${this / (1024 * 1024)} MiB"
    fun timestamp(value: Long?) = value?.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).toString() } ?: "Missing"
    section("Session and credentials") {
        val user = SessionStore.currentUser()
        add("Account type" to (user?.academicAccountType?.name ?: "Unknown"))
        add("Identity restored" to (user != null).flag())
        add("Storage unavailable" to SessionStore.isUserRestoreUnavailable().flag())
        add("Campus credentials" to SecureCredentialVault.credentialStatus())
        add("Campus Wi-Fi credentials" to SecureCredentialVault.campusNetStatus())
        add("Card token cached" to (TokenManager.getToken() != null).flag())
        add("Signed out" to SessionRefreshCoordinator.isExplicitlySignedOut().flag())
        add("Login generation" to identity.generation.toString())
        for (scope in SessionRefreshCoordinator.Scope.entries) {
            add("${scope.name} generation" to SessionRefreshCoordinator.currentGeneration(scope).toString())
        }
    }
    section("Network") {
        val connectivity = checkNotNull(context.getSystemService(ConnectivityManager::class.java))
        val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
        val transports = listOf(NetworkCapabilities.TRANSPORT_WIFI to "Wi-Fi",
            NetworkCapabilities.TRANSPORT_CELLULAR to "Mobile", NetworkCapabilities.TRANSPORT_VPN to "VPN",
            NetworkCapabilities.TRANSPORT_ETHERNET to "Ethernet")
        add("Transport" to transports.filter { caps?.hasTransport(it.first) == true }.joinToString { it.second }
            .ifBlank { if (caps == null) "Offline" else "Other" })
        add("Validated" to (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true).flag())
        add("Captive portal" to (caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true).flag())
        add("Metered" to connectivity.isActiveNetworkMetered.flag())
        add("Data Saver restricted" to (connectivity.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED).flag())
    }
    section("Local cache") {
        val student = SessionStore.currentUser()
        val graduate = student?.academicAccountType == AcademicAccountType.POSTGRADUATE
        val lastSync = if (graduate) identity.userId?.let { PostgraduateScheduleRepository.instance.currentFetchedAt(it) }
            else AHURepository.getScheduleFetchedAt()
        add("Schedule synced" to timestamp(lastSync))
        if (!graduate) {
            add("Exams synced" to timestamp(AHUCache.getExamInfoUpdatedAt()))
            add("Exam forecast synced" to timestamp(AHUCache.getExamPredictionFetchedAt()))
            add("Week resolved" to timestamp(AHUCache.getWeekResolvedAt()))
        }
        add("Balance cached" to (AHUCache.getCardBalance()?.isFinite() == true).flag())
        add("Mock mode" to AHUCache.getMockData().flag())
        val flags = FeatureControlHolder.switches.value
        add("Feature flags" to "${flags.size} loaded, ${flags.values.count { !it.enabled }} disabled")
    }
    section("Rust SDK") {
        add("Native library loaded" to RustSDK.isNativeLoaded().flag())
        add("Native logs connected" to RustSDK.isNativeLogBridgeActive().flag())
        add("Campus bridge installed" to RustCampusBridge.isInstalled().flag())
        add("Rust transport registered" to (CampusRustTransportRegistry.transport != null).flag())
        add("Rust routing required" to CampusRustTransportRegistry.requireRustForCampusHosts.flag())
        add("Loopback client initialized" to (LocalServiceClient.getInstance() != null).flag())
    }
    section("Plugins") {
        val plugins = PluginRegistry.plugins.value
        val external = plugins.filterIsInstance<PluginDescriptor>()
        val catalog = ComponentCatalog.current()
        add("Plugin API" to PLUGIN_API_LEVEL.toString())
        add("Local import enabled" to AhupGate.isDevMode(context).flag())
        add("Catalog entries" to (catalog?.size?.toString() ?: "Not loaded"))
        add("Installed packages" to AhupInstaller.installedIds(context).size.toString())
        add("Built-in entries" to (plugins.size - external.size).toString())
        add("Online entries" to external.count { it.distribution != null }.toString())
        add("Local entries" to external.count { it.distribution == null }.toString())
        add("Load errors" to RuntimePluginLoader.lastErrors.size.toString())
    }
    section("Device and runtime") {
        val memory = ActivityManager.MemoryInfo()
        context.getSystemService(ActivityManager::class.java)?.getMemoryInfo(memory)
        val runtime = Runtime.getRuntime()
        add("Android API" to "${Build.VERSION.SDK_INT} (target ${context.applicationInfo.targetSdkVersion})")
        add("Processor" to "${Build.SUPPORTED_ABIS.firstOrNull()} / ${runtime.availableProcessors()} cores")
        add("Process age" to "${(SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()) / 1000} s")
        add("Heap used / limit" to "${(runtime.totalMemory() - runtime.freeMemory()).mib()} / ${runtime.maxMemory().mib()}")
        add("Available memory" to memory.availMem.mib())
        add("Low memory" to memory.lowMemory.flag())
        add("Free storage" to android.os.StatFs(context.filesDir.path).availableBytes.mib())
        add("Battery Saver" to (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true).flag())
        add("Notifications enabled" to (context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true).flag())
        add("Camera permission" to (context.checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED).flag())
        add("Autofill enabled" to (context.getSystemService(AutofillManager::class.java)?.isEnabled == true).flag())
        add("Sentry initialized" to Sentry.isEnabled().flag())
        add("Build type" to BuildConfig.BUILD_TYPE)
        add("Snapshot time" to Instant.now().toString())
    }
    return if (identity == CurrentEarlyAccessIdentity.current()) sections else emptyMap()
}
