package com.luckyagent.android.data.api

import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.data.settings.SettingsRepository
import com.luckyagent.android.data.settings.SettingsRepositoryTest.RecordingPreferences
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagementCancellationTest {
    @Test
    fun terminalOutputCancelsWhileWaitingForHeaders() = checkCancellation("GET", "/api/v1/terminal/tasks/demo/output") {
        api, origin -> api.getTerminalTaskOutput("demo", origin = origin)
    }

    @Test
    fun managementGetCancels() = checkCancellation("GET", "/api/v1/terminal/tasks") { api, origin ->
        api.listTerminalTasks(origin)
    }

    @Test
    fun managementPostCancels() = checkCancellation("POST", "/api/v1/workspace/locks") { api, origin ->
        api.addWorkspaceLock("demo", origin = origin)
    }

    @Test
    fun managementVoidRequestCancels() = checkCancellation("POST", "/api/v1/terminal/tasks/demo/input") { api, origin ->
        api.sendTerminalInput("demo", "text", origin = origin)
    }

    private fun checkCancellation(
        method: String,
        path: String,
        request: suspend (LuckyAgentApi, ClientSettings) -> Result<*>,
    ) = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        val release = CountDownLatch(1)
        try {
            val settings = SettingsRepository({ RecordingPreferences() }, scope)
            withTimeout(5_000) { settings.awaitReady() }
            val api = LuckyAgentApi(settings)
            MockWebServer().use { server ->
                server.dispatcher = object : Dispatcher() {
                    override fun dispatch(request: RecordedRequest): MockResponse {
                        release.await(10, SECONDS)
                        return MockResponse().setResponseCode(503)
                    }
                }
                val origin = ClientSettings(apiBase = server.url("/").toString(), sessionId = "test")
                val pending = async(Dispatchers.IO) { request(api, origin) }
                try {
                    val sent = checkNotNull(server.takeRequest(5, SECONDS)) { "Request did not reach server" }
                    assertEquals(method, sent.method)
                    assertEquals(path, sent.requestUrl?.encodedPath)
                    pending.cancel()
                    assertEquals("Request still waiting for response", true, withTimeoutOrNull(1_500) {
                        pending.join()
                        true
                    })
                    assertTrue(pending.isCancelled)
                    assertEquals(1, server.requestCount)
                } finally {
                    release.countDown()
                    pending.cancel()
                }
            }
        } finally {
            scope.cancel()
        }
    }
}
