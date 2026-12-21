package com.luckyagent.android.data.api

import com.luckyagent.android.data.settings.ClientSettings
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagementRequestTest {
    private val host = ClientSettings(apiBase = "https://first.example/prefix/", apiKey = "first", useBearer = false)

    @Test fun gatewayAndPluginRequestsPinHostAndAuthenticationTogether() {
        for (path in listOf("/api/v1/gateways/feishu/start", "/api/v1/gateways/feishu/stop", "/api/v1/plugins/sample/enable")) {
            var active = host
            val request = active.managementRequest(path)
            active = active.copy(apiBase = "https://second.example", apiKey = "second", useBearer = true)
            val first = request.build()
            assertEquals("https://first.example/prefix$path", first.url.toString())
            assertSame(host, first.managementConnection())
            assertSame(active, active.managementRequest(path).build().managementConnection())
        }
        assertNull(Request.Builder().url(host.apiBase).build().managementConnection())
    }

    @Test fun cronIdRemainsASingleRawSegmentUnderTheConfiguredPrefix() {
        val path = "/api/v1/cron"
        val id = "目录/a b?x=1#%2F"
        val request = host.managementRequest(path, " $id ").build()
        assertSame(host, request.managementConnection())
        assertEquals(listOf("prefix", "api", "v1", "cron", id), request.url.pathSegments)
        assertNull(request.url.query)
        assertNull(request.url.fragment)
        assertEquals("/prefix/api/v1/cron/weekly-1", host.managementRequest(path, "weekly-1").build().url.encodedPath)
        for (invalid in listOf(" ", ".", "..")) {
            assertTrue(runCatching { host.managementRequest(path, invalid) }.isFailure)
        }
    }
}
