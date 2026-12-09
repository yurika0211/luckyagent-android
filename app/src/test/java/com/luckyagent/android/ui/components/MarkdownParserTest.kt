package com.luckyagent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

private const val Issue136Table = """
| 类型 | 进程数 | RSS |
|---|---|---|
| claude | 15 | 2271 MB |
| python（uvicorn 测试服务） | 6 | 844 MB |
| grok | 9 | 815 MB |
| gopls | 4 | 393 MB |
| pi | 3 | 388 MB |
| fish（各 pane 的 shell） | 26 | 181 MB |
| codex | 1 | 141 MB |
| devin | 2 | 93 MB |
| 其余（mojoreviewer、cloudflared、noema、estuary-rag、herdr 本体等） | — | 约 255 MB |
"""

class MarkdownParserTest {
    @Test
    fun cjkTableColumnIsWiderThanALatinLengthEstimate() {
        val table = table(Issue136Table.trim())
        val cell = "其余（mojoreviewer、cloudflared、noema、estuary-rag、herdr 本体等）"
        val units = markdownTableDisplayUnits(cell)
        val width = markdownTableColumnWidthDp(table.rows, 0)

        assertEquals(10, table.rows.size)
        assertTrue(units >= cell.length * 2 - cell.count { it.code in 0x20..0x7E })
        assertTrue(units > cell.length)
        assertEquals(units * 8 + 16, width)
        assertTrue(width > 280)
        assertTrue(width >= markdownTableDisplayUnits("python（uvicorn 测试服务）") * 8 + 16)
        assertTrue(width >= markdownTableDisplayUnits("fish（各 pane 的 shell）") * 8 + 16)
    }

    @Test
    fun parsesTwoColumnTableWithHeaderAndBody() {
        val table = table("| Name | Count |\n| --- | --- |\n| apples | 2 |\n| pears | 3 |")

        assertEquals(
            listOf(
                listOf("Name", "Count"),
                listOf("apples", "2"),
                listOf("pears", "3"),
            ),
            table.rows,
        )
    }

    @Test
    fun preservesLeftCenterAndRightAlignment() {
        val table = table("| Left | Centre | Right |\n| :--- | :---: | ---: |")

        assertEquals(
            listOf(TableAlignment.LEFT, TableAlignment.CENTER, TableAlignment.RIGHT),
            table.alignments,
        )
    }

    @Test
    fun keepsEmptyCellsAndNormalizesShortBodyRows() {
        val table = table("| A | B | C |\n| --- | --- | --- |\n| value |  |\n| extra | two | three | ignored |")

        assertEquals(listOf("value", "", ""), table.rows[1])
        assertEquals(listOf("extra", "two", "three"), table.rows[2])
    }

    @Test
    fun escapedPipeStaysInsideCellAndIsUnescaped() {
        val table = table("| A | B |\n| --- | --- |\n| left \\| right | ok |")

        assertEquals(listOf("left | right", "ok"), table.rows[1])
    }

    @Test
    fun codeSpanPipeStaysInsideCell() {
        val table = table("| Syntax | Meaning |\n| --- | --- |\n| `a|b` | literal |")

        assertEquals(listOf("`a|b`", "literal"), table.rows[1])
    }

    @Test
    fun linkDestinationPipeStaysInsideCell() {
        val table = table("| Link | Label |\n| --- | --- |\n| [query](https://example.test/a|b) | docs |")

        assertEquals(listOf("[query](https://example.test/a|b)", "docs"), table.rows[1])
    }

    @Test
    fun supportsExplicitOneColumnTable() {
        val table = table("| Value |\n| --- |\n| one |\n| two |")

        assertEquals(1, table.alignments.size)
        assertEquals(listOf(listOf("Value"), listOf("one"), listOf("two")), table.rows)
    }

    @Test
    fun treatsSetextLookingOneColumnTextAsParagraphThenRule() {
        val blocks = splitMarkdownBlocks("Value\n---")

        assertTrue(blocks[0] is MdBlock.Paragraph)
        assertEquals("Value", (blocks[0] as MdBlock.Paragraph).text)
        assertTrue(blocks[1] is MdBlock.Rule)
    }

    @Test
    fun mismatchedDelimiterColumnsFallBackWithoutCrashing() {
        val blocks = splitMarkdownBlocks("| A | B |\n| --- |")

        assertTrue(blocks.single() is MdBlock.Paragraph)
    }

    @Test
    fun hidesIncompleteTableDuringStreamingUntilSeparatorIsComplete() {
        val blocks = splitMarkdownBlocks("| A | B |\n| ---", hideIncompleteTables = true)

        assertTrue(blocks.any { it is MdBlock.IncompleteTable })
        assertTrue(blocks.none { it is MdBlock.Paragraph && it.text.contains("| A |") })
    }

