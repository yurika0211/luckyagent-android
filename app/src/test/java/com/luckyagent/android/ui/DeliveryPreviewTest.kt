package com.luckyagent.android.ui

import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class DeliveryPreviewTest {
    private val id = "0123456789abcdef"
    private val path = "/api/v1/artifacts?path=workspace%2Fdeliverables%2F" + id
    private fun row(url: String, mime: String = "video/mp4", kind: String = "video") =
        ChatBubble("answer", "assistant", "", attachments = listOf(ChatMedia(MediaAttachment(
            fileUrl = url, fileId = id, mimeType = mime, fileSize = 8L,
        ))), openUi = OpenUiDelta("file-send-" + id, "complete", listOf(
            OpenUiNode("file-send-card", "WebWidget", props = buildJsonObject {
                put("html", "<p>fixture</p>")
                put("initial_state", buildJsonObject {
                    put("deliverable_id", id)
                    put("mime_type", mime)
                    put("file_size", 8)
                    put("preview_kind", kind)
                })
            }),
        )))

    @Test fun requiresScopedMedia() {
        val base = "https://agent.example"
        assertNotNull(DeliveryPreview.bind(row(path + ".png", "image/png", "image"), base))
        assertNotNull(DeliveryPreview.bind(row(path + ".wav", "audio/wav", "audio"), base))
        assertNull(DeliveryPreview.bind(row(path + ".wav", "audio/wav", "video"), base))
        assertNull(DeliveryPreview.bind(row(path + ".svg", "image/svg+xml", "image"), base))
        for (url in listOf("file:///a.mp4", "content://local/a.mp4", "https://other.example" + path + ".mp4",
                path + ".m3u8", path + ".mp4%2F..%2Fa.mp4", path + "1.mp4")) {
            assertNull(url, DeliveryPreview.bind(row(url), base))
        }
    }

    @Test fun rangeDoesNotFollowRedirectsOrAcceptWrongContent() {
        MockWebServer().use { server ->
            val base = server.url("/").toString()
            val preview = requireNotNull(DeliveryPreview.bind(row(path + ".mp4"), base))
            val auth = mapOf("Authorization" to "Bearer fixture", "Cookie" to "ignore")
            server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 4-7/8")
                .setHeader("Content-Type", "video/mp4").setBody("test"))
            preview.checked(preview.request(auth, 4).execute(), 4).use { assertEquals("test", it.body!!.string()) }
            val req = server.takeRequest()
            assertEquals("bytes=4-", req.getHeader("Range"))
            assertEquals("Bearer fixture", req.getHeader("Authorization"))
            assertNull(req.getHeader("Cookie"))
            for (bad in listOf(MockResponse().setResponseCode(302).setHeader("Location", server.url("/redirect")),
                MockResponse().setResponseCode(403), MockResponse().setBody("12345678").setHeader("Content-Type","text/html"),
                MockResponse().setResponseCode(206).setHeader("Content-Range","bytes 1-8/9")
                    .setBody("12345678").setHeader("Content-Type","video/mp4"))) {
                server.enqueue(bad)
                try { preview.checked(preview.request(auth, 0).execute(), 0).close(); fail() } catch (_: IOException) {}
            }
            assertEquals(5, server.requestCount)
            val call = preview.request(auth, 0)
            call.cancel()
            try { call.execute().close(); fail() } catch (_: IOException) {}
        }
    }
}