package com.luckyagent.android.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.luckyagent.android.data.api.SocketState
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.data.openui.actionItems
import com.luckyagent.android.data.openui.actionsPreselectedId
import com.luckyagent.android.data.openui.actionsSingleUse
import com.luckyagent.android.data.openui.canSendAction
import com.luckyagent.android.data.openui.caption
import com.luckyagent.android.data.openui.heading
import com.luckyagent.android.data.openui.listItems
import com.luckyagent.android.data.openui.openUiActionsInteractive
import com.luckyagent.android.data.openui.openUiNodeKey
import com.luckyagent.android.data.openui.tableGrid
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.AttachmentDownloadPhase
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.ChatMedia
import com.luckyagent.android.ui.components.HtmlNode
import com.luckyagent.android.ui.components.MdBlock
import com.luckyagent.android.ui.components.bundleDeliverableTargets
import com.luckyagent.android.ui.components.deliverableIdentifier
import com.luckyagent.android.ui.components.formatDeliveryFileSize
import com.luckyagent.android.ui.components.formatMimeBadge
import com.luckyagent.android.ui.components.resolveHtmlUrl
import com.luckyagent.android.ui.components.richTextNodes
import com.luckyagent.android.ui.components.splitMarkdownBlocks
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal data class FlutterRichMessage(
    val snapshot: Map<String, Any>,
    val handle: (String, String) -> Unit,
)

private data class RichSelection(val serial: Int, val id: String)

/** Scoped to the connected chat session. Reopening a preview changes its ticket, not the download. */
internal class RichBundleDownloads {
    private val active = mutableStateMapOf<String, Unit>()

    fun snapshot(message: ChatBubble, apiBase: String): Map<String, Any> = mapOf(
        "bundleTargets" to bundleDeliverableTargets(message.attachments, apiBase),
        "bundleInFlight" to (message.id in active),
    )

    fun start(message: ChatBubble, apiBase: String, download: (List<String>, () -> Unit) -> Unit) {
        if (message.id in active) return
        val targets = bundleDeliverableTargets(message.attachments, apiBase)
        if (targets.size < 2) return
        active[message.id] = Unit
        download(targets) { active.remove(message.id) }
    }
}

private sealed interface RichPlatformView {
    data object Message : RichPlatformView
    data class Attachment(val index: Int, val media: ChatMedia) : RichPlatformView
    data class Block(val source: String, val block: MdBlock) : RichPlatformView
    data class Card(val treeId: String, val nodeId: String, val type: String) : RichPlatformView
}
private data class RichDocument(
    val source: String,
    val streaming: Boolean,
    val blocks: List<MdBlock>?,
    val inline: Map<Int, List<Map<String, Any>>> = emptyMap(),
    val links: List<String> = emptyList(),
    val needsFullReader: Boolean = false,
)
private class RichRenderSequence(var value: Int = 0)

private const val MaxBody = 96 * 1024
private const val MaxNodes = 24
private const val MaxOptions = 48
private const val MaxAttachments = 24
private const val MaxCardUnits = 48 * 1024
private val inlineSyntax = Regex("""[\[*_~<$\x60]|https?://""")

