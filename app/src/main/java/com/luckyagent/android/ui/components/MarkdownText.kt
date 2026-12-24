package com.luckyagent.android.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import coil.size.Precision
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.luckyagent.android.ui.theme.CloverRadii
import com.luckyagent.android.ui.theme.CloverTheme

/** Native Markdown and HTML fragments share one rich-text painter in every context. */
@Composable
fun MarkdownText(
    markdown: String,
    color: Color = CloverTheme.colors.text,
    modifier: Modifier = Modifier,
    imageHeaders: Map<String, String> = emptyMap(),
    imageBaseUrl: String = "",
    streaming: Boolean = false,
    active: Boolean = true,
) {
    if (streaming) {
        val split = remember(markdown) { splitMarkdownStreamingContent(markdown) }
        val cachedStable = remember(split.stablePrefix) {
            if (split.stablePrefix.isEmpty()) null
            else MarkdownParseCache.getIfPresent(split.stablePrefix, streaming = false)
        }
        var stableState by remember {
            mutableStateOf(cachedStable?.let { split.stablePrefix to it })
        }
        LaunchedEffect(split.stablePrefix) {
            if (split.stablePrefix.isEmpty()) {
                stableState = null
            } else {
                val resolved = cachedStable ?: withContext(Dispatchers.Default) {
                    MarkdownParseCache.getOrParse(split.stablePrefix, streaming = false)
                }
                stableState = split.stablePrefix to resolved
            }
        }
        val context = LocalContext.current
        val motionReduced = remember(context) {
            startupMotionReduced(
                runCatching {
                    android.provider.Settings.Global.getFloat(
                        context.contentResolver,
                        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                        1f,
                    )
                }.getOrDefault(1f),
            )
        }
        val detailsState = rememberSaveable(saver = HtmlDetailsState.Saver) { HtmlDetailsState() }
        val activeStable = when {
            cachedStable != null -> split.stablePrefix to cachedStable
            else -> stableState?.takeIf { split.stablePrefix == it.first || markdown.startsWith(it.first) }
        }
        val tailText = when {
            activeStable != null && activeStable.first == split.stablePrefix -> split.activeTail
            activeStable != null -> markdown.removePrefix(activeStable.first)
            else -> markdown
        }
        Column(modifier) {
            if (activeStable != null) {
                val stableParsed = activeStable.second
                val detailsContext = remember(stableParsed.htmlNodes, detailsState) {
                    HtmlDetailsContext(detailsState, detailsState.identities(stableParsed.htmlNodes.flatten()))
                }
                stableParsed.blocks.forEachIndexed { index, block ->
                    key(index) {
                        val liveSurface = blockNeedsLiveSurface(block, stableParsed.svgNodes.getOrNull(index) != null)
                        MarkdownBlock(
                            block = block,
                            active = active || !liveSurface,
                            color = color,
                            imageHeaders = imageHeaders,
                            imageBaseUrl = imageBaseUrl,
                            htmlNodes = stableParsed.htmlNodes.getOrNull(index).orEmpty(),
                            svg = stableParsed.svgNodes.getOrNull(index),
                            richNodes = stableParsed.richNodes,
                            detailsContext = detailsContext,
                        )
                    }
                }
            }
            val cleanTail = tailText.trimEnd('\n')
            val showCursor = !motionReduced && split.activeTail.isNotEmpty()
            val displayTail = when {
                cleanTail.isNotEmpty() && showCursor -> "$cleanTail ▍"
                cleanTail.isNotEmpty() -> cleanTail
                showCursor -> "▍"
                else -> ""
            }
            if (displayTail.isNotEmpty()) {
                Text(
                    text = displayTail,
                    color = color,
                    style = CloverTheme.prose.body,
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
        return
    }
    val cachedFull = remember(markdown) {
        MarkdownParseCache.getIfPresent(markdown, streaming = false)
    }
    var parsedEntry by remember {
        mutableStateOf(cachedFull?.let { markdown to it })
    }
    LaunchedEffect(markdown) {
        val resolved = cachedFull ?: withContext(Dispatchers.Default) {
            MarkdownParseCache.getOrParse(markdown, streaming = false)
        }
        parsedEntry = markdown to resolved
    }
    val parsedMarkdown = cachedFull ?: parsedEntry?.takeIf { it.first == markdown }?.second
    if (parsedMarkdown == null) {
        val split = remember(markdown) { splitMarkdownStreamingContent(markdown) }
        val fallbackStable = remember(split.stablePrefix) {
            if (split.stablePrefix.isEmpty()) null
            else MarkdownParseCache.getIfPresent(split.stablePrefix, streaming = false)
        }
        if (fallbackStable != null) {
            val detailsState = rememberSaveable(saver = HtmlDetailsState.Saver) { HtmlDetailsState() }
            val detailsContext = remember(fallbackStable.htmlNodes, detailsState) {
                HtmlDetailsContext(detailsState, detailsState.identities(fallbackStable.htmlNodes.flatten()))
            }
            Column(modifier) {
                fallbackStable.blocks.forEachIndexed { index, block ->
                    key(index) {
                        val liveSurface = blockNeedsLiveSurface(block, fallbackStable.svgNodes.getOrNull(index) != null)
                        MarkdownBlock(
                            block = block,
                            active = active || !liveSurface,
                            color = color,
                            imageHeaders = imageHeaders,
                            imageBaseUrl = imageBaseUrl,
                            htmlNodes = fallbackStable.htmlNodes.getOrNull(index).orEmpty(),
                            svg = fallbackStable.svgNodes.getOrNull(index),
                            richNodes = fallbackStable.richNodes,
                            detailsContext = detailsContext,
                        )
                    }
                }
                val cleanTail = split.activeTail.trimEnd('\n')
                if (cleanTail.isNotEmpty()) {
                    Text(
                        text = cleanTail,
                        color = color,
                        style = CloverTheme.prose.body,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
        } else {
            Text(
                text = markdown,
                color = color,
                style = CloverTheme.prose.body,
                modifier = modifier,
            )
        }
        return
    }
    val blocks = parsedMarkdown.blocks
    val htmlNodes = parsedMarkdown.htmlNodes
    val richNodes = parsedMarkdown.richNodes
    val svgNodes = parsedMarkdown.svgNodes
    val detailsState = rememberSaveable(saver = HtmlDetailsState.Saver) { HtmlDetailsState() }
    val detailsContext = remember(htmlNodes, detailsState) {
        HtmlDetailsContext(detailsState, detailsState.identities(htmlNodes.flatten()))
    }
    // Heavy blocks (WebView, LaTeX) only mount while this message is inside the
    // chat window. A nested lazy list would steal the outer scroll, so the
    // blocks stay in a Column and the row decides `active`.
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            key(index) {
                val liveSurface = blockNeedsLiveSurface(block, svgNodes.getOrNull(index) != null)
                MarkdownBlock(
                    block = block,
                    active = active || !liveSurface,
                    color = color,
                    imageHeaders = imageHeaders,
                    imageBaseUrl = imageBaseUrl,
                    htmlNodes = htmlNodes.getOrNull(index).orEmpty(),
                    svg = svgNodes.getOrNull(index),
                    richNodes = richNodes,
                    detailsContext = detailsContext,
                )
            }
        }
    }
}

@Composable
private fun MarkdownBlock(
    block: MdBlock,
    active: Boolean,
    color: Color,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
    htmlNodes: List<HtmlNode>,
    svg: SvgDocument?,
    richNodes: Map<String, List<HtmlNode>>,
    detailsContext: HtmlDetailsContext,
) {
            when (block) {
                is MdBlock.Mermaid -> MermaidView(source = block.source, active = active)
                is MdBlock.Html -> {
                    // The static drawing was projected off the UI thread with the
                    // rest of the block, so recomposition never re-parses it.
                    if (svg != null) {
                        InlineSvgPreview(source = block.source, svg = svg, active = active)
                    } else if (block.showPreview || requiresHtmlPage(block.source)) {
                        InlineHtmlPreview(source = block.source, baseUrl = imageBaseUrl, headers = imageHeaders, active = active)
                    } else {
                        NativeHtmlContent(block.source, color, imageHeaders, imageBaseUrl, htmlNodes, detailsContext)
                    }
                }
                is MdBlock.Code -> CodeText(block.body, lang = block.lang)
                is MdBlock.Image -> MarkdownImage(block.source, block.alt, imageHeaders, imageBaseUrl)
                is MdBlock.Table -> {
                    val widths = remember(block.rows, block.alignments.size) {
                        markdownTableDisplayColumnWidths(block.rows, block.alignments.size)
                    }
                    MarkdownTable(
                        block = block,
                        widths = widths,
                        color = color,
                        imageHeaders = imageHeaders,
                        imageBaseUrl = imageBaseUrl,
                        richNodes = richNodes,
                    )
                }
                MdBlock.IncompleteTable -> Unit
                is MdBlock.Rule -> HorizontalDivider(Modifier.padding(vertical = 10.dp), color = CloverTheme.colors.border)
                is MdBlock.Math -> if (active) {
                    LatexView(block.latex, block.display, color, Modifier.fillMaxWidth())
                } else {
                    HeavyBlockPlaceholder(block.latex)
                }
                is MdBlock.Heading -> RichMarkdownText(block.text, color,
                    baseUrl = imageBaseUrl, headers = imageHeaders,
                    precomputedNodes = richNodes[block.text],
                    modifier = Modifier.padding(vertical = 4.dp),
                    style = when (block.level) {
                        1 -> CloverTheme.prose.heading1
                        2 -> CloverTheme.prose.heading2
                        3 -> CloverTheme.prose.heading3
                        else -> CloverTheme.prose.body
                    }.copy(color = color, fontWeight = FontWeight.SemiBold))
                is MdBlock.ListItem -> Row(Modifier.padding(start = 4.dp, top = 2.dp, bottom = 2.dp)) {
                    Text("${block.marker} ", color = color, style = CloverTheme.prose.body)
                    RichMarkdownText(
                        block.text,
                        color,
                        baseUrl = imageBaseUrl,
                        headers = imageHeaders,
                        precomputedNodes = richNodes[block.text],
                        modifier = Modifier.weight(1f),
                    )
                }
                is MdBlock.Paragraph -> RichMarkdownText(
                    block.text,
                    color,
                    baseUrl = imageBaseUrl,
                    headers = imageHeaders,
                    precomputedNodes = richNodes[block.text],
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
}

/**
 * Column width in dp from cell text. A CJK or fullwidth glyph counts as two
 * Latin units at 8dp each, plus horizontal padding. The old `length * 8`
 * clamp at 280dp cut Chinese cells inside the column, so horizontal scroll
 * could not reveal them.
 */
internal fun markdownTableColumnWidthDp(rows: List<List<String>>, column: Int): Int {
    val units = rows.maxOfOrNull { markdownTableDisplayUnits(it.getOrNull(column).orEmpty()) } ?: 0
    return (units * 8 + 16).coerceAtLeast(64)
}

internal fun markdownTableColumnWidths(rows: List<List<String>>, columns: Int): List<Dp> =
    List(columns) { col -> markdownTableColumnWidthDp(rows, col).dp }

/**
 * Bounded display widths for Markdown tables so long CJK/URL cells wrap nicely
 * instead of spanning multiple screens horizontally.
 */
internal fun markdownTableDisplayColumnWidthDp(rows: List<List<String>>, column: Int): Int =
    markdownTableColumnWidthDp(rows, column).coerceIn(72, 200)

internal fun markdownTableDisplayColumnWidths(rows: List<List<String>>, columns: Int): List<Dp> =
    List(columns.coerceAtLeast(0)) { col -> markdownTableDisplayColumnWidthDp(rows, col).dp }

internal fun markdownTableTotalWidthDp(widths: List<Dp>, dividerDp: Dp = 1.dp): Dp =
    tableTotalWidthDp(widths, dividerDp)

internal fun codeBlockNeedsHorizontalScroll(source: String, thresholdChars: Int = 36): Boolean =
    source.lineSequence().any { it.length > thresholdChars }

/** Latin letters count as 1. CJK and fullwidth count as 2. */
internal fun markdownTableDisplayUnits(text: String): Int {
    var units = 0
    var index = 0
    while (index < text.length) {
        val code = text.codePointAt(index)
        units += if (markdownTableGlyphIsWide(code)) 2 else 1
        index += Character.charCount(code)
    }
    return units
}

private fun markdownTableGlyphIsWide(code: Int): Boolean = when (code) {
    in 0x1100..0x115F,
    in 0x2329..0x232A,
    in 0x2E80..0xA4CF,
    in 0xAC00..0xD7A3,
    in 0xF900..0xFAFF,
    in 0xFE10..0xFE19,
    in 0xFE30..0xFE6F,
    in 0xFF00..0xFF60,
    in 0xFFE0..0xFFE6,
    in 0x1F200..0x1F251,
    in 0x1F300..0x1FAFF,
    in 0x20000..0x3FFFD,
    -> true
    else -> false
}

@Composable
private fun MarkdownTable(
    block: MdBlock.Table,
    widths: List<Dp>,
    color: Color,
    imageHeaders: Map<String, String>,
    imageBaseUrl: String,
    richNodes: Map<String, List<HtmlNode>>,
) {
    val cloverColors = CloverTheme.colors
    val grid = cloverColors.border
    val totalWidthDp = markdownTableTotalWidthDp(widths)
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
    ) {
        Column(
            Modifier
                .width(totalWidthDp)
                .clip(shape)
                .border(1.dp, grid, shape),
        ) {
            block.rows.forEachIndexed { row, cells ->
                if (row > 0) {
                    HorizontalDivider(
                        modifier = Modifier.width(totalWidthDp),
                        thickness = 1.dp,
                        color = grid,
                    )
                }
                val count = maxOf(cells.size, widths.size)
                TableRowWithDividers(
                    cellCount = count,
                    dividerColor = grid,
                    modifier = if (row == 0) Modifier.background(cloverColors.surfaceAlt) else Modifier,
                ) { col ->
                    val cell = cells.getOrNull(col).orEmpty()
                    val width = widths.getOrElse(col) { 72.dp }
                    Box(
                        Modifier
                            .width(width)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        RichMarkdownText(
                            cell,
                            color,
                            baseUrl = imageBaseUrl,
                            headers = imageHeaders,
                            precomputedNodes = richNodes[cell],
                            softWrap = true,
                            overflow = TextOverflow.Clip,
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = color,
                                fontWeight = if (row == 0) FontWeight.SemiBold else FontWeight.Normal,
                                textAlign = when (block.alignments.getOrNull(col)) {
                                    TableAlignment.CENTER -> TextAlign.Center
                                    TableAlignment.RIGHT -> TextAlign.End
                                    else -> TextAlign.Start
                                },
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeavyBlockPlaceholder(label: String) {
    val cloverColors = CloverTheme.colors
    Text(
        label,
        color = cloverColors.textSecondary,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 2,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .background(cloverColors.surfaceAlt, RoundedCornerShape(8.dp))
            .padding(10.dp),
    )
}

@Composable
internal fun CodeText(source: String, modifier: Modifier = Modifier, lang: String = "") {
    val wide = codeBlockNeedsHorizontalScroll(source, 36)
    val scroll = if (wide) Modifier.horizontalScroll(rememberScrollState()) else Modifier
    val clipboard = LocalClipboardManager.current
    var copied by remember(source) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1800)
            copied = false
        }
    }
    val cloverColors = CloverTheme.colors
    val shape = MaterialTheme.shapes.small
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .clip(shape)
            .background(cloverColors.codeBg)
            .border(1.dp, cloverColors.codeBorder, shape),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (lang.isBlank()) "代码" else lang,
                style = MaterialTheme.typography.labelSmall,
                color = cloverColors.codeFg.copy(alpha = 0.72f),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = {
                    clipboard.setText(AnnotatedString(source))
                    copied = true
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                modifier = Modifier.heightIn(min = 32.dp),
            ) {
                val copyTint = if (copied) cloverColors.leaf else cloverColors.codeFg.copy(alpha = 0.78f)
                Icon(
                    if (copied) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                    contentDescription = if (copied) "已复制" else "复制代码",
                    tint = copyTint,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    if (copied) "已复制" else "复制",
                    style = MaterialTheme.typography.labelSmall,
                    color = copyTint,
                )
            }
        }
        SelectionContainer {
            Text(
                source,
                style = CloverTheme.prose.code.copy(
                    fontFamily = FontFamily.Monospace,
                    color = cloverColors.codeFg,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .then(scroll)
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
internal fun MarkdownImage(source: String, alt: String, headers: Map<String, String>, baseUrl: String) {
    val context = LocalContext.current
    val resolved = remember(source, baseUrl) { resolveHtmlUrl(source, baseUrl) }
    val artifact = resolved != null && isArtifactResourceUrl(resolved, baseUrl)
    var approved by remember(resolved) { mutableStateOf(false) }
    var failed by remember(resolved, source, headers, baseUrl) { mutableStateOf(false) }
    val loader = remember(resolved, headers, baseUrl) { HtmlResourceLoader(headers, baseUrl) }
    DisposableEffect(loader) { onDispose { loader.close() } }
    val bitmap by produceState<android.graphics.Bitmap?>(null, source) {
        value = withContext(Dispatchers.IO) { if (source.startsWith("data:image/")) decodeMarkdownImage(source) else null }
    }
    val artifactBytes by produceState<ByteArray?>(null, resolved, artifact, loader) {
        value = null
        if (artifact) {
            try { value = withContext(Dispatchers.IO) { loader.fetch(resolved).bytes } }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { failed = true }
        }
    }
    val imageShape = RoundedCornerShape(CloverRadii.Nested)
    when {
        bitmap != null -> Image(
            bitmap!!.asImageBitmap(),
            alt,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .padding(vertical = 6.dp)
                .widthIn(max = 420.dp)
                .heightIn(max = 480.dp)
                .clip(imageShape)
                .cloverImageOutline(imageShape),
        )
        resolved != null && !artifact && !approved -> TextButton(onClick = { approved = true }) {
            Text(alt.takeIf { it.isNotBlank() }?.let { "$it · 加载远程图片" } ?: "加载远程图片")
        }
        artifact && artifactBytes == null && !failed -> Box(
            modifier = Modifier
                .padding(vertical = 6.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .height(120.dp)
                .clip(imageShape)
                .background(CloverTheme.colors.surfaceAlt),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        resolved != null && !failed -> {
            val request = remember(resolved, artifactBytes) {
                // Authenticated images use the same redirect policy as HTML previews.
                // Coil only decodes their bytes; external images require a gesture and carry no API headers.
                ImageRequest.Builder(context)
                    .data(if (artifact) artifactBytes else resolved)
                    .size(1600, 1600)
                    .precision(Precision.INEXACT)
                    .build()
            }
            val painter = rememberAsyncImagePainter(model = request)
            val loadState = painter.state
            val isSuccess = loadState is AsyncImagePainter.State.Success
            if (loadState is AsyncImagePainter.State.Error) {
                Text(alt.ifBlank { "图片无法加载" }, style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textSecondary)
            } else {
                Box(
                    modifier = Modifier.padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (!isSuccess) {
                        Box(
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .fillMaxWidth()
                                .height(120.dp)
                                .clip(imageShape)
                                .background(CloverTheme.colors.surfaceAlt),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                    Image(
                        painter = painter,
                        contentDescription = alt,
                        contentScale = ContentScale.Fit,
                        modifier = if (isSuccess) {
                            Modifier
                                .widthIn(max = 420.dp)
                                .heightIn(max = 480.dp)
                                .clip(imageShape)
                                .cloverImageOutline(imageShape)
                        } else {
                            Modifier
                                .matchParentSize()
                                .graphicsLayer { alpha = 0f }
                        },
                    )
                }
            }
        }
        else -> Text(alt.ifBlank { "图片无法加载" }, style = MaterialTheme.typography.bodySmall, color = CloverTheme.colors.textSecondary)
    }
}

@Composable
internal fun htmlColorPalette(): Map<String, Color> {
    val colors = CloverTheme.colors
    val isDark = CloverTheme.isDark
    return mapOf(
        "text" to colors.text,
        "surface" to colors.surface,
        "accent" to colors.accent,
        "muted" to colors.textSecondary,
        "success" to colors.success,
        "warning" to colors.warning,
        "error" to colors.danger,
        "info" to colors.info,
        "codeBg" to colors.accentSoft.copy(alpha = if (isDark) 0.55f else 0.75f),
        "markBg" to if (isDark) Color(0x40D9A338) else Color(0x55FFE082),
    )
}

@Composable
private fun RichMarkdownText(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    baseUrl: String = "",
    headers: Map<String, String> = emptyMap(),
    precomputedNodes: List<HtmlNode>? = null,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
    style: TextStyle? = null,
) {
    val resolvedStyle = style ?: CloverTheme.prose.body.copy(color = color)
    val colors = htmlColorPalette()
    val nodes = precomputedNodes ?: remember(text) { richTextNodes(text) }
    fun hasMedia(nodes: List<HtmlNode>): Boolean = nodes.any { it is HtmlNode.Element &&
        (it.tag in setOf("img", "details", "table", "ul", "ol", "pre") || hasMedia(it.children)) }
    if (hasMedia(nodes)) {
        Box(modifier) { HtmlFlow(nodes, color, headers, baseUrl, resolvedStyle) }
        return
    }
    val annotated = remember(nodes, colors, baseUrl) { htmlAnnotatedText(nodes, colors, baseUrl, parseMath = false) }
    RichAnnotatedText(annotated, resolvedStyle, color, modifier, softWrap, overflow)
}

@Composable
internal fun RichAnnotatedText(
    text: AnnotatedString,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val math = text.getStringAnnotations("math", 0, text.length)
    if (math.isEmpty()) {
        LinkedText(text, style, color, modifier, softWrap, overflow)
    } else {
        val runs = mutableListOf<InlineMathRun>()
        var cursor = 0
        math.forEach { span ->
            if (cursor < span.start) runs += InlineMathRun.Text(text.subSequence(cursor, span.start))
            val latex = text.text.substring(span.start, span.end)
            runs += InlineMathRun.Math(latex, span.item == "display" || latex.contains("\\displaystyle") || latex.contains("\\dfrac"))
            cursor = span.end
        }
        if (cursor < text.length) runs += InlineMathRun.Text(text.subSequence(cursor, text.length))
        InlineMathText(runs, style, color, modifier.fillMaxWidth())
    }
}

@Composable
internal fun LinkedText(
    text: AnnotatedString,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val links = text.getStringAnnotations("url", 0, text.length)
    if (links.isEmpty()) {
        Text(text, style = style, color = color, modifier = modifier, softWrap = softWrap, overflow = overflow)
    } else {
        val handler = LocalUriHandler.current
        var browserUrl by remember { mutableStateOf<String?>(null) }
        browserUrl?.let { InAppBrowser(it) { browserUrl = null } }
        val openLink by rememberUpdatedState { url: String ->
            val page = inAppBrowserUrl(url)
            if (page != null) browserUrl = page else runCatching { handler.openUri(url) }
        }
        val annotatedWithLinks = remember(text) {
            buildAnnotatedString {
                append(text)
                links.forEach { range ->
                    addLink(
                        clickable = LinkAnnotation.Clickable(
                            tag = range.item,
                            styles = null,
                            linkInteractionListener = { openLink(range.item) },
                        ),
                        start = range.start,
                        end = range.end,
                    )
                }
            }
        }
        val pages = links.map { it.item }.distinct()
        val hasCards = pages.any { page -> inAppBrowserUrl(page) != null && text.text.trim() == page }
        if (hasCards) {
            Column(modifier) {
                pages.forEach { page ->
                    if (inAppBrowserUrl(page) != null && text.text.trim() == page) {
                        LinkPreviewCard(page) { browserUrl = page }
                    }
                }
                Text(
                    text = annotatedWithLinks,
                    style = style.copy(color = color),
                    softWrap = softWrap,
                    overflow = overflow,
                )
            }
        } else {
            Text(
                text = annotatedWithLinks,
                style = style.copy(color = color),
                softWrap = softWrap,
                overflow = overflow,
                modifier = modifier,
            )
        }
    }
}

private fun decodeMarkdownImage(source: String): android.graphics.Bitmap? = runCatching {
    val payload = source.substringAfter("base64,", "")
    if (payload.isBlank()) return null
    val bytes = Base64.decode(payload, Base64.DEFAULT)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}.getOrNull()
