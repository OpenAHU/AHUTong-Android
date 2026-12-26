package com.ahu.ahutong.ui.plugin

import android.content.Context
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.core.plugin.PluginCourse
import com.ahu.ahutong.core.plugin.PluginHostServices
import com.ahu.ahutong.core.plugin.PluginScheduleService
import com.ahu.ahutong.core.plugin.PluginServices
import com.google.gson.JsonParser

internal data class PluginRow(val title: String, val text: String, val schedule: Boolean)

internal fun parsePluginPage(bytes: ByteArray, manifest: AhupManifest): List<PluginRow> {
    require(bytes.size <= 128 * 1024)
    val rows = JsonParser.parseString(bytes.decodeToString()).asJsonObject.getAsJsonArray("rows")
    require(rows.size() in 1..64)
    return rows.map {
        val row = it.asJsonObject
        val type = row.get("type").asString
        require(type == "text" || (type == "schedule" && "SCHEDULE_READ" in manifest.capabilities))
        PluginRow(row.get("title").asString.take(100), row.get("text")?.asString.orEmpty().take(4096), type == "schedule")
    }
}

internal class PagePlugin(descriptor: PluginDescriptor, private val rows: List<PluginRow>) : AhuPlugin by descriptor {
    override fun createContentView(context: Context, host: PluginHostServices): View = ComposeView(context).apply {
        setContent {
            var courses by remember { mutableStateOf<List<PluginCourse>?>(null) }
            LaunchedEffect(host) {
                if (rows.any { it.schedule }) {
                    (host as PluginServices).service(PluginScheduleService::class.java)?.read { courses = it }
                }
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                rows.forEach { row ->
                    Text(row.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(vertical = 12.dp))
                    if (row.schedule) {
                        val snapshot = courses
                        if (snapshot.isNullOrEmpty()) Text("暂无课程")
                        snapshot?.forEach {
                            Text("周${it.weekday} 第${it.section}节  ${it.name}  ${it.room}", Modifier.padding(vertical = 6.dp))
                        }
                    } else Text(row.text)
                }
            }
        }
    }
}
