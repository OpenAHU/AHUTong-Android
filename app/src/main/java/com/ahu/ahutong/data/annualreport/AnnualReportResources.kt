package com.ahu.ahutong.data.annualreport

import android.content.Context
import java.io.File

/** 年度报告的本机资源目录：当天快照与已下载的在线包都落在 `filesDir/annual_report` 下。 */
object AnnualReportResources {

    private const val DIRECTORY = "annual_report"

    fun root(context: Context): File = File(context.applicationContext.filesDir, DIRECTORY)

    /** 删除整个资源目录（快照 + packages）；目录已不存在也视为成功。 */
    fun clearDirectory(root: File): Boolean = !root.exists() || root.deleteRecursively()

    fun clear(context: Context): Boolean = clearDirectory(root(context))
}
