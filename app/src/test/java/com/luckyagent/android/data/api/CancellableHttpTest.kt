package com.luckyagent.android.data.api

import java.util.concurrent.TimeUnit.SECONDS
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CancellableHttpTest {
    @Test
    fun cancellationClosesCallWhileReadingResponseBody() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("ab").throttleBody(1, 3, SECONDS))
            val call = OkHttpClient().newCall(Request.Builder().url(server.url("/slow")).build())
            val readingBody = CompletableDeferred<Unit>()
            val pending = async(Dispatchers.IO) {
                call.readResponse { response ->
                    val source = checkNotNull(response.body).source()
                    assertEquals('a'.code, source.readByte().toInt())
                    readingBody.complete(Unit)
                    source.readByte()
                }
            }
            try {
                withTimeout(5_000) { readingBody.await() }
                pending.cancel()
                assertEquals(true, withTimeoutOrNull(1_500) { pending.join(); true })
                assertTrue(call.isCanceled())
            } finally {
                call.cancel()
            }
        }
    }

    @Test
    fun responseStaysOpenWhenConsumerSuspends() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(201).setBody("created"))
            val call = OkHttpClient().newCall(Request.Builder().url(server.url("/result")).build())

            val result = call.readResponse { response ->
                yield()
                response.code to checkNotNull(response.body).string()
            }

            assertEquals(201 to "created", result)
        }
    }
}
