package com.ahu.ahutong.data.locker

import java.net.URI

/** 纯 Kotlin 模型：不依赖 org.json / Android，方便本地 JVM 单测直接覆盖取餐分支。 */
data class LockerCabinet(
    val sn: String,
    val deviceGroupSn: String,
    val name: String,
    val group: String,
    val setThreeDigit: Int,
    val isFourCode: Boolean,
    val showCellSnType: Int,
    val campus: String = "",
    val cabinetNo: String = ""
)

data class LockerCatalog(
    val enabled: Boolean,
    val multiCabinetEnabled: Boolean,
    val cabinets: List<LockerCabinet>,
    val minClientVersion: Int = 0
)

enum class LockerIdentityMode { CLOUD, SELF }

data class LockerOpenReport(
    val studentId: String,
    val cabinetSn: String,
    val deviceGroupSn: String,
    val cell: String,
    val result: String,
    val orderId: String,
    val mid: String,
    val ts: Long
)

data class LockerSiteGroup(
    val campus: String,
    val location: String,
    val cabinets: List<LockerCabinet>
) {
    val key: String get() = "${campus}\n${location}"
}

data class LockerCampusGroup(
    val campus: String,
    val sites: List<LockerSiteGroup>
)

data class LockerOrder(
    val cabinetSn: String,
    val cabinetGroupSn: String,
    val cabinetLabel: String,
    val backupDigits: Int,
    val showCellSnType: Int,
    val deviceBoxId: String,
    val deviceOrderId: String,
    val cellSn: String,
    val deviceName: String,
    val boxCode: String,
    val userMobile: String,
    val mustBackup: Boolean,
    val needPay: Boolean
)

data class CabinetQueryResult(
    val cabinet: LockerCabinet,
    val ok: Boolean,
    val orders: List<LockerOrder> = emptyList()
)

sealed interface QueryDecision {
    data class OpenReady(val order: LockerOrder) : QueryDecision
    data class NeedBackup(val digits: Int, val candidates: List<LockerOrder>) : QueryDecision
    data object NeedPay : QueryDecision
    data class NotFound(val triedCount: Int, val groupMode: Boolean) : QueryDecision
}

sealed interface BackupDecision {
    data class Open(val order: LockerOrder) : BackupDecision
    data class Choose(val candidates: List<LockerOrder>) : BackupDecision
    data object Wrong : BackupDecision
}

object LockerProtocol {

    const val PRIVACY_VERSION = 1
    private val SELF_ID_PATTERN = Regex("^\\d{15}$")
    private val SN_PATTERN = Regex("^[A-Za-z0-9_-]*[0-9][A-Za-z0-9_-]*$")

    fun isValidSelfId(raw: String): Boolean = SELF_ID_PATTERN.matches(raw.trim())

    fun buildOpenReport(
        studentId: String,
        order: LockerOrder,
        opened: Boolean,
        mid: String,
        orderId: String,
        ts: Long
    ): LockerOpenReport = LockerOpenReport(
        studentId = studentId.trim(),
        cabinetSn = order.cabinetSn,
        deviceGroupSn = order.cabinetGroupSn.ifBlank { order.cabinetSn },
        cell = cellLabel(order),
        result = if (opened) "opened" else "failed",
        orderId = orderId,
        mid = mid,
        ts = ts
    )

    fun groupLabel(location: String, count: Int): String = "$location（${count}台柜机同查）"

    fun siteKey(campus: String, location: String): String = "$campus\n$location"

    /** 副标题展示：多柜同查用「位置（n台柜机同查）」，单台用柜机映射名。 */
    fun selectionLabel(
        selectedSn: String?,
        selectedGroup: String?,
        multiEnabled: Boolean,
        cabinets: List<LockerCabinet>
    ): String {
        if (multiEnabled && selectedGroup != null) {
            val members = cabinets.filter { siteKey(it.campus, it.group) == selectedGroup }
            if (members.isNotEmpty()) return groupLabel(members.first().group, members.size)
        }
        return cabinets.firstOrNull { it.sn == selectedSn }?.name ?: "请选择柜机"
    }

    /** 新用户默认选择：优先树里第一个可同查的多柜位置组；没有同查组（或联动关闭）再选第一台单柜。 */
    fun defaultSelection(multiEnabled: Boolean, cabinets: List<LockerCabinet>): Pair<String?, String?> {
        val tree = buildCampusTree(cabinets)
        if (multiEnabled) {
            tree.forEach { campus ->
                campus.sites.firstOrNull { it.cabinets.size > 1 }?.let { site ->
                    val first = site.cabinets.first()
                    return null to siteKey(first.campus, first.group)
                }
            }
        }
        val first = tree.firstOrNull()?.sites?.firstOrNull()?.cabinets?.firstOrNull() ?: cabinets.firstOrNull()
        return first?.sn to null
    }

