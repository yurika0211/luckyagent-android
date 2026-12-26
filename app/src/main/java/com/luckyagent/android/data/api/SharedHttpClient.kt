package com.luckyagent.android.data.api

import java.io.IOException
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Response

/**
 * Shared base OkHttp client so API, WebSocket, Coil image loading, updates,
 * and HTML resource previews reuse one connection pool and dispatcher.
 */
internal object SharedHttpClient {
    val base: OkHttpClient by lazy { OkHttpClient() }
}

/** Keep cancellation bound to the call until the response body is consumed. */
internal suspend fun <T> Call.readResponse(consume: suspend (Response) -> T): T = coroutineScope {
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, error: IOException) {
                if (continuation.isActive) continuation.resumeWithException(error)
            }

            override fun onResponse(call: Call, response: Response) {
                // Enter the use block even if cancellation races the callback.
                // This keeps the response owned and closed by the consumer.
                launch(start = CoroutineStart.UNDISPATCHED) {
                    val result = runCatching {
                        response.use {
                            ensureActive()
                            consume(it)
                        }
                    }
                    continuation.resumeWith(result)
                }
            }
        })
    }
}
