package com.ahu.ahutong.data.announcement

import com.ahu.ahutong.core.common.AhuError
import com.ahu.ahutong.core.common.AhuResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class AnnouncementCheckerTest {

    private class FakeSource(var result: AhuResult<AnnouncementsResponse>) : AnnouncementSource {
        var lastChannel: String? = null
        var lastVersionCode: Int? = null
        override suspend fun fetch(versionCode: Int, channel: String): AhuResult<AnnouncementsResponse> {
            lastChannel = channel
            lastVersionCode = versionCode
            return result
        }
    }

    private class FakeReadStore(var ids: Set<String> = emptySet()) : AnnouncementReadStore {
        override suspend fun readIds(): Set<String> = ids
        override suspend fun saveReadIds(ids: Set<String>) {
            this.ids = ids
        }
    }

    private class FakeContext(override val versionCode: Int = 305003, override val channel: String = "stable") : AnnouncementContext

    private fun announcement(id: String, start: String) = Announcement(
        id = id,
        type = "general",
        title = id,
        body = "",
        channels = listOf("stable"),
        startAt = start,
    )

    private fun response(vararg items: Announcement) = AnnouncementsResponse(
        serverTime = "2026-12-04T12:00:00Z",
        announcements = items.toList(),
    )

    @Test
    fun `check carries the latest unread announcement and the visible set`() = runBlocking {
        val checker = DefaultAnnouncementChecker(
            FakeContext(),
            FakeSource(AhuResult.Success(response(announcement("newer", "2026-12-04T10:00:00Z"), announcement("older", "2026-12-03T10:00:00Z")))),
            FakeReadStore(),
        )

        val pending = assertIs<AnnouncementCheck.Pending>((checker.check() as AhuResult.Success).value)

        assertEquals("newer", pending.announcement.id)
        assertEquals(listOf("newer", "older"), pending.visible.map { it.id })
    }

    @Test
    fun `none when everything visible is already read`() = runBlocking {
        val checker = DefaultAnnouncementChecker(
            FakeContext(),
            FakeSource(AhuResult.Success(response(announcement("a", "2026-12-04T10:00:00Z")))),
            FakeReadStore(setOf("a")),
        )

        assertEquals(AnnouncementCheck.None, (checker.check() as AhuResult.Success).value)
    }

    @Test
    fun `refresh publishes the visible set for the list page`() = runBlocking {
        val checker = DefaultAnnouncementChecker(
            FakeContext(),
            FakeSource(AhuResult.Success(response(announcement("a", "2026-12-04T10:00:00Z"), announcement("preview-only", "2026-12-04T10:00:00Z").copy(channels = listOf("preview"))))),
            FakeReadStore(),
        )

        val visible = (checker.refresh() as AhuResult.Success).value

        assertEquals(listOf("a"), visible.map { it.id })
        assertEquals(listOf("a"), checker.visible.value.map { it.id })
    }

    @Test
    fun `fetch failure propagates and keeps the previous visible set`() = runBlocking {
        val source = FakeSource(AhuResult.Success(response(announcement("a", "2026-12-04T10:00:00Z"))))
        val checker = DefaultAnnouncementChecker(FakeContext(), source, FakeReadStore())
        checker.refresh()

        source.result = AhuResult.Failure(AhuError.Server(503, "down"))
        val failure = checker.refresh() as AhuResult.Failure

        assertEquals(AhuError.Server(503, "down"), failure.error)
        assertEquals(listOf("a"), checker.visible.value.map { it.id })
    }

    @Test
    fun `missing announcements field is a protocol change`() = runBlocking {
        val checker = DefaultAnnouncementChecker(
            FakeContext(),
            FakeSource(AhuResult.Success(AnnouncementsResponse(serverTime = "2026-12-04T12:00:00Z"))),
            FakeReadStore(),
        )

        val failure = checker.refresh() as AhuResult.Failure

        // assertIs 会把值返回出去；JUnit4 要求测试方法返回 Unit，这里单独成句
        val error = assertIs<AhuError.ProtocolChanged>(failure.error)
        assertEquals("announcements missing", error.detail)
        assertTrue(checker.visible.value.isEmpty())
    }

    @Test
    fun `version code and channel reach the source unchanged`() = runBlocking {
        val source = FakeSource(AhuResult.Success(response()))
        DefaultAnnouncementChecker(FakeContext(305004, "preview"), source, FakeReadStore()).refresh()

        assertEquals(305004, source.lastVersionCode)
        assertEquals("preview", source.lastChannel)
    }

    @Test
    fun `markRead stores the shown id together with the older visible ones`() = runBlocking {
        val store = FakeReadStore(setOf("already"))
        val checker = DefaultAnnouncementChecker(
            FakeContext(),
            FakeSource(AhuResult.Success(response(announcement("newer", "2026-12-04T10:00:00Z"), announcement("older", "2026-12-03T10:00:00Z")))),
            store,
        )
        val pending = assertNotNull((checker.check() as AhuResult.Success).value as? AnnouncementCheck.Pending)

        checker.markRead(pending)

        assertEquals(setOf("already", "newer", "older"), store.ids)
    }
}
