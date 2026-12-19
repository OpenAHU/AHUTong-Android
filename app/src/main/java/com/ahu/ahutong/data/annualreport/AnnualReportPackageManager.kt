package com.ahu.ahutong.data.annualreport

import android.content.Context
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.data.network.AhuHttp
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 年度报告在线包：拉清单 → 验签 → 下载 → 校 sha256/size → 解压安装到
 * `filesDir/annual_report/packages/v<version>/`，WebView 从那里加载。
 * 任何一步失败都退回已装版本（宁缺勿错）；一版都没有时调用方退回包内资产或原生文字版。
 */
object AnnualReportPackageManager {

    /** ESA Pages 的年度报告清单地址；空串 = 没有在线源（只用包内 assets，测试路径）。 */
    const val MANIFEST_URL = "https://ahutongassests.muxyang.com/manifest.json"

    private const val PACKAGES_DIR = "packages"
    private const val CURRENT_FILE = "current.json"
    private const val DEBUG_PREFS = "annual_report_debug"
    private const val DEBUG_URL_KEY = "manifest_url"
    private const val MAX_MANIFEST_BYTES = 64 * 1024
    private const val MAX_SIGNATURE_BYTES = 2048
    private const val MAX_KEY_RESPONSE_BYTES = 4096
    private const val FETCH_ATTEMPTS = 2
    private const val FETCH_RETRY_DELAY_MS = 400L

    data class InstalledPackage(val version: Int, val year: Int, val entry: String, val dir: File)

    private const val METADATA_BUDGET_MS = 6_000L

    // 清单/签名只走短超时的客户端：包检查卡住时快速退回已装版本
    private val metadataClient: OkHttpClient by lazy {
        AhuHttp.plain(connectTimeoutSeconds = 2, readTimeoutSeconds = 3, callTimeoutSeconds = 4).build()
    }

    private val client: OkHttpClient by lazy {
        AhuHttp.plain(connectTimeoutSeconds = 10, readTimeoutSeconds = 30).build()
    }

    private fun packagesRoot(context: Context): File =
        File(File(context.applicationContext.filesDir, "annual_report"), PACKAGES_DIR)

    /** release 只认 [MANIFEST_URL]；debug 可在调试页填一个覆盖地址（含回环明文，配合 adb reverse 联调）。 */
    fun manifestUrl(context: Context): String? {
        if (BuildConfig.DEBUG) {
            debugManifestUrl(context).takeIf { it.isNotBlank() }?.let { return it.trim() }
        }
        return MANIFEST_URL.takeIf { it.isNotBlank() }
    }

    fun debugManifestUrl(context: Context): String =
        context.applicationContext.getSharedPreferences(DEBUG_PREFS, Context.MODE_PRIVATE)
            .getString(DEBUG_URL_KEY, null).orEmpty()

    fun setDebugManifestUrl(context: Context, url: String?) {
        val edit = context.applicationContext.getSharedPreferences(DEBUG_PREFS, Context.MODE_PRIVATE).edit()
        if (url.isNullOrBlank()) edit.remove(DEBUG_URL_KEY) else edit.putString(DEBUG_URL_KEY, url.trim())
        edit.apply()
    }

    /** 本地已装好的那一版（不发请求）；没有或目录损坏返回 null。 */
    fun installed(context: Context): InstalledPackage? {
        val root = packagesRoot(context)
        val meta = runCatching { JsonParser.parseString(File(root, CURRENT_FILE).readText()).asJsonObject }.getOrNull() ?: return null
        val version = runCatching { meta.get("version").asInt }.getOrNull() ?: return null
        val year = runCatching { meta.get("year").asInt }.getOrNull() ?: return null
        val entry = runCatching { meta.get("entry").asString }.getOrNull() ?: return null
        if (!AnnualReportManifest.isSafeEntry(entry)) return null
        val dir = File(root, "v$version")
        if (!File(dir, entry).isFile) return null
        return InstalledPackage(version, year, entry, dir)
    }