private fun projectRichDocument(source: String, streaming: Boolean, base: String): RichDocument {
    if (streaming) return RichDocument(source, true, listOf(MdBlock.Paragraph(source.take(MaxBody))))
    val blocks = richMarkdownBlocks(source) ?: return RichDocument(source, false, null)
    val targets = mutableListOf<String>()
    val inline = mutableMapOf<Int, List<Map<String, Any>>>()
    var fullReader = false
    blocks.forEachIndexed { index, block ->
        val text = when (block) {
            is MdBlock.Paragraph -> block.text
            is MdBlock.Heading -> block.text
            is MdBlock.ListItem -> block.text
            is MdBlock.Table -> {
                if (block.rows.size > 40 || block.rows.any { row ->
                        row.size > 12 || row.any { it.length > 320 || inlineSyntax.containsMatchIn(it) }
                    }
                ) fullReader = true
                return@forEachIndexed
            }
            else -> return@forEachIndexed
        }
        if (!inlineSyntax.containsMatchIn(text)) return@forEachIndexed
        val spans = mutableListOf<Map<String, Any>>()
        fun visit(node: HtmlNode, formats: Set<String> = emptySet(), link: Int? = null) {
            if (spans.size >= 400) {
                fullReader = true
                return
            }
            fun append(value: String, style: Set<String>, destination: Int?) {
                if (value.isEmpty()) return
                spans += buildMap {
                    put("text", value)
                    if (style.isNotEmpty()) put("style", style.toList())
                    if (destination != null) put("link", destination)
                }
            }
            when (node) {
                is HtmlNode.Text -> append(node.value, formats, link)
                is HtmlNode.Element -> {
                    if (node.tag == "img" || node.tag !in inlineTags ||
                        node.attributes.containsKey("data-lucky-math") || node.attributes.containsKey("style")
                    ) fullReader = true
                    if (node.tag == "img") {
                        append(node.attributes["alt"].orEmpty().ifBlank { "图片" }, formats, null)
                        return
                    }
                    if (node.tag == "br") {
                        append("\n", formats, null)
                        return
                    }
                    val url = node.href?.let { resolveHtmlUrl(it, base) }?.toHttpUrlOrNull()
                        ?.takeIf { it.username.isEmpty() && it.password.isEmpty() }
                    val nextLink = if (url != null && targets.size < 120) {
                        targets += url.toString()
                        targets.lastIndex
                    } else {
                        if (url != null) fullReader = true
                        link
                    }
                    val next = if (node.tag in formattedTags) formats + node.tag else formats
                    node.children.forEach { visit(it, next, nextLink) }
                    if (node.tag == "p") append("\n", formats, null)
                }
            }
        }
        richTextNodes(text).forEach { visit(it) }
        while (spans.lastOrNull()?.get("text") == "\n") spans.removeAt(spans.lastIndex)
        if (spans.isNotEmpty()) inline[index] = spans
    }
    return RichDocument(source, false, blocks, inline, targets, fullReader)
}

private val formattedTags = setOf("strong", "b", "em", "i", "u", "del", "s", "strike", "code", "mark", "small")
private val inlineTags = formattedTags + setOf("a", "p", "br", "span")

internal fun richMarkdownBlocks(source: String): List<MdBlock>? =
    source.takeIf { it.length <= MaxBody }?.let(::splitRichMarkdown)

private fun splitRichMarkdown(source: String): List<MdBlock>? =
    splitMarkdownBlocks(source).takeIf { it.size <= 180 }

internal fun richMarkdownDisplay(block: MdBlock): Map<String, Any>? = when (block) {
    is MdBlock.Heading -> mapOf("type" to "heading", "level" to block.level, "text" to block.text)
    is MdBlock.Paragraph -> mapOf("type" to "paragraph", "text" to block.text)
    is MdBlock.ListItem -> mapOf("type" to "listItem", "marker" to block.marker, "text" to block.text)
    is MdBlock.Code -> mapOf("type" to "code", "language" to block.lang, "text" to block.body)
    is MdBlock.Rule -> mapOf("type" to "rule")
    is MdBlock.Table -> mapOf(
        "type" to "table",
        "rows" to block.rows.take(40).map { row -> row.take(12).map { it.take(320) } },
        "align" to block.alignments.take(12).map { it.name },
    )
    is MdBlock.Image -> mapOf("type" to "platform", "label" to block.alt.ifBlank { "图片" })
    is MdBlock.Mermaid -> mapOf("type" to "platform", "label" to "流程图")
    is MdBlock.Math -> mapOf("type" to "platform", "label" to "公式", "text" to block.latex)
    is MdBlock.Html -> mapOf("type" to "platform", "label" to "网页或矢量图")
    MdBlock.IncompleteTable -> null
}

private fun OpenUiNode.property(name: String): String? = (props[name] as? JsonPrimitive)?.contentOrNull

internal data class RichChoice(val id: String, val label: String, val hint: String)

internal fun OpenUiNode.richChoices(): List<RichChoice> =
    actionItems(MaxOptions).map { RichChoice(it.id, it.label, it.hint) }

