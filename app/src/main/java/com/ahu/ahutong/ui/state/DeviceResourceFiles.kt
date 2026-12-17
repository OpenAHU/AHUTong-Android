package com.ahu.ahutong.ui.state

import com.ahu.ahutong.core.common.AppEnvironmentHolder
import com.ahu.ahutong.data.annualreport.AnnualReportResources
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** [ResourceFilesControl] 的生产实现：删除年度报告本地快照与已下载的 H5 包。 */
@Singleton
class DeviceResourceFiles @Inject constructor() : ResourceFilesControl {

    override suspend fun clear() {
        val context = AppEnvironmentHolder.context()
        withContext(Dispatchers.IO) {
            AnnualReportResources.clear(context)
        }
    }
}
