package com.luckyagent.android.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.luckyagent.android.data.api.ApprovalOption
import com.luckyagent.android.data.api.PendingApproval
import com.luckyagent.android.data.api.inputPrompt
import com.luckyagent.android.data.api.isSecureCredentialForm
import com.luckyagent.android.data.api.needsTextInput
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.util.UUID

internal fun ApprovalOption.approvalDeclines(): Boolean {
    val option = kind.orEmpty().lowercase()
    return listOf("reject", "deny", "cancel").any(option::contains)
}

internal fun ApprovalOption.approvalRequiresInput(): Boolean =
    kind.equals("submit", ignoreCase = true) || id.equals("submit", ignoreCase = true)

internal class FlutterApprovals(
    approvals: List<PendingApproval>,
    previous: FlutterApprovals? = null,
) {
    private val priorTokens: Map<PendingApproval, String> =
        previous?.entries.orEmpty().entries.associate { (token, request) -> request to token }
    private val entries: Map<String, PendingApproval> = approvals.groupBy { it.id }.values.mapNotNull { sameId ->
        sameId.singleOrNull()?.takeIf { it.id.isNotBlank() }
    }.associateBy { priorTokens[it] ?: UUID.randomUUID().toString() }

    val rows: List<Map<String, Any>> = entries.map { (token, approval) ->
        val secure = approval.isSecureCredentialForm()
        val input = approval.needsTextInput()
        mapOf<String, Any>(
            "token" to token,
            "title" to when {
                secure -> "填写凭据"
                input -> "需要补充信息"
                else -> "需要审批"
            },
            "summary" to when {
                secure -> "请在 Android 安全窗口填写凭据"
                input -> approval.inputPrompt().take(1500)
                else -> (approval.summary ?: approval.reason ?: "外部工具请求权限").take(1500)
            },
            "session" to approval.sessionId.orEmpty().take(120),
            "secure" to secure,
            "input" to (input && !secure),
            "details" to (!secure && (approval.params != null || !approval.reason.isNullOrBlank())),
            "options" to if (secure) emptyList<Map<String, Any>>() else approval.options.groupBy { it.id }.values
                .mapNotNull { it.singleOrNull()?.takeIf { option -> option.id.isNotBlank() } }
                .map { option ->
                    mapOf<String, Any>(
                        "id" to option.id,
                        "label" to option.label.take(120),
                        "declines" to option.approvalDeclines(),
                        "requiresInput" to (input && option.approvalRequiresInput()),
                    )
                },
        )
    }

    fun tokenFor(sessionId: String): String? =
        entries.entries.firstOrNull { it.value.sessionId == sessionId }?.key

    fun current(token: String, approvals: List<PendingApproval>): PendingApproval? {
        val rendered = entries[token] ?: return null
        return approvals.singleOrNull { it.id == rendered.id }?.takeIf { it == rendered }
    }

    fun decision(token: String, payload: String, approvals: List<PendingApproval>): ApprovalDecision? {
        val approval = current(token, approvals) ?: return null
        if (approval.isSecureCredentialForm() || payload.length > 64_000) return null
        val wire = runCatching { Json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return null
        val id = (wire["option"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val input = (wire["input"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        val option = approval.options.singleOrNull { it.id == id && id.isNotBlank() } ?: return null
        val text = if (!approval.needsTextInput() || option.approvalDeclines()) "" else input
        if (approval.needsTextInput() && option.approvalRequiresInput() && text.isBlank()) return null
        return ApprovalDecision(approval, option.id, text)
    }
}

internal data class ApprovalDecision(val approval: PendingApproval, val option: String, val input: String)

internal class FlutterApprovalActions(
    val rows: List<Map<String, Any>>,
    val sessionToken: String?,
    val dialogVisible: Boolean,
    val handle: (String, String) -> Unit,
)

private class ApprovalPresentation {
    var previous: FlutterApprovals? = null
}

@Composable
internal fun rememberFlutterApprovalActions(
    state: AppUiState,
    vm: AppViewModel,
    trial: ChatTrial,
): FlutterApprovalActions {
    val presentation = remember { ApprovalPresentation() }
    val bridge = remember(state.pendingApprovals) {
        FlutterApprovals(state.pendingApprovals, presentation.previous).also { presentation.previous = it }
    }
    var dialogToken by remember { mutableStateOf<String?>(null) }

    fun active() = trial.enabled && vm.chatCurrent(state)
    dialogToken?.let { token ->
        val approval = bridge.current(token, state.pendingApprovals)
        if (approval != null) {
            FlutterApprovalDialog(
                approval,
                onDecision = { target, option, input ->
                    if (active() && bridge.current(token, vm.ui.value.pendingApprovals) == target) {
                        vm.resolveApproval(target, option, input)
                    }
                    dialogToken = null
                },
                onDismiss = { dialogToken = null },
            )
        }
    }
    return FlutterApprovalActions(
        bridge.rows, bridge.tokenFor(state.settings.sessionId.ifBlank { "android-main" }),
        dialogToken?.let { bridge.current(it, state.pendingApprovals) } != null,
    ) action@{ name, value ->
        if (!active()) return@action
        val approvals = vm.ui.value.pendingApprovals
        when (name.substringBefore(':')) {
            "approval" -> bridge.decision(name.substringAfter(':'), value, approvals)?.let {
                vm.resolveApproval(it.approval, it.option, it.input)
            }
            "approvalDetails", "approvalSecure" -> bridge.current(value, approvals)?.let {
                if (it.isSecureCredentialForm() == (name == "approvalSecure")) dialogToken = value
            }
            "approvalRetry" -> vm.refreshApprovals()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FlutterApprovalDialog(
    approval: PendingApproval,
    onDecision: (PendingApproval, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    val secure = approval.isSecureCredentialForm()
    var input by remember(approval) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(if (secure) "填写凭据" else "审批详情") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!secure) {
                    approval.reason?.let { Text(it) }
                    approval.params?.let { Text(it.toString()) }
                } else {
                    Text(approval.inputPrompt())
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        label = { Text("凭据") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((id, options) in approval.options.groupBy { it.id }) {
                            val option = options.singleOrNull()?.takeIf { id.isNotBlank() } ?: continue
                            TextButton(
                                onClick = { onDecision(approval, id, if (option.approvalDeclines()) "" else input) },
                                enabled = !option.approvalRequiresInput() || input.isNotBlank(),
                            ) { Text(option.label) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}