private fun ChatBubble.isOpenUiTurnBoundary(): Boolean =
    role.equals("user", ignoreCase = true) || openUi?.nodes?.isNotEmpty() == true

internal fun historicalOpenUiBubbleIds(bubbles: List<ChatBubble>): Set<String> {
    if (bubbles.isEmpty()) return emptySet()
    var seenLaterTurnBoundary = false
    val historical = HashSet<String>()
    for (i in bubbles.indices.reversed()) {
        val b = bubbles[i]
        if (seenLaterTurnBoundary && b.openUi?.nodes?.isNotEmpty() == true && b.id.isNotBlank()) {
            historical += b.id
        }
        if (b.isOpenUiTurnBoundary()) {
            seenLaterTurnBoundary = true
        }
    }
    return historical
}

internal fun isHistoricalBubbleTurn(bubbles: List<ChatBubble>, bubbleId: String): Boolean {
    val index = bubbles.indexOfFirst { it.id == bubbleId }
    if (index < 0) return false
    return bubbles.subList(index + 1, bubbles.size).any { it.isOpenUiTurnBoundary() }
}

internal fun OpenUiNode.richDisplay(
    index: Int,
    selected: String?,
    canAct: Boolean,
    treeState: String = "complete",
    isHistoricalTurn: Boolean = false,
    inFlight: Boolean = false,
): Map<String, Any> = buildMap {
    put("index", index)
    put("title", heading().orEmpty().take(250))
    put("caption", caption().orEmpty().take(500))
    when (type) {
        "Actions" -> {
            val choices = richChoices()
            val effectiveSelected = selected ?: actionsPreselectedId()
            val enabled = canAct &&
                canSendAction() &&
                openUiActionsInteractive(
                    treeState = treeState,
                    isHistoricalTurn = isHistoricalTurn,
                    selectedId = effectiveSelected,
                    singleUse = actionsSingleUse(),
                    inFlight = inFlight,
                )
            put("type", type)
            put("prompt", (property("prompt") ?: property("question")).orEmpty().take(500))
            put("choices", choices.map {
                mapOf(
                    "label" to it.label.take(250), "hint" to it.hint.take(500),
                    "selected" to (it.id == effectiveSelected),
                )
            })
            put("enabled", enabled)
            put("more", actionItems(MaxOptions + 1).size > MaxOptions)
        }
        "Table" -> {
            put("type", type)
            val (rows, remaining) = runCatching { tableGrid(40) }.getOrElse { emptyList<List<String>>() to 1 }
            val header = (props["columns"] as? JsonArray)?.isNotEmpty() == true
            put("rows", rows.map { row -> row.take(12).map { it.take(320) } })
            put("header", header)
            put("more", remaining > 0 || rows.any { row -> row.size > 12 || row.any { it.length > 320 } })
        }
        "List" -> {
            put("type", type)
            val (items, remaining) = runCatching { listItems(48) }.getOrElse { emptyList<String>() to 1 }
            put("items", items.map { it.take(500) })
            put("more", remaining > 0 || items.any { it.length > 500 })
        }
        "Markdown" -> {
            put("type", type)
            put("text", property("text").orEmpty().take(16 * 1024))
            put("more", !property("text").isNullOrBlank())
        }
        "Citation" -> {
            put("type", type)
            val source = property("source").orEmpty()
            put("label", (property("title") ?: property("label") ?: source).take(500))
            put("linked", source.toHttpUrlOrNull()?.let { it.username.isEmpty() && it.password.isEmpty() } == true)
        }
        else -> {
            put("type", "platform")
            put("label", when (type) {
                "Image" -> "查看图片"
                "Svg" -> "查看矢量图"
                "Chart" -> "查看或编辑图表"
                "Map" -> "查看地图"
                "Html", "WebWidget" -> "查看互动演示"
                else -> "打开内容"
            })
        }
    }
}

