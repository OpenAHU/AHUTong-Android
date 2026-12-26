package com.ahu.ahutong.data.locker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockerProtocolTest {

    private fun cab(sn: String, group: String = "榴园柜") = LockerCabinet(
        sn = sn, deviceGroupSn = "DG-$sn", name = "$group 一号", group = group,
        setThreeDigit = 3, isFourCode = true, showCellSnType = 1
    )

    private fun order(sn: String, orderId: String, phone: String = "1381234", mustBackup: Boolean = false, needPay: Boolean = false) = LockerOrder(
        cabinetSn = sn, cabinetGroupSn = "DG-$sn", cabinetLabel = "$sn 柜", backupDigits = 3, showCellSnType = 1,
        deviceBoxId = "100$orderId", deviceOrderId = orderId, cellSn = "A$orderId", deviceName = "", boxCode = "",
        userMobile = phone, mustBackup = mustBackup, needPay = needPay
    )

    @Test
    fun snExtractionFromUrlAndBareInput() {
        assertEquals("852262464566", LockerProtocol.extractSn("https://third.dhyct.com/wxapp/qucan/device?sn=852262464566&x=1"))
        assertEquals("852262464566", LockerProtocol.extractSn("  852262464566  "))
        assertNull(LockerProtocol.extractSn("short"))
        assertNull(LockerProtocol.extractSn("https://third.dhyct.com/wxapp/qucan/device?foo=bar"))
    }

    @Test
    fun singleOrderWithoutBackupOpensImmediately() {
        val r = listOf(CabinetQueryResult(cab("1"), ok = true, orders = listOf(order("1", "11"))))
        val d = LockerProtocol.decideQuery(r, groupMode = false)
        assertTrue(d is QueryDecision.OpenReady)
    }

    @Test
    fun multiCabinetPollingFindsTheOneHittingCabinet() {
        val results = listOf(
            CabinetQueryResult(cab("1"), ok = true, orders = emptyList()),
            CabinetQueryResult(cab("2"), ok = true, orders = listOf(order("2", "22"))),
            CabinetQueryResult(cab("3"), ok = false, orders = emptyList())
        )
        val d = LockerProtocol.decideQuery(results, groupMode = true)
        assertTrue(d is QueryDecision.OpenReady)
        assertEquals("2", (d as QueryDecision.OpenReady).order.cabinetSn)
    }

    @Test
    fun multiOrdersRequireBackupCodeAndFilterByUserMobilePrefix() {
        val cands = listOf(order("1", "11", phone = "138"), order("2", "22", phone = "159"))
        val r = listOf(CabinetQueryResult(cab("1"), ok = true, orders = listOf(cands[0])), CabinetQueryResult(cab("2"), ok = true, orders = listOf(cands[1])))
        val q = LockerProtocol.decideQuery(r, groupMode = true)
        assertTrue(q is QueryDecision.NeedBackup)
        val backup = LockerProtocol.decideBackup((q as QueryDecision.NeedBackup).candidates, "159")
        assertTrue(backup is BackupDecision.Open)
        assertEquals("22", (backup as BackupDecision.Open).order.deviceOrderId)
        assertEquals(BackupDecision.Wrong, LockerProtocol.decideBackup(cands, "177"))
    }

    @Test
    fun wrongGroupOrderIsIgnoredAndNeedPayBlocks() {
        // 返回柜组与查询柜不符：拒绝开门
        val wrong = order("9", "99").copy(cabinetSn = "9", cabinetGroupSn = "OTHER")
        assertTrue(LockerProtocol.decideQuery(listOf(CabinetQueryResult(cab("1"), ok = true, orders = listOf(wrong))), false) is QueryDecision.NotFound)
        // 超期费未付：拦截
        val pay = order("1", "12", needPay = true)
        assertEquals(QueryDecision.NeedPay, LockerProtocol.decideQuery(listOf(CabinetQueryResult(cab("1"), ok = true, orders = listOf(pay))), false))
    }

    @Test
    fun cellLabelHonoursShowCellSnType() {
        val o = order("1", "1").copy(showCellSnType = 2, deviceName = "1号柜", boxCode = "A03", cellSn = "CELL")
        assertEquals("1号柜A03", LockerProtocol.cellLabel(o))
    }

    @Test
    fun feedbackQrOnlyAcceptsTheTwoSpecifiedFormats() {
        assertEquals("852262464566", LockerProtocol.extractFeedbackSn("https://third.dhyct.com/wxapp/device/qucan/device?sn=852262464566"))
        assertEquals("852262464566", LockerProtocol.extractFeedbackSn("https://third.dhyct.com/wxapp/prod/device?sn=852262464566"))
        // 不在指定格式内的一律不上报
        assertNull(LockerProtocol.extractFeedbackSn("https://third.dhyct.com/wxapp/qucan/device?sn=852262464566"))
        assertNull(LockerProtocol.extractFeedbackSn("https://third.dhyct.com/wxapp/xinghuo/device?sn=852262464566"))
        assertNull(LockerProtocol.extractFeedbackSn("https://evil.third.dhyct.com/wxapp/prod/device?sn=852262464566"))
        assertNull(LockerProtocol.extractFeedbackSn("https://third.dhyct.com:8080/wxapp/prod/device?sn=852262464566"))
        assertNull(LockerProtocol.extractFeedbackSn("https://third.dhyct.com/wxapp/prod/device?other=1"))
        assertNull(LockerProtocol.extractFeedbackSn("hello"))
    }

    @Test
    fun groupLabelAndSelectionLabelFormats() {
        assertEquals("榴园（2台柜机同查）", LockerProtocol.groupLabel("榴园", 2))
        val cabs = listOf(
            cab("1").copy(name = "榴园1号", group = "榴园", campus = "磬苑", cabinetNo = "1"),
            cab("2").copy(name = "榴园2号", group = "榴园", campus = "磬苑", cabinetNo = "2")
        )
        val key = LockerProtocol.siteKey("磬苑", "榴园")
        assertEquals("榴园（2台柜机同查）", LockerProtocol.selectionLabel(null, key, true, cabs))
        assertEquals("榴园2号", LockerProtocol.selectionLabel("2", null, true, cabs))
        // 服务端关掉联动后，分组选择回落到单台映射名
        assertEquals("榴园2号", LockerProtocol.selectionLabel("2", key, false, cabs))
        assertEquals("请选择柜机", LockerProtocol.selectionLabel(null, "不存在的key", true, cabs))
    }

    @Test
    fun campusTreeOrdersCampusesGroupsByCampusAndSortsCabinetNumber() {
        val list = listOf(
            LockerCabinet("a10", "a10", "榴园10号", "榴园", 4, true, 1, "龙河", "10"),
            LockerCabinet("b2", "b2", "榴园2号", "榴园", 4, true, 1, "磬苑", "2"),
            LockerCabinet("b10", "b10", "榴园10号", "榴园", 4, true, 1, "磬苑", "10"),
            LockerCabinet("b1", "b1", "榴园1号", "榴园", 4, true, 1, "磬苑", "1"),
            LockerCabinet("j1", "j1", "教超1号", "教超", 4, true, 1, "龙河", "1")
        )
        val tree = LockerProtocol.buildCampusTree(list)
        assertEquals(listOf("磬苑", "龙河"), tree.map { it.campus })
        val qyLiuYuan = tree[0].sites.single()
        assertEquals(listOf("b1", "b2", "b10"), qyLiuYuan.cabinets.map { it.sn })
        val lhLiuYuan = tree[1].sites.first { it.location == "榴园" }
        assertEquals(listOf("a10"), lhLiuYuan.cabinets.map { it.sn })
        // 不同校区的同名位置 key 不同
        assertTrue(qyLiuYuan.key != lhLiuYuan.key)
    }
    @Test
    fun defaultSelectionPrefersFirstMultiGroupThenSingle() {
        val cabs = listOf(
            LockerCabinet("a1", "a1", "北边1号", "北边", 4, true, 1, "龙河", "1"),
            LockerCabinet("a2", "a2", "北边2号", "北边", 4, true, 1, "龙河", "2"),
            LockerCabinet("b1", "b1", "榴园1号", "榴园", 4, true, 1, "磬苑", "1"),
            LockerCabinet("b2", "b2", "榴园2号", "榴园", 4, true, 1, "磬苑", "2")
        )
        // 树顺序磬苑在龙河前：即使目录里龙河在前，也默认选磬苑的榴园同查组
        assertEquals(null to LockerProtocol.siteKey("磬苑", "榴园"), LockerProtocol.defaultSelection(true, cabs))
        // 联动关闭：退回树里第一台单柜
        assertEquals("b1" to null, LockerProtocol.defaultSelection(false, cabs))
        // 没有任何多柜位置：选第一台单柜
        val singles = listOf(
            LockerCabinet("s1", "s1", "南门", "南门", 4, true, 1, "江淮", ""),
            LockerCabinet("s2", "s2", "桂园1号", "桂园", 4, true, 1, "磬苑", "1")
        )
        assertEquals("s2" to null, LockerProtocol.defaultSelection(true, singles))
        assertTrue(LockerProtocol.defaultSelection(true, emptyList()) == (null to null))
    }
    @Test
    fun selfIdValidationAcceptsOnlyFifteenDigits() {
        assertTrue(LockerProtocol.isValidSelfId("123456789012345"))
        assertTrue(LockerProtocol.isValidSelfId(" 123456789012345 "))
        assertTrue(!LockerProtocol.isValidSelfId("12345678901234"))
        assertTrue(!LockerProtocol.isValidSelfId("1234567890123456"))
        assertTrue(!LockerProtocol.isValidSelfId("12345678901234a"))
        assertTrue(!LockerProtocol.isValidSelfId(""))
    }

    @Test
    fun openReportCarriesMinimalAuditFieldsOnly() {
        val o = order("1", "1").copy(cabinetSn = "SN1", cabinetGroupSn = "DG1", showCellSnType = 1, cellSn = "A01")
        val r = LockerProtocol.buildOpenReport(" 2023123456 ", o, opened = true, mid = "MID", orderId = "OID", ts = 1700000000000L)
        assertEquals("2023123456", r.studentId)
        assertEquals("SN1", r.cabinetSn)
        assertEquals("DG1", r.deviceGroupSn)
        assertEquals("A01", r.cell)
        assertEquals("opened", r.result)
        assertEquals("MID", r.mid)
        assertEquals("OID", r.orderId)
        assertEquals(1700000000000L, r.ts)
        // 柜组 SN 缺失时回落为柜机 SN；失败结果记为 failed
        val r2 = LockerProtocol.buildOpenReport("2023123456", o.copy(cabinetGroupSn = ""), opened = false, mid = "", orderId = "", ts = 1L)
        assertEquals("SN1", r2.deviceGroupSn)
        assertEquals("failed", r2.result)
    }
}
