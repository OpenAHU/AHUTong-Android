package com.ahu.ahutong.ui.screen.main.schedule

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import com.ahu.ahutong.data.model.Course

/** 一套课表色板。[colors] 的顺序即取色顺序：第 n 门课取第 n 色。 */
internal data class CoursePaletteSet(val id: String, val label: String, val colors: List<Color>)

/**
 * 课表色板套装。默认套装必须排在第一，新色只能往后加：
 * 颜色按课名在课表里的次序取用，改动默认套装的前 11 色会让老用户的课程整体换色。
 */
internal val CoursePalettes: List<CoursePaletteSet> = listOf(
    CoursePaletteSet(
        id = "macaron",
        label = "糖果",
        colors = listOf(
            Color(0xFF82ADF7), Color(0xFF7AE3D2), Color(0xFF77B6EF),
            Color(0xFFE19BB0), Color(0xFFE38874), Color(0xFF679ACD),
            Color(0xFFE87897), Color(0xFFEBB877), Color(0xFFC8A2C8),
            Color(0xFFA8E4A0), Color(0xFFFF8A80), Color(0xFFB39DDB),
            Color(0xFFB5E048), Color(0xFFDE90EA), Color(0xFFEA90C4)
        )
    ),
    CoursePaletteSet(
        id = "retro",
        label = "复古",
        colors = listOf(
            Color(0xFFB35B7A), Color(0xFFB85C54), Color(0xFFB3622E),
            Color(0xFFA56B08), Color(0xFF8D7500), Color(0xFF6F7E21),
            Color(0xFF4A8443), Color(0xFF0F8863), Color(0xFF008580),
            Color(0xFF008398), Color(0xFF1B7FB1), Color(0xFF4E77BC),
            Color(0xFF726EBD), Color(0xFF8F66B2), Color(0xFFA55F9A)
        )
    )
)

/** 认不出的套装标识回退到默认套装。 */
internal fun coursePalette(id: String): CoursePaletteSet =
    CoursePalettes.firstOrNull { it.id == id } ?: CoursePalettes.first()

/**
 * [customColors] 是用户在自定义课程里亲手选的颜色（按课名索引），优先于自动配色。
 */
@Composable
fun rememberCourseColors(
    schedule: List<Course>,
    customColors: Map<String, Color> = emptyMap(),
    paletteId: String
): Map<String, Color> {
    return remember(schedule, customColors, paletteId) {
        val palette = coursePalette(paletteId).colors
        val courseNames = schedule.asSequence().map { it.name }.distinct().toList()
        val generated = courseNames.mapIndexed { index, name ->
            val paletteIndex = if (index < palette.size) {
                index
            } else {
                (name?.hashCode() ?: 0).mod(palette.size)
            }
            name to palette[paletteIndex]
        }.toMap()
        generated + customColors
    }
}