internal fun AppUiState.chatRichNode(
    bubble: ChatBubble,
    index: Int,
    node: OpenUiNode,
    historical: Boolean,
): Map<String, Any> {
    val tree = requireNotNull(bubble.openUi)
    val connected = socketState == SocketState.Connected || socketState == SocketState.Running
    return node.richDisplay(
        index = index,
        selected = openUiSelection[openUiNodeKey(tree.treeId, node.id)],
        canAct = !bubble.streaming && tree.state != "streaming" && connected,
        treeState = tree.state,
        isHistoricalTurn = historical,
        inFlight = tree.treeId in openUiInFlightTreeIds,
    )
}

internal fun OpenUiNode.chatCitationUrl(): String? =
    property("source")?.toHttpUrlOrNull()?.takeIf {
        type == "Citation" && it.username.isEmpty() && it.password.isEmpty()
    }?.toString()

// Chat accepts events from earlier rendered frames while typing. A card action must
// additionally belong to the displayed row, an unchanged tree and a still-enabled node.
internal fun AppUiState.validInlineNode(
    history: Map<String, Any>,
    displayed: AppUiState,
    id: String,
    guard: String,
    index: Int,
    event: String,
): OpenUiNode? {
    val row = (history["rows"] as? List<*>)?.filterIsInstance<Map<*, *>>()
        ?.singleOrNull { it["id"] == id && it["guard"] == guard } ?: return null
    val card = (row["cards"] as? List<*>)?.filterIsInstance<Map<*, *>>()
        ?.singleOrNull { it["index"] == index } ?: return null
    val latest = bubbles.singleOrNull { it.id == id } ?: return null
    val tree = latest.openUi ?: return null
    if (displayed.bubbles.singleOrNull { it.id == id }?.openUi != tree) return null
    val node = tree.nodes.getOrNull(index) ?: return null
    if (event == "inlineChoice") {
        if (node.type != "Actions" || card["enabled"] != true) return null
        val fresh = chatRichNode(latest, index, node, isHistoricalBubbleTurn(bubbles, id))
        if (fresh["enabled"] != true) return null
    }
    return node
}

internal fun richDisplayUnits(value: Any?): Int = when (value) {
    null -> 0
    is String -> value.length + 4
    is Map<*, *> -> value.values.sumOf(::richDisplayUnits)
    is List<*> -> value.sumOf(::richDisplayUnits)
    else -> 4
}

