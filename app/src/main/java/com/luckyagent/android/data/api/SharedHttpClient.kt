package com.luckyagent.android.data.api

import okhttp3.OkHttpClient

/**
 * Shared base OkHttp client so API, WebSocket, Coil image loading, updates,
 * and HTML resource previews reuse one connection pool and dispatcher.
 */
internal object SharedHttpClient {
    val base: OkHttpClient by lazy { OkHttpClient() }
}
