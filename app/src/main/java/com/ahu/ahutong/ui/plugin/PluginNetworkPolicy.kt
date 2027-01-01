package com.ahu.ahutong.ui.plugin

import okhttp3.HttpUrl

/**
 * 插件可访问的网络范围，由清单 `domains` 决定：
 * - 裸主机名 → 只允许该主机的 HTTPS 443；
 * - `http://host[:port]` → 额外允许这一个明文来源（精确到主机与端口），给只有明文接口的校园系统用。
 *
 * 明文来源还必须由宿主在 network_security_config 里放行（静态配置，随宿主发版），
 * 所以它只适合官方审过的插件；权限抽屉会把明文来源标出来。
 */
internal object PluginNetworkPolicy {
    private val HOSTNAME = Regex("[a-z0-9][a-z0-9.-]{0,251}[.][a-z]{2,63}")
    private val CLEARTEXT_ORIGIN = Regex("http://([a-z0-9][a-z0-9.-]{0,251}[.][a-z]{2,63})(?::([0-9]{1,5}))?")

    fun isValidEntry(entry: String): Boolean = entry.matches(HOSTNAME) || entry.matches(CLEARTEXT_ORIGIN)

    fun isCleartextEntry(entry: String): Boolean = entry.startsWith("http://")

    fun cleartextOrigin(entry: String): String? {
        val match = CLEARTEXT_ORIGIN.matchEntire(entry) ?: return null
        return "${match.groupValues[1]}:${match.groupValues[2].ifEmpty { "80" }}"
    }

    /**
     * [domains] 为 null 表示内置插件，不受清单约束（仍只允许 HTTPS 443）。
     * 只声明了明文来源的插件不会因此获得任意 HTTPS 主机的访问权。
     */
    fun allows(url: HttpUrl, domains: Set<String>?): Boolean {
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) return false
        if (url.isHttps) {
            return url.port == 443 && (domains == null || url.host in domains.filterNot(::isCleartextEntry))
        }
        if (url.scheme == "http") {
            return domains != null && "${url.host}:${url.port}" in domains.mapNotNull(::cleartextOrigin)
        }
        return false
    }

    /** 给人看的域名列表：明文来源必须标出来。 */
    fun describe(domains: Set<String>): List<String> =
        domains.map { if (isCleartextEntry(it)) "${cleartextOrigin(it)}（明文 HTTP）" else it }
}
