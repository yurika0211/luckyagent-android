package com.luckyagent.android.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.luckyagent.android.data.api.DeliverableLinkResponse
import com.luckyagent.android.ui.AttachmentDownloadPhase
import com.luckyagent.android.ui.AttachmentDownloadUi
import com.luckyagent.android.ui.ChatMedia
import com.luckyagent.android.ui.screens.attachmentKind
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.util.FileBubbleAction
import com.luckyagent.android.ui.util.canDownloadAttachment
import com.luckyagent.android.ui.util.fileBubbleAction
import com.luckyagent.android.ui.util.fileBubbleSubtitle
import com.luckyagent.android.ui.util.fileTypeLabel
import com.luckyagent.android.ui.util.formatTransferSize
import com.luckyagent.android.ui.util.lockDownloadTotal
import com.luckyagent.android.ui.util.middleEllipsisFileName
import com.luckyagent.android.ui.util.sanitizeFileName
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal data class ResolvedDeliverableShareLink(
    val token: String,
    val url: String,
    val expiresAt: String?,
)

internal fun formatDeliveryFileSize(bytes: Long?): String =
    bytes?.takeIf { it > 0L }?.let(::formatTransferSize).orEmpty()

internal fun formatMimeBadge(fileName: String, mimeType: String?): String =
    fileTypeLabel(sanitizeFileName(fileName), mimeType)

internal fun deliverableIdentifier(media: ChatMedia): String? =
    listOf(
        media.descriptor.fileId,
        media.descriptor.filePath,
        media.descriptor.fileUrl,
        media.descriptor.fileName,
    ).firstNotNullOfOrNull { it?.trim()?.takeIf(String::isNotEmpty) }

internal fun bundleDeliverableTargets(
    attachments: List<ChatMedia>,
    apiBase: String,
): List<String> = attachments
    .asSequence()
    .filter { media ->
        attachmentKind(media.descriptor) != "image" &&
            canDownloadAttachment(media.descriptor.fileUrl, media.descriptor.filePath, apiBase)
    }
    .mapNotNull(::deliverableIdentifier)
    .distinct()
    .toList()

internal fun shouldHideRawFileSendToolOutput(
    toolName: String?,
    toolSuccess: Boolean?,
    toolOutput: String?,
    attachments: List<ChatMedia>,
): Boolean {
    if (!toolName.equals("file_send", ignoreCase = true)) return false
    if (toolSuccess == false || attachments.isEmpty()) return false
    val trimmed = toolOutput?.trim().orEmpty()
    if (trimmed.isEmpty()) return true
    return trimmed.startsWith("{") && trimmed.endsWith("}")
}

internal fun resolveDeliverableShareLink(
    response: DeliverableLinkResponse,
    apiBase: String,
): ResolvedDeliverableShareLink? {
    val token = response.link?.token?.trim()?.takeIf { it.isNotEmpty() }
        ?: response.token.trim()
    val rawUrl = response.link?.url?.trim()?.takeIf { it.isNotEmpty() }
        ?: response.url.trim()
    val expiresAt = response.link?.expiresAt?.trim()?.takeIf { it.isNotEmpty() }
        ?: response.expiresAt?.trim()?.takeIf { it.isNotEmpty() }
    if (rawUrl.isEmpty()) return null
    val resolvedUrl = resolveShareUrlAgainstBase(rawUrl, apiBase) ?: return null
    return ResolvedDeliverableShareLink(token = token, url = resolvedUrl, expiresAt = expiresAt)
}

private fun resolveShareUrlAgainstBase(rawUrl: String, apiBase: String): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("//")) return null
    val candidate = if (trimmed.startsWith("/")) {
        if (trimmed.length > 1 && (trimmed[1] == '/' || trimmed[1] == '\\')) return null
        val base = apiBase.trim().trimEnd('/')
        if (base.isEmpty()) return null
        "$base$trimmed"
    } else {
        trimmed
    }
    val parsed = candidate.toHttpUrlOrNull() ?: return null
    if (parsed.scheme != "http" && parsed.scheme != "https") return null
    if (parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) return null
    return parsed.toString()
}

private data class ShareTtlOption(val label: String, val seconds: Long)

private val shareTtlOptions = listOf(
    ShareTtlOption("15 分钟", 900L),
    ShareTtlOption("1 小时", 3600L),
    ShareTtlOption("24 小时", 86400L),
)

