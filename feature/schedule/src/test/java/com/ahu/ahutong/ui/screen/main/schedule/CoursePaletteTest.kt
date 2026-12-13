package com.ahu.ahutong.ui.screen.main.schedule

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals

class CoursePaletteTest {

    private val legacy = listOf(
        0xFF82ADF7, 0xFF7AE3D2, 0xFF77B6EF, 0xFFE19BB0, 0xFFE38874, 0xFF679ACD,
        0xFFE87897, 0xFFEBB877, 0xFFC8A2C8, 0xFFA8E4A0, 0xFFFF8A80
    )

    private val added = listOf(0xFFB39DDB, 0xFFB5E048, 0xFFDE90EA, 0xFFEA90C4)

    private val retro = listOf(
        0xFFB35B7A, 0xFFB85C54, 0xFFB3622E, 0xFFA56B08, 0xFF8D7500,
        0xFF6F7E21, 0xFF4A8443, 0xFF0F8863, 0xFF008580, 0xFF008398,
        0xFF1B7FB1, 0xFF4E77BC, 0xFF726EBD, 0xFF8F66B2, 0xFFA55F9A
    )

    @Test
    fun 每个套装都是十五色互不重复且标识唯一() {
        CoursePalettes.forEach { palette ->
            assertEquals(15, palette.colors.size, palette.id)
            assertEquals(15, palette.colors.toSet().size, palette.id)
        }
        assertEquals(CoursePalettes.size, CoursePalettes.map { it.id }.toSet().size)
    }

    @Test
    fun 默认套装是马卡龙且前十一色保持原值原序() {
        val macaron = CoursePalettes.first()
        assertEquals("macaron", macaron.id)
        assertEquals(legacy.map { Color(it) }, macaron.colors.take(11))
        assertEquals(added.map { Color(it) }, macaron.colors.drop(11))
    }

    @Test
    fun 复古套装按给定顺序() {
        assertEquals(retro.map { Color(it) }, coursePalette("retro").colors)
    }

    @Test
    fun 认不出的套装回退到默认() {
        assertEquals(CoursePalettes.first(), coursePalette(""))
        assertEquals(CoursePalettes.first(), coursePalette("unknown"))
    }
}
