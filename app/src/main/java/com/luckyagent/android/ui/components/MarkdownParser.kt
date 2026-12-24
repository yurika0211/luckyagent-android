package com.luckyagent.android.ui.components

/**
 * Blocks understood by the lightweight Markdown renderer.
 *
 * Tables follow the GitHub Flavored Markdown shape: a header row immediately
 * followed by a delimiter row. Cell splitting is stateful, so escaped pipes,
 * pipes in code spans, and pipes in link destinations stay inside their cell.
 */
internal sealed class MdBlock {
    data class Paragraph(val text: String) : MdBlock()
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class ListItem(val text: String, val marker: String = "•") : MdBlock()
    data class Code(val body: String, val lang: String = "") : MdBlock()
    data class Html(val source: String, val showPreview: Boolean = false) : MdBlock()
    data class Mermaid(val source: String) : MdBlock()
    data class Rule(val marker: String = "---") : MdBlock()
    data class Math(val latex: String, val display: Boolean) : MdBlock()
    data class Image(val alt: String, val source: String) : MdBlock()
    data class Table(
        val rows: List<List<String>>,
        val alignments: List<TableAlignment>,
    ) : MdBlock()

    /** A likely table is still missing a complete delimiter row while typing. */
    data object IncompleteTable : MdBlock()
}

internal enum class TableAlignment {
    LEFT,
    CENTER,
    RIGHT,
}

/**
 * Splits Markdown into the block model used by [MarkdownText].
 *
 * [hideIncompleteTables] is used for streaming assistant/tool output. A
 * header-looking line is held until its delimiter row is complete, preventing
 * a transient `| ... |` fragment from being shown as an ugly paragraph.
 */
internal fun splitMarkdownBlocks(
    src: String,
    hideIncompleteTables: Boolean = false,
): List<MdBlock> {
    val out = mutableListOf<MdBlock>()
    val lines = src.replace("\r\n", "\n").split('\n')
    var i = 0
    val para = StringBuilder()

    fun flushPara() {
        val text = para.toString().trimEnd()
        if (text.isNotBlank()) out += MdBlock.Paragraph(text)
        para.clear()
    }

    while (i < lines.size) {
        val line = lines[i]
        val next = lines.getOrNull(i + 1)
        if (next != null && hasTableDelimiterCandidate(line) && isTableSeparator(next)) {
            val header = splitTableRow(line)
            val delimiter = splitTableRow(next)
            val table = buildTable(header, delimiter)
            if (table != null) {
                flushPara()
                val rows = mutableListOf(header)
                i += 2
                while (i < lines.size && lines[i].isNotBlank() && hasTableDelimiterCandidate(lines[i])) {
                    rows += normalizeTableRow(splitTableRow(lines[i]), table.alignments.size)
                    i++
                }
                out += table.copy(rows = rows)
                continue
            }
        }

        if (hideIncompleteTables && isIncompleteTable(lines, i)) {
            flushPara()
            out += MdBlock.IncompleteTable
            i = consumeIncompleteTable(lines, i)
            continue
        }

        val image = Regex("""^!\[([^]]*)\]\((.+)\)$""").matchEntire(line.trim())
        if (image != null) {
            flushPara()
            out += MdBlock.Image(image.groupValues[1], image.groupValues[2])
            i++
            continue
        }
        val bareImage = Regex("""^\s*(https?://\S+)\s*$""").matchEntire(line)
        if (bareImage != null && looksLikeImageUrl(bareImage.groupValues[1])) {
            flushPara()
            out += MdBlock.Image("图片", bareImage.groupValues[1])
            i++
            continue
        }
        if (line.trimStart().startsWith("$$")) {
            flushPara()
            val opener = line.trim()
            val sameLine = opener.removePrefix("$$").removeSuffix("$$").trim()
            if (opener.length > 4 && opener.endsWith("$$") && sameLine.isNotEmpty()) {
                out += MdBlock.Math(sameLine, display = true)
                i++
                continue
            }
            i++
            val math = StringBuilder()
            if (opener.length > 2) math.append(opener.removePrefix("$$"))
            while (i < lines.size && !lines[i].trimEnd().endsWith("$$")) {
                if (math.isNotEmpty()) math.append('\n')
                math.append(lines[i])
                i++
            }
            if (i < lines.size) {
                val closing = lines[i].trimEnd()
                val before = closing.removeSuffix("$$")
                if (before.isNotBlank()) {
                    if (math.isNotEmpty()) math.append('\n')
                    math.append(before)
                }
                i++
            }
            out += MdBlock.Math(math.toString().trim(), display = true)
            continue
        }
        if (isThematicBreak(line)) {
            flushPara()
            out += MdBlock.Rule(line.trim())
            i++
            continue
        }
        val opener = parseFenceOpener(line)
        if (opener != null) {
            flushPara()
            val lang = opener.lang
            i++
            val code = StringBuilder()
            var closed = false
            while (i < lines.size) {
                if (isClosingFence(lines[i], opener.marker, opener.length)) {
                    closed = true
                    i++
                    break
                }
                if (code.isNotEmpty()) code.append('\n')
                code.append(lines[i])
                i++
            }
            val body = code.toString()
            out += when {
                !closed && lang !in setOf("html", "htm") -> MdBlock.Code(body, lang)
                lang == "mermaid" -> MdBlock.Mermaid(body)
                // An open fence is still streaming. Keep it as source until it closes.
                lang in setOf("html", "htm") && !closed -> MdBlock.Code(body, lang)
                lang in setOf("html", "htm") -> MdBlock.Html(body, showPreview = true)
                else -> MdBlock.Code(body, lang)
            }
            continue
        }
        val heading = Regex("""^(#{1,6})\s+(.*)$""").matchEntire(line.trimEnd())
        if (heading != null) {
            flushPara()
            out += MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2])
            i++
            continue
        }
        val list = Regex("""^\s*[-*]\s+(.*)$""").matchEntire(line)
        if (list != null) {
            flushPara()
            out += MdBlock.ListItem(list.groupValues[1])
            i++
            continue
        }
        val orderedList = Regex("""^\s*(\d+)[.)]\s+(.*)$""").matchEntire(line)
        if (orderedList != null) {
            flushPara()
            out += MdBlock.ListItem(
                text = orderedList.groupValues[2],
                marker = "${orderedList.groupValues[1]}.",
            )
            i++
            continue
        }
        if (line.isBlank()) {
            flushPara()
            i++
            continue
        }
        if (para.isEmpty() && line.trimStart().startsWith("<")) {
            val block = takeHtmlBlock(lines, i)
            if (block != null) {
                flushPara()
                out += MdBlock.Html(block.first)
                i = block.second
                continue
            }
        }
        if (para.isNotEmpty()) para.append('\n')
        para.append(line)
        i++
    }
    flushPara()
    return out
}