/**
 * Editorial Clover paper/ink card for delivered files, preserving [FileBubbleButton]
 * download states while adding MIME pill, tabular file size, preview trigger,
 * and expiring share-link create/copy/revoke controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FileDeliveryCard(
    media: ChatMedia,
    imageBaseUrl: String,
    onDownload: (ChatMedia) -> Unit,
    onCancel: (ChatMedia) -> Unit,
    onOpen: (ChatMedia) -> Unit,
    download: AttachmentDownloadUi? = null,
    onPreview: (() -> Unit)? = null,
    onCreateShareLink: ((deliverable: String, ttlSeconds: Long?, onResult: (Result<DeliverableLinkResponse>) -> Unit) -> Unit)? = null,
    onRevokeShareLink: ((token: String, onResult: (Result<Unit>) -> Unit) -> Unit)? = null,
    onCopiedNotice: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = CloverTheme.colors
    val context = LocalContext.current
    val descriptor = media.descriptor
    val safeName = sanitizeFileName(descriptor.fileName)
    val shownName = middleEllipsisFileName(safeName, 36)
    val mimeBadge = formatMimeBadge(safeName, descriptor.mimeType)
    val sizeLabel = formatDeliveryFileSize(descriptor.fileSize)
    val action = fileBubbleAction(download)
    val deliverableId = remember(media) { deliverableIdentifier(media) }
    val downloadable = canDownloadAttachment(descriptor.fileUrl, descriptor.filePath, imageBaseUrl)
    val openReady = action == FileBubbleAction.Open
    var lockedTotal by remember(descriptor.fileUrl, descriptor.filePath, safeName) { mutableStateOf<Long?>(null) }
    val reportedTotal = download?.bytesTotal
    if (reportedTotal != null && reportedTotal > 0L && lockedTotal == null) {
        lockedTotal = lockDownloadTotal(lockedTotal, reportedTotal)
    }
    val statusLine = fileBubbleSubtitle(descriptor.fileSize, descriptor.mimeType, safeName, download, lockedTotal)
    val fraction = download?.percent?.let { it / 100f }

    var shareExpanded by remember(deliverableId, imageBaseUrl) { mutableStateOf(false) }
    var selectedTtlSeconds by remember(deliverableId, imageBaseUrl) { mutableLongStateOf(3600L) }
    var creatingLink by remember(deliverableId, imageBaseUrl) { mutableStateOf(false) }
    var revokingLink by remember(deliverableId, imageBaseUrl) { mutableStateOf(false) }
    var activeLink by remember(deliverableId, imageBaseUrl) { mutableStateOf<ResolvedDeliverableShareLink?>(null) }
    var shareError by remember(deliverableId, imageBaseUrl) { mutableStateOf<String?>(null) }

    val cardShape = RoundedCornerShape(CloverRadii.Nested)
    Surface(
        modifier = modifier.widthIn(max = 360.dp).fillMaxWidth(),
        shape = cardShape,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = openReady) { onOpen(media) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FileBubbleButton(
                    action = action,
                    progress = if (action == FileBubbleAction.Cancel) fraction else null,
                    enabled = downloadable || openReady,
                    onClick = {
                        when (action) {
                            FileBubbleAction.Download, FileBubbleAction.Retry -> onDownload(media)
                            FileBubbleAction.Cancel -> onCancel(media)
                            FileBubbleAction.Open -> onOpen(media)
                        }
                    },
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = shownName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.text,
                        maxLines = 2,
                        overflow = TextOverflow.Clip,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(CloverRadii.Chip),
                            color = colors.surfaceAlt,
                            border = BorderStroke(1.dp, colors.border),
                        ) {
                            Text(
                                text = mimeBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                            )
                        }
                        if (sizeLabel.isNotEmpty() && download?.phase != AttachmentDownloadPhase.Running) {
                            Text(
                                text = sizeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = colors.textTertiary,
                                maxLines = 1,
                            )
                        }
                    }
                    if (download != null && download.phase != AttachmentDownloadPhase.Idle) {
                        Text(
                            text = statusLine,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            color = if (action == FileBubbleAction.Retry) colors.danger else colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    } else if (!descriptor.mimeType.isNullOrBlank()) {
                        Text(
                            text = descriptor.mimeType,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (download?.phase == AttachmentDownloadPhase.Running) {
                if (fraction == null) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(CloverRadii.Pill)),
                        color = colors.accent,
                        trackColor = colors.border,
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(CloverRadii.Pill)),
                        color = colors.accent,
                        trackColor = colors.border,
                    )
                }
            }

            val canShare = onCreateShareLink != null && deliverableId != null && downloadable
            if (onPreview != null || canShare || openReady) {
                HorizontalDivider(thickness = 1.dp, color = colors.border)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (onPreview != null) {
                        TextButton(
                            onClick = onPreview,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Visibility,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("预览", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                    } else if (openReady) {
                        TextButton(
                            onClick = { onOpen(media) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Outlined.InsertDriveFile,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("打开", style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }
                    }
                    if (canShare) {
                        TextButton(
                            onClick = { shareExpanded = !shareExpanded },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Link,
                                contentDescription = null,
                                tint = colors.textSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (shareExpanded) "收起分享" else "分享链接",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.textSecondary,
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = shareExpanded && onCreateShareLink != null && deliverableId != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(CloverRadii.Chip))
                        .background(colors.surfaceAlt)
                        .border(1.dp, colors.border, RoundedCornerShape(CloverRadii.Chip))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "创建临时分享链接",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.text,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        shareTtlOptions.forEach { option ->
                            val selected = selectedTtlSeconds == option.seconds
                            Surface(
                                onClick = { selectedTtlSeconds = option.seconds },
                                shape = RoundedCornerShape(CloverRadii.Pill),
                                color = if (selected) colors.accentSoft else colors.surface,
                                border = BorderStroke(1.dp, if (selected) colors.accent else colors.border),
                            ) {
                                Text(
                                    text = option.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = if (selected) colors.accent else colors.textSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val target = deliverableId ?: return@OutlinedButton
                                val creator = onCreateShareLink ?: return@OutlinedButton
                                creatingLink = true
                                shareError = null
                                creator(target, selectedTtlSeconds) { result ->
                                    creatingLink = false
                                    result.onSuccess { response ->
                                        val resolved = resolveDeliverableShareLink(response, imageBaseUrl)
                                        if (resolved == null) {
                                            shareError = "返回的分享链接无效"
                                        } else {
                                            activeLink = resolved
                                            shareError = null
                                        }
                                    }.onFailure { err ->
                                        shareError = err.message ?: "生成链接失败"
                                    }
                                }
                            },
                            enabled = !creatingLink && !revokingLink,
                            border = BorderStroke(1.dp, colors.borderStrong),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            if (creatingLink) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 1.5.dp,
                                    color = colors.accent,
                                )
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                if (activeLink == null) "生成链接" else "重新生成",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.text,
                            )
                        }
                    }
                    shareError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.danger,
                        )
                    }
                    activeLink?.let { link ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(CloverRadii.Chip))
                                .background(colors.surface)
                                .border(1.dp, colors.border, RoundedCornerShape(CloverRadii.Chip))
                                .padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = link.url,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.text,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            link.expiresAt?.let { exp ->
                                Text(
                                    text = "过期时间：$exp",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = colors.textTertiary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TextButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("luckyagent-share-link", link.url))
                                        onCopiedNotice()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.ContentCopy,
                                        contentDescription = null,
                                        tint = colors.accent,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("复制链接", style = MaterialTheme.typography.labelSmall, color = colors.accent)
                                }
                                if (onRevokeShareLink != null && link.token.isNotBlank()) {
                                    TextButton(
                                        onClick = {
                                            revokingLink = true
                                            shareError = null
                                            onRevokeShareLink(link.token) { result ->
                                                revokingLink = false
                                                result.onSuccess {
                                                    activeLink = null
                                                }.onFailure { err ->
                                                    shareError = err.message ?: "撤销链接失败"
                                                }
                                            }
                                        },
                                        enabled = !revokingLink,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Icon(
                                            Icons.Outlined.LinkOff,
                                            contentDescription = null,
                                            tint = colors.danger,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            if (revokingLink) "撤销中" else "撤销",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.danger,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FileDeliveryBundleBar(
    fileCount: Int,
    onBundleZip: (onDone: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    bundleKey: String = fileCount.toString(),
) {
    val colors = CloverTheme.colors
    var bundling by remember(bundleKey) { mutableStateOf(false) }
    Surface(
        modifier = modifier.widthIn(max = 360.dp).fillMaxWidth(),
        shape = RoundedCornerShape(CloverRadii.Nested),
        color = colors.surfaceAlt,
        border = BorderStroke(1.dp, colors.border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !bundling) {
                    bundling = true
                    onBundleZip { bundling = false }
                }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Outlined.FolderZip,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "打包下载全部文件",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.text,
                )
                Text(
                    text = "$fileCount 个文件 · ZIP 压缩包",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = colors.textTertiary,
                )
            }
            if (bundling) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.accent,
                )
            } else {
                Text(
                    text = "打包 ZIP",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = colors.accent,
                )
            }
        }
    }
}

@Composable
internal fun FileBubbleButton(
    action: FileBubbleAction,
    progress: Float?,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = CloverTheme.colors
    val label = when (action) {
        FileBubbleAction.Download -> "下载"
        FileBubbleAction.Cancel -> "取消下载"
        FileBubbleAction.Open -> "打开文件"
        FileBubbleAction.Retry -> "重试下载"
    }
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(colors.surfaceAlt)
            .border(1.dp, colors.border, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (action == FileBubbleAction.Cancel) {
            Canvas(Modifier.size(28.dp)) {
                val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                drawArc(
                    color = colors.border,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = stroke,
                )
                val sweep = ((progress ?: 0f).coerceIn(0f, 1f)) * 360f
                if (sweep > 0f) {
                    drawArc(
                        color = colors.accent,
                        startAngle = -90f,
                        sweepAngle = sweep,
                        useCenter = false,
                        style = stroke,
                    )
                }
            }
            Icon(Icons.Outlined.Close, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp))
        } else {
            val icon = if (action == FileBubbleAction.Open) {
                Icons.AutoMirrored.Outlined.InsertDriveFile
            } else {
                Icons.Outlined.Download
            }
            Icon(icon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
        }
    }
}
