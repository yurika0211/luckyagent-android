package com.luckyagent.android.ui

import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.*
import org.junit.Test

class FileSendPresentationTest {
    private val base = "https://agent.example"
    private val id = "0123456789abcdef"
    private val params = buildJsonObject { put("deliverable_id", id) }
    private val file = ChatMedia(MediaAttachment(fileUrl = base + "/api/v1/artifacts?path=workspace%2Fdeliverables%2F" + id + ".pdf"))
    private val other = ChatMedia(MediaAttachment(fileId = "other"))
    private val row = ChatBubble("answer", "assistant", "", attachments = listOf(file, other, file),
        openUi = OpenUiDelta("file-send-" + id, "complete", listOf(
            OpenUiNode("file-send-card", "WebWidget", props = buildJsonObject {
                put("initial_state", params)
                put("html", "<p>fixture</p>")
            }),
        )),
    )

    @Test fun onlyMatchingMediaIsReplaced() {
        assertEquals(listOf(other), row.fileSendPresentation(base, true).attachments)
        assertEquals(row.copy(openUi = null), row.fileSendPresentation(base, false))
        assertNull(row.fileSendPresentation("https://other.example", true).openUi)
        assertNull(row.copy(interrupted = true).fileSendPresentation(base, true).openUi)
        assertNull(row.copy(attachments = listOf(other)).boundDeliveryId(base))
    }

    @Test fun processFoldDoesNotRepeatAnAlreadyPresentedFile() {
        val presented = setOf(checkNotNull(file.presentedFileKey(base)))
        val tool = row.copy(role = "tool", toolName = "file_send", toolOutput = "{}", openUi = null)
        assertEquals(listOf(other), tool.withoutPresentedFiles(base, presented).attachments)
        assertNull(tool.withoutPresentedFiles(base, presented).toolOutput)
        assertSame(tool, tool.withoutPresentedFiles(base, emptySet()))
        val failed = tool.copy(toolSuccess = false)
        assertSame(failed, failed.withoutPresentedFiles(base, presented))
    }

    @Test fun rejectsOtherTargetsAndOperations() {
        assertTrue(row.permitsDeliveryCall(base, "downloadDeliverable", params))
        assertTrue(row.permitsDeliveryCall(base, "createDeliverableLink", params))
        assertFalse(row.permitsDeliveryCall(base, "terminalInput", params))
        assertFalse(row.permitsDeliveryCall(base, "downloadDeliverable", buildJsonObject {
            put("deliverable_id", id)
            put("file_url", "/other")
        }))
    }
}