/** CommonMark thematic break: 3 or more -, *, or _ with optional spaces. */
internal fun isThematicBreak(line: String): Boolean {
    val token = line.trim()
    if (token.length < 3) return false
    val marker = token.first()
    if (marker != '-' && marker != '*' && marker != '_') return false
    return token.all { it == marker || it == ' ' || it == '\t' } && token.count { it == marker } >= 3
}

private fun buildTable(header: List<String>, delimiter: List<String>): MdBlock.Table? {
    if (header.isEmpty() || delimiter.size != header.size) return null
    val alignments = delimiter.map { parseAlignment(it) ?: return null }
    return MdBlock.Table(
        rows = listOf(header),
        alignments = alignments,
    )
}

private fun parseAlignment(cell: String): TableAlignment? {
    val token = cell.trim()
    if (!Regex("^:?-{3,}:?$").matches(token)) return null
    val left = token.startsWith(':')
    val right = token.endsWith(':')
    return when {
        left && right -> TableAlignment.CENTER
        right -> TableAlignment.RIGHT
        else -> TableAlignment.LEFT
    }
}

private fun normalizeTableRow(row: List<String>, columnCount: Int): List<String> =
    row.take(columnCount).let { values ->
        values + List((columnCount - values.size).coerceAtLeast(0)) { "" }
    }

/**
 * A delimiter row must have at least one valid cell. A one-column table is
 * supported when it uses explicit outer pipes (`| value |` / `| --- |`).
 */
private fun isTableSeparator(line: String): Boolean {
    val cells = splitTableRow(line)
    return cells.isNotEmpty() && cells.all { parseAlignment(it) != null }
}

private fun hasTableDelimiterCandidate(line: String): Boolean =
    splitTableRow(line).size > 1 || line.trim().startsWith("|") || line.trim().endsWithUnescapedPipe()

private fun isIncompleteTable(lines: List<String>, index: Int): Boolean {
    val line = lines[index]
    if (!hasTableDelimiterCandidate(line)) return false
    val next = lines.getOrNull(index + 1)
    if (next == null || next.isBlank()) return true
    if (!hasTableDelimiterCandidate(next)) return false
    // A partial delimiter commonly arrives as `| ---` before its final cells.
    val nextTrimmed = next.trim()
    return nextTrimmed.any { it == '-' || it == ':' } &&
        (nextTrimmed.contains('|') || splitTableRow(next).size > 1)
}

