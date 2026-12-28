package com.ahu.ahutong.ui.screen.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.data.preview.BetaDiagnostics
import com.ahu.ahutong.data.preview.BetaTrace
import com.ahu.ahutong.data.preview.EarlyAccessChoice
import com.ahu.ahutong.data.preview.EarlyAccessManager
import com.ahu.ahutong.data.session.AhuSessionState
import com.ahu.ahutong.ui.components.SettingsActionRow
import com.ahu.ahutong.ui.components.SettingsBackdropContainer
import com.ahu.ahutong.ui.components.SettingsInfoRow
import com.ahu.ahutong.ui.components.SettingsPageLayout
import com.ahu.ahutong.ui.components.SettingsSection
import com.ahu.ahutong.ui.haptics.HapticTextButton
import com.ahu.ahutong.ui.state.betaDeviceSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun BetaDiagnosticsScreen(onBack: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val session by AhuSessionState.status.collectAsState()
    val membership by EarlyAccessManager.state.collectAsState()
    val journal by BetaDiagnostics.journal.collectAsState()
    val trace = journal?.recent?.collectAsState()?.value ?: BetaTrace()
    var revision by remember { mutableIntStateOf(0) }
    val sections by key(journal, membership.subject) {
        produceState<Map<String, List<Pair<String, String>>>>(emptyMap(), session, revision) {
            value = withContext(Dispatchers.IO) { betaDeviceSnapshot(context) }
        }
    }
    val enrollment = when {
        membership.joined == true -> "Enrolled"
        membership.choice == EarlyAccessChoice.PendingLeave -> "Exit pending sync"
        membership.choice == EarlyAccessChoice.Yes -> "Unverified"
        else -> "Not enrolled"
    }
    SettingsBackdropContainer(modifier = Modifier.fillMaxSize()) { backdrop ->
        SettingsPageLayout(title = "Diagnostics", backdrop = backdrop, actions = {
            HapticTextButton(onClick = onBack) { Text("Back") }
        }) {
            val inset = Modifier.padding(horizontal = 16.dp)
            SettingsSection(title = "Overview", backdrop = backdrop, modifier = inset) {
                SettingsInfoRow("Build", value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                SettingsInfoRow("Session", value = session.name)
                SettingsInfoRow("Beta access", value = enrollment)
                SettingsInfoRow("Beta uploads", value = if (membership.joined == true && journal?.upload == true) "Enabled" else "Off")
                SettingsInfoRow("Last upload attempt", subtitle = trace.lastUpload)
                SettingsInfoRow("HTTP requests", value = "${trace.requestCount} total, ${trace.failedCount} failed")
                SettingsInfoRow("Slowest request", value = if (trace.requestCount == 0L) "None" else "${trace.slowestMs} ms")
                SettingsActionRow("Refresh snapshot", onClick = { revision++ }, showDivider = false)
            }
            val logs = listOf("Recent requests" to trace.requests, "Recent actions" to trace.actions,
                "Service results" to trace.operations)
            for ((title, entries) in logs) key(title) {
                var expanded by rememberSaveable { mutableStateOf(false) }
                SettingsSection(title = null, backdrop = backdrop, modifier = inset) {
                    SettingsActionRow(title = title, value = if (expanded) "Hide" else "Show (${entries.size})",
                        showChevron = false, showDivider = expanded, onClick = { expanded = !expanded })
                    if (expanded) {
                        if (entries.isEmpty()) SettingsInfoRow("No recent activity", showDivider = false)
                        entries.forEachIndexed { index, line ->
                            SettingsInfoRow(title = line.substringAfter(' '), subtitle = line.substringBefore(' '),
                                showDivider = index != entries.lastIndex)
                        }
                    }
                }
            }
            for ((title, rows) in sections) {
                SettingsSection(title = title, backdrop = backdrop, modifier = inset) {
                    rows.forEachIndexed { index, (label, value) ->
                        if (value.length > 20) SettingsInfoRow(label, subtitle = value, showDivider = index != rows.lastIndex)
                        else SettingsInfoRow(label, value = value, showDivider = index != rows.lastIndex)
                    }
                }
            }
        }
    }
}
