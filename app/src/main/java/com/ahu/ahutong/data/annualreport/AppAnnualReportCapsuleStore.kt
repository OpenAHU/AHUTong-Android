package com.ahu.ahutong.data.annualreport

import android.content.Context
import com.ahu.ahutong.data.session.SessionStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 时空胶囊本机分箱存储：按当前学号与年份隔离，仅保存在本机，不上传。
 */
@Singleton
class AppAnnualReportCapsuleStore @Inject constructor(
    @param:ApplicationContext private val context: Context
) : AnnualReportCapsuleStore {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private fun accountKey(): String =
        SessionStore.currentUser()?.xh?.takeIf { it.isNotBlank() } ?: "local"

    private fun keyFor(year: Int): String = "capsule_${accountKey()}_$year"

    override suspend fun loadCapsule(year: Int): String? = withContext(Dispatchers.IO) {
        prefs.getString(keyFor(year), null)?.trim()?.takeIf { it.isNotEmpty() }
    }

    override suspend fun saveCapsule(year: Int, message: String) = withContext(Dispatchers.IO) {
        val cleaned = message.trim().take(MAX_LENGTH)
        if (cleaned.isEmpty()) {
            prefs.edit().remove(keyFor(year)).apply()
        } else {
            prefs.edit().putString(keyFor(year), cleaned).apply()
        }
    }

    private companion object {
        const val PREFS_NAME = "ahutong_annual_report_capsule"
        const val MAX_LENGTH = 240
    }
}
