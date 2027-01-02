package com.ahu.ahutong.appwidget

import android.content.Context
import com.ahu.ahutong.data.model.ElectricityBalanceSample
import com.google.gson.Gson
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/**
 * 电费与校园卡桌面小组件的按账号分箱本地缓存（R8 需保留字段名与泛型签名）。
 */
internal data class StoredElectricityWidgetState(
    val roomKey: String = "",
    val roomLabel: String = "",
    val remainingKwh: Double? = null,
    val unitPrice: Double? = null,
    val yesterdayKwh: Double? = null,
    val estimatedDaysLeft: Double? = null,
    val updatedAtEpochMs: Long = 0L,
    val lastError: String? = null,
    val samples: List<ElectricityBalanceSample> = emptyList()
)

internal class ElectricityWidgetCache(private val directory: File) {
    constructor(context: Context) : this(File(context.applicationContext.filesDir, "electricity-widget"))

    private val gson = Gson()

    @Synchronized
    fun read(profile: String): StoredElectricityWidgetState? {
        if (profile.isBlank()) return null
        val target = file(profile)
        if (!target.exists()) return null
        return runCatching {
            gson.fromJson(target.readText(Charsets.UTF_8), StoredElectricityWidgetState::class.java)
        }.getOrNull()
    }

    @Synchronized
    fun write(profile: String, state: StoredElectricityWidgetState) {
        if (profile.isBlank()) return
        if (!directory.isDirectory && !directory.mkdirs()) return
        val target = file(profile)
        val pending = File(directory, "${target.name}.tmp")
        runCatching {
            pending.outputStream().use { out ->
                out.write(gson.toJson(state).toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            try {
                Files.move(
                    pending.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(pending.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }.onFailure {
            pending.delete()
        }
    }

    @Synchronized
    fun clearAll() {
        if (!directory.exists()) return
        directory.listFiles()?.forEach { it.delete() }
    }

    private fun file(profile: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(profile.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return File(directory, "$hash-state.json")
    }
}