    /** 校区 -> 位置 -> 柜机 树：校区固定磬苑、龙河在前；位置保留服务端顺序；柜机按柜机号数值排序。 */
    fun buildCampusTree(cabinets: List<LockerCabinet>): List<LockerCampusGroup> {
        val campusOrder = listOf("磬苑", "龙河")
        val byCampus = cabinets.groupBy { it.campus.ifBlank { "其他" } }
        val orderedCampuses = byCampus.keys.sortedWith(compareBy<String> { c ->
            val idx = campusOrder.indexOf(c)
            if (idx >= 0) idx else campusOrder.size
        }.thenBy { it })
        return orderedCampuses.map { campus ->
            val sites = byCampus[campus].orEmpty()
                .groupBy { it.group.ifBlank { it.name } }
                .map { (location, members) ->
                    LockerSiteGroup(
                        campus = campus,
                        location = location,
                        cabinets = members.sortedWith(
                            compareBy<LockerCabinet> { it.cabinetNo.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it.name }
                        )
                    )
                }
            LockerCampusGroup(campus = campus, sites = sites)
        }
    }

    fun extractSn(input: String): String? {
        val text = input.trim()
        if (text.length < 6 || text.length > 64) return null
        if (text.startsWith("http://") || text.startsWith("https://")) {
            val fromQuery = runCatching { URI(text).query }
                .getOrNull()
                ?.split('&')
                ?.mapNotNull { pair -> pair.split('=', limit = 2).takeIf { it.size == 2 } }
                ?.firstOrNull { it[0].lowercase() in setOf("sn", "devicesn") }
                ?.get(1)
            if (fromQuery != null) return if (fromQuery.length >= 6 && fromQuery.length <= 64 && SN_PATTERN.matches(fromQuery)) fromQuery else null
        }
        Regex("[?&]sn=([A-Za-z0-9_-]{4,64})").find(text)?.groupValues?.get(1)?.let { return it }
        return if (text.length >= 6 && text.length <= 64 && SN_PATTERN.matches(text)) text else null
    }

    /** 扫码反馈只认这两种小煌柜二维码形态，其余一律不上报。 */
    private val FEEDBACK_QR_PATHS = setOf("/wxapp/device/qucan/device", "/wxapp/prod/device")

    fun extractFeedbackSn(raw: String): String? {
        val uri = runCatching { URI(raw.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (!uri.host.equals("third.dhyct.com", ignoreCase = true)) return null
        if (uri.rawUserInfo != null || uri.port !in listOf(-1, 443)) return null
        val path = uri.rawPath.orEmpty().trimEnd('/')
        if (path !in FEEDBACK_QR_PATHS) return null
        val sn = uri.rawQuery.orEmpty().split('&')
            .mapNotNull { it.split('=', limit = 2).takeIf { p -> p.size == 2 } }
            .firstOrNull { it[0].lowercase() == "sn" }
            ?.get(1)
            ?: return null
        val decoded = runCatching { java.net.URLDecoder.decode(sn, "UTF-8") }.getOrDefault(sn)
        return if (decoded.length in 6..64 && SN_PATTERN.matches(decoded)) decoded else null
    }

    fun cellLabel(order: LockerOrder): String {
        if (order.showCellSnType == 1 && order.cellSn.isNotBlank() && order.cellSn != "null") return order.cellSn
        val combined = order.deviceName + order.boxCode
        if (combined.isNotBlank()) return combined
        return order.cellSn.ifBlank { order.deviceBoxId }
    }

    fun decideQuery(results: List<CabinetQueryResult>, groupMode: Boolean): QueryDecision {
        val candidates = results.asSequence()
            .filter { it.ok }
            .flatMap { res ->
                res.orders.asSequence().filter { order ->
                    // 只接受属于所查柜机的订单（防接口串柜）
                    order.cabinetGroupSn.isBlank() || order.cabinetGroupSn == res.cabinet.deviceGroupSn ||
                        order.cabinetSn == res.cabinet.sn || order.cabinetSn == res.cabinet.deviceGroupSn
                }
            }
            .distinctBy { "${it.cabinetSn}|${it.deviceOrderId}" }
            .toList()

        if (candidates.isEmpty()) return QueryDecision.NotFound(results.size, groupMode)
        val payable = candidates.filter { !it.needPay }
        if (payable.isEmpty()) return QueryDecision.NeedPay
        if (payable.size == 1 && !payable.first().mustBackup) return QueryDecision.OpenReady(payable.first())
        return QueryDecision.NeedBackup(payable.maxOf { it.backupDigits }.coerceIn(3, 6), payable)
    }

    fun decideBackup(candidates: List<LockerOrder>, backup: String): BackupDecision {
        val b = backup.trim()
        if (b.length < 2) return BackupDecision.Wrong
        val matched = candidates.filter { !it.needPay && it.userMobile.isNotBlank() && it.userMobile.startsWith(b) }
        return when {
            matched.isEmpty() -> BackupDecision.Wrong
            matched.size == 1 -> BackupDecision.Open(matched.first())
            else -> BackupDecision.Choose(matched)
        }
    }
}
