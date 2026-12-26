package com.ahu.ahutong.sdk

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import com.ahu.ahutong.BuildConfig
import com.ahu.ahutong.core.common.diagnostics.DiagnosticSanitizer
import com.ahu.ahutong.core.common.diagnostics.FeedbackDiagnostics
import com.ahu.ahutong.data.config.StartupConfigSync
import com.ahu.ahutong.data.model.Card
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.User
import com.ahu.ahutong.data.network.AhuHttp
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import androidx.annotation.Keep
import com.ahu.ahutong.data.model.Exam
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import androidx.core.content.edit
import com.ahu.ahutong.data.crawler.model.adwnh.Balance
import com.ahu.ahutong.data.crawler.model.jwxt.GradeResponse
import kotlinx.coroutines.withContext
import android.content.Intent
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Build
import android.os.Environment
import java.io.FileInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.system.exitProcess
import org.conscrypt.Conscrypt
import okhttp3.Request
import java.security.MessageDigest
import java.security.Security
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate


/**
 * @Author Yukon
 * @Email 605606366@qq.com
 */

/**
 * Rust SDK 的 Kotlin 封装层
 * 负责加载 native 库并提供类型安全的接口
 */
@Keep
object RustSDK {

    private const val TAG_HOTUPDATE = "HotUpdate"
    private const val LIB_NAME = "libahutong_rs.so"
    private val SHA256_HEX_REGEX = Regex("^[0-9a-fA-F]{64}$")
    private var isLoaded = false
    @Volatile private var nativeLogBridgeActive = false
    private val scope = kotlinx.coroutines.CoroutineScope(Dispatchers.IO + kotlinx.coroutines.SupervisorJob())
    private val updateConfigClient by lazy {
        AhuHttp.plain(
            connectTimeoutSeconds = 5,
            readTimeoutSeconds = 5,
            followRedirects = false,
            followSslRedirects = false
        ).build()
    }
    private val calendarClient by lazy {
        AhuHttp.plain(followRedirects = false, followSslRedirects = false).build()
    }

    init {
        // Keep Conscrypt as well
        Security.insertProviderAt(Conscrypt.newProvider(), 1)
    }

    fun isNativeLoaded(): Boolean = isLoaded

    fun isNativeLogBridgeActive(): Boolean = nativeLogBridgeActive

    /** Called by the optional native log bridge; no UI or Sentry work runs on the Rust thread. */
    @Keep
    @JvmStatic
    fun nativeLogGeneration(): Long = FeedbackDiagnostics.currentGeneration()

    @Keep
    @JvmStatic
    fun captureNativeLog(generation: Long, level: Int, target: String, message: String) {
        nativeLogBridgeActive = true
        runCatching { FeedbackDiagnostics.recordNative(generation, level, target, message) }
    }


    private val loadLock = Any()
    @Volatile
    private var hotUpdateChecked = false

