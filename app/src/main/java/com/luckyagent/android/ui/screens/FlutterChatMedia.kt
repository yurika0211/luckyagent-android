package com.luckyagent.android.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.PendingMedia
import com.luckyagent.android.ui.components.FileDeliveryBundleBar
import com.luckyagent.android.ui.components.MarkdownText
import com.luckyagent.android.ui.components.MarkdownImage
import com.luckyagent.android.ui.components.MdBlock
import com.luckyagent.android.ui.components.OpenUiTree
import com.luckyagent.android.ui.components.bundleDeliverableTargets
import kotlinx.coroutines.launch

internal data class FlutterChatRecording(val id: Int, val elapsedSeconds: Int, val paused: Boolean) {
    fun snapshot() = mapOf("id" to id.toString(), "elapsed" to elapsedSeconds, "paused" to paused)
}

internal fun PendingMedia.flutterSnapshot() = mapOf(
    "id" to id,
    "name" to fileName.take(200),
    "image" to mimeType.startsWith("image/"),
    "ready" to (descriptor != null),
    "error" to when (error) {
        null -> ""
        "文件不能超过 31 MB", "无法读取所选文件" -> error
        else -> "附件未上传，请重试"
    },
    "original" to sendOriginal,
)

internal fun List<PendingMedia>.flutterBatchId() = joinToString(",") { "${it.id}.${it.uploadGeneration}" }

internal fun AppUiState.acceptsFlutterSend(action: String): Boolean {
    val quote = pendingQuote?.messageId.orEmpty()
    if (pendingMedia.isEmpty()) return action == "send:$quote"
    return settings.connectionMode != "standalone" && pendingMedia.all { it.descriptor != null } &&
        action == "sendMedia:${pendingMedia.flutterBatchId()}:$quote"
}

