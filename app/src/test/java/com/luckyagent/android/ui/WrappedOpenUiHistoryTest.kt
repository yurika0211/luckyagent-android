package com.luckyagent.android.ui

import com.luckyagent.android.data.api.HistoryToolCall
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.data.cache.LatestMerge
import com.luckyagent.android.data.cache.MessagePage
import com.luckyagent.android.data.cache.prependOlderPage
import com.luckyagent.android.data.openui.htmlSource
import com.luckyagent.android.data.openui.openUiTreeFromToolArguments
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WrappedOpenUiHistoryTest {
    private val tree = """{"tree":{"tree_id":"chart","state":"complete","nodes":[{"id":"w","type":"WebWidget","props":{"html":"<div>synthetic</div>"}}]}}"""
    private val wrapped = """{"id":"tool:present_ui","arguments":$tree}"""
    private val user = ProviderMessage(role = "user", content = "demo")
    private val call = ProviderMessage(
        role = "assistant",
        toolCalls = listOf(HistoryToolCall("c", "capability_execute", wrapped)),
        runId = "r",
    )
    private val ok = ProviderMessage(
        role = "tool", name = "capability_execute", toolCallId = "c", runId = "r",
        status = "ok", content = "OpenUI tree chart accepted",
    )
    private val answer = ProviderMessage(role = "assistant", runId = "r", content = "done")

    @Test
    fun acceptedWrappedWidgetSurvivesHistorySerializationWithoutToolTrace() {
        val wire = Json.encodeToString(listOf(user, call, ok, answer))
        val restored = projectHistoryBubbles(Json.decodeFromString<List<ProviderMessage>>(wire))
        assertEquals("chart", restored.last().openUi?.treeId)
        assertEquals("<div>synthetic</div>", restored.last().openUi?.nodes?.single()?.htmlSource())
        assertEquals(listOf("user", "assistant"), restored.map { it.role })
    }

    @Test
    fun onlyAnAcceptedReceiptForThisRunAndTreeCanRestoreAWidget() {
        val rejected = listOf(
            ok.copy(status = "error"), ok.copy(status = "tool_schema_queued"), ok.copy(status = "pending"),
            ok.copy(status = null), ok.copy(name = "present_ui"), ok.copy(toolCallId = "different"),
            ok.copy(runId = "other"), ok.copy(content = "OpenUI tree another accepted"),
            ok.copy(content = "No catalog nodes remained. Answer in Markdown."),
            ok.copy(content = """{"code":"tool_schema_queued","executed":false}"""),
        )
        for (receipt in rejected) {
            val rows = projectHistoryBubbles(listOf(user, call, receipt, answer))
            assertNull(rows.last().openUi)
        }
        assertNull(projectHistoryBubbles(listOf(call, answer)).last().openUi)
        assertNull(projectHistoryBubbles(listOf(call, ok, answer.copy(runId = "later"))).last().openUi)
        assertNull(projectHistoryBubbles(listOf(call, user, ok, answer)).last().openUi)
        assertNull(projectHistoryBubbles(listOf(call, ok, user, answer)).last().openUi)
        assertNull(projectHistoryBubbles(listOf(call, ok, answer, answer)).last().openUi)
        assertEquals("chart", projectHistoryBubbles(listOf(call.copy(runId = null), ok, answer)).last().openUi?.treeId)
    }

    @Test
    fun nativeHistoryAlsoRequiresExecutionAndAcceptsLegacyReceipts() {
        val direct = call.copy(toolCalls = listOf(HistoryToolCall("c", "present_ui", tree)))
        val receipt = ok.copy(name = "present_ui")
        assertNull(projectHistoryBubbles(listOf(direct, answer)).last().openUi)
        assertNull(projectHistoryBubbles(listOf(direct, receipt.copy(status = "error"), answer)).last().openUi)
        assertEquals("chart", projectHistoryBubbles(listOf(direct, receipt.copy(status = null), answer)).single().openUi?.treeId)
    }

    @Test
    fun invalidNestedShapeAndLookalikesDoNotPromoteOrSwallowOtherTools() {
        fun withArgs(value: String) = call.copy(toolCalls = listOf(call.toolCalls.single().copy(arguments = value)))
        for (args in listOf(
            """{"id":"tool:present_ui","arguments":"not an object"}""",
            """{"id":"tool:present_ui","arguments":{"tree":{"tree_id":"chart","state":"complete","nodes":{}}}}""",
            wrapped.replace("complete", "streaming"), wrapped.dropLast(1),
        )) {
            assertNull(projectHistoryBubbles(listOf(withArgs(args), ok, answer)).last().openUi)
        }
        for (name in listOf("tool:present_ui_extra", "plugin:present_ui", "present_ui", "tool:PRESENT_UI")) {
            val other = withArgs(wrapped.replace("tool:present_ui", name))
            val rows = projectHistoryBubbles(listOf(other, ok, answer))
            assertEquals(listOf("tool", "assistant"), rows.map { it.role })
            assertEquals("capability_execute", rows.first().toolName)
            assertNull(rows.last().openUi)
        }
    }

    @Test
    fun repeatedIdsCannotTurnARejectedAttemptIntoASuccess() {
        val failed = ok.copy(status = "error")
        assertNull(projectHistoryBubbles(listOf(call, failed, ok, answer)).last().openUi)
        assertNull(projectHistoryBubbles(listOf(call, ok, failed, answer)).last().openUi)
        assertNull(projectHistoryBubbles(listOf(call, call, ok, answer)).last().openUi)
        assertEquals("chart", projectHistoryBubbles(listOf(call, ok, ok, answer)).single().openUi?.treeId)
        val next = listOf(user, call, failed, answer, user, call, ok, answer)
        assertEquals(listOf(null, "chart"), projectHistoryBubbles(next).filter { it.role == "assistant" }.map { it.openUi?.treeId })
    }

    @Test
    fun loadingOlderPageRejoinsSplitCallAndResultWithoutDuplicatingTheLiveAnswer() {
        val latest = MessagePage(listOf(ok, answer), 2, 4, false)
        assertNull(projectHistoryBubbles(latest.messages, latest.startIndex).last().openUi)
        val merged = (prependOlderPage(latest, listOf(user.copy(clientMessageId = "req"), call), 4, false)
            as LatestMerge.Appended).page
        val stored = projectHistoryBubbles(merged.messages, merged.startIndex)
        val live = listOf(ChatBubble("req", "user", "demo", outboundId = "req"),
            ChatBubble("live", "assistant", "done", openUi = openUiTreeFromToolArguments(tree)))
        val recent = CompletedReply("s", "req", "live", 0).missingRows("s", live, stored)
        assertTrue(recent.isEmpty())
        assertEquals(3, stored.last().serverOrdinal)
        assertEquals(live.last().openUi, (stored + recent).mapNotNull { it.openUi }.single())
    }

    @Test
    fun distantResultsAreJoinedInOneProjectionPass() {
        val rows = buildList {
            add(user)
            add(call)
            repeat(5_000) { add(ProviderMessage(role = "tool", name = "other", toolCallId = "step$it")) }
            add(ok)
            add(answer.copy(content = ""))
        }
        var visits = 0
        val bubbles = projectHistoryBubbles(rows) { message, index -> visits++; message.toHistoryBubbles(index) }
        assertEquals(rows.size, visits)
        assertEquals("chart", bubbles.last().openUi?.treeId)
    }
}
