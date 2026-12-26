package com.ahu.ahutong.ui.screen.main.home

import androidx.compose.ui.graphics.Color
import com.ahu.ahutong.R
import com.ahu.ahutong.core.plugin.AhuPlugin
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.dao.HomeWidgetDefaults
import com.ahu.ahutong.data.model.AcademicFeatureAccess

/** 全部小工具页的分类（分组展示用）。归属调整只改各条目的标注，布局代码不感知。 */
enum class WidgetCategory(val title: String) {
    PAYMENT("缴费充值"),
    ACADEMIC("学业教务"),
    CAMPUS("校园生活"),
    THIRD_PARTY("第三方服务"),
    PLUGIN("插件")
}

data class HomeWidgetSpec(
    val id: String,
    val title: String,
    val route: String,
    val iconId: Int,
    val tint: Color,
    /** 运行期插件的 PNG 图标字节流（非空时优先于 iconId 渲染）。 */
    val iconBytes: ByteArray? = null,
    /** 全部小工具页分组；运行期插件走默认值 PLUGIN，插件构造零感知（.ahup 兼容不破坏）。 */
    val category: WidgetCategory = WidgetCategory.PLUGIN
)

object HomeWidgetRegistry {

    /** 插件入口（ServiceLoader 发现，宿主对插件零静态引用）。 */
    val pluginWidgets: List<HomeWidgetSpec>
        get() = pluginSpecs(com.ahu.ahutong.ui.plugin.PluginRegistry.plugins.value)

    private fun pluginSpecs(plugins: List<AhuPlugin>): List<HomeWidgetSpec> = plugins.map { plugin ->
            val resIcon = (plugin.meta.icon as? com.ahu.ahutong.core.plugin.PluginIcon.Resource)?.resId
            val bytesIcon = (plugin.meta.icon as? com.ahu.ahutong.core.plugin.PluginIcon.Bytes)?.png
            HomeWidgetSpec(
                id = "plugin:" + plugin.meta.id,
                title = plugin.meta.title,
                route = "plugin/" + plugin.meta.id,
                iconId = resIcon ?: 0,
                tint = Color(plugin.meta.tint),
                iconBytes = bytesIcon
            )
        }

    /** 经典版（Original/Liquid Glass）主页插槽数量：双列布局（校园卡旁 2 个 + 三行各 2 个）。 */
    const val slotCountClassic = 8
    const val slotCount = slotCountClassic

    /** 曜光版（RadiantUI）主页插槽数量：图标网格（4 + 3，末位为「更多」入口）。 */
    const val slotCountRadiant = 7

    /** Radiant 配置直接读取时的兜底；主页首次加载仍沿用 Classic 默认槽位。 */
    val defaultSlotsRadiant: List<String?> = HomeWidgetDefaults.radiant

    /** 内置小工具 + 插件入口（插件由 ServiceLoader 发现，可为空）。 */
    val widgets: List<HomeWidgetSpec> get() = builtInWidgets + pluginWidgets

