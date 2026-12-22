package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.ApprovalOption
import com.luckyagent.android.data.api.PendingApproval
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlutterApprovalsTest {
    private val inputApproval = PendingApproval(
        provider = "runtime",
        id = "req",
        method = "input",
        sessionId = "session-a",
        options = listOf(
            ApprovalOption("submit", "提交", "submit"),
            ApprovalOption("cancel", "取消", "cancel"),
        ),
    )

    @Test fun resolvesOnlyAnUnchangedUniqueRequestAndOfferedOption() {
        val bridge = FlutterApprovals(listOf(inputApproval))
        val token = bridge.rows.single()["token"] as String
        val payload = """{"option":"submit","input":"回答"}"""
        assertEquals("回答", bridge.decision(token, payload, listOf(inputApproval))?.input)
        assertNull(bridge.decision(token, payload, listOf(inputApproval.copy(sessionId = "session-b"))))
        assertNull(bridge.decision(token, payload, listOf(inputApproval, inputApproval)))
        assertNull(bridge.decision("other", payload, listOf(inputApproval)))
        assertNull(bridge.decision(token, """{"option":"allow","input":"回答"}""", listOf(inputApproval)))
        assertNull(bridge.decision(token, """{"option":"submit","input":" "}""", listOf(inputApproval)))
        assertEquals("", bridge.decision(token, """{"option":"cancel","input":"不可发送"}""", listOf(inputApproval))?.input)
    }

    @Test fun credentialRequestHidesPromptAndCannotSubmitThroughFlutter() {
        val credential = inputApproval.copy(
            method = "credential",
            reason = "sensitive prompt",
            params = buildJsonObject { put("prompt", JsonPrimitive("sensitive params")) },
        )
        val bridge = FlutterApprovals(listOf(credential))
        val row = bridge.rows.single()
        assertTrue(row["secure"] == true)
        assertTrue((row["options"] as List<*>).isEmpty())
        assertFalse(row.toString().contains("sensitive"))
        assertNull(bridge.decision(row["token"] as String, """{"option":"submit","input":"secret"}""", listOf(credential)))
    }

    @Test fun unrelatedApprovalDoesNotInvalidateAnOpenForm() {
        val first = FlutterApprovals(listOf(inputApproval))
        val token = first.rows.single()["token"] as String
        val next = FlutterApprovals(listOf(inputApproval.copy(id = "other"), inputApproval), first)
        assertEquals(inputApproval, next.current(token, listOf(inputApproval)))
        val afterRemoval = FlutterApprovals(emptyList(), next)
        val afterReplay = FlutterApprovals(listOf(inputApproval), afterRemoval)
        assertNull(afterReplay.current(token, listOf(inputApproval)))
    }
}
