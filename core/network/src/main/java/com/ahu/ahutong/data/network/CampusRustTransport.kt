package com.ahu.ahutong.data.network

import java.io.IOException
import java.net.ProtocolException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.Headers
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.ResponseBody

enum class CampusCookieMode(val wireValue: String) {
    SHARED("shared"),
    STATELESS("stateless"),
    NONE("none")
}

data class CampusTransportRequest(
    val method: String,
    val url: String,
    val headers: List<Pair<String, String>>,
    val body: RequestBody?,
    val followRedirects: Boolean = false,
    val cookieMode: CampusCookieMode = CampusCookieMode.STATELESS,
    val syncSharedCookies: Boolean = false,
    val connectTimeoutMs: Long = 15_000L,
    val readTimeoutMs: Long = 30_000L,
    val writeTimeoutMs: Long = 15_000L,
    val callTimeoutMs: Long = 0L,
    val call: Call? = null
)

data class CampusTransportResponse(
    val statusCode: Int,
    val finalUrl: String,
    val headers: List<Pair<String, String>>,
    val body: ResponseBody
)

/**
 * Transport seam implemented by `:app` (`RustCampusBridge`) so `:core:network` stays independent
 * of `:app`'s native Rust SDK classes (Boundary Rule R15).
 */
fun interface CampusRustTransport {
    @Throws(IOException::class)
    fun execute(request: CampusTransportRequest): CampusTransportResponse
}

object CampusRustTransportRegistry {
    @Volatile
    var transport: CampusRustTransport? = null

    /**
     * Identifies Android's shared first-party campus CookieJar so Rust's shared CookieStore mirrors
     * Set-Cookie headers only for shared campus traffic — never for isolated Mail/WebVPN/Widget jars.
     */
    @Volatile
    var sharedCookieJarMatcher: ((CookieJar) -> Boolean)? = null

    /**
     * When true (enabled at Android app startup), direct OkHttp sockets to school/campus hosts are
     * rejected so no school API call can silently bypass the Rust SDK.
     */
    @Volatile
    var requireRustForCampusHosts: Boolean = false

    fun install(
        transport: CampusRustTransport,
        sharedCookieJarMatcher: (CookieJar) -> Boolean,
        requireRustForCampusHosts: Boolean = true
    ) {
        this.transport = transport
        this.sharedCookieJarMatcher = sharedCookieJarMatcher
        this.requireRustForCampusHosts = requireRustForCampusHosts
    }

    fun reset() {
        transport = null
        sharedCookieJarMatcher = null
        requireRustForCampusHosts = false
    }
}

/**
 * Safety-net network interceptor installed in [AhuHttp.plain]: rejects any accidental direct
 * Android socket connection to a school/campus host when Rust routing is active.
 */
internal class CampusDirectConnectionGuard : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (CampusRustTransportRegistry.requireRustForCampusHosts &&
            CampusHostPolicy.isCampusUrl(request.url)
        ) {
            throw IOException(
                "Direct Android HTTP connection to campus host ${request.url.host} is blocked; " +
                    "route campus clients via buildCampus() / Rust SDK"
            )
        }
        return chain.proceed(request)
    }
}

/**
 * Terminal application interceptor installed by [buildCampus] that executes all school/campus HTTP
 * requests inside the Rust SDK while preserving OkHttp's CookieJar isolation, network interceptors
 * (`FeedbackNetworkInterceptor`, `AutoLoginInterceptor`, custom headers), `TokenAuthenticator`,
 * and redirect semantics.
 */
