package com.ahu.ahutong.ui

import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.core.view.allViews
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.ahu.ahutong.data.model.AppThemeMode
import com.ahu.ahutong.data.model.AppUiTheme
import com.ahu.ahutong.ui.screen.settings.BetaConfirmationDialog
import com.ahu.ahutong.ui.screen.settings.BetaDiagnosticsScreen
import com.ahu.ahutong.ui.screen.setup.Login
import com.ahu.ahutong.ui.state.LoginViewModel
import com.ahu.ahutong.ui.theme.AHUTheme
import com.ahu.ahutong.ui.theme.AhuThemeConfig
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BetaAccessWindowTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val theme = AhuThemeConfig(AppUiTheme.MATERIAL, null, AppThemeMode.FOLLOW_SYSTEM)

    @Test fun installedManifestPointsToCampusCredentialAssociation() {
        val context = instrumentation.targetContext
        val info = context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA)
        val entries = JSONArray(context.getString(info.metaData.getInt("asset_statements")))
        assertEquals("https://one.ahu.edu.cn/.well-known/assetlinks.json", entries.getJSONObject(0).getString("include"))
    }

    private inline fun <reified T> unusedService(): T = Proxy.newProxyInstance(
        T::class.java.classLoader, arrayOf(T::class.java)
    ) { _, method, _ -> error("Rendering login must not call ${method.name}") } as T

    @SdkSuppress(minSdkVersion = 29)
    @Test(timeout = 30_000) fun loginFieldsDeclareUsernameAndPasswordWithoutSigningIn() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val model = LoginViewModel(unusedService(), unusedService(), unusedService(), unusedService(), unusedService())
                activity.setContent { AHUTheme(theme) { Login(loginViewModel = model, onLoggedIn = { error("Unexpected login") }) } }
            }
            awaitLabel("请输入您的学号") { field ->
                assertEquals(ContentType.Username, field.config[SemanticsProperties.ContentType])
            }
            awaitLabel("请输入您的智慧安大密码") { field ->
                assertEquals(ContentType.Password, field.config[SemanticsProperties.ContentType])
                assertTrue(SemanticsProperties.Password in field.config)
            }
        }
    }

    @SdkSuppress(minSdkVersion = 29)
    @Test(timeout = 30_000) fun joinIsDisabledForFiveSecondsAndNeverAutomatic() {
        val joins = AtomicInteger()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            val started = SystemClock.elapsedRealtime()
            scenario.onActivity { activity ->
                activity.setContent {
                    AHUTheme(theme) {
                        BetaConfirmationDialog(enrolled = false, busy = false, onDismiss = {}) { joins.incrementAndGet() }
                    }
                }
            }
            awaitLabel("同意并参与（", prefix = true) { button ->
                assertTrue(SemanticsProperties.Disabled in button.config)
                button.config[SemanticsActions.OnClick].action?.invoke()
            }
            awaitLabel("同意并参与") { button ->
                assertTrue(SystemClock.elapsedRealtime() - started >= 5_000)
                assertFalse(SemanticsProperties.Disabled in button.config)
                assertEquals(0, joins.get())
                button.config[SemanticsActions.OnClick].action?.invoke()
            }
            assertEquals(1, joins.get())
        }
    }

    @SdkSuppress(minSdkVersion = 29)
    @Test(timeout = 30_000) fun diagnosticOverviewRendersWithoutEnrollment() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent { AHUTheme(theme) { BetaDiagnosticsScreen(onBack = {}) } }
            }
            awaitLabel("Diagnostics")
            awaitLabel("Beta uploads")
            awaitLabel("HTTP requests")
        }
    }

    @androidx.annotation.RequiresApi(29)
    private fun awaitLabel(label: String, prefix: Boolean = false, inspect: (SemanticsNode) -> Unit = {}) {
        fun find(node: SemanticsNode): SemanticsNode? {
            if (node.config.getOrNull(SemanticsProperties.Text)?.any {
                    if (prefix) it.text.startsWith(label) else it.text == label
                } == true) return node
            return node.children.firstNotNullOfOrNull(::find)
        }
        val deadline = SystemClock.elapsedRealtime() + 10_000
        while (SystemClock.elapsedRealtime() < deadline) {
            var result: Result<Unit>? = null
            instrumentation.runOnMainSync {
                val match = WindowInspector.getGlobalWindowViews().asSequence()
                    .flatMap { it.allViews }.filterIsInstance<ViewRootForTest>()
                    .firstNotNullOfOrNull { find(it.semanticsOwner.rootSemanticsNode) }
                if (match != null) result = runCatching { inspect(match) }
            }
            result?.let { return it.getOrThrow() }
            SystemClock.sleep(80)
        }
        error("Missing label: $label")
    }
}
