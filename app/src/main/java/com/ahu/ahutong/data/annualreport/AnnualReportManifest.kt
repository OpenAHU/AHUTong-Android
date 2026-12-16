package com.ahu.ahutong.data.annualreport

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URI
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * 在线包清单（见 h5-package-and-hosting.md）。**验签通过之前不可信**：
 * 先 [AnnualReportManifestVerifier.verify] 再 [parse]。
 */
data class AnnualReportManifest(
    val schemaVersion: Int,
    val version: Int,
    val year: Int,
    val entry: String,
    val packageUrl: String,
    /** 明文 zip 的字节数。 */
    val size: Long,
    /** 明文 zip 的 sha256（解密后校验）。 */
    val sha256: String,
    val minAppBuild: Int?,
    val maxAppBuild: Int?,
    /** 包体加密方式：null / "none" = 明文；"aes-256-gcm" = 整包 AES-256-GCM。 */
    val cipher: String? = null,
    /** AES-GCM 的 12 字节 IV，base64。 */
    val iv: String? = null,
    /** 取密钥的地址（GET，返回 {"key":"<base64 32 字节>"}）；密钥由服务端按版本派生，不写进清单。 */
    val keyUrl: String? = null
) {
    val encrypted: Boolean get() = cipher == CIPHER_AES_GCM

    /** 这个 app 版本收不收这份清单；minAppBuild / maxAppBuild 为 null 表示不限。 */
    fun accepts(appBuild: Int): Boolean =
        (minAppBuild == null || appBuild >= minAppBuild) && (maxAppBuild == null || appBuild <= maxAppBuild)

    companion object {
        const val SCHEMA_VERSION = 1
        const val MAX_PACKAGE_BYTES = 20L * 1024 * 1024
        const val CIPHER_AES_GCM = "aes-256-gcm"
        const val IV_BYTES = 12
        private val SHA256 = Regex("[0-9a-f]{64}")
        private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost")

        fun parse(bytes: ByteArray, allowLoopbackHttp: Boolean = false): AnnualReportManifest? = runCatching {
            val root = JsonParser.parseString(bytes.toString(Charsets.UTF_8)).asJsonObject
            val manifest = AnnualReportManifest(
                schemaVersion = root.int("schemaVersion") ?: return null,
                version = root.int("version") ?: return null,
                year = root.int("year") ?: return null,
                entry = root.string("entry") ?: return null,
                packageUrl = root.string("packageUrl") ?: return null,
                size = root.long("size") ?: return null,
                sha256 = root.string("sha256") ?: return null,
                minAppBuild = root.optionalInt("minAppBuild"),
                maxAppBuild = root.optionalInt("maxAppBuild"),
                cipher = root.string("cipher"),
                iv = root.string("iv"),
                keyUrl = root.string("keyUrl")
            )
            if (manifest.valid(allowLoopbackHttp)) manifest else null
        }.getOrNull()

        private fun AnnualReportManifest.valid(allowLoopbackHttp: Boolean): Boolean {
            if (schemaVersion != SCHEMA_VERSION) return false
            if (version < 1 || year !in 2020..2100) return false
            if (!isSafeEntry(entry)) return false
            if (size !in 1..MAX_PACKAGE_BYTES) return false
            if (!SHA256.matches(sha256)) return false
            if (!isAllowedPackageUrl(packageUrl, allowLoopbackHttp)) return false
            when (cipher) {
                null, "none" -> return true
                CIPHER_AES_GCM -> {
                    val ivBytes = iv?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
                    if (ivBytes == null || ivBytes.size != IV_BYTES) return false
                    val key = keyUrl ?: return false
                    return isAllowedPackageUrl(key, allowLoopbackHttp)
                }
                else -> return false
            }
        }

        /** 入口必须是包内相对路径：不能是绝对路径，不能带 ..，不能用反斜杠。 */
        fun isSafeEntry(entry: String): Boolean {
            if (entry.isBlank() || entry.startsWith("/") || entry.contains('\\')) return false
            return entry.split('/').none { it.isEmpty() || it == "." || it == ".." }
        }

        /** 只收 https；回环地址的明文只在 debug 构建里为本地联调放行。 */
        fun isAllowedPackageUrl(url: String, allowLoopbackHttp: Boolean = false): Boolean {
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            if (uri.scheme == "https") return true
            return allowLoopbackHttp && uri.scheme == "http" && uri.host in LOOPBACK_HOSTS
        }

        private fun JsonObject.number(name: String) =
            get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }

        private fun JsonObject.int(name: String): Int? =
            number(name)?.let { runCatching { it.asInt }.getOrNull() }

        private fun JsonObject.long(name: String): Long? =
            number(name)?.let { runCatching { it.asLong }.getOrNull() }

        private fun JsonObject.string(name: String): String? =
            get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

        private fun JsonObject.optionalInt(name: String): Int? =
            if (!has(name) || get(name).isJsonNull) null else int(name)
    }
}

/** 清单验签：SHA256withRSA，对清单的原始字节。 */
object AnnualReportManifestVerifier {

    fun verify(
        manifest: ByteArray,
        signature: ByteArray,
        publicKeyPem: String = ANNUAL_REPORT_PUBLIC_KEY_PEM
    ): Boolean = runCatching {
        val body = publicKeyPem.lineSequence().filterNot { it.startsWith("-----") }.joinToString("")
        val keyBytes = Base64.getMimeDecoder().decode(body)
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
        val verifier = Signature.getInstance("SHA256withRSA")
        verifier.initVerify(key)
        verifier.update(manifest)
        verifier.verify(signature)
    }.getOrDefault(false)
}

/** 清单签名公钥，对应 13993959/annual-signing/annual_private.pem（私钥不在仓库、不在包里）。 */
internal const val ANNUAL_REPORT_PUBLIC_KEY_PEM = """-----BEGIN PUBLIC KEY-----
MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAtVtAOinW7+pfq+NE3bmF
uAFrAhSxlmfZdAs3ooUQZcfaB7BJ1Fz9R3a0iGjntvYrZofpBVS/dcW5N9vPeKeX
VkjVoRTgYOABtnGzcXRG3jpZFBj/C1CdFfaaWPH3Y50ixlBSBpI6iiC708Bco6kp
AnXyyJQ4t1Dh35RmvAuOpVuhgquTWHCHY6++lnwBE9f9981uvoSjOI9pMGVqVzCo
Rc2ZjdEQnxJJQJ/iiyUliLt5pIrx5eX3r7Swd+gqXs1FLmojoX2qXv8GooAbjcR2
0mUB722D+1iY1epFYsIFRDBa7+nhq7EPKENIykGzP3o/Wwr7neuduyrXY6ucKqR0
WQIDAQAB
-----END PUBLIC KEY-----"""
