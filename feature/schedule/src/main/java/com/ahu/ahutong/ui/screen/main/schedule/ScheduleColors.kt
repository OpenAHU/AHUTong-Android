package com.ahu.ahutong.ui.screen.main.schedule

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.ahu.ahutong.data.model.Course

/**
 * 课表课程配色：全主题统一用马卡龙 11 色板（按课名次序取用，溢出回退 hash）。
 *
 * [customColors] 是用户在自定义课程里亲手选的颜色（按课名索引），优先于自动配色。
 */
@Composable
fun rememberCourseColors(
    schedule: List<Course>,
    customColors: Map<String, Color> = emptyMap()
): Map<String, Color> {
    val macaronPalette = remember {
        listOf(
            Color(0xFF82ADF7), Color(0xFF7AE3D2), Color(0xFF77B6EF),
            Color(0xFFE19BB0), Color(0xFFE38874), Color(0xFF679ACD),
            Color(0xFFE87897), Color(0xFFEBB877), Color(0xFFC8A2C8),
            Color(0xFFA8E4A0), Color(0xFFFF8A80)
        )
    }
    return remember(schedule, customColors) {
        val courseNames = schedule.asSequence().map { it.name }.distinct().toList()
        val generated = courseNames.mapIndexed { index, name ->
            val paletteIndex = if (index < macaronPalette.size) {
                index
            } else {
                (name?.hashCode() ?: 0).mod(macaronPalette.size)
            }
            name to macaronPalette[paletteIndex]
        }.toMap()
        generated + customColors
    }
}
