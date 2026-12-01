package com.ahu.ahutong.data.express

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class ExpressSmsParserTest {

    private lateinit var rules: ExpressRules
    private val receivedAt = 1_764_144_000_000L

    @Before
    fun setUp() {
        rules = ExpressRules.fromJson(File("src/main/res/raw/express_rules.json").readText())
    }

    private fun parse(sender: String, body: String) = ExpressSmsParser.parse(rules, sender, body, receivedAt)

    @Test
    fun `cainiao station sms yields code station and carrier`() {
        val records = parse(
            "10690000",
            "【菜鸟驿站】您有一件中通快递已到安大桔园菜鸟驿站，请凭取件码 3-2-2039 及时取件，取件地址：桔园食堂南侧，如有取件码问题请联系13800000000",
        )
        assertEquals(listOf("3-2-2039"), records.map { it.code })
        assertEquals("桔园食堂南侧", records.single().station)
        assertEquals("中通快递", records.single().carrier)
    }

    @Test
    fun `fengchao locker sms yields two-segment code`() {
        val records = parse("10690000", "【丰巢】您的快递已存至桔园餐厅南侧4号柜，取件码 7139-5092，请及时取件。")
        assertEquals(listOf("7139-5092"), records.map { it.code })
        assertEquals("桔园餐厅南侧4号柜", records.single().station)
        assertEquals("丰巢", records.single().carrier)
    }

    @Test
    fun `sf station sms with address key`() {
        val records = parse(
            "10690000",
            "【顺丰速运】您的快件已到达安徽大学桔园快递中心顺丰直营店，取件地址：桔园快递中心，取件码：C51-3009，请及时取件",
        )
        assertEquals(listOf("C51-3009"), records.map { it.code })
        assertEquals("桔园快递中心", records.single().station)
        assertEquals("顺丰速运", records.single().carrier)
    }

    @Test
    fun `one sms with multiple codes becomes one record per code`() {
        val records = parse("10690000", "【菜鸟驿站】您有 2 件包裹已到桔园驿站，取件码 12-3456,78-9012，请及时取件")
        assertEquals(listOf("12-3456", "78-9012"), records.map { it.code })
    }

    @Test
    fun `code without alias keyword falls back to 凭`() {
        val records = parse("10690000", "【京东快递】您的包裹已放入桔园快递柜，凭 88274445 取件")
        assertEquals(listOf("88274445"), records.map { it.code })
        assertEquals("京东快递", records.single().carrier)
    }

    @Test
    fun `phone number next to the code is not a code`() {
        val records = parse("10690000", "【韵达快递】包裹已到菜鸟驿站，取件码 A-1-2233，有问题联系 13804054722")
        assertEquals(listOf("A-1-2233"), records.map { it.code })
    }

    @Test
    fun `station verb without punctuation still yields the station`() {
        val records = parse("10690000", "【菜鸟驿站】您有一件中通包裹已到达安大桔园驿站请及时取件，取件码 8-8-8888")
        assertEquals("安大桔园驿站", records.single().station)
    }

    @Test
    fun `locker name in brackets is kept as the station`() {
        val records = parse("10690000", "【丰巢】您的快递已投入丰巢智能柜（桔园餐厅南侧4号柜），取件码 7139-5092")
        assertTrue(records.single().station.startsWith("丰巢智能柜"))
        assertTrue(records.single().station.contains("桔园餐厅南侧4号柜"))
    }

    @Test
    fun `station is found by suffix when no verb is present`() {
        val records = parse("10690000", "【极兔速递】您的快件在桔园快递中心，取件码 4-4-4444")
        assertEquals("桔园快递中心", records.single().station)
        assertEquals("极兔速递", records.single().carrier)
    }

    @Test
    fun `unknown station stays empty instead of falling back to carrier`() {
        val records = parse("10690000", "【韵达快递】取件码 1-1-1111，请及时取件")
        assertEquals("", records.single().station)
        assertEquals("韵达快递", records.single().carrier)
    }

    @Test
    fun `linlibao sms with quoted code and verb-less station`() {
        val records = parse("10690000", "【近邻宝】凭「7139-5092」到安大桔园餐厅南侧4号柜BI20取件")
        assertEquals(listOf("7139-5092"), records.map { it.code })
        assertEquals("安大桔园餐厅南侧4号柜BI20", records.single().station)
    }

    @Test
    fun `quoted code after an alias keyword is accepted`() {
        val records = parse("10690000", "【菜鸟驿站】您的取件码「8-8008」已到达桔园驿站，请及时取件")
        assertEquals(listOf("8-8008"), records.map { it.code })
    }

    @Test
    fun `code after a bare 码 with colon is accepted`() {
        val records = parse("10690000", "【丰巢】包裹已放入桔园快递柜，码：998877，请及时取件")
        assertEquals(listOf("998877"), records.map { it.code })
    }

    @Test
    fun `verification code sms is ignored`() {
        assertTrue(parse("10690000", "【顺丰】您的验证码是 568646，请勿泄露给他人").isEmpty())
    }

    @Test
    fun `non-express sms is ignored`() {
        assertTrue(parse("95555", "【某银行】您尾号1234的账户消费100.00元").isEmpty())
    }

    @Test
    fun `signed-for sms is ignored`() {
        assertTrue(parse("10690000", "【中通快递】您的快递已签收，签收人：本人，取件码 1-2-3456").isEmpty())
    }

    @Test
    fun `record keeps sender body and stable id`() {
        val first = parse("10690000", "【菜鸟驿站】取件码 5-5-5555，请及时取件").single()
        val again = parse("10690000", "【菜鸟驿站】取件码 5-5-5555，请及时取件").single()
        assertEquals(first.id, again.id)
        assertEquals("10690000", first.sender)
        assertTrue(first.body.startsWith("【菜鸟驿站】"))
        assertEquals(receivedAt, first.receivedAt)
    }
}
