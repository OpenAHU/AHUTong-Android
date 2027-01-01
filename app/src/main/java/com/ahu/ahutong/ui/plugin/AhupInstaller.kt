package com.ahu.ahutong.ui.plugin

import com.ahu.ahutong.core.plugin.isPluginId
import android.content.Context
import android.net.Uri
import android.os.Build
import java.util.Base64
import android.util.Log
import com.ahu.ahutong.core.plugin.PLUGIN_API_LEVEL
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.Signature
import java.util.zip.ZipInputStream

/** v3 兼容可信原生包。v4 签名还绑定声明权限、网络域和页面类型。 */
object AhupInstaller {

    private const val APK_FILE = "plugin.apk"
    private const val MANIFEST_FILE = "manifest.json"
    private const val LOCAL_TRUST = "local-trust.sha256"
    private const val SIGNER_FILE = "signer.sha256"
    private const val SOURCE_FILE = "source"
    private const val LIB_PREFIX = "lib/"
    private const val MAX_APK_BYTES = 32 * 1024 * 1024

    private fun pluginDir(context: Context, id: String): File =
        File(context.filesDir, "ahup/$id").also { require(isPluginId(id)) }

    /** 方案 A 的载荷：插件自带的 unsigned release APK。 */
    fun apkFile(context: Context, id: String): File = File(pluginDir(context, id), APK_FILE)

    /** Only called under the registry lock. Restore a package after an interrupted directory swap. */
    internal fun recover(context: Context) {
        val root = File(context.filesDir, "ahup_backup")
        root.listFiles()?.filter { it.isDirectory && isPluginId(it.name) }?.forEach { backup ->
            val target = pluginDir(context, backup.name)
            if (target.exists()) backup.deleteRecursively()
            else {
                target.parentFile?.mkdirs()
                if (!backup.renameTo(target)) Log.w(TAG, "无法恢复插件 ${backup.name}")
            }
        }
        File(context.filesDir, "ahup_stage").deleteRecursively()
    }

    fun installedIds(context: Context): List<String> =
        File(context.filesDir, "ahup").listFiles()?.filter {
            isPluginId(it.name) && File(it, MANIFEST_FILE).isFile
        }?.map { it.name }.orEmpty()

    fun manifestOf(context: Context, id: String): AhupManifest? = runCatching {
        AhupManifest.parse(File(pluginDir(context, id), MANIFEST_FILE).readText())
    }.getOrNull()

    fun iconFile(context: Context, id: String, name: String): File = File(pluginDir(context, id), name)

    /** 已安装插件的签名指纹（TOFU 台账）；没有则 null。 */
    fun installedFingerprint(context: Context, id: String): String? =
        File(pluginDir(context, id), SIGNER_FILE)
            .takeIf { it.isFile }
            ?.readText()?.trim()?.takeIf { it.isNotEmpty() }

    /** 安装目录下本机可用的原生库搜索目录；APK 内的 .so 由 [install] 解出。 */
    fun nativeLibDir(context: Context, id: String, supportedAbis: Array<String>): File? {
        val libRoot = File(pluginDir(context, id), LIB_PREFIX)
        if (!libRoot.isDirectory) return null
        for (abi in supportedAbis) {
            val dir = File(libRoot, abi)
            if (dir.isDirectory) return dir
        }
        return null
    }

    /** 确认之前只解析和验签，不运行插件代码。 */
    fun inspect(context: Context, uri: Uri): AhupCandidate {
        val input = context.contentResolver.openInputStream(uri) ?: throw AhupException("无法读取所选文件")
        val entries = input.use(::readZip)
        require(entries.size == 3) { "插件包文件数量不正确" }
        val manifestRaw = entries[MANIFEST_FILE]
            ?: throw AhupException("E_FORMAT：包内缺少 manifest.json")
        val manifest = AhupManifest.parse(manifestRaw.decodeToString())

        if (manifest.format !in 3..AhupManifest.CURRENT_FORMAT) {
            throw AhupException(
                "E_FORMAT：该插件是旧格式（v${manifest.format}），当前版本不再支持，请用新版 SDK 重新打包"
            )
        }
        if (manifest.apiLevel > PLUGIN_API_LEVEL) {
            throw AhupException(
                "E_API_LEVEL：该插件需要更新版本的安大通（需 API ${manifest.apiLevel}，当前 $PLUGIN_API_LEVEL）"
            )
        }

        manifest.validate()
        PluginRegistry.checkBuiltInEntry(manifest)
        val apk = entries[manifest.contentFile] ?: throw AhupException("包内缺少 ${manifest.contentFile}")
        if (apk.size > MAX_APK_BYTES) throw AhupException("E_FORMAT：plugin.apk 过大")
        val icon = entries[manifest.iconFile]
            ?: throw AhupException("E_FORMAT：包内缺少 ${manifest.iconFile}")

        if (manifest.declarative) parsePluginPage(apk, manifest)
        if (manifest.h5) H5Package.validate(apk)
        val existing = installedFingerprint(context, manifest.id)
        val incoming = manifest.signerFingerprint
        val signerChanged = existing != null &&
            !existing.equals(incoming, ignoreCase = true)
        val status = verifySignature(manifest, apk, icon, existing)
        return AhupCandidate(manifest, manifestRaw, apk, icon, status, signerChanged,
            onlineInstalled = distribution(context, manifest.id) != null)
    }