    private val builtInWidgets = listOf(
        HomeWidgetSpec(
            id = "locker_pickup",
            title = "外卖取餐",
            route = "locker_pickup",
            iconId = R.drawable.ic_knife_fork,
            tint = Color.Unspecified,
            category = WidgetCategory.THIRD_PARTY
        ),
        // —— 缴费充值 ——
        HomeWidgetSpec(
            id = "bathroom",
            title = "浴室缴费",
            route = "bathroom_deposit",
            iconId = R.drawable.ic_bathroom_pay,
            tint = Color(0xFF26A69A),
            category = WidgetCategory.PAYMENT
        ),
        HomeWidgetSpec(
            id = "electricity",
            title = "电控缴费",
            route = "electricity_pay",
            iconId = R.drawable.ic_electricity_pay,
            tint = Color(0xFFFFB300),
            category = WidgetCategory.PAYMENT
        ),
        HomeWidgetSpec(
            id = "network_recharge",
            title = "网费充值",
            route = "network_recharge",
            iconId = R.drawable.ic_network_recharge,
            tint = Color(0xFF1E88E5),
            category = WidgetCategory.PAYMENT
        ),
        // —— 学业教务 ——
        HomeWidgetSpec(
            id = "grade",
            title = "成绩单",
            route = "grade",
            iconId = R.drawable.ic_grade,
            tint = Color(0xFFFFC107),
            category = WidgetCategory.ACADEMIC
        ),
        HomeWidgetSpec(
            id = "exam",
            title = "考试安排",
            route = "exam",
            iconId = R.drawable.ic_exam,
            tint = Color(0xFF4CAF50),
            category = WidgetCategory.ACADEMIC
        ),
        HomeWidgetSpec(
            id = "evaluation",
            title = "教评",
            route = "evaluation",
            iconId = R.drawable.ic_evaluation,
            tint = Color(0xFF0D9488),
            category = WidgetCategory.ACADEMIC
        ),
        HomeWidgetSpec(
            id = "school_calendar",
            title = "校历",
            route = "school_calendar",
            iconId = R.drawable.ic_schedule,
            tint = Color(0xFF9C27B0),
            category = WidgetCategory.ACADEMIC
        ),
        HomeWidgetSpec(
            id = "program_completion",
            title = "培养方案",
            route = "program_completion",
            iconId = R.drawable.ic_nav_degree_hat,
            tint = Color(0xFF009688),
            category = WidgetCategory.ACADEMIC
        ),
        HomeWidgetSpec(
            id = "free_classroom",
            title = "空闲教室",
            route = "free_classroom",
            iconId = R.drawable.ic_round_business_24,
            tint = Color(0xFF03A9F4),
            category = WidgetCategory.ACADEMIC
        ),
        // —— 校园生活 ——
        HomeWidgetSpec(
            id = "lost_found",
            title = "失物招领",
            route = "lost_found",
            iconId = R.drawable.lost_and_found,
            tint = Color(0xFF1976D2),
            category = WidgetCategory.CAMPUS
        ),
        HomeWidgetSpec(
            id = "weather",
            title = "天气",
            route = "weather",
            iconId = R.drawable.ic_weather,
            tint = Color(0xFFFFB300),
            category = WidgetCategory.THIRD_PARTY
        ),
        HomeWidgetSpec(
            id = "campus_notices",
            title = "校园通知",
            route = "campus_notices",
            iconId = R.drawable.ic_campus_notice,
            tint = Color(0xFF1976D2),
            category = WidgetCategory.CAMPUS
        ),
        HomeWidgetSpec(
            id = "campus_circle",
            title = "逛逛校园圈",
            route = "campus_circle",
            iconId = R.drawable.ic_campus_wall,
            tint = Color.Unspecified,
            category = WidgetCategory.THIRD_PARTY
        ),
        HomeWidgetSpec(
            id = "express_pickup",
            title = "快递取件码",
            route = "express_pickup",
            iconId = R.drawable.ic_express_pickup,
            tint = Color.Unspecified,
            category = WidgetCategory.THIRD_PARTY
        ),
        HomeWidgetSpec(
            id = "canteen_ranking",
            title = "必吃榜",
            route = "canteen_ranking",
            iconId = R.drawable.ic_canteen_ranking,
            tint = Color(0xFFFF6633),
            category = WidgetCategory.CAMPUS
        ),
        HomeWidgetSpec(
            id = "laundry",
            title = "洗衣房",
            route = "laundry",
            iconId = R.drawable.ic_laundry,
            tint = Color(0xFF3E8EDE),
            category = WidgetCategory.THIRD_PARTY
        ),
        HomeWidgetSpec(
            id = "student_mail",
            title = "学生邮箱",
            route = "student_mail",
            iconId = R.drawable.ic_student_mail,
            tint = Color(0xFF3978D4),
            category = WidgetCategory.CAMPUS
        ),
        HomeWidgetSpec(
            id = "attendance_records",
            title = "教务考勤",
            route = "attendance_records",
            iconId = R.drawable.ic_attendance,
            tint = Color(0xFF3F51B5),
            category = WidgetCategory.ACADEMIC
        ),
        HomeWidgetSpec(
            id = "phone_book",
            title = "电话本",
            route = "phone_book",
            iconId = R.drawable.ic_phonebook,
            tint = Color(0xFF009688),
            category = WidgetCategory.CAMPUS
        ),
        HomeWidgetSpec(
            id = "identity_code",
            title = "淘身份码",
            route = "identity_code",
            iconId = R.drawable.ic_identity_code,
            tint = Color(0xFFFF5000), // 淘宝橙
            category = WidgetCategory.THIRD_PARTY
        ),
        HomeWidgetSpec(
            id = "pdd_identity_code",
            title = "多身份码",
            route = "pdd_identity_code",
            iconId = R.drawable.ic_identity_code,
            tint = Color(0xFFFF0000), // 正红
            category = WidgetCategory.THIRD_PARTY
        ),
        HomeWidgetSpec(
            id = "school_bus",
            title = "校车",
            route = "school_bus",
            iconId = R.drawable.ic_school_bus,
            tint = Color(0xFFCF4C76),
            category = WidgetCategory.CAMPUS
        ),
        HomeWidgetSpec(
            id = "repository",
            title = "学习资料",
            route = "repository",
            iconId = R.drawable.ic_repository,
            tint = Color(0xFF8D6E63),
            category = WidgetCategory.ACADEMIC
        ),
        HomeWidgetSpec(
            id = "campus_net_auth",
            title = "校园网认证",
            route = "campus_net_auth",
            iconId = R.drawable.ic_campus_net,
            tint = Color(0xFF0288D1),
            category = WidgetCategory.CAMPUS
        ),
        HomeWidgetSpec(
            id = "guoce",
            title = "体测计算器",
            route = "guoce",
            iconId = R.drawable.ic_sport,
            tint = Color(0xFF2F88FF),
            category = WidgetCategory.ACADEMIC
        )
    )

    private var indexedPlugins: List<AhuPlugin>? = null
    private var widgetIndex: Map<String, HomeWidgetSpec> = emptyMap()

    val widgetById: Map<String, HomeWidgetSpec>
        @Synchronized get() {
            val plugins = com.ahu.ahutong.ui.plugin.PluginRegistry.plugins.value
            if (indexedPlugins !== plugins) {
                widgetIndex = (builtInWidgets + pluginSpecs(plugins)).associateBy { it.id }
                indexedPlugins = plugins
            }
            return widgetIndex
        }

    /** 当前账号类型下可展示的小工具列表（学习通已是底部 tab，不再单独占一个工具）。 */
    fun availableWidgets(
        undergraduateEnabled: Boolean = AHUCache.canUseUndergraduateAcademics()
    ): List<HomeWidgetSpec> = widgets.filter {
        undergraduateEnabled || it.route !in AcademicFeatureAccess.postgraduateHiddenRoutes
    }
}