    /**
     * 同步加载原生库（不发起热更新网络检查），供冷启动/后台任务在首次校内请求前立即就绪。
     */
    fun loadLibrarySync(context: Context): Boolean {
        if (isLoaded) return true
        synchronized(loadLock) {
            if (isLoaded) return true
            val appContext = context.applicationContext ?: context
            return try {
                val prefs = appContext.getSharedPreferences("rust_sdk_config", Context.MODE_PRIVATE)
                val lastVersionCode = prefs.getLong("app_version_code", Context.MODE_PRIVATE.toLong())
                val packageInfo = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
                val currentVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    packageInfo.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    packageInfo.versionCode.toLong()
                }

                val libDir = appContext.getDir("jniLibs", Context.MODE_PRIVATE)
                val customLib = File(libDir, LIB_NAME)

                Log.d(TAG_HOTUPDATE, "Checking custom lib at: ${customLib.absolutePath}, exists: ${customLib.exists()}")

                if (BuildConfig.DEBUG && customLib.exists()) {
                    if (customLib.delete()) {
                        Log.i(TAG_HOTUPDATE, "removed cached hot-update library for debug build")
                    } else {
                        Log.w(TAG_HOTUPDATE, "failed to remove cached hot-update library for debug build")
                    }
                }

                if (currentVersionCode > lastVersionCode) {
                    Log.i(TAG_HOTUPDATE, "App updated ($lastVersionCode -> $currentVersionCode), clearing hotUpdate libs")
                    if (customLib.exists()) {
                        customLib.delete()
                    }
                    prefs.edit { putLong("app_version_code", currentVersionCode) }
                }

                if (!BuildConfig.DEBUG && customLib.exists()) {
                    val savedSha = prefs.getString("so_sha256", "").orEmpty()
                    val savedKsSig = prefs.getString("so_keystore_signature", "").orEmpty()
                    val savedKsAlg = prefs.getString("so_keystore_alg", "").orEmpty()
                    if (!verifySoIntegrity(appContext, customLib, savedSha, savedKsSig, savedKsAlg)) {
                        Log.w(TAG_HOTUPDATE, "HotUpdate: pre-load verification failed, deleting custom .so")
                        customLib.delete()
                    } else {
                        try {
                            try { System.loadLibrary("c++_shared") } catch (e: Throwable) { Log.w(TAG_HOTUPDATE, "Failed to load c++_shared: ${e.message}") }
                            System.load(customLib.absolutePath)
                            Log.i(TAG_HOTUPDATE, "HotUpdate: already load: ${customLib.absolutePath}")
                            isLoaded = true
                            return true
                        } catch (e: Throwable) {
                            customLib.delete()
                            Log.e(TAG_HOTUPDATE, "HotUpdate: failed to load .so, corrupted files have been deleted. Error: ${e.message}", e)
                        }
                    }
                }

                System.loadLibrary("ahutong_rs")
                isLoaded = true
                Log.i(TAG_HOTUPDATE, "Native: load .so success")
                true
            } catch (e: Throwable) {
                Log.e(TAG_HOTUPDATE, "Native: load .so failed", e)
                false
            }
        }
    }

    /**
     * 加载 Library 并触发一次后台热更新检查
     * @param context 上下文
     * @param onHotUpdateFound 当发现热更新并准备下载时，回调此函数。
     * @param onHotUpdateSuccess 当热更新下载成功并覆盖后，回调此函数。可以在这里处理弹窗逻辑。
     * @param onHotUpdateFinished 当热更新检查结束后，回调此函数。在这里调用ApkUpdate。
     */
    fun loadLibrary(
        context: Context,
        onHotUpdateFound: (() -> Unit)? = null,
        onHotUpdateSuccess: (() -> Unit)? = null,
        onHotUpdateFinished: (() -> Unit)? = null
    ){
        val loaded = loadLibrarySync(context)
        if (!loaded) {
            onHotUpdateFinished?.invoke()
            return
        }
        val shouldCheck = synchronized(loadLock) {
            if (hotUpdateChecked) {
                false
            } else {
                hotUpdateChecked = true
                true
            }
        }
        if (shouldCheck) {
            checkUpdate(context, onHotUpdateFound, onHotUpdateSuccess, onHotUpdateFinished)
        } else {
            onHotUpdateFinished?.invoke()
        }
    }

    private fun getConscryptSocketFactory(): javax.net.ssl.SSLSocketFactory {
        val context = javax.net.ssl.SSLContext.getInstance("TLS", "Conscrypt")
        context.init(null, null, null) // 使用默认的 TrustManager，Conscrypt 会处理根证书
        return context.socketFactory
    }

    /**
     * 后台检查并下载更新.so文件
     */
    private fun checkUpdate(
        context: Context,
        onFound: (() -> Unit)? = null,
        onSuccess: (() -> Unit)? = null,
        onFinished: (() -> Unit)? = null
    ) {
        if (BuildConfig.DEBUG) {
            Log.i(TAG_HOTUPDATE, "native hot update check disabled for debug build")
            onFinished?.invoke()
            return
        }

        if (!android.os.Process.is64Bit()) {
            Log.w(TAG_HOTUPDATE, "current device is not a 64-bit environment, skip the hotUpdate")
            onFinished?.invoke()
            return
        }

        scope.launch(Dispatchers.IO) {
            try {
                val prefs = context.getSharedPreferences("rust_sdk_config", Context.MODE_PRIVATE)
                val currentVersion = prefs.getInt("so_version", 301)

                val originalConfigUrl = getUpdateConfigUrl()
                val candidateUrls = listOf(
                    "https://openahu.muxyang.com/api/check_update",
                    originalConfigUrl
                ).distinct()

                Log.i(
                    TAG_HOTUPDATE,
                    "checkUpdate start. currentVersion=$currentVersion, candidates=$candidateUrls, " +
                            "is64Bit=${android.os.Process.is64Bit()}, thread=${Thread.currentThread().name}"
                )

                // 2) 发起网络请求（优先走加速节点，失败自动回退主站）
                var usedConfigUrl = originalConfigUrl
                var jsonStr: String? = null
                for (candidate in candidateUrls) {
                    val validatedUrl = runCatching {
                        URL(candidate).also(::requireTrustedUpdateUrl).toString()
                    }.getOrNull() ?: continue
                    val startMs = System.currentTimeMillis()
                    val fetched = try {
                        val request = Request.Builder()
                            .url(validatedUrl)
                            .header("User-Agent", "RustSdkHotUpdate/1.0 (Android)")
                            .header("Accept", "application/json")
                            .header("Connection", "close")
                            .build()
                        updateConfigClient.newCall(request).execute().use { response ->
                            val code = response.code
                            val body = response.body.string()
                            val cost = System.currentTimeMillis() - startMs
                            Log.i(TAG_HOTUPDATE, "checkUpdate http done. url=$validatedUrl code=$code cost=${cost}ms")
                            if (response.isSuccessful && body.isNotBlank()) body else null
                        }
                    } catch (e: Exception) {
                        val cost = System.currentTimeMillis() - startMs
                        Log.w(TAG_HOTUPDATE, "checkUpdate network error after ${cost}ms. url=$validatedUrl, ex=${e.message}")
                        null
                    }
                    if (fetched != null) {
                        jsonStr = fetched
                        usedConfigUrl = validatedUrl
                        break
                    }
                }
                if (jsonStr == null) {
                    return@launch
                }
                val configUrl = usedConfigUrl

                // 3) 解析 JSON（带保护日志）
                val config: UpdateConfig = try {
                    Gson().fromJson(jsonStr, UpdateConfig::class.java).also {
                        requireTrustedUpdateUrl(URL(it.url))
                        Log.i(
                            TAG_HOTUPDATE,
                            "checkUpdate parsed config ok. remoteVersion=${it.version}, soUrl=${it.url.take(200)}"
                        )
                    }
                } catch (e: Exception) {
                    Log.e(
                        TAG_HOTUPDATE,
                        "checkUpdate parse json failed. url=$configUrl, json(first300)=${jsonStr.take(300)}",
                        e
                    )
                    return@launch
                }

                // 4) 版本判断 & 下载
                try {
                    if (config.version > currentVersion) {
                        Log.i(
                            TAG_HOTUPDATE,
                            "new version found. remote=${config.version} > local=$currentVersion. start download..."
                        )

                        withContext(Dispatchers.Main) {
                            onFound?.invoke()
                        }

                        val success = downloadAndSave(
                            context = context,
                            urlStr = config.url,
                            expectSha256Hex = config.sha256,
                            signatureBase64 = config.signature.orEmpty(),
                            keystoreSignature = config.keystoreSignature.orEmpty(),
                            keystoreAlg = config.keystoreAlg.orEmpty(),
                        )

                        if (success) {
                            prefs.edit()
                                .putInt("so_version", config.version)
                                .putString("so_sha256", config.sha256.lowercase())
                                .putString("so_keystore_signature", config.keystoreSignature.orEmpty())
                                .putString("so_keystore_alg", config.keystoreAlg.orEmpty())
                                .apply()
                            Log.i(TAG_HOTUPDATE, "hotUpdate download success. saved version=${config.version}")

                            withContext(Dispatchers.Main) {
                                onSuccess?.invoke()
                            }
                        } else {
                            Log.w(TAG_HOTUPDATE, "hotUpdate downloadAndSave failed. remote=${config.version}")
                        }
                    } else {
                        Log.d(
                            TAG_HOTUPDATE,
                            "no update needed. local=$currentVersion, remote=${config.version}"
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG_HOTUPDATE, "checkUpdate post-process failed", e)
                }
            } finally {
                withContext(Dispatchers.Main) { onFinished?.invoke() }
            }
        }
    }


    /**
     * 下载并覆盖旧文件
     */
    private fun downloadAndSave(
        context: Context,
        urlStr: String,
        expectSha256Hex: String,
        signatureBase64: String,
        keystoreSignature: String = "",
        keystoreAlg: String = "",
    ): Boolean {
        if (!isHttpsUrl(urlStr)) {
            Log.w(TAG_HOTUPDATE, "reject hotUpdate download: non-HTTPS url")
            return false
        }
        if (!SHA256_HEX_REGEX.matches(expectSha256Hex)) {
            Log.w(TAG_HOTUPDATE, "reject hotUpdate download: invalid sha256")
            return false
        }
        if (signatureBase64.isBlank() && keystoreSignature.isBlank()) {
            Log.w(TAG_HOTUPDATE, "reject hotUpdate download: missing signature")
            return false
        }

        // 使用与 loadLibrary 一致的路径获取方式
        val libDir = context.getDir("jniLibs", Context.MODE_PRIVATE)
        val tempFile = File(libDir, "$LIB_NAME.tmp")
        val targetFile = File(libDir, LIB_NAME)

        try {
            if (tempFile.exists()) tempFile.delete()

            Log.i(TAG_HOTUPDATE, "native downloadUpdate: $urlStr -> ${tempFile.absolutePath}")

            val ok = try {
                downloadUpdate(urlStr, tempFile.absolutePath, expectSha256Hex, signatureBase64)
            } catch (t: Throwable) {
                Log.e(TAG_HOTUPDATE, "downloadUpdate native call failed", t)
                false
            }

            if (!ok || !tempFile.exists() || tempFile.length() <= 0L) {
                Log.e(TAG_HOTUPDATE, "downloadUpdate failed or temp file missing/empty")
                tempFile.delete()
                return false
            }

            if (!verifySoIntegrity(context, tempFile, expectSha256Hex, keystoreSignature, keystoreAlg)) {
                Log.e(TAG_HOTUPDATE, "downloaded .so failed sha256/keystore signature verification")
                tempFile.delete()
                return false
            }

            if (targetFile.exists() && !targetFile.delete()) {
                Log.w(TAG_HOTUPDATE, "Failed to delete existing target file: ${targetFile.absolutePath}")
            }

            var moveSuccess = false
            if(tempFile.renameTo(targetFile)) {
                moveSuccess = true
            } else {
                Log.w(TAG_HOTUPDATE, "renameTo failed, trying copy...")
                try {
                    tempFile.inputStream().use { input ->
                        FileOutputStream(targetFile).use { output ->
                            input.copyTo(output)
                        }
                    }
                    tempFile.delete()
                    moveSuccess = true
                } catch (e: Exception) {
                    Log.e(TAG_HOTUPDATE, "Copy failed", e)
                }
            }

            if (!moveSuccess) {
                Log.e(TAG_HOTUPDATE, "Failed to move/copy file to target: ${targetFile.absolutePath}")
                return false
            }

            targetFile.setReadable(true, true)
            targetFile.setExecutable(true, true)

            Log.i(TAG_HOTUPDATE, "hotUpdate success! Saved to: ${targetFile.absolutePath}. take effect on the next startup")
            return true
        } catch (e: Exception) {
            Log.e(TAG_HOTUPDATE, "downloadAndSave failed", e)
            tempFile.delete()
            return false
        }
    }

    private fun isHttpsUrl(urlStr: String): Boolean {
        return runCatching {
            URL(urlStr).protocol.equals("https", ignoreCase = true)
        }.getOrDefault(false)
    }

    /**
     * 初始化 SDK
     * @param cookiesJson 之前保存的 Cookie JSON 字符串，如果没有则传空字符串
     */
    external fun init(cookiesJson: String)

    /**
     * 导出当前的 Cookies
     * @return JSON 格式的 Cookie 字符串
     */
    external fun dumpCookies(): String?

    /**
     * 登录 (底层 Rust 实现)
     * @return 返回 JSON 字符串：成功返回 User 对象 JSON，失败返回 {"error": "..."}
     */
    private external fun login(username: String, password: String): String

    /**
     * 获取课表 (底层 Rust 实现)
     * @return 返回 JSON 字符串：成功返回 List<Course> JSON，失败返回 {"error": "..."}
     */
    private external fun getSchedule(): String

    /**
     * 刷新 Token (底层 Rust 实现)
     * @return 成功返回 token 字符串，失败返回 "ERROR: ..."
     */
    external fun refreshToken(): String

    /**
     * 获取扁平化的 Cookie 列表 JSON (用于同步给 Android OkHttp)
     * @return JSON 数组字符串 [{"name": "...", ...}]
     */
    external fun getCookiesList(): String

    external fun getQrcode(): String?

    /**
     * 获取校园卡余额
     * @return JSON 字符串
     */
    external fun getBalance(): String?

    /**
     * 获取考试信息
     * @return JSON 字符串
     */
    external fun getExamInfo(): String

    /**
     * 获取成绩信息 (原始 JSON)
     * @return JSON 字符串
     */
    external fun getGrade(): String

    /**
     * 下载校历图片到指定路径
     * @param savePath 保存路径
     * @return 是否成功
     */
    external fun downloadSchoolCalendar(savePath: String): Boolean

    /**
     * 获取更新日志
     * @return String
     */
    @JvmStatic external fun getUpdateLog(): String

    /**
     * 获取版本号
     * @return String
     */
    @JvmStatic external fun getVersionName(): String

    /**
     * 获取热更新链接
     * @return String
     */
    @JvmStatic external fun getUpdateConfigUrl(): String

    /**
     * 获取服务端 ip
     * @return String
     */
    @JvmStatic external fun getApiServerIp(): String

    /**
     * 检查 APK 更新
     * @return String
     */
    @JvmStatic external fun checkApkUpdate(currentVersionCode: Long): String

    private external fun downloadUpdate(
        url: String,
        savePath: String,
        expectedSha256: String,
        signature: String
    ): Boolean

    private external fun downloadApkUpdate(
        url: String,
        savePath: String,
        expectedSha256: String,
        signature: String
    ): Boolean

    private external fun downloadApkUpdateWithProgress(
        url: String,
        savePath: String,
        expectedSha256: String,
        signature: String,
        callback: ProgressCallback
    ): Boolean

    /**
     * 启动本地 HTTP 服务
     * @param port 端口号，传 0 则随机分配
     * @return JSON 字符串：成功 {"port": 12345, "token": "xxx"}，失败 {"error": "..."}
     */
    external fun startServer(port: Int): String

    /**
     * 启动本地 HTTP 服务，并在启动前初始化 Rust 侧持久化。
     * @param storagePath Rust 可写入的私有目录
     * @param seedCookiesJson 旧版本由 Android/MMKV 保存的 cookie，用于首次迁移
     */
    external fun startServerWithStorage(
        port: Int,
        storagePath: String,
        seedCookiesJson: String
    ): String

    private external fun kvPutString(boxName: String, key: String, value: String): Boolean
    private external fun kvGetString(boxName: String, key: String): String?
    private external fun kvRemove(boxName: String, key: String): Boolean
    private external fun kvClearBox(boxName: String): Boolean

    /**
     * 停止本地 HTTP 服务
     */
    external fun stopServer()

    /**
     * 获取已缓存的校历文件
     */
    fun getCachedSchoolCalendar(context: Context): File? {
        val dir = File(context.filesDir, "images")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "xiaoli.jpg")
        return if (isValidCalendarImage(file)) file else {
            if (file.exists()) file.delete()
            null
        }
    }

    suspend fun fetchSchoolCalendar(context: Context, onProgress: (Float) -> Unit): File? {
        return withContext(Dispatchers.IO) {
            try {
                // 优先使用 filesDir 保证持久化
                val dir = File(context.filesDir, "images")
                if (!dir.exists()) dir.mkdirs()
                val saveFile = File(dir, "xiaoli.jpg")

                if (isValidCalendarImage(saveFile)) {
                    Log.d("RustSDK", "Found cached calendar: ${saveFile.absolutePath}")
                    onProgress(1.0f)
                    return@withContext saveFile
                }

                Log.d("RustSDK", "Downloading calendar to file: ${saveFile.absolutePath}")
                // Use Kotlin implementation to bypass SNI block
                val success = downloadSchoolCalendarKotlin(saveFile.absolutePath, onProgress)
                Log.d("RustSDK", "Download result: $success")
                if (success && isValidCalendarImage(saveFile)) {
                    saveFile
                } else {
                    null
                }
            } catch (e: Exception) {
                Log.e(TAG_HOTUPDATE, "Failed to fetch calendar", e)
                null
            }
        }
    }

    private fun downloadSchoolCalendarKotlin(savePath: String, onProgress: (Float) -> Unit): Boolean {
        val urlStr = "https://openahu.org/download/xiaoli.jpg"
        val saveFile = File(savePath)
        val tempFile = File(saveFile.parentFile, "${saveFile.name}.part")
        return try {
            tempFile.delete()
            val request = Request.Builder().url(urlStr).build()
            calendarClient.newCall(request).execute().use { response ->
                require(response.isSuccessful) { "Calendar download returned HTTP ${response.code}" }
                require(response.header("Content-Type")?.substringBefore(';')?.startsWith("image/") == true) {
                    "Calendar download returned a non-image response"
                }
                val totalBytes = response.body.contentLength()
                var downloadedBytes = 0L
                response.body.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(8 * 1024)
                        var bytes = input.read(buffer)
                        while (bytes >= 0) {
                            output.write(buffer, 0, bytes)
                            downloadedBytes += bytes
                            if (totalBytes > 0) {
                                onProgress(downloadedBytes.toFloat() / totalBytes)
                            }
                            bytes = input.read(buffer)
                        }
                        output.fd.sync()
                    }
                }
                require(downloadedBytes > 0) { "Calendar image is empty" }
                require(totalBytes <= 0 || downloadedBytes == totalBytes) {
                    "Calendar image is incomplete"
                }
            }
            require(isValidCalendarImage(tempFile)) { "Calendar response cannot be decoded" }
            try {
                Files.move(
                    tempFile.toPath(),
                    saveFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: Exception) {
                Files.move(tempFile.toPath(), saveFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG_HOTUPDATE, "Failed to download calendar (Kotlin fallback)", e)
            tempFile.delete()
            false
        }
    }

    private fun isValidCalendarImage(file: File): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return options.outWidth > 0 && options.outHeight > 0
    }

    private fun verifySoIntegrity(
        context: Context,
        file: File,
        expectedSha256: String,
        keystoreSignature: String,
        keystoreAlg: String,
    ): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        if (!SHA256_HEX_REGEX.matches(expectedSha256)) return false
        val actualSha = runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(16 * 1024)
                var n = fis.read(buf)
                while (n >= 0) {
                    md.update(buf, 0, n)
                    n = fis.read(buf)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull() ?: return false
        if (!actualSha.equals(expectedSha256, ignoreCase = true)) return false

        if (keystoreSignature.isNotBlank()) {
            val alg = keystoreAlg.ifBlank { "SHA256withRSA" }
            val sigBytes = runCatching { Base64.decode(keystoreSignature, Base64.DEFAULT) }.getOrNull() ?: return false
            val cert = getVerifiedAppCertificate(context) ?: return false
            return runCatching {
                val verifier = Signature.getInstance(alg)
                verifier.initVerify(cert.publicKey)
                FileInputStream(file).use { fis ->
                    val buf = ByteArray(16 * 1024)
                    var n = fis.read(buf)
                    while (n >= 0) {
                        verifier.update(buf, 0, n)
                        n = fis.read(buf)
                    }
                }
                verifier.verify(sigBytes)
            }.getOrDefault(false)
        }
        return true
    }

    private fun getVerifiedAppCertificate(context: Context): X509Certificate? {
        return runCatching {
            val pm = context.packageManager
            val rawCerts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val si = info.signingInfo ?: return null
                if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            } ?: return null
            val expectedHex = StartupConfigSync.expectedCertDigestHex()
            val cf = CertificateFactory.getInstance("X.509")
            val md = MessageDigest.getInstance("SHA-256")
            for (sig in rawCerts) {
                val bytes = sig.toByteArray()
                val hex = md.digest(bytes).joinToString("") { "%02x".format(it) }
                if (hex.equals(expectedHex, ignoreCase = true)) {
                    return cf.generateCertificate(bytes.inputStream()) as? X509Certificate
                }
            }
            null
        }.getOrNull()
    }

    private external fun callApi(endpoint: String, paramsJson: String): String
    private external fun getEndpointsJson(): String
    private external fun campusRequest(metaJson: String, body: ByteArray?): String
    private external fun clearCookiesForHost(host: String): Boolean

    fun callApiSafe(endpoint: String, paramsJson: String = "{}"): Result<String> {
        if (!isLoaded) return Result.failure(IllegalStateException("Native library not loaded"))
        return runCatching { callApi(endpoint, paramsJson) }
    }

    fun getEndpointsJsonSafe(): String? {
        if (!isLoaded) return null
        return runCatching { getEndpointsJson() }.getOrNull()
    }

    fun campusRequestSafe(metaJson: String, body: ByteArray?): Result<String> {
        if (!isLoaded) return Result.failure(IllegalStateException("Native library not loaded"))
        return runCatching { campusRequest(metaJson, body) }
    }

    fun clearCookiesForHostSafe(host: String): Boolean {
        if (!isLoaded) return false
        return runCatching { clearCookiesForHost(host) }.getOrDefault(false)
    }

    private fun requireTrustedUpdateUrl(url: URL) {
        require(url.protocol.equals("https", ignoreCase = true)) { "Update URL must use HTTPS" }
        require(url.port == -1 || url.port == 443) { "Update URL must use the default HTTPS port" }
        val host = url.host.lowercase()
        require(
            host == "openahu.org" ||
                host.endsWith(".openahu.org") ||
                host == "openahu.muxyang.com"
        ) {
            "Untrusted update host"
        }
    }

    fun saveImageToGallery(context: Context, imageFile: File) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "AHU_Calendar_${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AHUTong")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val uri = context.contentResolver.insert(collection, values)
        uri?.let {
            context.contentResolver.openOutputStream(it).use { outputStream ->
                FileInputStream(imageFile).use { inputStream ->
                    inputStream.copyTo(outputStream!!)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                context.contentResolver.update(it, values, null, null)
            }
        }
    }

    fun downloadApkToFileWithProgress(
        context: Context,
        info: ApkUpdateInfo,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ): Result<File> {
        if (!isLoaded) return Result.failure(IllegalStateException("Native library not loaded"))
        if (!info.update) return Result.failure(IllegalArgumentException("No update available"))
        if (info.url.isNullOrEmpty() || info.sha256.isNullOrEmpty() || info.signature.isNullOrEmpty()) {
            return Result.failure(IllegalArgumentException("Missing url/sha256/signature"))
        }

        val dir = context.getExternalFilesDir(null)
            ?: return Result.failure(Exception("External storage not available"))

        val outFile = File(dir, "update-${info.versionCode}.apk")

        val ok = try {
            downloadApkUpdateWithProgress(
                info.url!!,
                outFile.absolutePath,
                info.sha256!!,
                info.signature!!,
                object : ProgressCallback {
                    override fun onProgress(downloaded: Long, total: Long) {
                        onProgress(downloaded, total)
                    }
                }
            )
        } catch (t: Throwable) {
            return Result.failure(t)
        }

        return if (ok && outFile.exists() && outFile.length() > 0L) {
            Result.success(outFile)
        } else {
            Result.failure(Exception("downloadApkUpdateWithProgress failed"))
        }
    }



    // --- 高级封装接口 (解析 JSON 为对象) ---

    fun checkApkUpdateSafe(context: Context): Result<ApkUpdateInfo> {
        if (!isLoaded) return Result.failure(IllegalStateException("Native library not loaded"))

        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val currentVersionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.longVersionCode
        } else {
            packageInfo.versionCode.toLong()
        }

        val json = try {
            checkApkUpdate(currentVersionCode)
        } catch (t: Throwable) {
            return Result.failure(t)
        }

        if (json.contains("\"error\"")) {
            return Result.failure(Exception(json))
        }

        return try {
            val info = Gson().fromJson(json, ApkUpdateInfo::class.java)
            Result.success(info)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun downloadApkToFile(context: Context, info: ApkUpdateInfo): Result<File> {
        if (!isLoaded) return Result.failure(IllegalStateException("Native library not loaded"))
        if (!info.update) return Result.failure(IllegalArgumentException("No update available"))
        if (info.url.isNullOrEmpty() || info.sha256.isNullOrEmpty() || info.signature.isNullOrEmpty()) {
            return Result.failure(IllegalArgumentException("Missing url/sha256/signature"))
        }

        val dir = context.getExternalFilesDir(null)
            ?: return Result.failure(Exception("External storage not available"))

        // Cleanup old APKs
        try {
            dir.listFiles()?.forEach { file ->
                if (file.isFile && file.name.startsWith("update-") && file.name.endsWith(".apk")) {
                    val currentName = "update-${info.versionCode}.apk"
                    if (file.name != currentName) {
                        file.delete()
                        Log.i(TAG_HOTUPDATE, "Deleted old apk: ${file.name}")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG_HOTUPDATE, "Failed to clean old apks", e)
        }

        val outFile = File(dir, "update-${info.versionCode}.apk")
        val ok = try {
            downloadApkUpdate(info.url, outFile.absolutePath, info.sha256!!, info.signature!!)
        } catch (t: Throwable) {
            return Result.failure(t)
        }

        return if (ok && outFile.exists() && outFile.length() > 0L) {
            Result.success(outFile)
        } else {
            Result.failure(Exception("downloadApkUpdate failed"))
        }
    }

    fun loginSafe(username: String, password: String): Result<User> {
        if (!isLoaded) return Result.failure(IllegalStateException("Native library not loaded"))
        DiagnosticSanitizer.rememberPassword(password)
        Log.d("RustSDK", "Calling native login (credentials suppressed)")
        val json = try {
            login(username, password)
        } catch (t: Throwable) {
            return Result.failure(t)
        }
        Log.d("RustSDK", "Native login completed (response body suppressed)")
        return if (json.contains("\"error\"")) {
            Result.failure(Exception("Native login failed"))
        } else {
            try {
                val user = Gson().fromJson(json, User::class.java)
                Result.success(user)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    fun getScheduleSafe(): Result<List<Course>> {
        if (!isLoaded) {
            Log.e(TAG_HOTUPDATE, "getScheduleSafe: Native library not loaded")
            return Result.failure(IllegalStateException("Native library not loaded"))
        }
        val json = try {
            getSchedule()
        } catch (t: Throwable) {
            Log.e(TAG_HOTUPDATE, "getScheduleSafe: Native call failed", t)
            return Result.failure(t)
        }
        
        if (json.contains("\"error\"")) {
            Log.e(TAG_HOTUPDATE, "getScheduleSafe: Server returned an error (body suppressed)")
            return Result.failure(Exception("schedule service returned an error"))
        } else {
            return try {
                val type = object : TypeToken<List<Course>>() {}.type
                val courses: List<Course> = Gson().fromJson(json, type)
                Log.d(TAG_HOTUPDATE, "getScheduleSafe: Success, parsed ${courses.size} courses")
                Result.success(courses)
            } catch (e: Exception) {
                Log.e(TAG_HOTUPDATE, "getScheduleSafe: JSON parse failed (body suppressed)", e)
                Result.failure(e)
            }
        }
    }

    fun getExamInfoSafe(): Result<List<Exam>> {
        if (!isLoaded) {
            Log.e(TAG_HOTUPDATE, "getExamInfoSafe: Native library not loaded")
            return Result.failure(IllegalStateException("Native library not loaded"))
        }
        val json = try {
            getExamInfo()
        } catch (t: Throwable) {
            Log.e(TAG_HOTUPDATE, "getExamInfoSafe: Native call failed", t)
            return Result.failure(t)
        }
        
        if (json.contains("\"error\"")) {
            Log.e(TAG_HOTUPDATE, "getExamInfoSafe: Server returned an error (body suppressed)")
            return Result.failure(Exception("exam service returned an error"))
        } else {
            return try {
                val type = object : TypeToken<List<Exam>>() {}.type
                val exams: List<Exam> = Gson().fromJson(json, type)
                Log.d(TAG_HOTUPDATE, "getExamInfoSafe: Success, parsed ${exams.size} exams")
                Result.success(exams)
            } catch (e: Exception) {
                Log.e(TAG_HOTUPDATE, "getExamInfoSafe: JSON parse failed (body suppressed)", e)
                Result.failure(e)
            }
        }
    }

    fun getGradeSafe(): Result<GradeResponse> {
        if (!isLoaded) {
            Log.e(TAG_HOTUPDATE, "getGradeSafe: Native library not loaded")
            return Result.failure(IllegalStateException("Native library not loaded"))
        }
        val json = try {
            getGrade()
        } catch (t: Throwable) {
            Log.e(TAG_HOTUPDATE, "getGradeSafe: Native call failed", t)
            return Result.failure(t)
        }
        
        if (json.contains("\"error\"")) {
            Log.e(TAG_HOTUPDATE, "getGradeSafe: Server returned an error (body suppressed)")
            return Result.failure(Exception("grade service returned an error"))
        } else {
            return try {
                val response = Gson().fromJson(json, GradeResponse::class.java)
                Log.d(TAG_HOTUPDATE, "getGradeSafe: Success, parsed data. semester map size: ${response.semesterId2studentGrades?.size}")
                Result.success(response)
            } catch (e: Exception) {
                Log.e(TAG_HOTUPDATE, "getGradeSafe: JSON parse failed (body suppressed)", e)
                Result.failure(e)
            }
        }
    }

    fun getBalanceSafe(): Result<Card> {
        if (!isLoaded) {
            Log.e(TAG_HOTUPDATE, "getBalanceSafe: Native library not loaded")
            return Result.failure(IllegalStateException("Native library not loaded"))
        }
        val json = try {
            getBalance() ?: return Result.failure(Exception("empty balance response"))
        } catch (t: Throwable) {
            Log.e(TAG_HOTUPDATE, "getBalanceSafe: Native call failed", t)
            return Result.failure(t)
        }

        if (json.contains("\"error\"")) {
            Log.e(TAG_HOTUPDATE, "getBalanceSafe: Server returned an error (body suppressed)")
            return Result.failure(Exception("balance service returned an error"))
        }

        return try {
            val balance = Gson().fromJson(json, Balance::class.java)
            if (balance.code != 10000) {
                Result.failure(Exception(balance.msg))
            } else {
                Result.success(Card().apply {
                    this.balance = balance.`object` ?: 0.0
                })
            }
        } catch (e: Exception) {
            Log.e(TAG_HOTUPDATE, "getBalanceSafe: JSON parse failed (body suppressed)", e)
            Result.failure(e)
        }
    }

    fun getQrcodeSafe(): Result<String> {
        if (!isLoaded) {
            Log.e(TAG_HOTUPDATE, "getQrcodeSafe: Native library not loaded")
            return Result.failure(IllegalStateException("Native library not loaded"))
        }
        val json = try {
            getQrcode() ?: return Result.failure(Exception("empty qrcode response"))
        } catch (t: Throwable) {
            Log.e(TAG_HOTUPDATE, "getQrcodeSafe: Native call failed (${t.javaClass.simpleName})")
            return Result.failure(t)
        }

        if (json.contains("\"error\"")) {
            Log.e(TAG_HOTUPDATE, "getQrcodeSafe: Server returned an error (body suppressed)")
            return Result.failure(Exception("QR code service returned an error"))
        }

        return try {
            val obj = com.google.gson.JsonParser.parseString(json).asJsonObject
            val code = obj.get("code")?.asInt ?: -1
            val msg = obj.get("msg")?.asString ?: "获取二维码失败"
            val value = obj.get("object")?.asString.orEmpty()
            if (code == 10000 && value.isNotEmpty()) {
                Result.success(value)
            } else {
                Result.failure(Exception(msg))
            }
        } catch (e: Exception) {
            Log.e(TAG_HOTUPDATE, "getQrcodeSafe: JSON parse failed (body suppressed)", e)
            Result.failure(e)
        }
    }

    fun initSafe(cookiesJson: String) {
        if (!isLoaded) return
        try {
            init(cookiesJson)
        } catch (t: Throwable) {
            Log.e(TAG_HOTUPDATE, "Native init failed", t)
        }
    }

    fun getCookiesListSafe(): String {
        if (!isLoaded) return "[]"
        return try {
            getCookiesList()
        } catch (t: Throwable) {
            "[]"
        }
    }

    fun kvPutStringSafe(boxName: String, key: String, value: String): Boolean {
        if (!isLoaded) return false
        return try {
            kvPutString(boxName, key, value)
        } catch (t: Throwable) {
            Log.w(TAG_HOTUPDATE, "kvPutString failed: box=$boxName key=$key", t)
            false
        }
    }

    fun kvGetStringSafe(boxName: String, key: String): String? {
        if (!isLoaded) return null
        return try {
            kvGetString(boxName, key)
        } catch (t: Throwable) {
            Log.w(TAG_HOTUPDATE, "kvGetString failed: box=$boxName key=$key", t)
            null
        }
    }

    fun kvRemoveSafe(boxName: String, key: String): Boolean {
        if (!isLoaded) return false
        return try {
            kvRemove(boxName, key)
        } catch (t: Throwable) {
            Log.w(TAG_HOTUPDATE, "kvRemove failed: box=$boxName key=$key", t)
            false
        }
    }

    fun kvClearBoxSafe(boxName: String): Boolean {
        if (!isLoaded) return false
        return try {
            kvClearBox(boxName)
        } catch (t: Throwable) {
            Log.w(TAG_HOTUPDATE, "kvClearBox failed: box=$boxName", t)
            false
        }
    }

    fun restartApp(context: Context) {
        val packageManager = context.packageManager
        val intent = packageManager.getLaunchIntentForPackage(context.packageName)
        val componentName = intent?.component
        val mainIntent = Intent.makeRestartActivityTask(componentName)
        context.startActivity(mainIntent)

        // 杀掉当前进程
        android.os.Process.killProcess(android.os.Process.myPid())
        exitProcess(0)
    }
}

@Keep
data class UpdateConfig(
    val version: Int,
    val url: String,
    val sha256: String,
    val signature: String? = null,
    val alg: String? = null,
    val keystoreSignature: String? = null,
    val keystoreAlg: String? = null,
    val certSha256: String? = null,
)

@Keep
data class ApkUpdateInfo(
    val update: Boolean,
    val force: Boolean,
    val versionCode: Int,
    val versionName: String,
    val changelog: String,
    val url: String? = null,
    val sha256: String? = null,
    val signature: String? = null
)
