package com.ahu.ahutong.ui.state

/**
 * 「存储空间 → 清除资源文件」：只删本机可重新获取的资源文件
 * （年度报告的当天快照与已下载的 H5 在线包），不碰设置、账号与学习记录。
 */
interface ResourceFilesControl {

    suspend fun clear()
}
