package com.ahu.ahutong.ui.plugin

import java.util.Base64
import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec

/**
 * 组件条目背书：面板用自己的私钥对条目的身份字段签名，客户端据此信任清单里的 install / source，
 * 官方插件因此不必再用宿主 APK 的密钥签名。签名覆盖"面板确认了这些字段"，不覆盖包内容；
 * 包内容仍由清单 sha256 和包内自签名（TOFU）保证。
 *
 * 载荷与面板端 componentAttestationPayload 逐字节一致：
 * "AHUP-COMPONENT-v1\n{id}\n{sha256}\n{versionCode}\n{channel}\n{install}\n{source}\n"，缺省 install=auto、source=official。
 */
internal object ComponentAttestation {
    private const val VERSION = "AHUP-COMPONENT-v1"
    // 面板组件背书公钥（X.509 SubjectPublicKeyInfo, Base64）。私钥在面板服务器 DASHBOARD_ATTEST_KEY。
    private const val PUBLIC_KEY =
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAlty+/HFRgIOIz5lnI/wrEZ/2D+iT1Bso/8+kKdvxOIeLnl7yvBTI92vcduyAfgssd" +
            "6W4lIDek9iVkUIkFOrFTRtBq+sDK7dMlrPcYaFdXnsGfiTPnxXltZAiNzKROhn6UsdbzzOxgtIWyaVA9jOd2ZXImSEZPvnFRwihemzQuuQlUBoCc" +
            "U93158Kw6NBelXweYSoGapoyNTjr86S8VSGUyRtjnkUvbXcuENXPtOokPP3zfFEJZ+VzLX9DKcMCiCEC/B2gnBV3WauDZTQJP9jbNmIk2rTkAL" +
            "jcoH+n7YRlLIO0hK5ajFrdANgKmzb/yx+iJwwVhOOpfdZPqnOAYGqpQIDAQAB"

    /** 验签入口，单独拿出来是为了让 JVM 测试能换一把公钥。 */
    @Volatile internal var verifier: (Component) -> Boolean = { verify(it) }

    private val key: PublicKey? by lazy {
        runCatching {
            KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_KEY)))
        }.getOrNull()
    }

    fun payload(id: String, sha256: String, versionCode: Long, channel: String, install: String, source: String): ByteArray =
        "$VERSION\n$id\n$sha256\n$versionCode\n$channel\n${install.ifEmpty { "auto" }}\n${source.ifEmpty { "official" }}\n".toByteArray(Charsets.UTF_8)

    /** 没有签名字段、密钥不可用或验签失败都返回 false，调用方退回到宿主密钥规则。 */
    fun verify(component: Component): Boolean {
        val signature = component.attestation ?: return false
        val publicKey = key ?: return false
        val bytes = runCatching { Base64.getDecoder().decode(signature) }.getOrNull() ?: return false
        if (bytes.size != 256) return false
        return runCatching {
            Signature.getInstance("SHA256withRSA").run {
                initVerify(publicKey)
                update(payload(component.id, component.sha256, component.code, if (component.preview) "preview" else "stable",
                    component.install.name.lowercase(), component.source.name.lowercase()))
                verify(bytes)
            }
        }.getOrDefault(false)
    }
}
