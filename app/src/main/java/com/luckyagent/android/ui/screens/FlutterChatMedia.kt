package com.luckyagent.android.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.PendingMedia
import com.luckyagent.android.ui.components.MarkdownText
import com.luckyagent.android.ui.components.OpenUiTree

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
    val context = LocalContext.current
    val height = (LocalConfiguration.current.screenHeightDp * .75f).dp
    val imageHeaders = state.flutterMediaHeaders()
    val imageBase = state.settings.apiBase
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("消息预览", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                Column(
                    Modifier.heightIn(max = height).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (bubble.content.isNotBlank()) {
                        MarkdownText(
                            bubble.content,
                            imageHeaders = imageHeaders,
                            imageBaseUrl = imageBase,
                            streaming = bubble.streaming,
                        )
                    }
                    bubble.openUi?.let { tree ->
                        OpenUiTree(
                            tree = tree,
                            interactive = !bubble.streaming && tree.state != "streaming",
                            selectedWidgetId = state.openUiSelection[tree.treeId],
                            imageHeaders = imageHeaders,
                            imageBaseUrl = imageBase,
                            chartServerError = state.openUiChartError,
                            onNotice = vm::showSnackbar,
                            onAction = { widgetId, label ->
                                if (vm.chatCurrent(state)) vm.sendOpenUiAction(tree.treeId, widgetId, label)
                            },
                            onChartApply = { widgetId, values, chart ->
                                vm.chatCurrent(state) && vm.sendOpenUiChartApply(
                                    tree.treeId, widgetId, values, chart?.copy(treeId = tree.treeId, widgetId = widgetId),
                                )
                            },
                        )
                    }
                    bubble.attachments.forEach { media ->
                        ChatMediaPreview(
                            media = media,
                            imageHeaders = imageHeaders,
                            imageBaseUrl = imageBase,
                            download = vm.downloadUiFor(media),
                            onDownload = { if (vm.chatCurrent(state)) vm.downloadAttachment(context, it) },
                            onCancelDownload = { if (vm.chatCurrent(state)) vm.cancelAttachmentDownload(it) },
                            onOpenFile = { if (vm.chatCurrent(state)) openSavedFile(context, vm, it) },
                        )
                    }
                }
            }
        }
    }
}

internal fun AppUiState.flutterMediaHeaders(): Map<String, String> = settings.run {
    when {
        apiKey.isBlank() -> emptyMap()
        useBearer -> mapOf("Authorization" to "Bearer $apiKey")
        else -> mapOf("X-API-Key" to apiKey)
    }
}
