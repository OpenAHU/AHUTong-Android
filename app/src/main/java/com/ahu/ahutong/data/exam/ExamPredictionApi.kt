package com.ahu.ahutong.data.exam

import com.ahu.ahutong.data.network.AhuHttp
import retrofit2.Response
import retrofit2.http.GET

/** 服务端每日聚合的考试预测（公网静态 JSON，约 24 KB）。 */
interface ExamPredictionApi {

    @GET("/exam/exam_schedule.json")
    suspend fun fetch(): Response<ExamPredictionWire>

    companion object {
        const val BASE_URL = "https://inchangejiang.cn/"

        val API: ExamPredictionApi by lazy {
            AhuHttp.retrofit(BASE_URL).create(ExamPredictionApi::class.java)
        }
    }
}
