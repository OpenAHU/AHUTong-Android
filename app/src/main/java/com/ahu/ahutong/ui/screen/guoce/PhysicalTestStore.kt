package com.ahu.ahutong.ui.screen.guoce

import android.content.Context
import com.ahu.ahutong.core.common.AppEnvironmentHolder

/** 体测计算器的输入状态，整份读写，下次进来恢复上一次填的值。 */
object PhysicalTestStore {

    data class Snapshot(
        val sexName: String = Sex.MALE.name,
        val groupName: String = GradeGroup.G12.name,
        val height: Float = 172f,
        val weight: Float = 65f,
        val vitalCapacity: Float = 4000f,
        val vitalMeasured: Boolean = true,
        val sprint50: Float = 8.0f,
        val sprintMeasured: Boolean = true,
        val sitAndReach: Float = 15f,
        val sitMeasured: Boolean = true,
        val longJump: Float = 200f,
        val longJumpMeasured: Boolean = true,
        val strength: Float = 10f,
        val strengthMeasured: Boolean = true,
        val endurance: Float = 240f,
        val enduranceMeasured: Boolean = true
    )

    private const val PREFS = "physical_test"

    private val prefs
        get() = AppEnvironmentHolder.context().getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): Snapshot {
        val p = prefs
        val d = Snapshot()
        return Snapshot(
            sexName = p.getString("sex", null)?.takeIf { name -> Sex.entries.any { it.name == name } } ?: d.sexName,
            groupName = p.getString("group", null)?.takeIf { name -> GradeGroup.entries.any { it.name == name } } ?: d.groupName,
            height = p.getFloat("height", d.height),
            weight = p.getFloat("weight", d.weight),
            vitalCapacity = p.getFloat("vital_capacity", d.vitalCapacity),
            vitalMeasured = p.getBoolean("vital_measured", d.vitalMeasured),
            sprint50 = p.getFloat("sprint50", d.sprint50),
            sprintMeasured = p.getBoolean("sprint_measured", d.sprintMeasured),
            sitAndReach = p.getFloat("sit_and_reach", d.sitAndReach),
            sitMeasured = p.getBoolean("sit_measured", d.sitMeasured),
            longJump = p.getFloat("long_jump", d.longJump),
            longJumpMeasured = p.getBoolean("long_jump_measured", d.longJumpMeasured),
            strength = p.getFloat("strength", d.strength),
            strengthMeasured = p.getBoolean("strength_measured", d.strengthMeasured),
            endurance = p.getFloat("endurance", d.endurance),
            enduranceMeasured = p.getBoolean("endurance_measured", d.enduranceMeasured)
        )
    }

    fun save(s: Snapshot) {
        prefs.edit()
            .putString("sex", s.sexName)
            .putString("group", s.groupName)
            .putFloat("height", s.height)
            .putFloat("weight", s.weight)
            .putFloat("vital_capacity", s.vitalCapacity)
            .putBoolean("vital_measured", s.vitalMeasured)
            .putFloat("sprint50", s.sprint50)
            .putBoolean("sprint_measured", s.sprintMeasured)
            .putFloat("sit_and_reach", s.sitAndReach)
            .putBoolean("sit_measured", s.sitMeasured)
            .putFloat("long_jump", s.longJump)
            .putBoolean("long_jump_measured", s.longJumpMeasured)
            .putFloat("strength", s.strength)
            .putBoolean("strength_measured", s.strengthMeasured)
            .putFloat("endurance", s.endurance)
            .putBoolean("endurance_measured", s.enduranceMeasured)
            .apply()
    }
}