    /** 检查更新并安装；任何失败返回已装版本（可能就是 null）。 */
    suspend fun ensure(context: Context, appBuild: Int = BuildConfig.VERSION_CODE): InstalledPackage? =
        withContext(Dispatchers.IO) {
            val app = context.applicationContext
            val current = installed(app)
            val url = manifestUrl(app) ?: return@withContext current
            val startedAtMs = System.nanoTime() / 1_000_000L
            val attempt = runCatching { fetchAndInstall(app, url, appBuild, current) }
                .getOrElse { PackageAttempt(current, null, updated = false, attempted = true, failAt = "install") }
            if (attempt.attempted && (attempt.updated || attempt.failAt != null)) {
                AnnualReportStats.report(
                    app,
                    AnnualReportStats.EVENT_PKG,
                    mapOf(
                        "installedBefore" to current?.version,
                        "targetVersion" to attempt.targetVersion,
                        "updated" to attempt.updated,
                        "ok" to (attempt.failAt == null),
                        "failAt" to attempt.failAt,
                        "ms" to (System.nanoTime() / 1_000_000L - startedAtMs).coerceAtLeast(0L)
                    )
                )
            }
            attempt.pkg
        }

    private fun failed(current: InstalledPackage?, targetVersion: Int?, failAt: String): PackageAttempt =
        PackageAttempt(current, targetVersion, updated = false, attempted = true, failAt = failAt)

    private data class PackageAttempt(
        val pkg: InstalledPackage?,
        val targetVersion: Int?,
        val updated: Boolean,
        val attempted: Boolean,
        val failAt: String?
    )

    private fun fetchAndInstall(context: Context, manifestUrl: String, appBuild: Int, current: InstalledPackage?): PackageAttempt {
        val stamp = System.currentTimeMillis()
        val metadataDeadline = System.nanoTime() / 1_000_000L + METADATA_BUDGET_MS
        val manifestBytes = fetchBytes(withCacheBuster(manifestUrl, stamp), MAX_MANIFEST_BYTES, metadataDeadline)
            ?: return failed(current, null, "manifest")
        val signature = fetchBytes(withCacheBuster("$manifestUrl.sig", stamp), MAX_SIGNATURE_BYTES, metadataDeadline)
            ?: return failed(current, null, "sig")
        // 先验签再信清单：验不过整份作废，什么都不动
        if (!AnnualReportManifestVerifier.verify(manifestBytes, signature)) return failed(current, null, "verify")
        val manifest = AnnualReportManifest.parse(manifestBytes, allowLoopbackHttp = BuildConfig.DEBUG)
            ?: return failed(current, null, "manifest_parse")
        if (!manifest.accepts(appBuild)) return failed(current, manifest.version, "gate")
        if (current != null && current.version >= manifest.version) {
            return PackageAttempt(current, manifest.version, updated = false, attempted = false, failAt = null)
        }

        val root = packagesRoot(context)
        if (!root.isDirectory && !root.mkdirs()) return failed(current, manifest.version, "install")
        val raw = File(root, ".download.bin")
        val zip = File(root, ".download.zip")
        try {
            // 下载/校验失败重试一次：进页先校验最新的链路不该被一次网络抖动打断
            var downloaded = fetchZip(manifest, raw, zip)
            if (!downloaded) downloaded = fetchZip(manifest, raw, zip)
            if (!downloaded) {
                return failed(current, manifest.version, "download")
            }
            val staging = File(root, ".staging-v${manifest.version}")
            staging.deleteRecursively()
            if (!staging.mkdirs()) return failed(current, manifest.version, "extract")
            val error = AnnualReportZip.extract(zip, staging, manifest.entry)
            if (error != null) {
                staging.deleteRecursively()
                return failed(current, manifest.version, "extract")
            }
            val target = File(root, "v${manifest.version}")
            target.deleteRecursively()
            if (!staging.renameTo(target)) {
                staging.deleteRecursively()
                return failed(current, manifest.version, "install")
            }
            val installed = InstalledPackage(manifest.version, manifest.year, manifest.entry, target)
            writeCurrent(root, installed, manifest.sha256)
            // 新版本和上一版都留着；更早的清掉
            prune(root, keep = setOfNotNull(target.name, current?.dir?.name))
            return PackageAttempt(installed, manifest.version, updated = true, attempted = true, failAt = null)
        } finally {
            raw.delete()
            zip.delete()
        }
    }

