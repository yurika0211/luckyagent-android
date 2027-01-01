package com.luckyagent.android.ui

import com.luckyagent.android.data.api.PendingApproval
import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.data.api.isSecureCredentialForm
import com.luckyagent.android.data.api.needsTextInput
import com.luckyagent.android.data.openui.OpenUiHostBackend
import com.luckyagent.android.data.openui.OpenUiHostRpcDispatcher
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.data.openui.canSendSandboxAction
import com.luckyagent.android.data.openui.isHtmlSandbox
import com.luckyagent.android.ui.screens.isHistoricalBubbleTurn
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class OpenUiHostCall(
    val node: OpenUiNode,
    val operation: String,
    val paramsJson: String,
    val confirm: suspend (String, String) -> Boolean,
    val reply: (Result<String>) -> Unit,
)

internal fun AppUiState.validCard(bubble: ChatBubble, node: OpenUiNode, write: Boolean): Boolean {
    val tree = bubble.openUi ?: return false
    if (tree.treeId.isBlank() || node.id.isBlank() || !node.isHtmlSandbox()) return false
    val live = bubbles.singleOrNull { it.id == bubble.id } ?: return false
    if (live.streaming || live.openUi != tree || tree.state.equals("streaming", ignoreCase = true)) return false
    if (tree.nodes.singleOrNull { it.id == node.id } != node) return false
    if (live.isFileSendWidget() && live.attachments != bubble.attachments) return false
    if (!write) return true
    return node.canSendSandboxAction() && tree.treeId !in openUiInFlightTreeIds &&
        (socketState == SocketState.Connected || socketState == SocketState.Running) &&
        !isHistoricalBubbleTurn(bubbles, bubble.id)
}

internal fun AppUiState.openUiApproval(choice: OpenUiHostRpcDispatcher.ApprovalChoice): PendingApproval? {
    val approval = pendingApprovals.singleOrNull { it.id == choice.id } ?: return null
    if (approval.provider != choice.provider || choice.input.isNotEmpty() ||
        approval.needsTextInput() || approval.isSecureCredentialForm()
    ) return null
    if (!approval.sessionId.isNullOrBlank() && approval.sessionId != settings.sessionId.ifBlank { "android-main" }) return null
    return approval.takeIf { it.options.count { option -> option.id == choice.decision && option.id.isNotBlank() } == 1 }
}

// The text is chosen by the native client. A widget supplies data, never the title or approval options.
private fun writeTitle(op: String) = when (op) {
    "switchModel" -> "切换模型"
    "setModelEffort" -> "修改推理强度"
    "patchRuntimeConfig" -> "修改电脑配置"
    "setPluginEnabled" -> "修改插件状态"
    "setSkillEnabled" -> "修改技能状态"
    "startGateway" -> "启动渠道"
    "stopGateway" -> "停止渠道"
    "resolveApproval" -> "提交审批决定"
    "compactSession" -> "压缩会话"
    "downloadDeliverable" -> "下载文件"
    "createDeliverableLink" -> "创建文件分享链接"
    "revokeDeliverableLink" -> "撤销文件分享链接"
    "downloadDeliverableBundle" -> "打包下载文件"
    "terminalInput" -> "向电脑终端发送输入"
    "terminalKill" -> "终止电脑上的任务"
    "lockWorkspacePath" -> "锁定工作区路径"
    "unlockWorkspacePath" -> "解除工作区路径锁定"
    "installToolDownload" -> "安装电脑工具"
    "deleteToolDownload" -> "删除电脑工具"
    else -> error("不支持的操作")
}

private fun AppUiState.writeDetails(op: String, params: JsonObject): String {
    if (op == "resolveApproval") {
        val choice = OpenUiHostRpcDispatcher.approvalChoice(params)
        val approval = openUiApproval(choice) ?: error("请在聊天页查看当前待审批项")
        val option = approval.options.single { it.id == choice.decision }
        return listOfNotNull(
            approval.summary ?: approval.reason ?: approval.method,
            approval.params?.toString(),
            "审批项 " + approval.id,
            "决定 " + option.label + " (" + option.id + ")",
        ).joinToString("\n")
    }
    return JsonObject(params.mapValues { (key, value) ->
        if (key == "token") JsonPrimitive("已隐藏") else value
    }).toString()
}

/** Both WebView entry points use the same main-thread guard, including across remounts. */
internal class OpenUiHostCalls {
    private val pendingWrites = mutableSetOf<Pair<Long, String>>()
    private val uncertainWrites = mutableSetOf<Triple<Long, String, String>>()

    suspend fun execute(
        origin: AppUiState,
        bubble: ChatBubble,
        call: OpenUiHostCall,
        current: () -> AppUiState?,
        backend: () -> OpenUiHostBackend,
    ): Result<String> {
        val op = call.operation.trim()
        val write = OpenUiHostRpcDispatcher.isMutationOperation(op)
        val treeId = bubble.openUi?.treeId.orEmpty()
        val key = origin.taskConnection to treeId
        fun valid() = current()?.validCard(bubble, call.node, write) == true
        if (!valid()) return Result.failure(IllegalStateException("当前卡片不可操作"))
        val operationKey = Triple(origin.taskConnection, treeId, op)
        if (operationKey in uncertainWrites) {
            return Result.failure(IllegalStateException("上次操作结果未知，请在电脑上核实，勿重复提交"))
        }
        if (write && !pendingWrites.add(key)) return Result.failure(IllegalStateException("已有操作正在处理"))
        return try {
            if (treeId.startsWith("terminal-monitor-")) {
                val params = OpenUiHostRpcDispatcher.parseParamsObject(call.paramsJson).getOrThrow()
                val id = treeId.removePrefix("terminal-monitor-")
                val allowed = when (op) {
                    "terminal.tasks.output" -> setOf("task_id", "offset", "limit")
                    "terminalKill" -> setOf("task_id")
                    else -> emptySet()
                }
                if (bubble.id != treeId || params["task_id"] != JsonPrimitive(id) ||
                    !allowed.containsAll(params.keys)
                ) error("终端任务与卡片不匹配")
            }
            if (write || bubble.isFileSendWidget()) {
                val params = OpenUiHostRpcDispatcher.parseParamsObject(call.paramsJson).getOrThrow()
                if (bubble.isFileSendWidget() && !bubble.permitsDeliveryCall(origin.settings.apiBase, op, params)) {
                    error("文件与交付记录不匹配")
                }
                val details = origin.writeDetails(op, params)
                if (!call.confirm(writeTitle(op), details)) error("操作已取消")
                if (!valid()) error("卡片已失效")
            }
            val result = OpenUiHostRpcDispatcher.dispatch(op, call.paramsJson, isInteractive = write, backend = backend())
            if (write && result.exceptionOrNull() is java.io.IOException) {
                // Link creation has a persistent server-side idempotency key. Other writes
                // cannot safely be replayed from this card after an ambiguous transport error.
                if (op != "createDeliverableLink") uncertainWrites.add(operationKey)
                error("操作结果未知，请先在电脑上核实")
            }
            if (current()?.validCard(bubble, call.node, write = false) != true) error("连接、会话或卡片已切换")
            result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            if (write) pendingWrites.remove(key)
        }
    }
}
