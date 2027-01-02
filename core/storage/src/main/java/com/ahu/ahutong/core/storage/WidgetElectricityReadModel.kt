package com.ahu.ahutong.core.storage

import com.ahu.ahutong.data.model.WidgetElectricitySnapshot

/** 电费与校园卡桌面小组件只读数据源：组合根（:app）实现，后台模块（:background）只读不写。 */
interface WidgetElectricityReadModel {
    fun cachedSnapshot(): WidgetElectricitySnapshot
}
