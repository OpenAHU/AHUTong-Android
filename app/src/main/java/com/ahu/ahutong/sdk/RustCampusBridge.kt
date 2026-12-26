package com.ahu.ahutong.sdk

import android.content.Context
import android.util.Log
import com.ahu.ahutong.data.api.AHUCookieJar
import com.ahu.ahutong.data.network.CampusRustTransport
import com.ahu.ahutong.data.network.CampusRustTransportRegistry
import com.ahu.ahutong.data.network.CampusTransportRequest
import com.ahu.ahutong.data.network.CampusTransportResponse
import com.ahu.ahutong.data.session.SessionStore
import java.io.File
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer

/**
 * Connects `:core:network`'s [CampusRustTransport] seam to the native Rust SDK (`libahutong_rs.so`).
 *
 * Ensures the native library and local Axum loopback server are initialized on demand (even for
 * cold-start requests, background workers, or isolated processes before `MainActivity.init()` runs),
 * preferring the cancellable loopback HTTP transport and falling back to direct JNI `campusRequest`
 * if loopback binding is unavailable. Never falls back to direct Android HTTP sockets.
 */
object RustCampusBridge : CampusRustTransport {

    private const val TAG = "RustCampusBridge"

    @Volatile
    private var appContext: Context? = null

    private val startLock = Any()

    fun isInstalled(): Boolean = appContext != null

    @JvmStatic
    @JvmOverloads
    fun install(context: Context, isIsolatedProcess: Boolean = false) {
        appContext = context.applicationContext ?: context
        CampusRustTransportRegistry.install(
            transport = this,
            sharedCookieJarMatcher = { jar -> !isIsolatedProcess && jar is AHUCookieJar },
            requireRustForCampusHosts = true
        )
    }

    /**
     * Thread-safe, idempotent native + local loopback server startup.
     * Returns `true` if persistence-backed startup (`startServerWithStorage`) ran, `false` otherwise.
     */
    fun ensureLocalServerReady(
        context: Context? = appContext,
        includePersistentStorage: Boolean = true
    ): Boolean {
        val ctx = context?.applicationContext ?: context ?: appContext ?: return false
        LocalServiceClient.getInstance()?.let { return true }
        synchronized(startLock) {
            LocalServiceClient.getInstance()?.let { return true }
            if (!RustSDK.loadLibrarySync(ctx)) {
                Log.e(TAG, "Failed to load native Rust SDK library")
                return false
            }

            return try {
                var usedStorageStartup = false
                val result = if (includePersistentStorage) {
                    val storagePath = File(ctx.filesDir, "rust-sdk").absolutePath
                    val seedCookies = runCatching { SessionStore.rustCookies() }.getOrDefault("")
                    try {
                        usedStorageStartup = true
                        RustSDK.startServerWithStorage(0, storagePath, seedCookies)
                    } catch (e: UnsatisfiedLinkError) {
                        Log.w(TAG, "startServerWithStorage missing, fallback to startServer", e)
                        usedStorageStartup = false
                        RustSDK.startServer(0)
                    }
                } else {
                    RustSDK.startServer(0)
                }

                if (result.contains("\"error\"")) {
                    Log.e(TAG, "Local server startup reported an error (body suppressed)")
                    return false
                }

                val json = JsonParser.parseString(result).asJsonObject
                val port = json.get("port").asInt
                val token = json.get("token").asString
                LocalServiceClient.initialize(port, token)
                Log.i(TAG, "Rust local server ready on port=$port")
                usedStorageStartup
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to start Rust local server", e)
                false
            }
        }
    }

    override fun execute(request: CampusTransportRequest): CampusTransportResponse {
        val ctx = appContext
            ?: throw IOException("RustCampusBridge is not installed with an Android Context")

        if (LocalServiceClient.getInstance() == null) {
            // Isolated processes (e.g. :student_mail) do not open the main process's GuiXu store.
            val usePersistentStorage = !isIsolatedProcess(ctx)
            ensureLocalServerReady(ctx, includePersistentStorage = usePersistentStorage)
        }

        val httpClient = LocalServiceClient.getInstance()
        if (httpClient != null) {
            return httpClient.executeCampus(request)
        }

        // Fallback to in-process JNI campus execution (still 100% inside Rust SDK).
        if (!RustSDK.loadLibrarySync(ctx)) {
            throw IOException("Rust SDK native library unavailable for campus request")
        }
        return executeViaJni(request)
    }

    private fun executeViaJni(request: CampusTransportRequest): CampusTransportResponse {
        if (request.call?.isCanceled() == true) {
            throw IOException("Canceled")
        }
        val bodyBytes = request.body?.let { body ->
            val buffer = Buffer()
            body.writeTo(buffer)
            buffer.readByteArray()
        }
        val metaJson = buildCampusMetaJson(request).toString()
        val raw = RustSDK.campusRequestSafe(metaJson, bodyBytes).getOrElse { error ->
            throw IOException("Rust JNI campusRequest failed: ${error.message}", error)
        }

        val json = try {
            JsonParser.parseString(raw).asJsonObject
        } catch (e: Exception) {
            throw IOException("Invalid JSON from Rust JNI campusRequest", e)
        }

        if (json.has("error")) {
            val msg = json.get("error")?.asString ?: "Rust campus request failed"
            if (msg.contains("timed out", ignoreCase = true) || msg.contains("timeout", ignoreCase = true)) {
                throw SocketTimeoutException(msg)
            }
            throw IOException(msg)
        }

        val status = json.get("status").asInt
        val finalUrl = json.get("url")?.asString ?: request.url
        val headers = parseHeadersArray(json.getAsJsonArray("headers"))
        val respBytes = Base64.getDecoder().decode(json.get("body_base64")?.asString.orEmpty())
        val contentType = headers.firstOrNull { it.first.equals("Content-Type", ignoreCase = true) }
            ?.second
            ?.toMediaTypeOrNull()

        return CampusTransportResponse(
            statusCode = status,
            finalUrl = finalUrl,
            headers = headers,
            body = respBytes.toResponseBody(contentType)
        )
    }

    internal fun buildCampusMetaJson(request: CampusTransportRequest): JsonObject {
        val headersArray = JsonArray()
        for ((name, value) in request.headers) {
            headersArray.add(JsonArray().apply {
                add(name)
                add(value)
            })
        }
        val effectiveTimeoutMs = when {
            request.callTimeoutMs > 0L -> request.callTimeoutMs
            else -> maxOf(request.readTimeoutMs, request.writeTimeoutMs, 30_000L)
        }
        return JsonObject().apply {
            addProperty("method", request.method)
            addProperty("url", request.url)
            add("headers", headersArray)
            addProperty("follow_redirects", request.followRedirects)
            addProperty("cookie_mode", request.cookieMode.wireValue)
            addProperty("sync_shared_cookies", request.syncSharedCookies)
            addProperty("timeout_ms", effectiveTimeoutMs)
        }
    }

    internal fun parseHeadersArray(array: JsonArray?): List<Pair<String, String>> {
        if (array == null) return emptyList()
        val list = ArrayList<Pair<String, String>>(array.size())
        for (i in 0 until array.size()) {
            val pair = array.get(i)?.takeIf { it.isJsonArray }?.asJsonArray ?: continue
            if (pair.size() >= 2) {
                list.add(pair.get(0).asString to pair.get(1).asString)
            }
        }
        return list
    }

    private fun isIsolatedProcess(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.P) return false
        val name = android.app.Application.getProcessName()
        return name.endsWith(":postgraduate_notices") || name.endsWith(":student_mail")
    }
}
