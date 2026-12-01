package com.ahu.ahutong.data.schedule

import com.ahu.ahutong.data.network.AhuHttp
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path

/**
 * 课表分享服务端接口（inchangejiang.cn，经 Caddy 反代；数据只在服务端内存中转 30 分钟，不落盘）。
 * 身份只带本机匿名 token（与必吃榜共用同一枚），用于「每人每天 5 次」的计数，与任何账号无关。
 */
interface ScheduleShareApi {

    @POST("/api/schedule-share")
    suspend fun create(
        @Body body: ScheduleSharePayload,
        @Header("X-Reporter-Token") reporterToken: String
    ): Response<ScheduleShareCreated>

    @GET("/api/schedule-share/{code}")
    suspend fun fetch(@Path("code") code: String): Response<ScheduleShareFetched>

    companion object {
        const val BASE_URL = "https://inchangejiang.cn/"

        val API: ScheduleShareApi by lazy {
            AhuHttp.retrofit(BASE_URL).create(ScheduleShareApi::class.java)
        }
    }
}

data class ScheduleShareCreated(
    val code: String,
    val expiresIn: Int? = null
)
