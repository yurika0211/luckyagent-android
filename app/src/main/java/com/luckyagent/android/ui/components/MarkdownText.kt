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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
    // Streaming output is intentionally plain text until the turn finishes.
    // Re-parsing a growing body every 40 ms costs more than the transient
    // formatting is worth; the completed body is projected off the UI thread
    // below.
    if (streaming) {
        Text(
            text = markdown,
            color = color,
            style = CloverTheme.prose.body,
            modifier = modifier,
        )
        return
    }
    var parsed by remember(markdown) {
        mutableStateOf(MarkdownParseCache.peek(markdown, streaming = false))
    }
    LaunchedEffect(markdown, active) {
        if (active && parsed == null) {
            parsed = withContext(Dispatchers.Default) {
                MarkdownParseCache.getOrParse(markdown, streaming = false)
            }
        }
    }
    val parsedMarkdown = parsed
    if (parsedMarkdown == null) {
        Text(
            text = markdown,
            color = color,
            style = CloverTheme.prose.body,
            modifier = modifier,
        )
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
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthDp = configuration.screenWidthDp
    val viewport = configuration.screenHeightDp.toFloat()
            when (block) {
                is MdBlock.Mermaid -> if (active) {
                    MermaidView(source = block.source)
                } else {
                    val reserved = LazyUiHeightCache.get(
                        LazyUiHeightCache.mermaidKey(block.source, screenWidthDp, density.fontScale),
                    )?.coerceAtMost(480f)?.dp
                    HeavyBlockPlaceholder("图表离屏，滚回来再画", reservedHeight = reserved)
                }
                is MdBlock.Html -> {
                    // The static drawing was projected off the UI thread with the
                    // rest of the block, so recomposition never re-parses it.
                    val heavy = svg != null || block.showPreview || requiresHtmlPage(block.source)
                    if (!active && heavy) {
                        if (svg != null) {
                            BoxWithConstraints(Modifier.fillMaxWidth()) {
                                val reservedDp = if (svg.frame != null) {
                                    svgCardHeight(svg.frame, maxWidth.value.takeIf { it > 0f } ?: 320f, viewport)
                                } else {
                                    LazyUiHeightCache.get(
                                        LazyUiHeightCache.svgKey(block.source, screenWidthDp, configuration.screenHeightDp),
                                    )
                                }
                                HeavyBlockPlaceholder("预览离屏，滚回来再画", reservedHeight = reservedDp?.dp)
                            }
                        } else {
                            val cached = LazyUiHeightCache.get(
                                LazyUiHeightCache.inlineHtmlKey(block.source, imageBaseUrl, screenWidthDp, density.fontScale),
                            )
                            val reserved = resolveHtmlPlaceholderHeightDp(block.source, cached, viewport)?.dp
                            HeavyBlockPlaceholder("预览离屏，滚回来再画", reservedHeight = reserved)
                        }
                    } else if (svg != null) {
                        InlineSvgPreview(source = block.source, svg = svg)
                    } else if (block.showPreview || requiresHtmlPage(block.source)) {
                        InlineHtmlPreview(source = block.source, baseUrl = imageBaseUrl, headers = imageHeaders)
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
                is MdBlock.Math -> LatexView(
                    block.latex, block.display, color, Modifier.fillMaxWidth(), active = active,
                )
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
internal fun HeavyBlockPlaceholder(
    label: String,
    reservedHeight: Dp? = null,
    modifier: Modifier = Modifier,
) {
    val cloverColors = CloverTheme.colors
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .then(if (reservedHeight != null) Modifier.height(reservedHeight) else Modifier)
            .clip(shape)
            .background(cloverColors.surfaceAlt)
            .border(1.dp, cloverColors.border, shape)
            .padding(10.dp),
        contentAlignment = if (reservedHeight != null) Alignment.Center else Alignment.CenterStart,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = cloverColors.textTertiary,
            maxLines = 2,
        )
    }
}

@Composable
internal fun CodeText(source: String, modifier: Modifier = Modifier, lang: String = "") {
    var wrapLines by rememberSaveable(source) { mutableStateOf(true) }
    var wrapsOnScreen by remember(source) { mutableStateOf(false) }
    val sourceLineCount = remember(source) { source.lineSequence().count() }
    val scroll = if (wrapLines) Modifier else Modifier.horizontalScroll(rememberScrollState())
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
            if (wrapsOnScreen || !wrapLines) {
                TextButton(
                    onClick = { wrapLines = !wrapLines },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.heightIn(min = 32.dp),
                ) {
                    Text(
                        if (wrapLines) "原始行" else "自动换行",
                        style = MaterialTheme.typography.labelSmall,
                        color = cloverColors.codeFg,
                    )
                }
            }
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
                softWrap = wrapLines,
                onTextLayout = { layout ->
                    if (wrapLines) wrapsOnScreen = layout.lineCount > sourceLineCount || layout.didOverflowWidth
                },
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
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val resolved = remember(source, baseUrl) { resolveHtmlUrl(source, baseUrl) }
    val imageCacheKey = remember(resolved, source, configuration.screenWidthDp) {
        LazyUiHeightCache.imageKey(resolved ?: source, configuration.screenWidthDp)
    }
    var cachedHeightDp by remember(imageCacheKey) {
        mutableStateOf(LazyUiHeightCache.get(imageCacheKey))
    }
    val placeholderHeight = (cachedHeightDp ?: 120f).coerceIn(48f, 480f).dp
    val artifact = resolved != null && isArtifactResourceUrl(resolved, baseUrl)
    var approved by remember(resolved) { mutableStateOf(false) }
    var failed by remember(resolved, source, headers, baseUrl) { mutableStateOf(false) }
    val loader = remember(resolved, headers, baseUrl) { HtmlResourceLoader(headers, baseUrl) }
    DisposableEffect(loader) { onDispose { loader.close() } }
    val isDataImage = source.startsWith("data:image/")
    var dataImageState by remember(source) {
        mutableStateOf<Pair<Boolean, android.graphics.Bitmap?>>((!isDataImage) to null)
    }
    LaunchedEffect(source) {
        if (isDataImage) {
            val decoded = withContext(Dispatchers.IO) { decodeMarkdownImage(source) }
            dataImageState = true to decoded
        }
    }
    val (dataImageDone, bitmap) = dataImageState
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
            bitmap.asImageBitmap(),
            alt,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .padding(vertical = 6.dp)
                .widthIn(max = 420.dp)
                .heightIn(max = 480.dp)
                .onSizeChanged { size ->
                    if (size.height > 0) {
                        val dp = with(density) { size.height.toDp().value }
                        cachedHeightDp = dp
                        LazyUiHeightCache.put(imageCacheKey, dp)
                    }
                }
                .clip(imageShape)
                .cloverImageOutline(imageShape),
        )
        isDataImage && !dataImageDone -> Box(
            modifier = Modifier
                .padding(vertical = 6.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .height(placeholderHeight)
                .clip(imageShape)
                .background(CloverTheme.colors.surfaceAlt),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        resolved != null && !artifact && !approved -> TextButton(onClick = { approved = true }) {
            Text(alt.takeIf { it.isNotBlank() }?.let { "$it · 加载远程图片" } ?: "加载远程图片")
        }
        artifact && artifactBytes == null && !failed -> Box(
            modifier = Modifier
                .padding(vertical = 6.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .height(placeholderHeight)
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
                                .height(placeholderHeight)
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
                                .onSizeChanged { size ->
                                    if (size.height > 0) {
                                        val dp = with(density) { size.height.toDp().value }
                                        cachedHeightDp = dp
                                        LazyUiHeightCache.put(imageCacheKey, dp)
                                    }
                                }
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
    return remember(colors, isDark) {
        mapOf(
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
}

private val htmlMediaTags = setOf("img", "details", "table", "ul", "ol", "pre")

private fun containsHtmlMedia(nodes: List<HtmlNode>): Boolean = nodes.any {
    it is HtmlNode.Element && (it.tag in htmlMediaTags || containsHtmlMedia(it.children))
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
    val hasMedia = remember(nodes) { containsHtmlMedia(nodes) }
    if (hasMedia) {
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
    val runs = remember(text) {
        val math = text.getStringAnnotations("math", 0, text.length)
        if (math.isEmpty()) {
            null
        } else {
            buildList<InlineMathRun> {
                var cursor = 0
                math.forEach { span ->
                    if (cursor < span.start) add(InlineMathRun.Text(text.subSequence(cursor, span.start)))
                    val latex = text.text.substring(span.start, span.end)
                    add(InlineMathRun.Math(latex, span.item == "display" || latex.contains("\\displaystyle") || latex.contains("\\dfrac")))
                    cursor = span.end
                }
                if (cursor < text.length) add(InlineMathRun.Text(text.subSequence(cursor, text.length)))
            }
        }
    }
    if (runs == null) {
        LinkedText(text, style, color, modifier, softWrap, overflow)
    } else {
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
    val links = remember(text) { text.getStringAnnotations("url", 0, text.length) }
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
        val previewPage = remember(text, links) {
            val page = text.text.trim()
            page.takeIf { inAppBrowserUrl(it) != null && links.any { link -> link.item == it } }
        }
        if (previewPage != null) {
            Column(modifier) {
                LinkPreviewCard(previewPage) { browserUrl = previewPage }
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