    @Test
    fun hidesHeaderWithTrailingNewlineWhileStreaming() {
        val blocks = splitMarkdownBlocks("| A | B |\n", hideIncompleteTables = true)

        assertTrue(blocks.any { it is MdBlock.IncompleteTable })
        assertTrue(blocks.none { it is MdBlock.Paragraph })
    }

    @Test
    fun keepsExistingMarkdownBlockTypesWorking() {
        val blocks = splitMarkdownBlocks(
            "# Heading\n\n**bold** and *italic* [link](https://example.test)\n\n- item\n\n```\ncode\n```",
        )

        assertTrue(blocks.any { it is MdBlock.Heading })
        assertTrue(blocks.any { it is MdBlock.Paragraph && it.text.contains("**bold**") })
        assertTrue(blocks.any { it is MdBlock.ListItem })
        assertTrue(blocks.any { it is MdBlock.Code && it.body == "code" })
    }

    @Test
    fun cachesCompletedMarkdownBySourceAndStreamingMode() {
        val source = "# Heading\n\n**body**"

        val first = MarkdownParseCache.getOrParse(source, streaming = false)

        assertSame(first, MarkdownParseCache.getOrParse(source, streaming = false))
        assertNotSame(first, MarkdownParseCache.getOrParse(source, streaming = true))
    }

    @Test
    fun parsesHeadingLevelsFourThroughSix() {
        val headings = splitMarkdownBlocks("#### Four\n##### Five\n###### Six")
            .map { it as MdBlock.Heading }

        assertEquals(listOf(4, 5, 6), headings.map { it.level })
        assertEquals(listOf("Four", "Five", "Six"), headings.map { it.text })
    }

    @Test
    fun thematicBreakBecomesARule() {
        val blocks = splitMarkdownBlocks("before\n\n---\n\nafter")

        assertTrue(blocks[1] is MdBlock.Rule)
        assertEquals("before", (blocks[0] as MdBlock.Paragraph).text)
        assertEquals("after", (blocks[2] as MdBlock.Paragraph).text)
    }

    @Test
    fun spacedDashesAndStarsAreRules() {
        assertTrue(isThematicBreak("- - -"))
        assertTrue(isThematicBreak("***"))
        assertTrue(!isThematicBreak("--"))
    }

    @Test
    fun displayMathIsItsOwnBlock() {
        val block = splitMarkdownBlocks("$$\\frac{a}{b}$$").single() as MdBlock.Math

        assertEquals("\\frac{a}{b}", block.latex)
        assertTrue(block.display)
    }

    @Test
    fun multilineDisplayMathKeepsTheBody() {
        val block = splitMarkdownBlocks("$$\n\\sum_i x_i\n$$").single() as MdBlock.Math

        assertTrue(block.display)
        assertTrue(block.latex.contains("\\sum_i x_i"))
    }

    @Test
    fun displayMathKeepsBlankLinesInsideOneBlockBetweenParagraphs() {
        val body = "\\frac{1}{2}\n\n+\\frac{1}{3}"
        val blocks = splitMarkdownBlocks("before\n\n$$\n$body\n$$\n\nafter")

        assertEquals(3, blocks.size)
        assertEquals("before", (blocks[0] as MdBlock.Paragraph).text)
        val math = blocks[1] as MdBlock.Math
        assertEquals(body, math.latex)
        assertTrue(math.display)
        assertEquals("after", (blocks[2] as MdBlock.Paragraph).text)
    }

    @Test
    fun inlineDisplayStyleStaysInsideTheParagraph() {
        val paragraph = splitMarkdownBlocks("area is $\\displaystyle \\frac{a}{b}$ here").single() as MdBlock.Paragraph

        assertTrue(paragraph.text.contains("\\displaystyle"))
    }

    @Test
    fun parsesOrderedListItemWithItsNumber() {
        val item = splitMarkdownBlocks("1. first").single() as MdBlock.ListItem

        assertEquals("first", item.text)
        assertEquals("1.", item.marker)
    }

    private fun table(markdown: String): MdBlock.Table {
        val table = splitMarkdownBlocks(markdown).single() as? MdBlock.Table
        return table ?: error("Expected a table block: $markdown")
    }

    @Test
    fun fenceKeepsItsLanguage() {
        val code = splitMarkdownBlocks("```kotlin title\nval x = 1\n```").single() as MdBlock.Code

        assertEquals("kotlin", code.lang)
        assertEquals("val x = 1", code.body)
    }

