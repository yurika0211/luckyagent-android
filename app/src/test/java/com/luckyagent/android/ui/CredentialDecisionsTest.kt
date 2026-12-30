package com.luckyagent.android.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class CredentialDecisionsTest {
    @Test fun rememberedDecisionsRequireScopedAction() {
        assertEquals(listOf("allow", "allow_session", "allow_always", "deny"),
            approvalDecisions("credential_action").map { it.id })
        for (action in listOf(null, "approval", "unknown")) {
            assertEquals(listOf("allow", "deny"), approvalDecisions(action).map { it.id })
        }
    }
}
