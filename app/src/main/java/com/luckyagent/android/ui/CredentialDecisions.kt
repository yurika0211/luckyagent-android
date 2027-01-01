package com.luckyagent.android.ui

import com.luckyagent.android.data.api.ApprovalOption

// Only the server's scoped action enables remembered decisions. A credential
// form uses its separate secure submit / cancel path.
internal fun approvalDecisions(action: String?): List<ApprovalOption> =
    if (action == "credential_action") {
        listOf(
            ApprovalOption(id = "allow", label = "只允许本次", kind = "allow_once"),
            ApprovalOption(id = "allow_session", label = "允许当前会话", kind = "allow_session"),
            ApprovalOption(id = "allow_always", label = "始终允许此类操作", kind = "allow_always"),
            ApprovalOption(id = "deny", label = "拒绝", kind = "deny"),
        )
    } else {
        listOf(
            ApprovalOption(id = "allow", label = "允许", kind = "allow_once"),
            ApprovalOption(id = "deny", label = "拒绝", kind = "deny"),
        )
    }
