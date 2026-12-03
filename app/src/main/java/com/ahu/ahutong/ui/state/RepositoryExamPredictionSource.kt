package com.ahu.ahutong.ui.state

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import com.ahu.ahutong.data.dao.AHUCache
import com.ahu.ahutong.data.exam.ExamPredictionApi
import com.ahu.ahutong.data.grade.ExamPredictionSnapshot
import com.ahu.ahutong.data.grade.ExamPredictionSource
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** [ExamPredictionSource] 的生产实现：HTTP 取静态 JSON，缓存交给 AHUCache。 */
@Singleton
class RepositoryExamPredictionSource @Inject constructor() : ExamPredictionSource {

    override fun cached(): ExamPredictionSnapshot? = AHUCache.getExamPrediction()

    override fun cachedAt(): Long = AHUCache.getExamPredictionFetchedAt()

    override suspend fun fetch(): AhuResult<ExamPredictionSnapshot> = withContext(Dispatchers.IO) {
        var lastFailure: AhuResult.Failure? = null
        for (attempt in 0 until 2) {
            if (attempt > 0) delay(if (attempt == 1) 700L else 1500L)
            val result = tryFetch()
            if (result.isSuccess) return@withContext result
            lastFailure = result as AhuResult.Failure
            val code = (result.errorOrNull() as? AhuError.Server)?.code
            if (code != null && code in 400..499) return@withContext result
        }
        lastFailure ?: AhuResult.Failure(AhuError.Unknown("exam prediction failed"))
    }

    private suspend fun tryFetch(): AhuResult<ExamPredictionSnapshot> {
        return try {
            val response = ExamPredictionApi.API.fetch()
            if (!response.isSuccessful) {
                return AhuResult.Failure(
                    AhuError.Server(response.code(), "exam prediction http ${response.code()}")
                )
            }
            val wire = response.body()
                ?: return AhuResult.Failure(AhuError.ProtocolChanged("exam prediction empty body"))
            val snapshot = wire.toSnapshot()
            if (snapshot.schemaVersion != ExamPredictionSnapshot.VERSION) {
                return AhuResult.Failure(
                    AhuError.ProtocolChanged("exam prediction schema ${snapshot.schemaVersion}")
                )
            }
            AHUCache.saveExamPrediction(snapshot)
            AhuResult.Success(snapshot)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AhuResult.Failure(AhuError.Unknown(e.message ?: "exam prediction failed"))
        }
    }
}