    @Test
    fun fenceWithoutLanguageHasEmptyLang() {
        val code = splitMarkdownBlocks("```\nplain\n```").single() as MdBlock.Code

        assertEquals("", code.lang)
    }

    @Test
    fun mermaidFenceBecomesAMermaidBlock() {
        val block = splitMarkdownBlocks("```mermaid\nflowchart LR\n  A-->B\n```").single() as MdBlock.Mermaid

        assertTrue(block.source.contains("A-->B"))
    }

    @Test
    fun unclosedMermaidFenceStaysSource() {
        val block = splitMarkdownBlocks("```mermaid\nflowchart LR").single() as MdBlock.Code

        assertEquals("mermaid", block.lang)
    }

    @Test
    fun htmlFenceBecomesAnHtmlBlock() {
        val block = splitMarkdownBlocks("```html\n<b>bold</b>\n```").single() as MdBlock.Html

        assertTrue(block.source.contains("<b>bold</b>"))
    }

    @Test
    fun detailsBlockIsHtml() {
        val block = splitMarkdownBlocks("<details><summary>more</summary>\nbody\n</details>").single()

        assertTrue(block is MdBlock.Html)
    }

    @Test
    fun inlineHtmlStaysInTheParagraph() {
        val block = splitMarkdownBlocks("this is <b>bold</b> text").single() as MdBlock.Paragraph

        assertTrue(block.text.contains("<b>bold</b>"))
    }

    @Test
    fun adjacentFencesRemainSeparate() {
        val blocks = splitMarkdownBlocks("```mermaid\nflowchart LR\n  A-->B\n```\n```kotlin\nval x = 1\n```")

        val first = blocks[0] as MdBlock.Mermaid
        assertTrue(first.source.contains("A-->B"))
        assertEquals("kotlin", (blocks[1] as MdBlock.Code).lang)
        assertEquals("val x = 1", (blocks[1] as MdBlock.Code).body)
    }

    @Test
    fun mermaidFenceKeepsOnlyItsOwnBody() {
        val block = splitMarkdownBlocks("```mermaid\nflowchart LR\n  A-->B\n```\n\nafter").first() as MdBlock.Mermaid

        assertEquals("flowchart LR\n  A-->B", block.source.trim())
    }

    @Test
    fun closedCodeFenceKeepsBlankLinesAndHtmlLiteralsInsideOneBlock() {
        val body = "val before = 1\n\nval markup = \"<b>literal</b>\"\n\nval after = 2"
        val blocks = splitMarkdownBlocks("before\n\n```kotlin\n$body\n```\n\nafter")

        assertEquals(3, blocks.size)
        assertEquals("before", (blocks[0] as MdBlock.Paragraph).text)
        val code = blocks[1] as MdBlock.Code
        assertEquals("kotlin", code.lang)
        assertEquals(body, code.body)
        assertEquals("after", (blocks[2] as MdBlock.Paragraph).text)
    }

    @Test
    fun closedMermaidFenceKeepsBlankLinesInsideOneDiagram() {
        val body = "flowchart LR\n  A-->B\n\n  B-->C"
        val blocks = splitMarkdownBlocks("before\n\n```mermaid\n$body\n```\n\nafter")

        assertEquals(3, blocks.size)
        assertEquals("before", (blocks[0] as MdBlock.Paragraph).text)
        assertEquals(body, (blocks[1] as MdBlock.Mermaid).source)
        assertEquals("after", (blocks[2] as MdBlock.Paragraph).text)
    }

    @Test
    fun closedHtmlFenceKeepsBlankLinesInsideOnePreview() {
        val body = "<svg>\n\n<circle cx=\"10\" cy=\"10\" r=\"5\"/>\n</svg>"
        val blocks = splitMarkdownBlocks("before\n\n```html\n$body\n```\n\nafter")

        assertEquals(3, blocks.size)
        assertEquals("before", (blocks[0] as MdBlock.Paragraph).text)
        val html = blocks[1] as MdBlock.Html
        assertEquals(body, html.source)
        assertTrue(html.showPreview)
        assertEquals("after", (blocks[2] as MdBlock.Paragraph).text)
    }

    @Test
    fun unclosedFencesKeepTheirEntireBodyIncludingBlankLinesAsCode() {
        val bodies = mapOf(
            "kotlin" to "first()\n\nsecond()",
            "mermaid" to "flowchart LR\n  A-->B\n\n  B-->C",
            "html" to "<div>\n\n<p>unfinished preview</p>",
        )

        for ((language, body) in bodies) {
            val blocks = splitMarkdownBlocks("before\n\n```$language\n$body")

            assertEquals(2, blocks.size)
            assertEquals("before", (blocks[0] as MdBlock.Paragraph).text)
            val code = blocks[1] as MdBlock.Code
            assertEquals(language, code.lang)
            assertEquals(body, code.body)
        }
    }

