package com.luckyagent.android.data.update

import java.io.ByteArrayOutputStream
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit.SECONDS
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppUpdateRepositoryTest {
    @get:Rule val temp = TemporaryFolder()

    private val update = AvailableUpdate(
        GitHubRelease(tagName = "v1"),
        GitHubReleaseAsset("app.apk", "https://release.invalid/app.apk"),
    )

    // Only the transport to MockWebServer uses cleartext. Keep the original HTTPS
    // request on the response unless OkHttp actually followed a redirect.
    private fun downloader(server: MockWebServer, call: CompletableDeferred<Call>? = null): ReleaseApkDownloader {
        val localUrl = server.url("/app.apk")
        val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).addInterceptor { chain ->
            call?.complete(chain.call())
            val request = chain.request()
            val response = chain.proceed(request.newBuilder().url(localUrl).build())
            if (response.priorResponse == null) response.newBuilder().request(request).build() else response
        }.build()
        return ReleaseApkDownloader(client)
    }

    @Test
    fun cancelClosesStalledBodyAndRemovesPartial() = runBlocking {
        MockWebServer().use { server ->
            // The server leaves the connection open without sending the final byte.
            server.enqueue(MockResponse().setBody("a").setHeader("Content-Length", 2))
            val call = CompletableDeferred<Call>()
            val downloading = CompletableDeferred<Unit>()
            val downloader = downloader(server, call)
            val pending = async(Dispatchers.IO) {
                downloader.download(temp.root, update) { downloading.complete(Unit) }
            }
            try {
                withTimeout(5_000) { downloading.await() }
                pending.cancel()
                assertEquals("APK read still blocked", true, withTimeoutOrNull(1_500) { pending.join(); true })
                assertTrue(call.await().isCanceled())
                assertTrue(temp.root.listFiles()!!.isEmpty())
            } finally {
                if (call.isCompleted) call.await().cancel()
                pending.cancelAndJoin()
            }
        }
    }

    @Test
    fun cancelledWriterCannotDeleteOrCorruptSameTagRetry() = runBlocking {
        MockWebServer().use { server ->
            val expected = apk("retry")
            server.enqueue(MockResponse().setBody(Buffer().write(apk("old".repeat(100)))))
            server.enqueue(MockResponse().setBody(Buffer().write(expected)))
            val downloader = downloader(server)
            val firstWriting = CompletableDeferred<Unit>()
            val retryWriting = CompletableDeferred<Unit>()
            val releaseFirst = CountDownLatch(1)
            val releaseRetry = CountDownLatch(1)
            val first = async(Dispatchers.IO) {
                downloader.download(temp.root, update) {
                    firstWriting.complete(Unit)
                    check(releaseFirst.await(10, SECONDS))
                }
            }
            try {
                withTimeout(5_000) { firstWriting.await() }
                first.cancel()
                val retry = async(Dispatchers.IO) {
                    downloader.download(temp.root, update) {
                        retryWriting.complete(Unit)
                        check(releaseRetry.await(10, SECONDS))
                    }
                }
                try {
                    withTimeout(5_000) { retryWriting.await() }
                    // Finish the cancelled writer's cleanup while the retry has its file open.
                    releaseFirst.countDown()
                    withTimeout(5_000) { first.join() }
                    releaseRetry.countDown()
                    val target = withTimeout(5_000) { retry.await() }.getOrThrow()
                    assertArrayEquals(expected, target.readBytes())
                    assertEquals(listOf(target), temp.root.listFiles()!!.toList())
                } finally {
                    releaseRetry.countDown()
                    retry.cancelAndJoin()
                }
            } finally {
                releaseFirst.countDown()
                first.cancelAndJoin()
            }
        }
    }

    @Test
    fun invalidRetryPreservesDownloadedApkAndValidRetryReplacesIt() = runBlocking {
        MockWebServer().use { server ->
            val initial = apk("first")
            val replacement = apk("replacement")
            server.enqueue(MockResponse().setBody(Buffer().write(initial)))
            server.enqueue(MockResponse().setBody("invalid APK"))
            server.enqueue(MockResponse().setBody(Buffer().write(replacement)))
            val downloader = downloader(server)
            val target = downloader.download(temp.root, update).getOrThrow()
            assertTrue(downloader.download(temp.root, update).isFailure)
            assertArrayEquals(initial, target.readBytes())
            assertEquals(target, downloader.download(temp.root, update).getOrThrow())
            assertArrayEquals(replacement, target.readBytes())
            assertEquals(listOf(target), temp.root.listFiles()!!.toList())
        }
    }

    private fun apk(content: String): ByteArray = ByteArrayOutputStream().apply {
        ZipOutputStream(this).use { zip ->
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write(content.toByteArray())
        }
    }.toByteArray()
}
