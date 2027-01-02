package com.ahu.ahutong.data.crawler.model.ycard

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ElectricityUsageProtocolUnitPriceTest {

    @Test
    fun `parses optional unit price from room info body`() {
        val body = """{"code":200,"map":{"showData":{"信息":"房间当前剩余电量：36.50度，电费单价：0.56元/度"}}}"""
        assertEquals(0.56, ElectricityUsageProtocol.unitPrice(body)!!, 0.0001)
        assertNull(ElectricityUsageProtocol.unitPrice("""{"code":200,"map":{"showData":{"信息":"房间当前剩余电量：36.50度"}}}"""))
    }
}
