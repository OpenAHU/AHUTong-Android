package com.ahu.ahutong.data.announcement

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import java.time.Instant

class AnnouncementPolicyTest {

    private val now: Instant = Instant.parse("2026-12-04T12:00:00Z")

    private fun item(
        id: String,
        channels: List<String> = listOf("stable"),
        min: Int? = null,
        max: Int? = null,
        start: String = "2026-12-04T10:00:00+00:00",
        end: String? = null,
        minReadSeconds: Int? = null,
    ) = Announcement(
        id = id,
        type = "general",
        title = id,
        body = "",
        channels = channels,
        minVersionCode = min,
        maxVersionCode = max,
        startAt = start,
        endAt = end,
        minReadSeconds = minReadSeconds,
    )

    @Test
    fun `keeps only items for this version, channel and window`() {
        val visible = AnnouncementPolicy.visible(
            listOf(
                item("ok"),
                item("preview-only", channels = listOf("preview")),
                item("too-new", min = 305004),
                item("too-old", max = 305002),
                item("future", start = "2026-12-04T13:00:00Z"),
                item("ended", end = "2026-12-04T11:00:00Z"),
            ),
            versionCode = 305003,
            channel = "stable",
            nowServer = now,
        )

        assertEquals(listOf("ok"), visible.map { it.id })
    }

    @Test
    fun `version bounds are inclusive`() {
        val visible = AnnouncementPolicy.visible(
            listOf(item("at-min", min = 305003), item("at-max", max = 305003)),
            versionCode = 305003,
            channel = "stable",
            nowServer = now,
        )

        assertEquals(setOf("at-min", "at-max"), visible.map { it.id }.toSet())
    }

    @Test
    fun `endAt equal to now is already over`() {
        val visible = AnnouncementPolicy.visible(
            listOf(item("ending-now", end = "2026-12-04T12:00:00Z")),
            versionCode = 305003,
            channel = "stable",
            nowServer = now,
        )

        assertEquals(emptyList(), visible)
    }

    @Test
    fun `items that cannot be parsed are dropped rather than guessed`() {
        val visible = AnnouncementPolicy.visible(
            listOf(
                item("bad-start", start = "2026-12-04"),
                item("bad-end", end = "soon"),
                item("", start = "2026-12-04T10:00:00Z"),
            ),
            versionCode = 305003,
            channel = "stable",
            nowServer = now,
        )

        assertEquals(emptyList(), visible)
    }

    @Test
    fun `sorts by startAt descending regardless of input order`() {
        val visible = AnnouncementPolicy.visible(
            listOf(
                item("older", start = "2026-12-03T10:00:00+00:00"),
                item("newer", start = "2026-12-04T11:00:00+00:00"),
            ),
            versionCode = 305003,
            channel = "stable",
            nowServer = now,
        )

        assertEquals(listOf("newer", "older"), visible.map { it.id })
    }

    @Test
    fun `latestUnread skips read ids and returns null when everything is read`() {
        val items = listOf(
            item("newer", start = "2026-12-04T11:00:00+00:00"),
            item("older", start = "2026-12-03T10:00:00+00:00"),
        )

        assertEquals("older", AnnouncementPolicy.latestUnread(items, 305003, "stable", now, setOf("newer"))?.id)
        assertNull(AnnouncementPolicy.latestUnread(items, 305003, "stable", now, setOf("newer", "older")))
    }

    @Test
    fun `an important announcement does not jump ahead of a newer unread one`() {
        val items = listOf(
            item("newer", start = "2026-12-04T11:00:00+00:00"),
            item("important-older", start = "2026-12-03T10:00:00+00:00", minReadSeconds = 5),
        )

        assertEquals("newer", AnnouncementPolicy.latestUnread(items, 305003, "stable", now, emptySet())?.id)
    }

    @Test
    fun `required read seconds is zero unless the announcement asks for it`() {
        assertEquals(0, AnnouncementPolicy.requiredReadSeconds(item("plain")))
        assertEquals(0, AnnouncementPolicy.requiredReadSeconds(item("zero", minReadSeconds = 0)))
        assertEquals(0, AnnouncementPolicy.requiredReadSeconds(item("negative", minReadSeconds = -3)))
        assertEquals(5, AnnouncementPolicy.requiredReadSeconds(item("important", minReadSeconds = 5)))
    }

    @Test
    fun `required read seconds is capped so a bad value cannot trap the user`() {
        assertEquals(
            AnnouncementPolicy.MAX_REQUIRED_READ_SECONDS,
            AnnouncementPolicy.requiredReadSeconds(item("absurd", minReadSeconds = 3_600)),
        )
    }

    @Test
    fun `showing the latest marks the older unread as read too`() {
        val newer = item("newer", start = "2026-12-04T11:00:00+00:00")
        val older = item("older", start = "2026-12-03T10:00:00+00:00")
        val visible = listOf(newer, older)

        val readIds = AnnouncementPolicy.readIdsAfterShowing(newer, visible, readIds = setOf("already"))

        assertEquals(setOf("already", "newer", "older"), readIds)
    }

    @Test
    fun `showing an older item leaves newer ones unread`() {
        val newer = item("newer", start = "2026-12-04T11:00:00+00:00")
        val older = item("older", start = "2026-12-03T10:00:00+00:00")

        val readIds = AnnouncementPolicy.readIdsAfterShowing(older, listOf(newer, older), readIds = emptySet())

        assertEquals(setOf("older"), readIds)
    }

    @Test
    fun `nowServer falls back to the device clock when serverTime is unusable`() {
        val fallback = Instant.ofEpochMilli(1_000L)

        assertEquals(fallback, AnnouncementPolicy.nowServer(null, 0L, 0L, fallback))
        assertEquals(fallback, AnnouncementPolicy.nowServer("not-a-date", 0L, 0L, fallback))
        assertEquals(
            Instant.parse("2026-12-04T12:00:05Z"),
            AnnouncementPolicy.nowServer("2026-12-04T12:00:00Z", fetchedAtMillis = 1_000L, nowMillis = 6_000L, fallback = fallback),
        )
    }

    @Test
    fun `parse accepts both Z and numeric offsets`() {
        assertEquals(Instant.parse("2026-12-04T12:00:00Z"), AnnouncementPolicy.parse("2026-12-04T12:00:00Z"))
        assertEquals(Instant.parse("2026-12-04T12:00:00Z"), AnnouncementPolicy.parse("2026-12-04T20:00:00+08:00"))
        assertNull(AnnouncementPolicy.parse(" "))
        assertNull(AnnouncementPolicy.parse(null))
    }
}
