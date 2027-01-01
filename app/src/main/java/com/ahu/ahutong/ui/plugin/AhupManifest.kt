package com.ahu.ahutong.ui.plugin

import com.ahu.ahutong.core.plugin.isPluginId
import com.google.gson.JsonParser

/** .ahup 包内 manifest.json 的解析结果（v3/v4）。 */
data class AhupManifest(
    val id: String,
    val title: String,
    val summary: String,
    val tint: Long,
    val version: String,
    val author: String,
    val entryClass: String,
    val iconFile: String,
    val capabilities: Set<String>,
    /** Base64 RSA/SHA256 签名（对相应版本的载荷摘要签名）。空 = 未签名。 */
    val signature: String,
    /** 包格式版本；3 = plugin.apk 载荷。旧包缺省为 1。 */
    val format: Int,
    /** 契约 API 等级，必须 <= 宿主的 PLUGIN_API_LEVEL。 */
    val apiLevel: Int,
    /** SDK 版本，仅展示与排障。 */
    val sdkVersion: String,
    /** 签名证书的 SHA-256（hex）。用于 TOFU 与展示。 */
    val signerFingerprint: String,
    /** Base64 X.509 证书。没有它无法验证 RSA 签名。 */
    val signerCert: String,
    val domains: Set<String> = emptySet()
) {
    val declarative: Boolean get() = format == 4 && entryClass == "declarative"
    /** H5 插件：载荷是 h5.zip，页面在宿主 WebView 里跑，只能经桥取数据。 */
    val h5: Boolean get() = format == 4 && entryClass == "h5"
    val contentFile: String get() = when {
        declarative -> "page.json"
        h5 -> "h5.zip"
        else -> "plugin.apk"
    }

    fun validate() {
        require(isPluginId(id) && iconFile == "icon.png") { "插件标识或图标路径无效" }
        require(format in 3..CURRENT_FORMAT && apiLevel in 1..com.ahu.ahutong.core.plugin.PLUGIN_API_LEVEL)
        require(if (format == 3) apiLevel == 1 && domains.isEmpty() else apiLevel == 2)
        require(capabilities.all { name -> com.ahu.ahutong.core.plugin.PluginCapability.entries.any { it.name == name } })
        require(domains.all(PluginNetworkPolicy::isValidEntry)) { "domains 只能是主机名或 http://主机[:端口]" }
        require(format != 4 || ("NETWORK" in capabilities) == domains.isNotEmpty())
        require(!declarative || capabilities.all { it == "SCHEDULE_READ" })
        require(format != 3 || capabilities.all { it in setOf("NETWORK", "PLUGIN_STORAGE", "CAMERA") })
        require(title.isNotBlank() && version.isNotBlank() && entryClass.isNotBlank())
    }

    companion object {
        const val CURRENT_FORMAT = 4

        fun parse(raw: String): AhupManifest {
            val obj = JsonParser.parseString(raw).asJsonObject
            fun text(key: String, fallback: String? = null): String =
                obj.get(key)?.let { require(it.isJsonPrimitive && it.asJsonPrimitive.isString); it.asString }
                    ?: fallback ?: throw AhupException("插件清单缺少 $key")
            fun strings(key: String): Set<String> = obj.get(key)?.asJsonArray?.map {
                require(it.isJsonPrimitive && it.asJsonPrimitive.isString)
                it.asString
            }?.toSet().orEmpty()
            return AhupManifest(
                id = text("id"),
                title = text("title"),
                summary = text("summary", ""),
                tint = text("tint", "0xFF607D8B").removePrefix("0x").toLong(16),
                version = text("version", "0.0.0"),
                author = text("author", "未知作者"),
                entryClass = text("entryClass"),
                iconFile = text("icon", "icon.png"),
                capabilities = strings("capabilities"),
                signature = text("signature", ""),
                format = obj.get("format")?.asString?.toInt() ?: 1,
                apiLevel = obj.get("apiLevel")?.asString?.toInt() ?: 0,
                sdkVersion = text("sdkVersion", ""),
                signerFingerprint = text("signerFingerprint", ""),
                signerCert = text("signerCert", ""),
                domains = strings("domains")
            )
        }
    }
}
