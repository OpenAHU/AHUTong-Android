package com.ahu.ahutong.data.yuketang

import com.ahu.ahutong.data.network.AhuHttp
import com.ahu.ahutong.data.xuexiaotong.Store
import com.ahu.ahutong.data.xuexiaotong.Work
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 长江雨课堂网页版的只读接口：课程列表 + 每门课的章节树。
 *
 * 会话是 WebView 登录后交来的 Cookie；接口带的是网页版自己的请求头，
 * 实测 2026-11：课程列表一次拿全，章节树里的作业节点自带截止时间。
 */
class RainClassroomApi {

    private val json = Json { ignoreUnknownKeys = true }

    // 会话失效时接口会跳登录页：关掉自动跟随才能把跳转识别成「登录已过期」。
    // 第三方会话 Cookie 不进反馈诊断环。
    private val client: OkHttpClient = AhuHttp.plain(
        connectTimeoutSeconds = 15,
        readTimeoutSeconds = 15,
        followRedirects = false,
        captureDiagnostics = false
    ).build()

    suspend fun fetchFutureHomework(nowMillis: Long = System.currentTimeMillis()): List<Work> =
        withContext(Dispatchers.IO) {
            val cookie = Store.getRainCookie()
            if (!Store.hasRainCookie()) throw RainClassroomSessionExpired()

            val coursesUrl = RainClassroomWeb.BASE_URL.toHttpUrl().newBuilder()
                .addPathSegments("v2/api/web/courses/list")
                .addQueryParameter("identity", "2")
                .build()
            val courses = RainClassroomParser.latestTermCourses(
                RainClassroomParser.parseCourses(get(cookie, coursesUrl))
            )

            val works = mutableListOf<Work>()
            for (course in courses) {
                val chapterUrl = RainClassroomWeb.BASE_URL.toHttpUrl().newBuilder()
                    .addPathSegments("mooc-api/v1/lms/learn/course/chapter")
                    .addQueryParameter("cid", course.classroomId.toString())
                    .addQueryParameter("term", "latest")
                    .addQueryParameter("uv_id", course.universityId.toString())
                    .addQueryParameter("sign", course.sign)
                    .build()
                val tree = get(cookie, chapterUrl, classroomId = course.classroomId)
                works += RainClassroomParser.homeworkFromChapterTree(tree, course, nowMillis)
            }
            works
        }

    /** 命中限流提示时等一会儿再试；其余按返回体判定登录态。 */
    private suspend fun get(cookie: String, url: HttpUrl, classroomId: Long? = null): JsonObject {
        var attempt = 0
        while (true) {
            val (code, body) = client.newCall(request(cookie, url, classroomId)).execute().use { response ->
                response.code to response.body?.string().orEmpty()
            }
            val waitSeconds = rateLimitSeconds(code, body)
            if (waitSeconds != null && attempt < MAX_RATE_LIMIT_RETRIES) {
                attempt++
                delay(waitSeconds * 1000L + 500L)
                continue
            }
            return dataOf(code, body)
        }
    }

    private fun dataOf(code: Int, body: String): JsonObject {
        val root = try {
            json.parseToJsonElement(body) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: throw RainClassroomSessionExpired()

        val errcode = (root["errcode"] as? JsonPrimitive)?.content?.toLongOrNull()
        val success = (root["success"] as? JsonPrimitive)?.booleanOrNull
        if (code in 300..399 || code == 401 || code == 403 ||
            (errcode != null && errcode != 0L) || success == false
        ) {
            val message = root["errmsg"]?.let { (it as? JsonPrimitive)?.content }
                ?: root["msg"]?.let { (it as? JsonPrimitive)?.content }.orEmpty()
            val signedOut = message.contains("登录") || message.contains("login", ignoreCase = true) ||
                message.contains("session", ignoreCase = true)
            if (signedOut) throw RainClassroomSessionExpired()
            throw IOException(message.ifBlank { "雨课堂接口返回异常（$code）" })
        }
        return root["data"] as? JsonObject ?: JsonObject(emptyMap())
    }

    private fun rateLimitSeconds(code: Int, body: String): Long? {
        if (code != 429 && !body.contains("Expected available in")) return null
        return Regex("Expected available in\\s*([0-9.]+)\\s*second", RegexOption.IGNORE_CASE)
            .find(body)?.groupValues?.get(1)?.toDoubleOrNull()?.toLong() ?: 3L
    }

    private fun request(cookie: String, url: HttpUrl, classroomId: Long?): Request {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", RainClassroomWeb.UA)
            .header("Accept", "application/json, text/plain, */*")
            .header("Cookie", cookie)
            .header("Xtbz", "ykt")
            .header("X-Client", "web")
            .header("Terminal-Type", "web")
            .header("Platform-Id", "3")
            .header("Xt-Agent", "web")
            .header("Referer", RainClassroomWeb.BASE_URL + "/")
            .header("Origin", RainClassroomWeb.BASE_URL)
        cookieValue(cookie, "university_id")?.let { builder.header("University-Id", it) }
        cookieValue(cookie, "csrftoken")?.let { builder.header("X-CSRFToken", it) }
        classroomId?.let { builder.header("classroom-id", it.toString()) }
        return builder.build()
    }

    private fun cookieValue(cookie: String, name: String): String? =
        cookie.split(';').asSequence()
            .map(String::trim)
            .firstOrNull { it.startsWith("$name=") }
            ?.removePrefix("$name=")
            ?.takeIf { it.isNotEmpty() }

    private companion object {
        const val MAX_RATE_LIMIT_RETRIES = 3
    }
}
