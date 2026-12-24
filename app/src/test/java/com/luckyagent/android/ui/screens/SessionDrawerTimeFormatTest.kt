package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.RuntimeSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class SessionDrawerTimeFormatTest {
    private val utc = ZoneId.of("UTC")
    private val nowMillis = Instant.parse("2026-12-24T15:30:00Z").toEpochMilli()

    @Test
    fun formatsTodayYesterdaySameYearPriorYearAndFallback() {
        assertEquals(
            "09:05",
            formatSessionDrawerTimestamp("2026-12-24T09:05:12Z", nowMillis = nowMillis, zoneId = utc),
        )
        assertEquals(
            "昨天 21:40",
            formatSessionDrawerTimestamp("2026-12-23T21:40:00Z", nowMillis = nowMillis, zoneId = utc),
        )
        assertEquals(
            "11-07",
            formatSessionDrawerTimestamp("2026-11-07T10:15:00Z", nowMillis = nowMillis, zoneId = utc),
        )
        assertEquals(
            "2025-11-07",
            formatSessionDrawerTimestamp("2025-11-07T10:15:00Z", nowMillis = nowMillis, zoneId = utc),
        )
        assertEquals(
            "14:22",
            formatSessionDrawerTimestamp("invalidT14:22:00", nowMillis = nowMillis, zoneId = utc),
        )
    }

    @Test
    fun sessionDrawerRowContentPropagatesDraftUnreadCountAndLocalizedMeta() {
        val session = RuntimeSession(
            id = "s-draft",
            title = "设计评审",
            recap = "已完成 M4 评审",
            messageCount = 7,
            updatedAt = "2026-12-23T08:15:00Z",
        )
        val row = sessionDrawerRowContent(
            session = session,
            draftSummary = "未发出的草稿",
            unread = true,
            unreadCount = 12,
            hasDraft = true,
            nowMillis = nowMillis,
            zoneId = utc,
        )
        assertTrue(row.unread)
        assertEquals(12, row.unreadCount)
        assertTrue(row.hasDraft)
        assertEquals("未发出的草稿", row.summary)
        assertEquals("昨天 08:15 · 7 条消息", row.meta)

        val defaultRow = sessionDrawerRowContent(session, nowMillis = nowMillis, zoneId = utc)
        assertFalse(defaultRow.hasDraft)
        assertEquals(0, defaultRow.unreadCount)
    }

    @Test
    fun handlesBlankTimestampsYearBoundaryAndTimezoneRollover() {
        val blankUpdatedSession = RuntimeSession(
            id = "s-blank-updated",
            title = "回退创建时间",
            messageCount = 5,
            updatedAt = "   ",
            createdAt = "2026-12-24T09:05:00Z",
        )
        assertEquals(
            "09:05 · 5 条消息",
            sessionDrawerRowContent(blankUpdatedSession, nowMillis = nowMillis, zoneId = utc).meta,
        )

        val bothBlankSession = RuntimeSession(
            id = "s-no-time",
            title = "无时间戳",
            messageCount = 4,
            updatedAt = "",
            createdAt = null,
        )
        assertEquals(
            "4 条消息",
            sessionDrawerRowContent(bothBlankSession, nowMillis = nowMillis, zoneId = utc).meta,
        )

        // Non-UTC timezone rollover: 2026-12-24T09:00Z in America/Los_Angeles (UTC-8) is 2026-12-24 01:00;
        // 2026-12-24T04:00Z is 2026-12-23 20:00 ("昨天 20:00").
        val la = ZoneId.of("America/Los_Angeles")
        assertEquals(
            "昨天 20:00",
            formatSessionDrawerTimestamp("2026-12-24T04:00:00Z", nowMillis = nowMillis, zoneId = la),
        )
        assertEquals(
            "01:00",
            formatSessionDrawerTimestamp("2026-12-24T09:00:00Z", nowMillis = nowMillis, zoneId = la),
        )

        // Year boundary: Jan 1 viewing Dec 31 of previous year shows "昨天 HH:mm".
        val janFirstMillis = Instant.parse("2027-01-01T08:00:00Z").toEpochMilli()
        assertEquals(
            "昨天 23:30",
            formatSessionDrawerTimestamp("2026-12-31T23:30:00Z", nowMillis = janFirstMillis, zoneId = utc),
        )
    }
}
