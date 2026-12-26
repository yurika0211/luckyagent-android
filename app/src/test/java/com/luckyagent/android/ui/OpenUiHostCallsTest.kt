package com.luckyagent.android.ui

import com.luckyagent.android.data.api.ApprovalOption
import com.luckyagent.android.data.api.PendingApproval
import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiHostRpcDispatcherTest.RecordingHostBackend
import com.luckyagent.android.data.openui.OpenUiNode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenUiHostCallsTest {
    private val host = OpenUiHostCalls()
    private val backend = RecordingHostBackend()
    private val widget = OpenUiNode("widget", "WebWidget", "mutate")
    private fun card(node: OpenUiNode) =
        ChatBubble("bubble", "assistant", "", openUi = OpenUiDelta("tree", "waiting_input", listOf(node)))
    private val bubble = card(widget)
    private val origin = AppUiState(socketState = SocketState.Connected, bubbles = listOf(bubble))
    private var current: AppUiState? = origin
    private var confirmations = 0

    private suspend fun submit(
        node: OpenUiNode = widget,
        op: String = "createDeliverableLink",
        params: String = """{"deliverable_id":"d1"}""",
        approve: suspend (String, String) -> Boolean = { _, _ -> true },
    ): Result<String> {
        val call = OpenUiHostCall(node, op, params, { title, details ->
            confirmations++
            approve(title, details)
        }) {}
        return host.execute(current ?: origin, card(node), call, { current }, { backend })
    }

    @Test
    fun writesFailBeforePromptForStaleOrInactiveCards() = runBlocking {
        for (node in listOf(
            widget.copy(policy = "readonly"),
            widget.copy(props = buildJsonObject { put("allow_actions", false) }),
        )) {
            current = origin.copy(bubbles = listOf(card(node)))
            assertTrue(submit(node).isFailure)
        }
        for (invalid in listOf(
            origin.copy(bubbles = listOf(bubble.copy(streaming = true))),
            origin.copy(bubbles = listOf(bubble, ChatBubble("new", "user", "next"))),
            origin.copy(bubbles = listOf(card(widget.copy(id = "new")))),
            origin.copy(openUiInFlightTreeIds = setOf("tree")),
            origin.copy(socketState = AppUiState().socketState),
            null,
        )) {
            current = invalid
            assertTrue(submit().isFailure)
        }
        assertEquals(0, confirmations)
        assertTrue(backend.calls.isEmpty())
    }

    @Test
    fun rechecksAfterConsentAndRejectsDuplicatesAcrossRemounts() = runBlocking {
        assertTrue(submit { _, _ -> false }.isFailure)
        assertTrue(submit { _, _ -> current = null; true }.isFailure)
        current = origin
        val consent = CompletableDeferred<Boolean>()
        val pending = async(start = CoroutineStart.UNDISPATCHED) { submit { _, _ -> consent.await() } }
        assertFalse(pending.isCompleted)
        assertTrue(submit().isFailure)
        assertTrue(backend.calls.isEmpty())
        consent.complete(true)
        assertTrue(pending.await().isSuccess)
        assertEquals(1, backend.calls.size)
        assertEquals(3, confirmations)
    }

    @Test
    fun approvalRequiresLiveQueueEntryMatchingProviderSessionAndDecision() = runBlocking {
        val request = PendingApproval(
            "runtime", "a", summary = "Run task", options = listOf(ApprovalOption("yes", "Allow")),
        )
        val params = """{"approval_id":"a","decision":"yes"}"""
        for (queue in listOf(
            emptyList(), listOf(request.copy(provider = "other")), listOf(request.copy(sessionId = "other")),
            listOf(request.copy(options = emptyList())), listOf(request, request),
        )) {
            current = origin.copy(pendingApprovals = queue)
            assertTrue(submit(op = "resolveApproval", params = params).isFailure)
        }
        assertEquals(0, confirmations)
        assertTrue(backend.calls.isEmpty())
        current = origin.copy(pendingApprovals = listOf(request))
        assertTrue(submit(op = "resolveApproval", params = params) { _, details ->
            details.contains("Run task") && details.contains("Allow")
        }.isSuccess)
        assertEquals(1, backend.calls.size)
    }
}