@Composable
internal fun rememberFlutterRichMessage(
    state: AppUiState,
    vm: AppViewModel,
    active: Boolean,
): FlutterRichMessage {
    var serial by remember { mutableIntStateOf(0) }
    var selection by remember { mutableStateOf<RichSelection?>(null) }
    var platform by remember { mutableStateOf<RichPlatformView?>(null) }
    var pendingImage by remember { mutableStateOf<String?>(null) }
    var inlineView by remember { mutableStateOf<Pair<ChatBubble, Int>?>(null) }
    val bundles = remember { RichBundleDownloads() }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val picked = selection
    val bubble = state.bubbles.singleOrNull { it.id == picked?.id }.takeIf { active }
    val text = bubble?.content.orEmpty()
    val streaming = bubble?.streaming == true
    val base = state.settings.apiBase
    val projected by produceState<RichDocument?>(null, text, streaming, base) {
        value = withContext(Dispatchers.Default) { projectRichDocument(text, streaming, base) }
    }
    val document = projected?.takeIf { it.source == text && it.streaming == streaming }
    val parsed = document?.blocks
    val tree = bubble?.openUi
    val nodes = tree?.nodes.orEmpty().take(MaxNodes)
    val renders = remember { RichRenderSequence() }
    val guard = remember(picked, tree, bubble?.attachments, document) { (++renders.value).toString() }

    if (active) {
        pendingImage?.let { id -> FlutterChatMediaViewer(state, vm, "mediaPreview", id) { pendingImage = null } }
        inlineView?.let { (original, index) ->
            if (state.bubbles.singleOrNull { it.id == original.id }?.openUi == original.openUi) {
                FlutterChatMediaViewer(state, vm, "historyMedia", original.id, nodeIndex = index) { inlineView = null }
            } else {
                androidx.compose.runtime.LaunchedEffect(original) { inlineView = null }
            }
        }
        if (bubble != null && picked != null) platform?.let { view ->
            val dismiss = { platform = null }
            when (view) {
                RichPlatformView.Message -> FlutterChatMediaViewer(state, vm, "historyMedia", picked.id, onDismiss = dismiss)
                is RichPlatformView.Attachment -> if (bubble.attachments.getOrNull(view.index) == view.media) {
                    FlutterChatMediaViewer(state, vm, "historyMedia", picked.id, attachmentIndex = view.index, onDismiss = dismiss)
                }
                is RichPlatformView.Block -> if (text == view.source) {
                    FlutterChatMediaViewer(state, vm, "historyMedia", picked.id, block = view.block, onDismiss = dismiss)
                }
                is RichPlatformView.Card -> if (tree?.treeId == view.treeId) {
                    val position = tree.nodes.withIndex().singleOrNull { (_, node) ->
                        node.id == view.nodeId && node.type == view.type
                    }?.index
                    if (position != null) {
                        FlutterChatMediaViewer(state, vm, "historyMedia", picked.id, nodeIndex = position, onDismiss = dismiss)
                    }
                }
            }
        }
    }
    val snapshot = if (bubble == null || picked == null) emptyMap() else buildMap {
        put("ticket", picked.serial.toString())
        put("guard", guard)
        put("blocks", parsed.orEmpty().mapIndexedNotNull { index, block ->
            richMarkdownDisplay(block)?.plus("index" to index)
                ?.plus("inline" to document?.inline?.get(index).orEmpty())
        })
        put("loading", document == null && text.isNotBlank())
        put("fetchFull", bubble.contentTruncated && bubble.historyIndex >= 0 && text.length < MaxBody)
        put("fetching", bubble.historyIndex >= 0 && state.expandingHistoryIndex == bubble.historyIndex)
        put("fullDocument", text.isNotBlank() && (document?.blocks == null && document != null ||
            bubble.contentTruncated || document?.needsFullReader == true || (streaming && text.length > MaxBody)))
        put("streaming", bubble.streaming)
        var units = MaxCardUnits
        val isHistoricalTurn = isHistoricalBubbleTurn(state.bubbles, bubble.id)
        put("nodes", nodes.mapIndexed { index, node ->
            val projectedCard = state.chatRichNode(bubble, index, node, isHistoricalTurn)
            val cost = richDisplayUnits(projectedCard)
            if (cost <= units) {
                units -= cost
                projectedCard
            } else {
                mapOf("type" to "platform", "index" to index, "title" to node.heading().orEmpty().take(250),
                    "label" to "查看完整卡片")
            }
        })
        put("attachments", bubble.attachments.take(MaxAttachments).mapIndexed { index, media ->
            val download = vm.downloadUiFor(media)
            val fileName = media.descriptor.fileName.orEmpty().take(240)
            mapOf(
                "index" to index,
                "name" to fileName,
                "kind" to attachmentKind(media.descriptor),
                "mime" to formatMimeBadge(fileName, media.descriptor.mimeType),
                "sizeLabel" to formatDeliveryFileSize(media.descriptor.fileSize),
                "deliverableId" to deliverableIdentifier(media, base).orEmpty(),
                "thumb" to chatHistoryThumbnailId(bubble.id, index),
                "downloadable" to canDownload(media, base),
                "saved" to (download?.savedUri != null),
                "phase" to (download?.phase ?: AttachmentDownloadPhase.Idle).name,
                "progress" to (download?.percent ?: -1),
                "detail" to (download?.error ?: download?.label).orEmpty().take(240),
            )
        })
        putAll(bundles.snapshot(bubble, base))
        put("extra", tree?.nodes.orEmpty().size > MaxNodes || bubble.attachments.size > MaxAttachments)
    }

    return FlutterRichMessage(snapshot) action@{ name, value ->
        if (!active || !vm.chatCurrent(state)) return@action
        val current = vm.ui.value
        if (name.startsWith("inlineNode:")) {
            val index = name.substringAfter(':').toIntOrNull() ?: return@action
            val latest = current.bubbles.singleOrNull { it.id == value } ?: return@action
            if (latest.openUi?.nodes?.getOrNull(index) != null) inlineView = latest to index
            return@action
        }
        if (name == "historyMedia") {
            if (current.bubbles.count { it.id == value } == 1) {
                selection = RichSelection(++serial, value)
                platform = null
            }
            return@action
        }
        if (name == "mediaPreview") {
            if (current.pendingMedia.count { it.id == value && it.mimeType.startsWith("image/") } == 1) {
                pendingImage = value
            }
            return@action
        }
        if (picked == null || bubble == null || value.substringBefore(':') != picked.serial.toString()) return@action
        if (name == "richClose") {
            if (selection == picked) {
                selection = null
                platform = null
            }
            return@action
        }
        if (selection != picked) return@action
        val payload = value.substringAfter(':', "")
        if (payload.substringBefore(':') != guard) return@action
        val latest = current.bubbles.singleOrNull { it.id == picked.id } ?: return@action
        val args = payload.substringAfter(':', "").split(':', limit = 2)
        val index = args[0].toIntOrNull()
        when (name) {
            "richOriginal" -> platform = RichPlatformView.Message
            "richLoadFull" -> if (latest.contentTruncated && latest.historyIndex >= 0 &&
                latest.content.length < MaxBody
            ) vm.expandTruncatedMessage(latest)
            "richLink" -> if (index != null && latest.content == text) {
                document?.links?.getOrNull(index)?.let { url -> runCatching { uriHandler.openUri(url) } }
            }
            "richBlock" -> if (index != null && index in parsed.orEmpty().indices && latest.content == text) {
                platform = RichPlatformView.Block(text, parsed.orEmpty()[index])
            }
            "richNode", "richChoice", "richCitation" -> {
                if (latest.openUi != tree || index == null || index !in nodes.indices || tree == null) return@action
                val node = nodes[index]
                when (name) {
                    "richNode" -> platform = RichPlatformView.Card(tree.treeId, node.id, node.type)
                    "richCitation" -> {
                        node.chatCitationUrl()?.let { runCatching { uriHandler.openUri(it) } }
                    }
                    "richChoice" -> {
                        val wsConnected = current.socketState == SocketState.Connected || current.socketState == SocketState.Running
                        if (latest.streaming || tree.state == "streaming" || !wsConnected) return@action
                        val historical = isHistoricalBubbleTurn(current.bubbles, latest.id)
                        val inFlight = tree.treeId in current.openUiInFlightTreeIds
                        val selectedId = current.openUiSelection[openUiNodeKey(tree.treeId, node.id)] ?: node.actionsPreselectedId()
                        if (!openUiActionsInteractive(tree.state, historical, selectedId, node.actionsSingleUse(), inFlight)) {
                            return@action
                        }
                        val option = args.getOrNull(1)?.toIntOrNull() ?: return@action
                        val choice = node.richChoices().getOrNull(option) ?: return@action
                        vm.sendOpenUiAction(tree.treeId, node.id, choice.id, choice.label)
                    }
                }
            }
            "richAttachment", "richDownload", "richCancelDownload", "richOpenFile" -> {
                if (index == null || index !in 0 until min(MaxAttachments, bubble.attachments.size)) return@action
                val media = latest.attachments.getOrNull(index)?.takeIf { it == bubble.attachments[index] }
                    ?: return@action
                when (name) {
                    "richAttachment" -> platform = RichPlatformView.Attachment(index, media)
                    "richDownload" -> if (canDownload(media, current.settings.apiBase) &&
                        vm.downloadUiFor(media)?.phase != AttachmentDownloadPhase.Running
                    ) vm.downloadAttachment(context, media)
                    "richCancelDownload" -> vm.cancelAttachmentDownload(media)
                    "richOpenFile" -> openSavedFile(context, vm, media)
                }
            }
            "richBundleZip" -> {
                if (latest.attachments != bubble.attachments) return@action
                bundles.start(latest, current.settings.apiBase) { targets, done ->
                    vm.downloadDeliverablesZip(context, targets) { done() }
                }
            }
        }
    }
}
