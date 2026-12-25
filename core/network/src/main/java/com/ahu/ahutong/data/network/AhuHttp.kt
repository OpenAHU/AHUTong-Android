package com.ahu.ahutong.data.network

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * 非第一方客户端的唯一构造入口（约束见 AGENTS.md §2 R8）。
 *
 * 为什么需要它：超时/重试/重定向策略原先在 9 个客户端里各写一遍，新增客户端时既容易漏配，
 * 也无法一眼看出某条链路的时间预期（探测 5 秒、下载 15 分钟）。
 *
 * 这里保留**参数**而不是预设常量：各链路的值本来就不同，收口的目标是"只有这一处构造"，
 * 而不是把数值强行统一（那会改变既有行为）。
 */
object AhuHttp {

    fun plain(
        connectTimeoutSeconds: Long = 10,
        readTimeoutSeconds: Long = 10,
        writeTimeoutSeconds: Long = 10,
        callTimeoutSeconds: Long? = null,
        retryOnConnectionFailure: Boolean = true,
        followRedirects: Boolean = true,
        followSslRedirects: Boolean = true,
        captureDiagnostics: Boolean = true
    ): OkHttpClient.Builder = OkHttpClient.Builder()
        .dns(AliyunDns)
        .addNetworkInterceptor(CampusDirectConnectionGuard())
        .apply {
            // 模型请求包含 Bearer Key 和用户对话，不能进入反馈诊断环。
            if (captureDiagnostics) addNetworkInterceptor(FeedbackNetworkInterceptor())
        }
        .connectTimeout(connectTimeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSeconds, TimeUnit.SECONDS)
        .writeTimeout(writeTimeoutSeconds, TimeUnit.SECONDS)
        .retryOnConnectionFailure(retryOnConnectionFailure)
        .followRedirects(followRedirects)
        .followSslRedirects(followSslRedirects)
        .apply { callTimeoutSeconds?.let { callTimeout(it, TimeUnit.SECONDS) } }

    /**
     * Retrofit 的唯一构造入口（约束见 AGENTS.md §2 R9）。
     *
     * 业务方只声明「baseUrl + 客户端定制」（如加拦截器），装配细节收口在这里：
     *
     * ```kotlin
     * AhuHttp.retrofit("https://example.com/") {
     *     addInterceptor { chain -> chain.proceed(chain.request()) }
     * }.create(MyApi::class.java)
     * ```
     */
    fun retrofit(
        baseUrl: String,
        configureClient: OkHttpClient.Builder.() -> OkHttpClient.Builder = { this }
    ): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(configureClient(plain()).build())
        .addConverterFactory(GsonConverterFactory.create())
        .build()
}