    /** 本地导入必须经过用户开启的开关，不能携带在线来源标记。 */
    internal fun trustAndInstall(context: Context, candidate: AhupCandidate) {
        check(!candidate.blocked) { "无法信任此插件包" }
        installPackage(context, candidate, null, null)
    }

    internal fun install(context: Context, candidate: AhupCandidate, source: Component, entries: List<Component>) =
        installPackage(context, candidate, source, entries)

    private fun installPackage(context: Context, candidate: AhupCandidate, source: Component?, entries: List<Component>?) {
        val manifest = candidate.manifest
        manifest.validate()
        PluginRegistry.checkBuiltInEntry(manifest)
        fun stillAllowed(): Boolean = if (source == null) AhupGate.isDevMode(context)
            else entries != null && ComponentCatalog.isCurrent(entries) && source in entries &&
                com.ahu.ahutong.data.dao.AHUCache.isPrivacyAccepted()
        check(stillAllowed()) { "本地导入已关闭或在线清单已变化" }
        check(AhupManifest.parse(candidate.manifestRaw.decodeToString()) == manifest)
        val existing = installedFingerprint(context, manifest.id)
        val status = verifySignature(manifest, candidate.apk, candidate.icon, existing)
        if (source == null) {
            check(distribution(context, manifest.id) == null) { "本地插件不能覆盖在线插件" }
            check(localInstallAllowed(manifest, status, existing)) { "插件签名无效或已变更" }
            check(candidate.digest == localPackageDigest(candidate.manifestRaw, candidate.apk, candidate.icon)) {
                "插件包已变更，请重新选择"
            }
        } else {
            check(installAllowed(source, manifest, status, existing)) { "插件签名或来源不受信任" }
            check(source.accepts(manifest, status) && action(context, source) == ComponentAction.DOWNLOAD) {
                "在线插件来源、版本或签名不符"
            }
        }

        val dir = pluginDir(context, manifest.id)
        val staging = File(context.filesDir, "ahup_stage/${manifest.id}")
        val backup = File(context.filesDir, "ahup_backup/${manifest.id}")
        dir.parentFile?.mkdirs()
        backup.parentFile?.mkdirs()
        check(!backup.exists() || dir.exists()) { "请先恢复上次安装" }
        check(staging.deleteRecursively() && staging.mkdirs())
        try {
            File(staging, MANIFEST_FILE).writeBytes(candidate.manifestRaw)
            File(staging, manifest.iconFile).writeBytes(candidate.icon)
            val file = File(staging, manifest.contentFile)
            file.outputStream().use { stream ->
                check(file.setReadOnly())
                stream.write(candidate.apk)
            }
            if (manifest.h5) H5Package.extract(candidate.apk, File(staging, "h5"))
            else if (!manifest.declarative) extractNativeLibs(candidate.apk, staging)
            File(staging, SIGNER_FILE).writeText(manifest.signerFingerprint)
            if (source != null) {
                File(staging, "distribution").writeText(source.sha256)
                File(staging, "versionCode").writeText(source.code.toString())
                File(staging, SOURCE_FILE).writeText(source.source.name.lowercase())
            } else {
                File(staging, LOCAL_TRUST).writeText(candidate.digest)
            }
            File(staging, "installation").writeText(java.util.UUID.randomUUID().toString())
            check(backup.deleteRecursively())
            check(stillAllowed()) { "本地导入已关闭或在线清单已变化" }
            if (dir.exists()) check(dir.renameTo(backup))
            if (!staging.renameTo(dir)) {
                if (backup.exists()) check(backup.renameTo(dir))
                throw AhupException("插件更新失败")
            }
            backup.deleteRecursively()
        } finally {
            staging.deleteRecursively()
        }
    }