    @Test fun detailsWithBlankLinesAndNestedDetailsStaysOneBlock() {
        val source = "<details><summary>outer</summary>\n\n<details>\n<summary>inner</summary>\nx\n</details>\n</details >"
        assertEquals(source, (splitMarkdownBlocks(source).single() as MdBlock.Html).source)
    }
    @Test fun incompleteHtmlFenceStaysSourceUntilTheFenceCloses() {
        val block = splitMarkdownBlocks("```html\n<div><p>streaming").single() as MdBlock.Code
        assertEquals("html", block.lang)
        assertTrue(block.body.contains("streaming"))
    }
    @Test fun closedHtmlFencesStaySeparatePreviewBlocks() {
        val blocks = splitMarkdownBlocks("before\n\n```html\n<svg></svg>\n```\n\nmiddle\n\n```html\n<canvas></canvas>\n```\n\nafter")
        assertEquals("before", (blocks[0] as MdBlock.Paragraph).text)
        assertTrue((blocks[1] as MdBlock.Html).showPreview)
        assertTrue((blocks[1] as MdBlock.Html).source.contains("svg"))
        assertEquals("middle", (blocks[2] as MdBlock.Paragraph).text)
        assertTrue((blocks[3] as MdBlock.Html).source.contains("canvas"))
        assertEquals("after", (blocks[4] as MdBlock.Paragraph).text)
    }
    @Test fun completeDocumentHasPreviewRegardlessOfNativeTagSupport() {
        val block = splitMarkdownBlocks("```html\n<!doctype html><html><body><svg></svg></body></html>\n```").single() as MdBlock.Html
        assertTrue(block.showPreview)
    }
    @Test fun unfinishedDetailsDoesNotFlickerBackToParagraph() {
        assertTrue(splitMarkdownBlocks("<details><summary>more</summary>\nbody").single() is MdBlock.Html)
    }
    @Test fun closingTagInsideQuotedAttributeDoesNotCloseBlock() {
        val source = "<div title='</div>'>\n<p>body</p>\n</div>"
        assertEquals(source, (splitMarkdownBlocks(source).single() as MdBlock.Html).source)
    }
    @Test fun longHtmlIsConsumedAsOneBlockIncludingBlankLines() {
        val source = "<p>\n" + "字\n".repeat(15000) + "</p>"
        assertEquals(source, (splitMarkdownBlocks(source).single() as MdBlock.Html).source)
    }
    @Test fun multilineCommentsAndQuotedAttributesDoNotCloseBlocks() {
        val source = "<div title='a\n</div>'>\n<!--\n</div>\n-->\n<p>body</p>\n</div>"
        val blocks = splitMarkdownBlocks(source + "\n\nafter")
        assertEquals(source, (blocks[0] as MdBlock.Html).source)
        assertEquals("after", (blocks[1] as MdBlock.Paragraph).text)
    }

    @Test fun plainReplyDoesNotNeedALiveSurface() {
        val parsed = MarkdownParseCache.parse("just text\n\n- one\n- two", streaming = false)

        assertTrue(parsed.blocks.none(::blockNeedsLiveSurface))
        assertTrue(!parsed.needsLiveSurface)
    }

    @Test fun mermaidFenceNeedsALiveSurface() {
        val parsed = MarkdownParseCache.parse("```mermaid\nflowchart LR\n  A-->B\n```", streaming = false)

        assertTrue(parsed.blocks.single().let(::blockNeedsLiveSurface))
        assertTrue(parsed.needsLiveSurface)
    }

    @Test fun displayMathNeedsALiveSurface() {
        val parsed = MarkdownParseCache.parse("\$\$x^2\$\$", streaming = false)

        assertTrue(parsed.needsLiveSurface)
    }

    @Test fun fencedCodeDoesNotNeedALiveSurface() {
        val parsed = MarkdownParseCache.parse("```kotlin\nval x = 1\n```", streaming = false)

        assertTrue(!parsed.needsLiveSurface)
    }

    @Test fun cachePeekReturnsHitWithoutReparsing() {
        MarkdownParseCache.clearForTest()
        val body = "# Heading\n\nCached markdown paragraph."
        assertEquals(null, MarkdownParseCache.peek(body, streaming = false))
        val parsed = MarkdownParseCache.getOrParse(body, streaming = false)
        assertSame(parsed, MarkdownParseCache.peek(body, streaming = false))
    }

}