private fun consumeIncompleteTable(lines: List<String>, start: Int): Int {
    var i = start + 1
    while (i < lines.size && lines[i].isNotBlank() && hasTableDelimiterCandidate(lines[i])) i++
    return i
}

/**
 * Splits one table row without treating a pipe as a delimiter while inside a
 * code span or a Markdown link destination. `\\|` is unescaped to `|`.
 */
internal fun splitTableRow(line: String): List<String> {
    val raw = line.trim()
    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var inCode = false
    var linkDestinationDepth = 0
    var i = 0
    while (i < raw.length) {
        val ch = raw[i]
        if (ch == '\\' && i + 1 < raw.length && raw[i + 1] == '|') {
            current.append('|')
            i += 2
            continue
        }
        if (ch == '`') {
            inCode = !inCode
            current.append(ch)
            i++
            continue
        }
        if (!inCode) {
            if (ch == ']' && i + 1 < raw.length && raw[i + 1] == '(') {
                linkDestinationDepth++
                current.append(ch)
                current.append('(')
                i += 2
                continue
            }
            if (ch == ')' && linkDestinationDepth > 0) {
                linkDestinationDepth--
                current.append(ch)
                i++
                continue
            }
        }
        if (ch == '|' && !inCode && linkDestinationDepth == 0) {
            cells += current.toString().trim()
            current.clear()
        } else {
            current.append(ch)
        }
        i++
    }
    cells += current.toString().trim()

    if (raw.startsWith("|") && cells.isNotEmpty()) cells.removeAt(0)
    if (raw.endsWithUnescapedPipe() && cells.isNotEmpty()) cells.removeAt(cells.lastIndex)
    return cells
}

private fun String.endsWithUnescapedPipe(): Boolean {
    if (!endsWith('|')) return false
    var slashCount = 0
    var i = length - 2
    while (i >= 0 && this[i] == '\\') {
        slashCount++
        i--
    }
    return slashCount % 2 == 0
}

private fun looksLikeImageUrl(source: String): Boolean {
    val path = source.substringBefore('?').substringBefore('#').lowercase()
    return path.matches(Regex(".*\\.(png|jpe?g|gif|webp|bmp|svg|avif|heic)$")) ||
        source.contains("format=", ignoreCase = true) ||
        source.contains("image", ignoreCase = true)
}


/** First word of a fence opener: ```mermaid title -> mermaid. */

internal data class FenceOpener(
    val marker: Char,
    val length: Int,
    val lang: String,
)

internal fun parseFenceOpener(line: String): FenceOpener? {
    val trimmedStart = line.trimStart()
    val marker = when {
        trimmedStart.startsWith("```") -> '`'
        trimmedStart.startsWith("~~~") -> '~'
        else -> return null
    }
    val count = trimmedStart.takeWhile { it == marker }.length
    if (count < 3) return null
    val rest = trimmedStart.substring(count)
    if (marker == '`' && rest.contains('`')) return null
    val lang = rest.trim().substringBefore(' ').substringBefore('\t').lowercase()
    return FenceOpener(marker = marker, length = count, lang = lang)
}

/** A closing fence is a line of at least [minLength] matching fence markers and nothing else. */
internal fun isClosingFence(
    line: String,
    marker: Char = '`',
    minLength: Int = 3,
): Boolean {
    val token = line.trim()
    return token.length >= minLength && token.all { it == marker }
}

internal fun fenceLang(opener: String): String =
    parseFenceOpener(opener)?.lang
        ?: opener.trim().trimStart('`', '~').trim().substringBefore(' ').substringBefore('\t').lowercase()

/** Tags are scanned once per line, without copying the accumulated prefix. */
private val htmlBlockTag = Regex("""^\s*<(?:!doctype\s+html|([a-z][a-z0-9]*))\b""", RegexOption.IGNORE_CASE)
private val htmlTagName = Regex("""^<\s*(/?)\s*([a-z][a-z0-9]*)\b""", RegexOption.IGNORE_CASE)
private val htmlBlockTags = setOf("html", "head", "body", "style", "script", "svg", "canvas", "form", "details", "p", "div", "ul", "ol", "li", "table", "blockquote", "pre", "section", "article", "header", "footer", "main", "h1", "h2", "h3", "h4", "h5", "h6", "img", "hr")