internal class CampusRustInterceptor(
    private val clientRef: AtomicReference<OkHttpClient>
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val initialRequest = chain.request()
        if (!CampusHostPolicy.isCampusUrl(initialRequest.url)) {
            return chain.proceed(initialRequest)
        }

        val transport = CampusRustTransportRegistry.transport
        if (transport == null) {
            if (CampusRustTransportRegistry.requireRustForCampusHosts) {
                throw IOException("Rust SDK campus transport is not initialized")
            }
            return chain.proceed(initialRequest)
        }

        val client = clientRef.get()
            ?: throw IOException("Campus OkHttpClient reference was not initialized")

        val networkInterceptors = client.networkInterceptors.filterNot { it is CampusDirectConnectionGuard }
        val syncSharedCookies = CampusRustTransportRegistry.sharedCookieJarMatcher
            ?.invoke(client.cookieJar) == true

        var currentRequest = initialRequest
        var priorResponse: Response? = null
        var followUpCount = 0

        while (true) {
            if (chain.call().isCanceled()) {
                throw IOException("Canceled")
            }
            if (!CampusHostPolicy.isCampusUrl(currentRequest.url)) {
                return chain.proceed(currentRequest)
            }

            val requestWithCookies = attachCookies(currentRequest, client.cookieJar)
            val cookieMode = if (client.cookieJar === CookieJar.NO_COOKIES &&
                requestWithCookies.header("Cookie") == null
            ) {
                CampusCookieMode.NONE
            } else {
                CampusCookieMode.STATELESS
            }

            val response = executeWithNetworkInterceptors(
                outerChain = chain,
                client = client,
                networkInterceptors = networkInterceptors,
                request = requestWithCookies,
                priorResponse = priorResponse,
                cookieMode = cookieMode,
                syncSharedCookies = syncSharedCookies,
                transport = transport
            )

            // 1. Handle 401 via client's Authenticator (e.g., TokenAuthenticator).
            if (response.code == 401 && client.authenticator !== Authenticator.NONE) {
                val retryRequest = client.authenticator.authenticate(null, response)
                if (retryRequest != null) {
                    followUpCount++
                    if (followUpCount > MAX_FOLLOW_UPS) {
                        response.close()
                        throw ProtocolException("Too many follow-up requests: $followUpCount")
                    }
                    response.body?.close()
                    priorResponse = response
                    currentRequest = retryRequest
                    continue
                }
                return response
            }

            // 2. Handle HTTP 3xx redirects when followRedirects is enabled on the client.
            val redirectRequest = buildRedirectRequest(
                client = client,
                response = response
            )
            if (redirectRequest != null) {
                followUpCount++
                if (followUpCount > MAX_FOLLOW_UPS) {
                    response.close()
                    throw ProtocolException("Too many follow-up requests: $followUpCount")
                }
                response.body?.close()
                priorResponse = response
                currentRequest = redirectRequest
                continue
            }

            return response
        }
    }

    private fun attachCookies(request: Request, cookieJar: CookieJar): Request {
        if (cookieJar === CookieJar.NO_COOKIES || request.header("Cookie") != null) {
            return request
        }
        val cookies = cookieJar.loadForRequest(request.url)
        if (cookies.isEmpty()) return request
        val headerValue = cookies.joinToString("; ") { "${it.name}=${it.value}" }
        return request.newBuilder().header("Cookie", headerValue).build()
    }

    private fun executeWithNetworkInterceptors(
        outerChain: Interceptor.Chain,
        client: OkHttpClient,
        networkInterceptors: List<Interceptor>,
        request: Request,
        priorResponse: Response?,
        cookieMode: CampusCookieMode,
        syncSharedCookies: Boolean,
        transport: CampusRustTransport
    ): Response {
        val terminal = Interceptor { hopChain ->
            val hopRequest = hopChain.request()
            val sentAt = System.currentTimeMillis()
            val headerPairs = buildList(hopRequest.headers.size + 1) {
                for (i in 0 until hopRequest.headers.size) {
                    add(hopRequest.headers.name(i) to hopRequest.headers.value(i))
                }
                if (hopRequest.header("Content-Type") == null) {
                    hopRequest.body?.contentType()?.toString()?.let { add("Content-Type" to it) }
                }
            }

            val rustResponse = transport.execute(
                CampusTransportRequest(
                    method = hopRequest.method,
                    url = hopRequest.url.toString(),
                    headers = headerPairs,
                    body = hopRequest.body,
                    followRedirects = false,
                    cookieMode = cookieMode,
                    syncSharedCookies = syncSharedCookies,
                    connectTimeoutMs = hopChain.connectTimeoutMillis().toLong(),
                    readTimeoutMs = hopChain.readTimeoutMillis().toLong(),
                    writeTimeoutMs = hopChain.writeTimeoutMillis().toLong(),
                    callTimeoutMs = client.callTimeoutMillis.toLong(),
                    call = hopChain.call()
                )
            )
            val receivedAt = System.currentTimeMillis()

            val headersBuilder = Headers.Builder()
            for ((name, value) in rustResponse.headers) {
                runCatching { headersBuilder.add(name, value) }
            }
            val responseHeaders = headersBuilder.build()

            if (client.cookieJar !== CookieJar.NO_COOKIES) {
                val parsedCookies = Cookie.parseAll(hopRequest.url, responseHeaders)
                if (parsedCookies.isNotEmpty()) {
                    client.cookieJar.saveFromResponse(hopRequest.url, parsedCookies)
                }
            }

            Response.Builder()
                .request(hopRequest)
                .protocol(Protocol.HTTP_1_1)
                .code(rustResponse.statusCode)
                .message(httpReasonPhrase(rustResponse.statusCode))
                .headers(responseHeaders)
                .body(rustResponse.body)
                .sentRequestAtMillis(sentAt)
                .receivedResponseAtMillis(receivedAt)
                .priorResponse(priorResponse?.let(::stripBodyForPriorResponse))
                .build()
        }

        val all = networkInterceptors + terminal
        return SyntheticNetworkChain(
            interceptors = all,
            index = 0,
            request = request,
            call = outerChain.call(),
            connectTimeoutMs = outerChain.connectTimeoutMillis(),
            readTimeoutMs = outerChain.readTimeoutMillis(),
            writeTimeoutMs = outerChain.writeTimeoutMillis()
        ).proceed(request)
    }

    private fun buildRedirectRequest(client: OkHttpClient, response: Response): Request? {
        if (!client.followRedirects) return null
        if (response.code !in REDIRECT_CODES) return null
        val location = response.header("Location") ?: return null
        val previousUrl = response.request.url
        val targetUrl = previousUrl.resolve(location) ?: return null

        val sameScheme = targetUrl.scheme == previousUrl.scheme
        if (!sameScheme && !client.followSslRedirects) return null

        val method = response.request.method
        val builder = response.request.newBuilder()
        val maintainBody = response.code == 307 || response.code == 308
        if (maintainBody) {
            if (response.request.body?.isOneShot() == true) return null
        } else if (method != "GET" && method != "HEAD") {
            builder.method("GET", null)
            builder.removeHeader("Transfer-Encoding")
            builder.removeHeader("Content-Length")
            builder.removeHeader("Content-Type")
        }

        // Always re-evaluate Cookie from CookieJar for the redirect target URL.
        builder.removeHeader("Cookie")
        if (!sameOrigin(previousUrl, targetUrl)) {
            builder.removeHeader("Authorization")
            builder.removeHeader("Synjones-Auth")
        }

        return builder.url(targetUrl).build()
    }

    private fun stripBodyForPriorResponse(response: Response): Response =
        Response.Builder()
            .request(response.request)
            .protocol(response.protocol)
            .code(response.code)
            .message(response.message)
            .headers(response.headers)
            .sentRequestAtMillis(response.sentRequestAtMillis)
            .receivedResponseAtMillis(response.receivedResponseAtMillis)
            .priorResponse(response.priorResponse)
            .build()

    private fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
        a.scheme == b.scheme && a.host == b.host && a.port == b.port

    private fun httpReasonPhrase(code: Int): String = when (code) {
        200 -> "OK"
        201 -> "Created"
        204 -> "No Content"
        301 -> "Moved Permanently"
        302 -> "Found"
        303 -> "See Other"
        304 -> "Not Modified"
        307 -> "Temporary Redirect"
        308 -> "Permanent Redirect"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        412 -> "Precondition Failed"
        429 -> "Too Many Requests"
        500 -> "Internal Server Error"
        502 -> "Bad Gateway"
        503 -> "Service Unavailable"
        504 -> "Gateway Timeout"
        else -> ""
    }

    private class SyntheticNetworkChain(
        private val interceptors: List<Interceptor>,
        private val index: Int,
        private val request: Request,
        private val call: Call,
        private val connectTimeoutMs: Int,
        private val readTimeoutMs: Int,
        private val writeTimeoutMs: Int
    ) : Interceptor.Chain {
        override fun request(): Request = request
        override fun call(): Call = call
        override fun connection(): Connection? = null
        override fun connectTimeoutMillis(): Int = connectTimeoutMs
        override fun readTimeoutMillis(): Int = readTimeoutMs
        override fun writeTimeoutMillis(): Int = writeTimeoutMs

        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain =
            SyntheticNetworkChain(
                interceptors,
                index,
                request,
                call,
                unit.toMillis(timeout.toLong()).toInt(),
                readTimeoutMs,
                writeTimeoutMs
            )

        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain =
            SyntheticNetworkChain(
                interceptors,
                index,
                request,
                call,
                connectTimeoutMs,
                unit.toMillis(timeout.toLong()).toInt(),
                writeTimeoutMs
            )

        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain =
            SyntheticNetworkChain(
                interceptors,
                index,
                request,
                call,
                connectTimeoutMs,
                readTimeoutMs,
                unit.toMillis(timeout.toLong()).toInt()
            )

        override fun proceed(request: Request): Response {
            val next = SyntheticNetworkChain(
                interceptors,
                index + 1,
                request,
                call,
                connectTimeoutMs,
                readTimeoutMs,
                writeTimeoutMs
            )
            return interceptors[index].intercept(next)
        }
    }

    private companion object {
        const val MAX_FOLLOW_UPS = 20
        val REDIRECT_CODES = setOf(300, 301, 302, 303, 307, 308)
    }
}
