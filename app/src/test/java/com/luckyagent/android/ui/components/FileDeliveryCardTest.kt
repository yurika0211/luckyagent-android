package com.luckyagent.android.ui.components

import com.luckyagent.android.data.api.DeliverableLinkResponse
import com.luckyagent.android.data.api.DeliverableLinkSummary
import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.ui.ChatMedia
import com.luckyagent.android.ui.util.chatMediaFromAttachmentJson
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
                fileId = "summary.pdf",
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
                fileId = "metrics.csv",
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
                fileId = "dashboard.html",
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
        assertEquals(listOf("summary.pdf"), bundleDeliverableTargets(listOf(doc1), apiBase))

        // Image + 1 doc -> still only 1 non-image deliverable target
        assertEquals(listOf("summary.pdf"), bundleDeliverableTargets(listOf(doc1, imageFile), apiBase))

        // Local undownloadable file + 1 valid doc -> still 1 target
        assertEquals(listOf("summary.pdf"), bundleDeliverableTargets(listOf(doc1, localOnly), apiBase))

        // Duplicate identical deliverable -> deduplicated to 1 target
        assertEquals(listOf("summary.pdf"), bundleDeliverableTargets(listOf(doc1, doc1), apiBase))

        // 2+ downloadable non-image deliverables -> enables bundle ZIP
        assertEquals(
            listOf("summary.pdf", "metrics.csv", "dashboard.html"),
            bundleDeliverableTargets(listOf(doc1, doc2, htmlFile, imageFile), apiBase),
        )
    }

    @Test
    fun liveAndLegacyFileSendUseUniqueStorageNamesEvenWithDuplicateDisplayNames() {
        val base = "https://computer.test:8443"
        val files = chatMediaFromAttachmentJson(
            """{"attachments":[
                {"file_name":"报告.pdf","file_id":"a1.pdf","file_path":"C:\\home\\workspace\\deliverables\\a1.pdf",
                 "file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2Fa1.pdf"},
                {"file_name":"报告.pdf","file_path":"/home/user/.luckyagent/workspace/deliverables/b2.pdf",
                 "file_url":"https://computer.test:8443/api/v1/artifacts?path=workspace%2Fdeliverables%2Fb2.pdf"},
                {"file_name":"报告.pdf","file_path":"~/.luckyagent/workspace/deliverables/c3.pdf"},
                {"file_name":"报告.pdf","file_id":"a1","file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2Fa1.pdf"}
            ]}""",
        )
        assertEquals(listOf("a1.pdf", "b2.pdf", "c3.pdf", "a1.pdf"), files.map { deliverableIdentifier(it, base) })
        assertEquals(listOf("a1.pdf", "b2.pdf", "c3.pdf"), bundleDeliverableTargets(files, base))
    }

    @Test
    fun onlyMatchingDeliverablesFromTheConnectedComputerCanBeSharedOrBundled() {
        val base = "https://computer.test"
        val route = "/api/v1/artifacts?path="
        val path = "workspace/deliverables/a.pdf"
        val file = MediaAttachment(type = "document", fileName = "报告.pdf", fileId = "a.pdf", fileUrl = route + path)
        val invalid = listOf(
            file.copy(fileUrl = "https://other.test$route$path"),
            file.copy(fileUrl = "http://computer.test$route$path"),
            file.copy(fileUrl = "https://computer.test:9090$route$path"),
            file.copy(fileUrl = "//other.test$route$path"),
            file.copy(fileUrl = "/other?path=$path"),
            file.copy(fileUrl = route + "uploads/a.pdf"),
            file.copy(fileUrl = route + "workspace/a.pdf", fileId = null),
            file.copy(fileUrl = route + "workspace/deliverables/readme/a.pdf"),
            file.copy(fileUrl = route + "workspace/deliverables/%252fsecret"),
            file.copy(fileUrl = route + "workspace/deliverables/.index.json", fileId = null),
            file.copy(fileUrl = route + "workspace/deliverables/..", fileId = null),
            file.copy(fileUrl = route + path + "&path=uploads/a.pdf"),
            file.copy(fileId = "../a.pdf"),
            file.copy(fileId = "other.pdf"),
            file.copy(filePath = "workspace/deliverables/b.pdf"),
            file.copy(fileUrl = null, filePath = "/tmp/workspace/deliverables/a.pdf"),
            file.copy(fileUrl = null, filePath = "https://other.test/.luckyagent/workspace/deliverables/a.pdf"),
            file.copy(fileUrl = null, filePath = "../.luckyagent/workspace/deliverables/a.pdf"),
            file.copy(fileUrl = null, fileId = null),
        ).map { ChatMedia(it) } + ChatMedia(file, localUri = "content://local/a.pdf")
        invalid.forEach { assertNull(it.toString(), deliverableIdentifier(it, base)) }
        assertEquals(emptyList<String>(), bundleDeliverableTargets(invalid, base))
    }

    @Test
    fun twoLinksRemainIndependentlyRevocableAfterReopeningWithoutStoringSecrets() {
        val base = "https://computer.test"
        val stored = "a1.pdf"
        val expires = "2099-01-01T11:22:33.123456789Z"
        val history = mutableListOf<DeliverableLinkSummary>()
        val first = DeliverableShares(stored, base)
        repeat(2) { i ->
            first.create(900) { target, ttl, done ->
                assertEquals(stored, target)
                assertEquals(900L, ttl)
                history += DeliverableLinkSummary(id = "dl_$i", deliverable = stored, expiresAt = expires)
                done(Result.success(DeliverableLinkResponse(
                    id = "dl_$i", token = "secret$i", url = "/api/v1/deliverables/links/secret$i", expiresAt = expires,
                )))
            }
        }
        assertEquals(listOf("dl_1", "dl_0"), first.links.map { it.id })
        first.load { it(Result.success(history)) }
        assertEquals(listOf("secret1", "secret0"), first.links.map { it.token })
        val original = history.first()
        history += original.copy(id = "revoked", revoked = true)
        history += original.copy(id = "expired", expiresAt = "2000-01-01T00:00:00Z")
        history += original.copy(id = "other", deliverable = "b2.pdf")
        val reopened = DeliverableShares(stored, base)
        reopened.load { it(Result.success(history)) }
        assertEquals(listOf("dl_1", "dl_0"), reopened.links.map { it.id })
        assertTrue(reopened.links.all { it.url.isEmpty() && it.token.isEmpty() })
        val revoked = mutableListOf<String>()
        val revoke: RevokeShareLink = { id, done ->
            revoked += id
            done(Result.success(Unit))
        }
        reopened.revoke("dl_0", revoke)
        assertEquals(listOf("dl_1"), reopened.links.map { it.id })
        reopened.revoke("dl_1", revoke)
        assertTrue(reopened.links.isEmpty())
        assertEquals(listOf("dl_0", "dl_1"), revoked)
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
