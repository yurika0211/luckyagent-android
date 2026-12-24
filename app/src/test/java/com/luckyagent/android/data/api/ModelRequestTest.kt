package com.luckyagent.android.data.api

import com.luckyagent.android.data.settings.ClientSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ModelRequestTest {
    @Test fun listQueryKeepsTheSelectedAddressAndAuthSnapshot() {
        val origin = ClientSettings(apiBase = "https://computer.example/root/", apiKey = "mock", useBearer = true)
        val request = origin.managementQueryRequest(
            "/api/v1/models",
            mapOf("kind" to "chat / edit", "refresh" to "1"),
        ).get().build()

        assertEquals("/root/api/v1/models", request.url.encodedPath)
        assertEquals("computer.example", request.url.host)
        assertEquals("chat / edit", request.url.queryParameter("kind"))
        assertEquals("1", request.url.queryParameter("refresh"))
        assertSame(origin, request.managementConnection())
    }
}
