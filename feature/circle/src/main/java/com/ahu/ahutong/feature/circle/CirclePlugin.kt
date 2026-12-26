package com.ahu.ahutong.feature.circle

import android.os.Bundle
import androidx.compose.ui.platform.ComposeView
import com.ahu.ahutong.core.plugin.PluginActivity
import com.ahu.ahutong.core.plugin.PluginCapability
import com.ahu.ahutong.core.plugin.PluginIcon
import com.ahu.ahutong.core.plugin.PluginMeta

/**
 * 校园圈子插件（只读）。
 *
 * ServiceLoader 发现要求：**public 无参构造**（不能用 Kotlin object）。
 * 服务索引见 src/main/resources/META-INF/services/。
 */
class CirclePlugin : PluginActivity() {

    override val meta = PluginMeta(
        id = "campus_circle",
        title = "校园圈子",
        summary = "安大 BBS 信息流与热榜（只读）",
        icon = PluginIcon.Resource(R.drawable.ic_plugin_circle),
        tint = 0xFF5C6BC0, // 靛蓝，与现有小工具配色同族
        version = "0.2.0",
        author = "AHUTong"
    )

    override val capabilities = setOf(PluginCapability.NETWORK)
    override val fullScreen = true
    private lateinit var navigation: CircleNavigation

    override fun onCreate(savedInstanceState: Bundle?) {
        navigation = CircleNavigation(savedInstanceState?.getBoolean("hot") == true)
        val api = CircleApi(host.http())
        setContentView(ComposeView(context).apply {
            setContent { CircleRoot(api, navigation, onClose = { finish() }) }
        })
    }

    override fun onBackPressed(): Boolean = navigation.back()

    override fun onSaveInstanceState(outState: Bundle) {
        // 不把帖子正文写入系统状态；恢复到原来的列表。
        outState.putBoolean("hot", navigation.hot)
    }
}