    fun isInstalled(context: Context, id: String): Boolean = pluginDir(context, id).exists()

    fun distribution(context: Context, id: String): String? =
        File(pluginDir(context, id), "distribution").takeIf { it.isFile }?.readText()

    /** 在线安装时的来源（official / community）；本地导入与老包为 null。 */
    fun source(context: Context, id: String): String? =
        File(pluginDir(context, id), SOURCE_FILE).takeIf { it.isFile }?.readText()

    /** 插件包是否带了原生库（.so）。原生代码不受宿主能力检查约束，授权前要明确告知。 */
    fun hasNativeLibs(context: Context, id: String): Boolean =
        nativeLibDir(context, id, Build.SUPPORTED_ABIS) != null

    internal fun componentCode(context: Context, id: String): Long? =
        File(pluginDir(context, id), "versionCode").takeIf { it.isFile }?.readText()?.toLongOrNull()?.takeIf { it > 0 }

    internal fun action(context: Context, item: Component): ComponentAction = item.action(
        PluginRegistry.hasBuiltIn(item.id), pluginDir(context, item.id).exists(),
        distribution(context, item.id), componentCode(context, item.id)
    )

    /** 同一份包只更新目录版本，不重新下载，不重置实例授权。 */
    internal fun reuse(context: Context, item: Component, entries: List<Component>) {
        check(action(context, item) == ComponentAction.REUSE)
        val manifest = checkNotNull(manifestOf(context, item.id))
        check(manifest.id == item.id && manifest.version == item.version)
        verifiedContent(context, manifest)
        check(ComponentCatalog.isCurrent(entries) && item in entries)
        val directory = pluginDir(context, item.id)
        val tmp = File(directory, "versionCode.tmp")
        tmp.writeText(item.code.toString())
        check(tmp.renameTo(File(directory, "versionCode")))
    }

    fun installation(context: Context, id: String): String =
        File(pluginDir(context, id), "installation").takeIf { it.isFile }?.readText() ?: "legacy"

    fun verifiedContent(context: Context, manifest: AhupManifest): ByteArray {
        manifest.validate()
        val id = manifest.id
        val dir = pluginDir(context, id)
        val content = File(dir, manifest.contentFile).inputStream().use { it.readLimited(MAX_APK_BYTES) }
        val icon = File(dir, manifest.iconFile).inputStream().use { it.readLimited(1024 * 1024) }
        val existing = installedFingerprint(context, id)
        val status = verifySignature(manifest, content, icon, existing)
        val trust = File(dir, LOCAL_TRUST)
        if (distribution(context, id) != null) {
            check(existing != null && onlineSignatureAcceptable(source(context, id), status) &&
                existing.equals(manifest.signerFingerprint, ignoreCase = true)) { "在线插件签名与安装时不一致" }
        } else if (trust.isFile) {
            val raw = File(dir, MANIFEST_FILE).readBytes()
            check(localInstallAllowed(manifest, status, existing) && AhupManifest.parse(raw.decodeToString()) == manifest &&
                trust.readText() == localPackageDigest(raw, content, icon)) { "本地插件已变更，请重新导入" }
        } else {
            // Legacy installations predate explicit per-package trust.
            check(existing != null && installAllowed(manifest, status, existing)) { "插件签名不受信任" }
        }
        return content
    }

    fun uninstall(context: Context, id: String) {
        val dir = pluginDir(context, id)
        check(File(context.filesDir, "ahup_backup/$id").deleteRecursively() && dir.deleteRecursively()) {
            "插件卸载失败"
        }
    }

    /* ---------------- 签名 ---------------- */

    enum class SignatureStatus { TRUSTED, KNOWN, UNKNOWN, UNSIGNED, INVALID }