private fun takeHtmlBlock(lines: List<String>, start: Int): Pair<String, Int>? {
    val first = lines[start].trimStart()
    val opening = htmlBlockTag.find(first) ?: return null
    val tag = opening.groupValues[1].lowercase().ifEmpty { "html" }
    if (tag !in htmlBlockTags) return null
    var depth = 0
    var sawRoot = false
    var end = start
    var inTag = false
    var quote: Char? = null
    var comment = false
    var rawTextTag: String? = null
    val token = StringBuilder()
    while (end < lines.size) {
        val line = lines[end]
        if (end > start && !inTag && rawTextTag == null && parseFenceOpener(line) != null) break
        for (index in line.indices) {
            val char = line[index]
            if (!inTag) {
                if (char != '<' || (rawTextTag != null && !line.regionMatches(index, "</$rawTextTag", 0, rawTextTag!!.length + 2, true))) continue
                inTag = true
                token.clear()
            }
            token.append(char)
            if (token.length == 4 && token.toString() == "<!--") comment = true
            if (comment) {
                if (token.length >= 3 && token[token.length - 3] == '-' && token[token.length - 2] == '-' && char == '>') {
                    inTag = false; comment = false
                }
                continue
            }
            if (quote != null) {
                if (char == quote) quote = null
                continue
            }
            if (char == '\'' || char == '"') { quote = char; continue }
            if (char != '>') continue
            val value = token.toString()
            val match = htmlTagName.find(value)
            if (match != null) {
                val name = match.groupValues[2].lowercase()
                val closing = match.groupValues[1].isNotEmpty()
                if (name == tag) {
                    if (closing) depth-- else {
                        sawRoot = true; depth++
                        if (tag in setOf("img", "hr") || value.endsWith("/>")) depth--
                    }
                }
                if (name in setOf("script", "style")) rawTextTag = if (closing) null else name
            }
            inTag = false
        }
        end++
        if (sawRoot && depth <= 0) break
        if (inTag) token.append('\n')
    }
    // HTML5 tree repair keeps incomplete streaming blocks in the same rendering branch.
    return lines.subList(start, end).joinToString("\n") to end
}

internal data class StreamingMarkdownSplit(
    val stablePrefix: String,
    val activeTail: String,
)

private val streamingHeadingRegex = Regex("""^(#{1,6})\s+(.*)$""")

/**
 * Single-pass line scanner that partitions streaming Markdown into a committed
 * [stablePrefix] (closed headings, blank-line-terminated blocks, closed fences,
 * closed display math, closed HTML blocks, and blank-line-terminated tables)
 * and the still-growing [activeTail].
 */
