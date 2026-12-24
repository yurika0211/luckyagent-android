package com.luckyagent.android.ui

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Test

class HostResourcesRttTest {
    @Test
    fun formatHostTelemetryDecouplesRttWhenSystemIsNull() {
        val telemetry = formatHostTelemetry(null, 42)
        assertEquals(42L, telemetry.rttMs)
        assertEquals(HostRttTier.Good, telemetry.rttTier)
        assertEquals("延迟 42ms", telemetry.rttLabel)
        // Keeps HostResourceLines parity when system == null
        assertEquals(formatHostResources(null, 42).lines, telemetry.summaryLines)
    }

    @Test
    fun classifyHostRttMapsThresholds() {
        assertEquals(HostRttTier.Unknown, classifyHostRtt(null))
        assertEquals(HostRttTier.Unknown, classifyHostRtt(-1L))
        assertEquals(HostRttTier.Good, classifyHostRtt(0L))
        assertEquals(HostRttTier.Good, classifyHostRtt(120L))
        assertEquals(HostRttTier.Elevated, classifyHostRtt(121L))
        assertEquals(HostRttTier.Elevated, classifyHostRtt(350L))
        assertEquals(HostRttTier.Slow, classifyHostRtt(351L))
    }

    @Test
    fun formatHostTelemetryMatchesFormatHostResourcesWhenSystemPresent() {
        val system = buildJsonObject {
            put("process_rss_bytes", 1_048_576)
            put("process_cpu_percent", 2.5)
            put("luckyagent_dir_bytes", 4096)
        }
        val telemetry = formatHostTelemetry(system, 210L)
        assertEquals(HostRttTier.Elevated, telemetry.rttTier)
        assertEquals("延迟 210ms", telemetry.rttLabel)
        assertEquals(formatHostResources(system, 210L).lines, telemetry.summaryLines)
    }

    @Test
    fun formatCompactRttScalesLargeLatenciesWithoutTruncation() {
        assertEquals("—", formatCompactRtt(null))
        assertEquals("—", formatCompactRtt(-5L))
        assertEquals("42ms", formatCompactRtt(42L))
        assertEquals("999ms", formatCompactRtt(999L))
        assertEquals("1s", formatCompactRtt(1000L))
        assertEquals("1.2s", formatCompactRtt(1240L))
    }
}
