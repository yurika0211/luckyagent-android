package com.luckyagent.android.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId

class CronTimestampFormatTest {

    @Test
    fun convertsUtcInstantToLocalTimezoneWithDateRollover() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        assertEquals("2026-04-01 07:30", formatCronTimestamp("2026-03-31T23:30:00Z", shanghai))
        assertEquals("2026-04-01 08:05", formatCronTimestamp("2026-04-01T00:05:12.345Z", shanghai))
    }

    @Test
    fun convertsExplicitOffsetToTargetTimezone() {
        val shanghai = ZoneId.of("Asia/Shanghai")
        assertEquals("2026-04-01 10:00", formatCronTimestamp("2026-04-01T04:00:00+02:00", shanghai))
    }

    @Test
    fun handlesLocalOrBlankOrMalformedTimestampsCleanly() {
        val utc = ZoneId.of("UTC")
        val shanghai = ZoneId.of("Asia/Shanghai")
        assertEquals("—", formatCronTimestamp("   ", utc))
        assertEquals("2026-04-01 09:15", formatCronTimestamp("2026-04-01T09:15:30", utc))
        assertEquals("2026-04-01 09:15", formatCronTimestamp("2026-04-01T09:15", utc))
        assertEquals("2026-04-01 17:15", formatCronTimestamp("2026-04-01T09:15Z", shanghai))
        assertEquals("2026-04-01 09:15", formatCronTimestamp("2026-04-01 09:15", utc))
        assertEquals("invalid-date-string", formatCronTimestamp("invalid-date-string", utc))
    }

    @Test
    fun localizesCronTargetAndModeLabels() {
        assertEquals("Android 客户端", localizedCronTarget(null))
        assertEquals("Android 客户端", localizedCronTarget("android"))
        assertEquals("Telegram", localizedCronTarget("telegram"))
        assertEquals("智能体", localizedCronMode("agent"))
        assertEquals("命令", localizedCronMode("command"))
        assertEquals("回调", localizedCronMode("webhook"))
    }
}
