package com.luckyagent.android.ui.components

import com.luckyagent.android.data.api.DeliverableLinkResponse
import com.luckyagent.android.data.api.DeliverableLinkSummary
import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.ui.ChatMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FileDeliveryCardTest {

    @Test
    fun formatDeliveryFileSizeAndMimeBadgeHandleEdgeCases() {
        assertEquals("", formatDeliveryFileSize(null))
        assertEquals("", formatDeliveryFileSize(0L))
        assertEquals("", formatDeliveryFileSize(-5L))
        assertEquals("512 B", formatDeliveryFileSize(512L))
        assertEquals("1.5 KB", formatDeliveryFileSize(1536L))
        assertEquals("2.0 MB", formatDeliveryFileSize(2L * 1024L * 1024L))

        assertEquals("PDF", formatMimeBadge("report.pdf", "application/pdf"))
        assertEquals("CSV", formatMimeBadge("../data/metrics.csv", "text/csv"))
        assertEquals("JSON", formatMimeBadge("output", "application/json"))
        assertEquals("HTML", formatMimeBadge("preview.html", "text/html; charset=utf-8"))
    }

    @Test
    fun bundleDeliverableTargetsGatesOnTwoOrMoreDownloadableNonImageFiles() {
        val apiBase = "http://127.0.0.1:9090"
        val doc1 = ChatMedia(
            descriptor = MediaAttachment(
                type = "document",
                fileId = "deliv-1",
                fileName = "summary.pdf",
                filePath = "~/.luckyagent/workspace/deliverables/summary.pdf",
                fileUrl = "/api/v1/artifacts?path=workspace%2Fdeliverables%2Fsummary.pdf",
                mimeType = "application/pdf",
                fileSize = 2048L,
            ),
        )
        val doc2 = ChatMedia(
            descriptor = MediaAttachment(
                type = "document",
                fileId = "deliv-2",
                fileName = "metrics.csv",
                filePath = "~/.luckyagent/workspace/deliverables/metrics.csv",
                fileUrl = "/api/v1/artifacts?path=workspace%2Fdeliverables%2Fmetrics.csv",
                mimeType = "text/csv",
                fileSize = 1024L,
            ),
        )
        val htmlFile = ChatMedia(
            descriptor = MediaAttachment(
                type = "document",
                fileId = "deliv-html",
                fileName = "dashboard.html",
                fileUrl = "/api/v1/artifacts?path=workspace%2Fdeliverables%2Fdashboard.html",
                mimeType = "text/html",
            ),
        )
        val imageFile = ChatMedia(
            descriptor = MediaAttachment(
                type = "image",
                fileId = "img-1",
                fileName = "chart.png",
                fileUrl = "/api/v1/artifacts?path=workspace%2Fchart.png",
                mimeType = "image/png",
            ),
        )
        val localOnly = ChatMedia(
            descriptor = MediaAttachment(
                type = "document",
                fileId = "local-only",
                fileName = "notes.txt",
                filePath = "/etc/passwd",
                fileUrl = null,
            ),
        )

        // Single file -> less than 2 targets, bundle bar must remain hidden
        assertEquals(listOf("deliv-1"), bundleDeliverableTargets(listOf(doc1), apiBase))

        // Image + 1 doc -> still only 1 non-image deliverable target
        assertEquals(listOf("deliv-1"), bundleDeliverableTargets(listOf(doc1, imageFile), apiBase))

        // Local undownloadable file + 1 valid doc -> still 1 target
        assertEquals(listOf("deliv-1"), bundleDeliverableTargets(listOf(doc1, localOnly), apiBase))

        // Duplicate identical deliverable -> deduplicated to 1 target
        assertEquals(listOf("deliv-1"), bundleDeliverableTargets(listOf(doc1, doc1), apiBase))

        // 2+ downloadable non-image deliverables -> enables bundle ZIP
        assertEquals(
            listOf("deliv-1", "deliv-2", "deliv-html"),
            bundleDeliverableTargets(listOf(doc1, doc2, htmlFile, imageFile), apiBase),
        )
    }

    @Test
    fun resolveDeliverableShareLinkNormalizesAndRejectsUnsafeSchemes() {
        val apiBase = "https://host.example.com:8443"

        val nested = DeliverableLinkResponse(
            link = DeliverableLinkSummary(
                token = "tok-abc",
                url = "/api/v1/deliverables/s/tok-abc",
                expiresAt = "2026-12-26T10:00:00Z",
            ),
        )
        val resolvedNested = resolveDeliverableShareLink(nested, apiBase)
        assertNotNull(resolvedNested)
        assertEquals("tok-abc", resolvedNested?.token)
        assertEquals("https://host.example.com:8443/api/v1/deliverables/s/tok-abc", resolvedNested?.url)
        assertEquals("2026-12-26T10:00:00Z", resolvedNested?.expiresAt)

        val topLevel = DeliverableLinkResponse(
            token = "tok-top",
            url = "https://cdn.example.com/share/tok-top",
            expiresAt = "2026-12-26T12:00:00Z",
        )
        val resolvedTop = resolveDeliverableShareLink(topLevel, apiBase)
        assertNotNull(resolvedTop)
        assertEquals("https://cdn.example.com/share/tok-top", resolvedTop?.url)

        val xssLink = DeliverableLinkResponse(token = "bad", url = "javascript:alert(1)")
        assertNull(resolveDeliverableShareLink(xssLink, apiBase))

        val credsLink = DeliverableLinkResponse(token = "bad2", url = "https://user:pass@evil.example.com/x")
        assertNull(resolveDeliverableShareLink(credsLink, apiBase))

        val protoRelativeLink = DeliverableLinkResponse(token = "bad3", url = "//evil.example.com/phish")
        assertNull(resolveDeliverableShareLink(protoRelativeLink, apiBase))

        val backslashProtoRelativeLink = DeliverableLinkResponse(token = "bad4", url = """/\evil.example.com/phish""")
        assertNull(resolveDeliverableShareLink(backslashProtoRelativeLink, apiBase))
    }

    @Test
    fun shouldHideRawFileSendToolOutputOnlyWhenSuccessfulFileSendHasJsonAndAttachments() {
        val attachment = ChatMedia(
            descriptor = MediaAttachment(
                type = "document",
                fileName = "report.pdf",
                fileUrl = "/api/v1/artifacts?path=workspace%2Freport.pdf",
            ),
        )
        assertTrue(
            shouldHideRawFileSendToolOutput(
                toolName = "file_send",
                toolSuccess = true,
                toolOutput = """{"file_name":"report.pdf","file_url":"/api/v1/artifacts?path=workspace%2Freport.pdf"}""",
                attachments = listOf(attachment),
            ),
        )
        assertFalse(
            shouldHideRawFileSendToolOutput(
                toolName = "file_send",
                toolSuccess = false,
                toolOutput = """{"error":"file not found"}""",
                attachments = listOf(attachment),
            ),
        )
        assertFalse(
            shouldHideRawFileSendToolOutput(
                toolName = "file_send",
                toolSuccess = true,
                toolOutput = "已发送文件，注意查收",
                attachments = listOf(attachment),
            ),
        )
        assertFalse(
            shouldHideRawFileSendToolOutput(
                toolName = "bash",
                toolSuccess = true,
                toolOutput = """{"ok":true}""",
                attachments = listOf(attachment),
            ),
        )
    }
}