    /**
     * @param knownFingerprint 已安装版本的指纹（TOFU 比对用）；用于把"签名合法但不认识"
     *        细分为 KNOWN（同一作者）/ UNKNOWN（新作者）。
     */
    internal fun verifySignature(
        manifest: AhupManifest,
        apk: ByteArray,
        icon: ByteArray,
        knownFingerprint: String? = null
    ): SignatureStatus {
        if (manifest.signature.isBlank() || manifest.signerCert.isBlank()) {
            return if (manifest.signature.isBlank() && manifest.signerCert.isBlank() && manifest.signerFingerprint.isBlank())
                SignatureStatus.UNSIGNED else SignatureStatus.INVALID
        }
        return try {
            val cert = java.security.cert.CertificateFactory.getInstance("X.509")
                .generateCertificate(Base64.getDecoder().decode(manifest.signerCert).inputStream())
            val actualFingerprint = sha256Hex(cert.encoded)
            if (!actualFingerprint.equals(manifest.signerFingerprint, ignoreCase = true)) {
                return SignatureStatus.INVALID
            }

            val digest = MessageDigest.getInstance("SHA-256").digest(
                if (manifest.format == 4) signaturePayloadV4(manifest, apk, icon) else signaturePayloadV3(
                    apk = apk,
                    icon = icon,
                    id = manifest.id,
                    version = manifest.version,
                    entryClass = manifest.entryClass
                )
            )
            val sig = Signature.getInstance("SHA256withRSA")
            sig.initVerify(cert.publicKey)
            sig.update(digest)
            if (!sig.verify(Base64.getDecoder().decode(manifest.signature))) {
                return SignatureStatus.INVALID
            }

            when {
                actualFingerprint.equals(trustedFingerprint(), ignoreCase = true) ||
                    isHostSigner(actualFingerprint) -> SignatureStatus.TRUSTED
                knownFingerprint != null && actualFingerprint.equals(knownFingerprint, ignoreCase = true) ->
                    SignatureStatus.KNOWN
                else -> SignatureStatus.UNKNOWN
            }
        } catch (e: Throwable) {
            Log.w(TAG, "验签失败", e)
            SignatureStatus.INVALID
        }
    }

    /** 钉死的团队证书指纹（assets/ahup_trusted_fingerprint.txt，hex）。缺失 = 没有官方信任项。 */
    private fun trustedFingerprint(): String? = runCatching {
        com.ahu.ahutong.core.common.AppEnvironmentHolder.context().assets
            .open("ahup_trusted_fingerprint.txt").bufferedReader().readText().trim()
    }.getOrNull()?.takeIf { it.isNotBlank() }

    @Suppress("DEPRECATION")
    private fun isHostSigner(fingerprint: String): Boolean = runCatching {
        val context = com.ahu.ahutong.core.common.AppEnvironmentHolder.context()
        val info = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_SIGNATURES)
        info.signatures?.any { sha256Hex(it.toByteArray()) == fingerprint } == true
    }.getOrDefault(false)

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /* ---------------- 工具 ---------------- */

    private fun extractNativeLibs(apkBytes: ByteArray, dir: File) {
        var remaining = 64 * 1024 * 1024
        ZipInputStream(apkBytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory &&
                    entry.name.startsWith(LIB_PREFIX) &&
                    entry.name.endsWith(".so")
                ) {
                    require(entry.name.matches(Regex("lib/[A-Za-z0-9_-]+/[A-Za-z0-9_.+-]+[.]so")))
                    val out = File(dir, entry.name)
                    out.parentFile?.mkdirs()
                    val bytes = zip.readLimited(remaining)
                    remaining -= bytes.size
                    out.writeBytes(bytes)
                    out.setReadOnly()
                }
                zip.closeEntry()
            }
        }
    }

    internal fun readZip(raw: java.io.InputStream): Map<String, ByteArray> {
        val out = mutableMapOf<String, ByteArray>()
        raw.use { input ->
            // 魔数校验：非 ZIP 直接拒（连解析都不进）
            val magic = ByteArray(4)
            val read = input.read(magic)
            if (read < 4 || magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte()) {
                throw AhupException("不是有效的插件包（.ahup 是 ZIP 格式）")
            }
            ZipInputStream(java.io.SequenceInputStream(magic.inputStream(), input)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val max = when (entry.name) {
                        MANIFEST_FILE -> 64 * 1024
                        "icon.png" -> 1024 * 1024
                        APK_FILE -> MAX_APK_BYTES
                        "page.json" -> 128 * 1024
                        "h5.zip" -> H5Package.MAX_ZIP_BYTES
                        else -> throw AhupException("插件包包含未知文件")
                    }
                    require(!entry.isDirectory && entry.name !in out)
                    out[entry.name] = zip.readLimited(max)
                    zip.closeEntry()
                }
            }
        }
        return out
    }

    private const val TAG = "AhupInstaller"
}

