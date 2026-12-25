package com.ahu.ahutong.sdk

import android.util.Log
import com.ahu.ahutong.core.common.diagnostics.DiagnosticSanitizer
import com.ahu.ahutong.core.common.diagnostics.FeedbackDiagnostics
import com.ahu.ahutong.data.crawler.model.adwnh.Balance
import com.ahu.ahutong.data.crawler.model.jwxt.CurrentTeachWeek
import com.ahu.ahutong.data.crawler.model.jwxt.GradeResponse
import com.ahu.ahutong.data.model.Card
import com.ahu.ahutong.data.model.Course
import com.ahu.ahutong.data.model.Exam
import com.ahu.ahutong.data.model.GradeStudentProfile
import com.ahu.ahutong.data.model.User
import com.ahu.ahutong.data.network.AhuHttp
import com.ahu.ahutong.data.network.CampusTransportRequest
import com.ahu.ahutong.data.network.CampusTransportResponse
import com.ahu.ahutong.data.network.foregroundPaymentQueue
import com.ahu.ahutong.data.schedule.ScheduleSemester
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import okio.BufferedSource

/**
 * 本地 HTTP 服务客户端
 * 通过 loopback HTTP 调用 Rust SDK 本地服务
 */
class LocalServiceClient(
    private val baseUrl: String,
    private val token: String
) {
    companion object {
        private const val TAG = "LocalServiceClient"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val EMPTY_BYTES = ByteArray(0)

        @Volatile
        private var instance: LocalServiceClient? = null

        fun getInstance(): LocalServiceClient? = instance

        fun initialize(port: Int, token: String) {
            instance = LocalServiceClient("http://127.0.0.1:$port", token)
            Log.i(TAG, "LocalServiceClient initialized: port=$port")
        }

        fun destroy() {
            instance = null
            Log.i(TAG, "LocalServiceClient destroyed")
        }
    }

    private val client = AhuHttp.plain(
        connectTimeoutSeconds = 10,
        readTimeoutSeconds = 30,
        writeTimeoutSeconds = 30
    ).build()

    // Dedicated loopback transport for CampusRustInterceptor: disables outer FeedbackNetworkInterceptor
    // so campus calls are captured once with their real campus URLs, not duplicated as 127.0.0.1.
    private val campusClient = AhuHttp.plain(
        connectTimeoutSeconds = 10,
        readTimeoutSeconds = 60,
        writeTimeoutSeconds = 60,
        retryOnConnectionFailure = false,
        followRedirects = false,
        followSslRedirects = false,
        captureDiagnostics = false
    ).build()

    private val qrClient = client.newBuilder()
        .foregroundPaymentQueue()
        .callTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    // Stamp before enqueueing so an old queued request keeps its original account generation in Rust.
    private fun requestBuilder() = Request.Builder().header(
        "X-AHUTong-Diagnostic-Generation", FeedbackDiagnostics.currentGeneration().toString()
    )

    private fun extractErrorMessage(json: String): String? {
        return try {
            val map = gson.fromJson(json, Map::class.java) as? Map<*, *>
            map?.get("error") as? String
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Executes a single campus HTTP hop inside Rust SDK via `/campus/execute` with streaming
     * binary bodies, exact headers/Set-Cookie preservation, and cooperative cancellation.
     */
    @Throws(IOException::class)
    fun executeCampus(request: CampusTransportRequest): CampusTransportResponse {
        val outerCall = request.call
        if (outerCall?.isCanceled() == true) {
            throw IOException("Canceled")
        }

        val metaBytes = RustCampusBridge.buildCampusMetaJson(request)
            .toString()
            .toByteArray(StandardCharsets.UTF_8)
        val metaHeader = Base64.getEncoder().encodeToString(metaBytes)

        val body = request.body ?: EMPTY_BYTES.toRequestBody(null)
        val loopbackRequest = requestBuilder()
            .url("$baseUrl/campus/execute")
            .header("X-AHUTONG-TOKEN", token)
            .header("X-AHUTong-Campus-Request", metaHeader)
            .post(body)
            .build()

        val connectMs = request.connectTimeoutMs.coerceAtLeast(5_000L)
        val readMs = (request.readTimeoutMs.coerceAtLeast(10_000L)) + 3_000L
        val writeMs = (request.writeTimeoutMs.coerceAtLeast(10_000L)) + 3_000L
        val callMs = if (request.callTimeoutMs > 0L) request.callTimeoutMs + 3_000L else 0L

        val perCallClient = campusClient.newBuilder()
            .connectTimeout(connectMs, TimeUnit.MILLISECONDS)
            .readTimeout(readMs, TimeUnit.MILLISECONDS)
            .writeTimeout(writeMs, TimeUnit.MILLISECONDS)
            .callTimeout(callMs, TimeUnit.MILLISECONDS)
            .build()

        val innerCall = perCallClient.newCall(loopbackRequest)
        val response = awaitLoopbackCall(innerCall, outerCall)

        if (!response.isSuccessful) {
            val errBody = response.use { it.body?.string().orEmpty() }
            val errMsg = extractErrorMessage(errBody)
                ?: "Rust campus gateway failed (HTTP ${response.code})"
            if (errMsg.contains("timed out", ignoreCase = true) ||
                errMsg.contains("timeout", ignoreCase = true)
            ) {
                throw SocketTimeoutException(errMsg)
            }
            throw IOException(errMsg)
        }

        val status = response.header("X-AHUTong-Campus-Status")?.toIntOrNull()
        if (status == null) {
            response.close()
            throw IOException("Rust campus response missing status header")
        }

        val finalUrl = response.header("X-AHUTong-Campus-Url")?.let { encoded ->
            String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8)
        } ?: request.url

        val decodedHeaders = response.header("X-AHUTong-Campus-Headers")?.let { encoded ->
            val jsonStr = String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8)
            RustCampusBridge.parseHeadersArray(JsonParser.parseString(jsonStr).asJsonArray)
        } ?: emptyList()

        val contentLength = response.header("X-AHUTong-Campus-Content-Length")?.toLongOrNull()
            ?: response.body?.contentLength()
            ?: -1L
        val contentType = decodedHeaders
            .firstOrNull { it.first.equals("Content-Type", ignoreCase = true) }
            ?.second
            ?.toMediaTypeOrNull()

        val rawBody = response.body
        if (rawBody == null) {
            response.close()
            throw IOException("Rust campus response missing body")
        }

        val streamingBody = object : ResponseBody() {
            override fun contentType(): MediaType? = contentType
            override fun contentLength(): Long = contentLength
            override fun source(): BufferedSource = rawBody.source()
            override fun close() {
                response.close()
            }
        }

        return CampusTransportResponse(
            statusCode = status,
            finalUrl = finalUrl,
            headers = decodedHeaders,
            body = streamingBody
        )
    }

    @Throws(IOException::class)
    private fun awaitLoopbackCall(innerCall: Call, outerCall: Call?): Response {
        if (outerCall == null) {
            return innerCall.execute()
        }
        val future = CompletableFuture<Response>()
        innerCall.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                future.completeExceptionally(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (outerCall.isCanceled()) {
                    response.close()
                    future.completeExceptionally(IOException("Canceled"))
                } else {
                    future.complete(response)
                }
            }
        })
        while (true) {
            if (outerCall.isCanceled()) {
                innerCall.cancel()
                throw IOException("Canceled")
            }
            try {
                return future.get(50, TimeUnit.MILLISECONDS)
            } catch (_: TimeoutException) {
                continue
            } catch (e: InterruptedException) {
                innerCall.cancel()
                Thread.currentThread().interrupt()
                throw IOException("Interrupted", e)
            } catch (e: ExecutionException) {
                val cause = e.cause
                when (cause) {
                    is IOException -> throw cause
                    null -> throw IOException("Rust loopback call failed", e)
                    else -> throw IOException(cause.message ?: "Rust loopback call failed", cause)
                }
            }
        }
    }

    /**
     * 健康检查
     */
    suspend fun health(): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/health")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                response.isSuccessful
            }
        } catch (e: Exception) {
            Log.e(TAG, "Health check failed", e)
            false
        }
    }

    /**
     * 获取 Rust SDK 集中维护的校内端点目录
     */
    suspend fun getEndpoints(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/endpoints")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(response.body?.string() ?: "{}")
                } else {
                    Result.failure(Exception("Get endpoints failed: ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get endpoints failed", e)
            Result.failure(e)
        }
    }

    /**
     * 通过 Rust SDK 统一端点分发器调用命名校内端点
     */
    suspend fun callApi(
        endpoint: String,
        params: Map<String, Any?> = emptyMap()
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val body = gson.toJson(mapOf("endpoint" to endpoint, "params" to params))
                .toRequestBody(JSON_MEDIA_TYPE)
            val request = requestBuilder()
                .url("$baseUrl/api/call")
                .header("X-AHUTONG-TOKEN", token)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "{}"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: "callApi failed: ${response.code}"))
                } else {
                    Result.success(json)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "callApi($endpoint) failed", e)
            Result.failure(e)
        }
    }

    /**
     * 初始化 Cookies
     */
    suspend fun init(cookiesJson: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val body = gson.toJson(mapOf("cookies_json" to cookiesJson))
                .toRequestBody(JSON_MEDIA_TYPE)
            val request = requestBuilder()
                .url("$baseUrl/init")
                .header("X-AHUTONG-TOKEN", token)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    Result.failure(Exception("Init failed: ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Init failed", e)
            Result.failure(e)
        }
    }

    /**
     * 按主机名清除 Rust CookieStore（host 为空时清除全部）
     */
    suspend fun clearCookies(host: String? = null): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val payload = if (host.isNullOrBlank()) emptyMap<String, Any>() else mapOf("host" to host)
            val body = gson.toJson(payload).toRequestBody(JSON_MEDIA_TYPE)
            val request = requestBuilder()
                .url("$baseUrl/cookies/clear")
                .header("X-AHUTONG-TOKEN", token)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(Unit)
                } else {
                    Result.failure(Exception("Clear cookies failed: ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Clear cookies failed", e)
            Result.failure(e)
        }
    }

    /**
     * 导出 Cookies
     */
    suspend fun dumpCookies(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/cookies/dump")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    val json = response.body?.string() ?: "{}"
                    @Suppress("UNCHECKED_CAST")
                    val map = gson.fromJson(json, Map::class.java) as? Map<String, String>
                    Result.success(map?.get("cookies") ?: "")
                } else {
                    Result.failure(Exception("Dump cookies failed: ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Dump cookies failed", e)
            Result.failure(e)
        }
    }

    /**
     * 登录
     */
    suspend fun login(username: String, password: String): Result<User> = withContext(Dispatchers.IO) {
        DiagnosticSanitizer.rememberPassword(password)
        try {
            val body = gson.toJson(mapOf("username" to username, "password" to password))
                .toRequestBody(JSON_MEDIA_TYPE)
            val request = requestBuilder()
                .url("$baseUrl/login")
                .header("X-AHUTONG-TOKEN", token)
                .post(body)
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "{}"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: "Login service returned an error"))
                } else {
                    val user = gson.fromJson(json, User::class.java)
                    Result.success(user)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Login failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取当前学期课表
     */
    suspend fun getSchedule(): Result<List<Course>> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/schedule")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "[]"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: json))
                } else {
                    val type = object : TypeToken<List<Course>>() {}.type
                    val courses: List<Course> = gson.fromJson(json, type)
                    Result.success(courses)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get schedule failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取教务学期目录
     */
    suspend fun getScheduleSemesters(): Result<List<ScheduleSemester>> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/schedule/semesters")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "[]"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: json))
                } else {
                    val type = object : TypeToken<List<ScheduleSemester>>() {}.type
                    val semesters: List<ScheduleSemester> = gson.fromJson(json, type)
                    Result.success(semesters)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get schedule semesters failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取指定学期 ID 的课表
     */
    suspend fun getScheduleBySemester(semesterId: Int): Result<List<Course>> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/schedule/semester/$semesterId")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "[]"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: json))
                } else {
                    val type = object : TypeToken<List<Course>>() {}.type
                    val courses: List<Course> = gson.fromJson(json, type)
                    Result.success(courses)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get schedule by semester($semesterId) failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取当前教学周
     */
    suspend fun getCurrentTeachWeek(): Result<CurrentTeachWeek> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/schedule/current-week")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "{}"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: json))
                } else {
                    Result.success(gson.fromJson(json, CurrentTeachWeek::class.java))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get current teach week failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取考试信息（支持多培养方案档案 + HTML 表格与旧版 JS 双解析）
     */
    suspend fun getExamInfo(): Result<List<Exam>> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/exam")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "[]"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: json))
                } else {
                    val type = object : TypeToken<List<Exam>>() {}.type
                    val exams: List<Exam> = gson.fromJson(json, type)
                    Result.success(exams)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get exam info failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取成绩档案列表
     */
    suspend fun getGradeProfiles(): Result<List<GradeStudentProfile>> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/grade/profiles")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "[]"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: json))
                } else {
                    val type = object : TypeToken<List<GradeStudentProfile>>() {}.type
                    val profiles: List<GradeStudentProfile> = gson.fromJson(json, type)
                    Result.success(profiles)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get grade profiles failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取成绩
     */
    suspend fun getGrade(studentId: String? = null): Result<GradeResponse> = withContext(Dispatchers.IO) {
        try {
            val url = if (studentId.isNullOrEmpty()) {
                "$baseUrl/grade"
            } else {
                "$baseUrl/grade?student_id=$studentId"
            }
            val request = requestBuilder()
                .url(url)
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "{}"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: json))
                } else {
                    val gradeResponse = gson.fromJson(json, GradeResponse::class.java)
                    Result.success(gradeResponse)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get grade failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取校园卡余额
     */
    suspend fun getBalance(): Result<Card> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/ycard/balance")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "{}"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: json))
                } else {
                    val balance = gson.fromJson(json, Balance::class.java)
                    if (balance.code != 10000) {
                        return@withContext Result.failure(Exception(balance.msg))
                    }
                    val card = Card().apply {
                        this.balance = balance.`object` ?: 0.0
                    }
                    Result.success(card)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get balance failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取二维码
     */
    suspend fun getQrcode(): Result<String> = suspendCancellableCoroutine { continuation ->
        val request = requestBuilder()
            .url("$baseUrl/ycard/qrcode")
            .header("X-AHUTONG-TOKEN", token)
            .get()
            .build()
        val call = qrClient.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                continuation.resume(Result.failure(e))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use {
                        val json = it.body?.string().orEmpty()
                        if (!it.isSuccessful || json.isBlank() || json.contains("\"error\"")) {
                            Result.failure(IOException("local QR service returned an error (${it.code})"))
                        } else {
                            Result.success(json)
                        }
                    }
                } catch (error: Exception) {
                    Result.failure(error)
                }
                continuation.resume(result)
            }
        })
    }

    /**
     * 刷新 Token
     */
    suspend fun refreshToken(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/ycard/refresh_token")
                .header("X-AHUTONG-TOKEN", token)
                .post("".toRequestBody(null))
                .build()
            client.newCall(request).execute().use { response ->
                val json = response.body?.string() ?: "{}"
                if (!response.isSuccessful || json.contains("\"error\"")) {
                    Result.failure(Exception(extractErrorMessage(json) ?: json))
                } else {
                    @Suppress("UNCHECKED_CAST")
                    val map = gson.fromJson(json, Map::class.java) as? Map<String, String>
                    Result.success(map?.get("access_token") ?: "")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Refresh token failed", e)
            Result.failure(e)
        }
    }

    /**
     * 获取 Cookies 列表（扁平化）
     */
    suspend fun getCookiesList(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val request = requestBuilder()
                .url("$baseUrl/cookies/flat")
                .header("X-AHUTONG-TOKEN", token)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (response.isSuccessful) {
                    Result.success(response.body?.string() ?: "[]")
                } else {
                    Result.failure(Exception("Get cookies list failed: ${response.code}"))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Get cookies list failed", e)
            Result.failure(e)
        }
    }
}