@Composable
internal fun FlutterChatMediaViewer(
    state: AppUiState,
    vm: AppViewModel,
    kind: String,
    id: String,
    attachmentIndex: Int? = null,
    block: MdBlock? = null,
    nodeIndex: Int? = null,
    onDismiss: () -> Unit,
) {
    if (kind == "mediaPreview") {
        val media = state.pendingMedia.singleOrNull { it.id == id && it.mimeType.startsWith("image/") }
        if (media != null) {
            FullscreenImagePreview(
                model = Uri.parse(media.uri),
                name = media.fileName,
                onDismiss = onDismiss,
                onDownload = null,
            )
        }
        return
    }

    val bubble = state.bubbles.singleOrNull { it.id == id } ?: return
    val full = attachmentIndex == null && block == null && nodeIndex == null
    val context = LocalContext.current
    val height = (LocalConfiguration.current.screenHeightDp * .75f).dp
    val imageHeaders = state.flutterMediaHeaders()
    val imageBase = state.settings.apiBase
    val sessionId = state.settings.sessionId
    val wsConnected = state.socketState == SocketState.Connected || state.socketState == SocketState.Running
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Box(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            when {
                                attachmentIndex != null -> "附件预览"
                                nodeIndex != null -> "卡片预览"
                                else -> "内容预览"
                            },
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        TextButton(onClick = onDismiss) { Text("关闭") }
                    }
                    Column(
                        Modifier.heightIn(max = height).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (block is MdBlock.Image) {
                            MarkdownImage(block.source, block.alt, imageHeaders, imageBase)
                        } else if (block != null) {
                            MarkdownText(block.markdownSource(), imageHeaders = imageHeaders, imageBaseUrl = imageBase)
                        } else if (full && bubble.content.isNotBlank()) {
                            MarkdownText(
                                bubble.content,
                                imageHeaders = imageHeaders,
                                imageBaseUrl = imageBase,
                                streaming = bubble.streaming,
                            )
                        }
                        bubble.openUi?.let { original ->
                            val tree = when {
                                nodeIndex != null -> original.nodes.getOrNull(nodeIndex)?.let { original.copy(nodes = listOf(it)) }
                                full -> original
                                else -> null
                            } ?: return@let
                            val isHistoricalTurn = isHistoricalBubbleTurn(state.bubbles, bubble.id)
                            fun sameCard(): Boolean {
                                if (!vm.chatCurrent(state)) return false
                                val liveBubbles = vm.ui.value.bubbles
                                if (isHistoricalBubbleTurn(liveBubbles, id)) return false
                                val latestBubble = liveBubbles.singleOrNull { it.id == id } ?: return false
                                val currentTree = latestBubble.openUi ?: return false
                                if (latestBubble.streaming || currentTree.state.equals("streaming", ignoreCase = true)) return false
                                if (currentTree.treeId != original.treeId) return false
                                if (nodeIndex != null) {
                                    val expected = original.nodes.getOrNull(nodeIndex) ?: return false
                                    val currentNode = currentTree.nodes.getOrNull(nodeIndex) ?: return false
                                    if (currentNode.id != expected.id || currentNode.type != expected.type) return false
                                }
                                return true
                            }
                            OpenUiTree(
                                tree = tree,
                                interactive = !bubble.streaming && tree.state != "streaming",
                                selectedWidgetIds = state.openUiSelection,
                                imageHeaders = imageHeaders,
                                imageBaseUrl = imageBase,
                                chartServerError = state.openUiChartError,
                                chartServerErrors = state.openUiChartErrors,
                                onNotice = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } },
                                onNodeAction = { nodeId, widgetId, label ->
                                    if (sameCard()) {
                                        vm.sendOpenUiAction(tree.treeId, nodeId, widgetId, label)
                                    }
                                },
                                onChartApply = { widgetId, values, chart ->
                                    sameCard() && vm.sendOpenUiChartApply(
                                        tree.treeId, widgetId, values, chart?.copy(treeId = tree.treeId, widgetId = widgetId),
                                    )
                                },
                                active = true,
                                isHistoricalTurn = isHistoricalTurn,
                                inFlightAction = tree.treeId in state.openUiInFlightTreeIds,
                                wsConnected = wsConnected,
                                streaming = bubble.streaming,
                                readWidgetState = { widgetId -> vm.readOpenUiWidgetState(tree.treeId, widgetId, sessionId) },
                                writeWidgetState = { widgetId, stateJson -> vm.writeOpenUiWidgetState(tree.treeId, widgetId, stateJson, sessionId) },
                                onStructuredAction = { action ->
                                    sameCard() && vm.sendOpenUiStructuredAction(action.copy(treeId = tree.treeId))
                                },
                                onOpenUiInvoke = { op, paramsJson, callback ->
                                    val interactive = !bubble.streaming && tree.state != "streaming" && !isHistoricalTurn && vm.chatCurrent(state)
                                    vm.invokeOpenUiRpc(op, paramsJson, isInteractive = interactive, callback = callback)
                                },
                            )
                        }
                        val attachments = when {
                            attachmentIndex != null -> listOfNotNull(bubble.attachments.getOrNull(attachmentIndex))
                            full -> bubble.attachments
                            else -> emptyList()
                        }
                        attachments.forEach { media ->
                            ChatMediaPreview(
                                media = media,
                                imageHeaders = imageHeaders,
                                imageBaseUrl = imageBase,
                                download = vm.downloadUiFor(media),
                                onDownload = { if (vm.chatCurrent(state)) vm.downloadAttachment(context, it) },
                                onCancelDownload = { if (vm.chatCurrent(state)) vm.cancelAttachmentDownload(it) },
                                onOpenFile = { if (vm.chatCurrent(state)) openSavedFile(context, vm, it) },
                                onCreateShareLink = if (vm.chatCurrent(state)) vm::createDeliverableShareLink else null,
                                onRevokeShareLink = if (vm.chatCurrent(state)) vm::revokeDeliverableShareLink else null,
                                onCopiedNotice = vm::notifyCopied,
                            )
                        }
                        val bundleTargets = bundleDeliverableTargets(attachments, imageBase)
                        if (bundleTargets.size >= 2 && vm.chatCurrent(state)) {
                            FileDeliveryBundleBar(
                                fileCount = bundleTargets.size,
                                onBundleZip = { onDone -> vm.downloadDeliverablesZip(context, bundleTargets) { onDone() } },
                                bundleKey = bundleTargets.joinToString("\n"),
                            )
                        }
                    }
                }
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(8.dp),
                )
            }
        }
    }
}

private fun MdBlock.markdownSource(): String = when (this) {
    is MdBlock.Paragraph -> text
    is MdBlock.Heading -> "#".repeat(level.coerceIn(1, 6)) + " " + text
    is MdBlock.ListItem -> "$marker $text"
    is MdBlock.Code -> "```$lang\n$body\n```"
    is MdBlock.Html -> if (showPreview) "```html\n$source\n```" else source
    is MdBlock.Mermaid -> "```mermaid\n$source\n```"
    is MdBlock.Math -> if (display) "\$\$\n$latex\n\$\$" else "\$$latex\$"
    is MdBlock.Rule -> marker
    else -> ""
}

internal fun AppUiState.flutterMediaHeaders(): Map<String, String> = settings.run {
    when {
        apiKey.isBlank() -> emptyMap()
        useBearer -> mapOf("Authorization" to "Bearer $apiKey")
        else -> mapOf("X-API-Key" to apiKey)
    }
}
