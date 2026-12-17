package com.ahu.ahutong.data.annualreport

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnnualReportResourcesTest {

    @Test
    fun `clear removes snapshots and packages but keeps siblings`() {
        val base = Files.createTempDirectory("annual-resources").toFile()
        try {
            val root = File(base, "annual_report").apply { mkdirs() }
            File(root, "2026-B20260001.json").writeText("{}")
            File(root, "packages/v11").mkdirs()
            File(root, "packages/v11/index.html").writeText("<html/>")
            val sibling = File(base, "other.txt").apply { writeText("keep") }

            assertTrue(AnnualReportResources.clearDirectory(root))
            assertFalse(root.exists())
            assertTrue(sibling.exists())
            // 再清一次也成功
            assertTrue(AnnualReportResources.clearDirectory(root))
        } finally {
            base.deleteRecursively()
        }
    }
}