    /**
     * 下载并得到校验过的明文 zip。
     * 明文包：直接下到 zip，校 size + sha256。
     * 加密包（aes-256-gcm）：先从 keyUrl 取本版密钥 → 下载密文（长度 = 明文 size + 16 字节 tag）→ GCM 解密到 zip（tag 不对即失败）→ 再校明文的 size + sha256。
     */
    private fun fetchZip(manifest: AnnualReportManifest, raw: File, zip: File): Boolean {
        if (!manifest.encrypted) {
            return download(manifest.packageUrl, zip, manifest.size) && fileMatches(zip, manifest.size, manifest.sha256)
        }
        val keyUrl = manifest.keyUrl ?: return false
        val iv = manifest.iv?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() } ?: return false
        val key = fetchBytes(withCacheBuster(keyUrl, System.currentTimeMillis()), MAX_KEY_RESPONSE_BYTES)
            ?.let(AnnualReportCrypto::parseKey) ?: return false
        if (!download(manifest.packageUrl, raw, manifest.size + AnnualReportCrypto.TAG_BYTES)) return false
        val decrypted = runCatching {
            raw.inputStream().use { input ->
                zip.outputStream().use { output ->
                    AnnualReportCrypto.decryptGcm(input, output, key, iv)
                }
            }
        }.getOrDefault(false)
        return decrypted && fileMatches(zip, manifest.size, manifest.sha256)
    }

    private fun fileMatches(file: File, size: Long, sha256: String): Boolean {
        if (!file.isFile || file.length() != size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == sha256
    }

    private fun writeCurrent(root: File, pkg: InstalledPackage, sha256: String) {
        val text = "{\"version\":${pkg.version},\"year\":${pkg.year},\"entry\":\"${pkg.entry}\"," +
            "\"sha256\":\"$sha256\",\"installedAt\":${System.currentTimeMillis()}}"
        val temp = File(root, "$CURRENT_FILE.tmp")
        temp.writeText(text)
        val target = File(root, CURRENT_FILE)
        if (!temp.renameTo(target)) {
            target.delete()
            temp.renameTo(target)
        }
    }

    private fun prune(root: File, keep: Set<String>) {
        root.listFiles().orEmpty().forEach { file ->
            if (file.isDirectory && file.name.matches(Regex("v\\d+")) && file.name !in keep) file.deleteRecursively()
        }
    }

    private fun withCacheBuster(url: String, stamp: Long): String =
        url + (if (url.contains('?')) "&" else "?") + "t=$stamp"

    private fun fetchBytes(url: String, limit: Int, deadlineMs: Long = Long.MAX_VALUE): ByteArray? {
        repeat(FETCH_ATTEMPTS) { attempt ->
            if (System.nanoTime() / 1_000_000L >= deadlineMs) return null
            runCatching { fetchBytesOnce(url, limit) }.getOrNull()?.let { return it }
            if (attempt < FETCH_ATTEMPTS - 1 && System.nanoTime() / 1_000_000L < deadlineMs) {
                runCatching { Thread.sleep(FETCH_RETRY_DELAY_MS) }
            }
        }
        return null
    }

    private fun fetchBytesOnce(url: String, limit: Int): ByteArray? {
        val request = Request.Builder()
            .url(url)
            .header("Cache-Control", "no-cache")
            .build()
        metadataClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body ?: return null
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    if (out.size() > limit) return null
                }
            }
            return out.toByteArray()
        }
    }

    /** 下载到文件；超过 [maxBytes] 立即中断并返回 false。 */
    private fun download(url: String, target: File, maxBytes: Long): Boolean {
        val request = Request.Builder().url(url).header("Cache-Control", "no-cache").build()
        var total = 0L
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return false
            val body = response.body ?: return false
            body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > maxBytes || total > AnnualReportManifest.MAX_PACKAGE_BYTES + AnnualReportCrypto.TAG_BYTES) return false
                        out.write(buffer, 0, read)
                    }
                }
            }
        }
        return total > 0
    }
}
