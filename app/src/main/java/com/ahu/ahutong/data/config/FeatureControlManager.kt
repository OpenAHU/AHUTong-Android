package com.ahu.ahutong.data.config

import android.content.Context
import android.util.Log
import com.ahu.ahutong.core.common.FeatureControlDecision
import com.ahu.ahutong.core.common.FeatureControlHolder
import com.ahu.ahutong.data.server.AhuTong
import com.ahu.ahutong.data.server.model.FeatureControlResponse
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Fetches cloud circuit-breaker switches on startup and persists the last successful snapshot.
 * When network fetch fails, falls back to the last persisted snapshot (or enabled by default).
 */
object FeatureControlManager {
    private const val TAG = "FeatureControl"
    private const val PREF_NAME = "feature_control_cache"
    private const val KEY_SNAPSHOT = "snapshot_json"
    private val gson = Gson()

    fun loadCached(context: Context) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_SNAPSHOT, null) ?: return
            val parsed = gson.fromJson(raw, FeatureControlResponse::class.java) ?: return
            applyResponse(parsed)
        }.onFailure {
            Log.w(TAG, "Failed to load cached feature control snapshot", it)
        }
    }

    suspend fun refresh(context: Context) {
        val appContext = context.applicationContext
        loadCached(appContext)
        withContext(Dispatchers.IO) {
            runCatching {
                val resp = AhuTong.GRAY_API.getFeatureControl()
                applyResponse(resp)
                val prefs = appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                prefs.edit().putString(KEY_SNAPSHOT, gson.toJson(resp)).apply()
            }.onFailure {
                Log.w(TAG, "Cloud feature control refresh failed; keeping last snapshot", it)
            }
        }
    }

    private fun applyResponse(resp: FeatureControlResponse) {
        val mapped = resp.features.orEmpty().mapValues { (_, dto) ->
            FeatureControlDecision(
                enabled = dto.enabled != false,
                reason = dto.reason.orEmpty(),
            )
        }
        FeatureControlHolder.update(mapped)
    }
}