internal fun splitMarkdownStreamingContent(source: String): StreamingMarkdownSplit {
    if (source.isEmpty()) return StreamingMarkdownSplit("", "")
    val normalized = if ('\r' in source) source.replace("\r\n", "\n") else source

    var commitEnd = 0
    var fenceChar: Char? = null
    var fenceLen = 0
    var inMath = false
    var inTable = false
    var pendingTable = false
    var inParagraph = false

    var inHtml = false
    var htmlTag = ""
    var htmlDepth = 0
    var htmlSawRoot = false
    var htmlInTag = false
    var htmlQuote: Char? = null
    var htmlComment = false
    var htmlRawTextTag: String? = null
    val htmlToken = StringBuilder()

    fun resetHtml() {
        inHtml = false
        htmlTag = ""
        htmlDepth = 0
        htmlSawRoot = false
        htmlInTag = false
        htmlQuote = null
        htmlComment = false
        htmlRawTextTag = null
        htmlToken.clear()
    }

    fun scanHtmlLine(line: String) {
        for (index in line.indices) {
            val char = line[index]
            if (!htmlInTag) {
                if (
                    char != '<' ||
                    (htmlRawTextTag != null && !line.regionMatches(index, "</$htmlRawTextTag", 0, htmlRawTextTag!!.length + 2, true))
                ) {
                    continue
                }
                htmlInTag = true
                htmlToken.clear()
            }
            htmlToken.append(char)
            if (htmlToken.length == 4 && htmlToken.toString() == "<!--") htmlComment = true
            if (htmlComment) {
                if (htmlToken.length >= 3 && htmlToken[htmlToken.length - 3] == '-' && htmlToken[htmlToken.length - 2] == '-' && char == '>') {
                    htmlInTag = false
                    htmlComment = false
                }
                continue
            }
            if (htmlQuote != null) {
                if (char == htmlQuote) htmlQuote = null
                continue
            }
            if (char == '\'' || char == '"') {
                htmlQuote = char
                continue
            }
            if (char != '>') continue
            val value = htmlToken.toString()
            val match = htmlTagName.find(value)
            if (match != null) {
                val name = match.groupValues[2].lowercase()
                val closing = match.groupValues[1].isNotEmpty()
                if (name == htmlTag) {
                    if (closing) {
                        htmlDepth--
                    } else {
                        htmlSawRoot = true
                        htmlDepth++
                        if (htmlTag in setOf("img", "hr") || value.endsWith("/>")) htmlDepth--
                    }
                }
                if (name in setOf("script", "style")) {
                    htmlRawTextTag = if (closing) null else name
                }
            }
            htmlInTag = false
        }
        if (htmlInTag) htmlToken.append('\n')
    }

    var pos = 0
    while (pos < normalized.length) {
        val nl = normalized.indexOf('\n', pos)
        val hasNewline = nl >= 0
        val contentEnd = if (hasNewline) nl else normalized.length
        val lineEnd = if (hasNewline) nl + 1 else normalized.length
        val line = normalized.substring(pos, contentEnd)
        pos = lineEnd

        val activeFenceMarker = fenceChar
        if (activeFenceMarker != null) {
            if (isClosingFence(line, activeFenceMarker, fenceLen)) {
                fenceChar = null
                fenceLen = 0
                commitEnd = lineEnd
            }
            continue
        }

        if (inMath) {
            if (line.trimEnd().endsWith("$$")) {
                inMath = false
                commitEnd = lineEnd
            }
            continue
        }

        if (inHtml) {
            if (!htmlInTag && htmlRawTextTag == null && parseFenceOpener(line) != null) {
                resetHtml()
            } else {
                scanHtmlLine(line)
                if (htmlSawRoot && htmlDepth <= 0) {
                    resetHtml()
                    commitEnd = lineEnd
                }
                continue
            }
        }

        if (line.isBlank()) {
            inTable = false
            pendingTable = false
            inParagraph = false
            commitEnd = lineEnd
            continue
        }

        if (pendingTable) {
            if (isTableSeparator(line)) {
                pendingTable = false
                inTable = true
                continue
            }
            pendingTable = false
            inParagraph = true
        } else if (inTable) {
            if (hasTableDelimiterCandidate(line)) {
                continue
            }
            inTable = false
            inParagraph = true
        }

        val trimmedStart = line.trimStart()
        val opener = parseFenceOpener(line)
        if (opener != null) {
            inParagraph = false
            fenceChar = opener.marker
            fenceLen = opener.length
            continue
        }

        if (trimmedStart.startsWith("$$")) {
            inParagraph = false
            val afterOpener = trimmedStart.substring(2)
            if (afterOpener.contains("$$")) {
                if (hasNewline) commitEnd = lineEnd
            } else {
                inMath = true
            }
            continue
        }

        if (!inParagraph && trimmedStart.startsWith("<")) {
            val opening = htmlBlockTag.find(trimmedStart)
            if (opening != null) {
                val matchedTag = opening.groupValues.getOrNull(1)?.lowercase().orEmpty()
                if (matchedTag.isEmpty()) {
                    // <!doctype html> line without an <html> tag on the same line should not lock the rest of the stream.
                    val hasHtmlTagOnSameLine = trimmedStart.substring(opening.range.last + 1).contains("<html", ignoreCase = true)
                    if (!hasHtmlTagOnSameLine) {
                        if (hasNewline) commitEnd = lineEnd
                        continue
                    }
                }
                val tag = matchedTag.ifEmpty { "html" }
                if (tag in htmlBlockTags) {
                    resetHtml()
                    inHtml = true
                    htmlTag = tag
                    scanHtmlLine(line)
                    if (htmlSawRoot && htmlDepth <= 0) {
                        resetHtml()
                        commitEnd = lineEnd
                    }
                    continue
                }
            }
        }

        if (streamingHeadingRegex.matches(line.trimEnd())) {
            inParagraph = false
            if (hasNewline) commitEnd = lineEnd
            continue
        }

        if (!inParagraph && isThematicBreak(line)) {
            if (hasNewline) commitEnd = lineEnd
            continue
        }

        if (!inParagraph && hasTableDelimiterCandidate(line)) {
            pendingTable = true
            continue
        }

        inParagraph = true
    }

    return StreamingMarkdownSplit(
        stablePrefix = normalized.substring(0, commitEnd),
        activeTail = normalized.substring(commitEnd),
    )
}