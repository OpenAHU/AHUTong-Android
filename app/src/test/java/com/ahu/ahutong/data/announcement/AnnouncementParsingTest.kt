package com.ahu.ahutong.data.announcement

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Gson 是线上真正用的反序列化器：固件锁定"未知字段忽略、缺字段为 null、不抛异常"。 */
class AnnouncementParsingTest {

    private val gson = Gson()

    @Test
    fun emptyListIsParsedWithoutItems() {
        val response = gson.fromJson("""{"serverTime":"2026-12-04T15:42:08+00:00","announcements":[]}""", AnnouncementsResponse::class.java)

        assertEquals("2026-12-04T15:42:08+00:00", response.serverTime)
        assertTrue(response.items.isEmpty())
    }

    @Test
    fun unknownTypeAndUnknownFieldsAreIgnored() {
        val response = gson.fromJson(
            """{"serverTime":"2026-12-04T15:42:08+00:00","announcements":[{"id":"20261204-3f9a1c","type":"something-new",
                "title":"课表服务暂时不可用","body":"教务系统维护中，预计 18:00 恢复。","channels":["stable","preview"],
                "minVersionCode":null,"maxVersionCode":305999,"startAt":"2026-12-04T12:00:00+00:00","endAt":null,
                "updatedAt":"2026-12-04T12:00:00+00:00","severity":"action","action":{"label":"x"}}]}""",
            AnnouncementsResponse::class.java,
        )

        val item = response.items.single()
        assertEquals("20261204-3f9a1c", item.id)
        assertEquals("something-new", item.type)
        assertEquals(305999, item.maxVersionCode)
        assertNull(item.minVersionCode)
        assertEquals(listOf("stable", "preview"), item.channels)
    }

    @Test
    fun minReadSecondsIsReadWhenPresentAndNullWhenAbsent() {
        val response = gson.fromJson(
            """{"announcements":[{"id":"important","minReadSeconds":5},{"id":"plain"}]}""",
            AnnouncementsResponse::class.java,
        )

        assertEquals(5, response.items[0].minReadSeconds)
        assertNull(response.items[1].minReadSeconds)
    }

    @Test
    fun missingFieldsFallBackToNullsInsteadOfThrowing() {
        val response = gson.fromJson("""{"announcements":[{"id":"a"}]}""", AnnouncementsResponse::class.java)

        assertNull(response.serverTime)
        val item = response.items.single()
        assertEquals("a", item.id)
        assertNull(item.title)
        assertNull(item.channels)
        assertNull(item.startAt)
    }

    @Test
    fun absentAnnouncementsFieldStaysNullSoTheCheckerCanRejectIt() {
        val response = gson.fromJson("""{"serverTime":"2026-12-04T15:42:08+00:00"}""", AnnouncementsResponse::class.java)

        assertNull(response.announcements)
    }
}