/** inspect 的产出：落盘前的一切。manifestRaw 是包内原文（签名状态展示的凭据）。 */
class AhupCandidate(
    val manifest: AhupManifest,
    val manifestRaw: ByteArray,
    val apk: ByteArray,
    val icon: ByteArray,
    val signatureStatus: AhupInstaller.SignatureStatus,
    /** 同 id 已安装版本的指纹与包内不一致 → 安装按钮必须禁用，先卸载。 */
    val signerChanged: Boolean,
    val onlineInstalled: Boolean
) {
    internal val digest = localPackageDigest(manifestRaw, apk, icon)
    val blocked: Boolean get() = onlineInstalled || signerChanged || !localInstallAllowed(manifest, signatureStatus, null)
}

class AhupException(message: String) : Exception(message)

/**
 * .ahup v3 签名载荷：plugin.apk + icon + 规范化绑定串（id / version / entryClass）。
 * 绑定 manifest 身份，防止改 id 覆盖他人插件。
 */
internal fun signaturePayloadV3(
    apk: ByteArray,
    icon: ByteArray,
    id: String,
    version: String,
    entryClass: String
): ByteArray = apk + icon + "$id\n$version\n$entryClass".toByteArray(Charsets.UTF_8)

/** Bind manual approval to the exact three files shown at import, including unsigned metadata. */
internal fun localPackageDigest(raw: ByteArray, content: ByteArray, icon: ByteArray): String {
    val digest = MessageDigest.getInstance("SHA-256")
    for (part in listOf(raw, content, icon)) {
        digest.update(java.nio.ByteBuffer.allocate(4).putInt(part.size).array())
        digest.update(part)
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

internal fun localInstallAllowed(
    manifest: AhupManifest, status: AhupInstaller.SignatureStatus, previous: String?
): Boolean {
    if (previous != null && !previous.equals(manifest.signerFingerprint, true)) return false
    return when (status) {
        AhupInstaller.SignatureStatus.INVALID -> false
        AhupInstaller.SignatureStatus.UNSIGNED -> manifest.signature.isBlank() &&
            manifest.signerCert.isBlank() && manifest.signerFingerprint.isBlank()
        else -> true
    }
}

/** 本地包沿用原规则：可信签名放行，其他签名只允许声明式页面。 */
internal fun installAllowed(
    manifest: AhupManifest, status: AhupInstaller.SignatureStatus, previous: String?
): Boolean {
    if (previous != null && !previous.equals(manifest.signerFingerprint, true)) return false
    return when (status) {
        AhupInstaller.SignatureStatus.TRUSTED -> true
        AhupInstaller.SignatureStatus.KNOWN, AhupInstaller.SignatureStatus.UNKNOWN -> manifest.declarative
        else -> false
    }
}

/**
 * 在线包按来源分档：官方组件只认宿主可信密钥；社区组件认作者自己的合法签名（TOFU：
 * 首次安装记录指纹，之后更新必须同一作者）。无效或缺失签名一律拒绝，清单声明的指纹也必须匹配。
 */
internal fun installAllowed(
    source: Component, manifest: AhupManifest, status: AhupInstaller.SignatureStatus, previous: String?
): Boolean {
    if (previous != null && !previous.equals(manifest.signerFingerprint, true)) return false
    if (!source.sourceTrusted) return installAllowed(manifest, status, previous)
    return onlineSignatureAcceptable(source.source.name.lowercase(), status) && source.accepts(manifest, status)
}

/**
 * 已安装在线包的复核规则：安装时已经按当时的信任规则（宿主密钥，或面板背书）放行并记下来源，
 * 这里只要求签名仍然合法且是同一作者；没有来源记录的是老安装，仍按宿主密钥复核。
 */
internal fun onlineSignatureAcceptable(installedSource: String?, status: AhupInstaller.SignatureStatus): Boolean =
    if (installedSource != null) {
        status == AhupInstaller.SignatureStatus.KNOWN || status == AhupInstaller.SignatureStatus.UNKNOWN ||
            status == AhupInstaller.SignatureStatus.TRUSTED
    } else {
        status == AhupInstaller.SignatureStatus.TRUSTED
    }

internal fun signaturePayloadV4(manifest: AhupManifest, content: ByteArray, icon: ByteArray): ByteArray {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        fun field(data: ByteArray) {
            out.writeInt(data.size)
            out.write(data)
        }
        with(manifest) {
            listOf("AHUP4", id, title, summary, tint.toString(), version, author, entryClass,
                iconFile, apiLevel.toString(), sdkVersion, signerFingerprint, signerCert,
                capabilities.sorted().joinToString(","), domains.sorted().joinToString(",")
            ).forEach { field(it.encodeToByteArray()) }
        }
        field(content)
        field(icon)
    }
    return bytes.toByteArray()
}
