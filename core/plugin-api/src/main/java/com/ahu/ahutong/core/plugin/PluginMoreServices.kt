package com.ahu.ahutong.core.plugin

/** 只读校园卡余额与近期流水。Null means unavailable; an empty list is a valid snapshot. */
fun interface PluginCardService {
    fun read(callback: PluginCardCallback)
}

fun interface PluginCardCallback {
    fun onResult(snapshot: PluginCardSnapshot?)
}

/** 金额一律是「元」的十进制字符串，由宿主格式化，避免浮点跨边界。 */
class PluginCardSnapshot(
    val balance: String,
    val transactions: List<PluginTransaction>
)

class PluginTransaction(
    /** 交易时间，北京时间字符串。 */
    val time: String,
    /** 学生侧展示名：已做校区映射并去掉支付后缀。 */
    val merchant: String,
    /** 带符号金额，支出为负。 */
    val amount: String,
    /** 交易后余额。 */
    val balance: String
)

/** 只读学习通课程与作业。Null means unavailable; empty lists are valid snapshots. */
fun interface PluginChaoxingService {
    fun read(callback: PluginChaoxingCallback)
}

fun interface PluginChaoxingCallback {
    fun onResult(snapshot: PluginChaoxingSnapshot?)
}

class PluginChaoxingSnapshot(
    val courses: List<PluginChaoxingCourse>,
    val works: List<PluginHomework>
)

class PluginChaoxingCourse(val name: String)

class PluginHomework(
    val course: String,
    val title: String,
    /** 截止时间，北京时间字符串；未知为空串。 */
    val deadline: String,
    /** 状态原文，如「未交」「已完成」。 */
    val status: String
)

/**
 * 只读姓名、校区与账号类型。[PluginProfile.pluginUserId] 是宿主按「插件 ID + 账号」派生的
 * 伪匿名 ID：同一插件同一账号稳定，不同插件之间不可关联，不含学号。
 */
fun interface PluginProfileService {
    fun read(callback: PluginProfileCallback)
}

fun interface PluginProfileCallback {
    fun onResult(profile: PluginProfile?)
}

class PluginProfile(
    val displayName: String,
    val campus: String,
    val undergraduate: Boolean,
    val pluginUserId: String
)
