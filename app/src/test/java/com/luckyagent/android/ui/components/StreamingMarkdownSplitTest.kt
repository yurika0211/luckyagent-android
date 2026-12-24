package com.luckyagent.android.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class StreamingMarkdownSplitTest {
    @Test
    fun splitsClosedHeadingsAndBlankLineParagraphs() {
        val split = splitMarkdownStreamingContent("# Title\n\nFirst paragraph\n\nGrowing line")
        assertEquals("# Title\n\nFirst paragraph\n\n", split.stablePrefix)
        assertEquals("Growing line", split.activeTail)
    }

    @Test
    fun holdsOpenHeadingWithoutNewlineInActiveTail() {
        val openHeading = splitMarkdownStreamingContent("# Still typing")
        assertEquals("", openHeading.stablePrefix)
        assertEquals("# Still typing", openHeading.activeTail)

        val closedHeading = splitMarkdownStreamingContent("# Done\nNext")
        assertEquals("# Done\n", closedHeading.stablePrefix)
        assertEquals("Next", closedHeading.activeTail)
    }

    @Test
    fun tracksBacktickTildeAndNestedFourCharCodeFences() {
        val openFence = splitMarkdownStreamingContent("Intro\n\n```kotlin\nval x = 1\n")
        assertEquals("Intro\n\n", openFence.stablePrefix)
        assertEquals("```kotlin\nval x = 1\n", openFence.activeTail)

        val closedBacktick = splitMarkdownStreamingContent("```kotlin\nval x = 1\n```   \nAfter")
        assertEquals("```kotlin\nval x = 1\n```   \n", closedBacktick.stablePrefix)
        assertEquals("After", closedBacktick.activeTail)

        val closedTilde = splitMarkdownStreamingContent("~~~python\nline 1\n\nline 2\n~~~\nTail")
        assertEquals("~~~python\nline 1\n\nline 2\n~~~\n", closedTilde.stablePrefix)
        assertEquals("Tail", closedTilde.activeTail)

        val fourBackticks = splitMarkdownStreamingContent("````markdown\n```\ninner\n```\n````\nDone")
        assertEquals("````markdown\n```\ninner\n```\n````\n", fourBackticks.stablePrefix)
        assertEquals("Done", fourBackticks.activeTail)

        // Round-trip parity with splitMarkdownBlocks for ~~~ and 4-char nested fences
        assertEquals(
            listOf(MdBlock.Code("line 1\n\nline 2", "python")),
            splitMarkdownBlocks(closedTilde.stablePrefix),
        )
        assertEquals(
            listOf(MdBlock.Code("```\ninner\n```", "markdown")),
            splitMarkdownBlocks(fourBackticks.stablePrefix),
        )
    }

    @Test
    fun tracksDisplayMathEdgeCasesAndHtmlDoctypeWithoutHtmlRoot() {
        val openMath = splitMarkdownStreamingContent("$$\na + b\n\nc + d")
        assertEquals("", openMath.stablePrefix)
        assertEquals("$$\na + b\n\nc + d", openMath.activeTail)

        val singleLineMathPlusTrailing = splitMarkdownStreamingContent("$$ x^2 $$ and trailing\nNext")
        assertEquals("$$ x^2 $$ and trailing\n", singleLineMathPlusTrailing.stablePrefix)
        assertEquals("Next", singleLineMathPlusTrailing.activeTail)

        val emptyDoubleDollar = splitMarkdownStreamingContent("$$ $$\nNext")
        assertEquals("$$ $$\n", emptyDoubleDollar.stablePrefix)
        assertEquals("Next", emptyDoubleDollar.activeTail)

        val doctypeWithoutHtml = splitMarkdownStreamingContent("<!doctype html>\n<div>\n<p>hi</p>\n</div>\nNext")
        assertEquals("<!doctype html>\n<div>\n<p>hi</p>\n</div>\n", doctypeWithoutHtml.stablePrefix)
        assertEquals("Next", doctypeWithoutHtml.activeTail)
    }

    @Test
    fun normalizesCrlfAndNeverCommitsIncompleteOrUnterminatedTableWithoutBlankLine() {
        val crlf = splitMarkdownStreamingContent("# Title\r\n\r\nBody\r\n\r\nTail")
        assertEquals("# Title\n\nBody\n\n", crlf.stablePrefix)
        assertEquals("Tail", crlf.activeTail)

        val headerOnly = splitMarkdownStreamingContent("| Name | Value |\n")
        assertEquals("", headerOnly.stablePrefix)
        assertEquals("| Name | Value |\n", headerOnly.activeTail)

        val unterminatedTable = splitMarkdownStreamingContent("| Name | Value |\n| --- | --- |\n| a | 1 |")
        assertEquals("", unterminatedTable.stablePrefix)
        assertEquals("| Name | Value |\n| --- | --- |\n| a | 1 |", unterminatedTable.activeTail)

        val terminatedTable = splitMarkdownStreamingContent("| Name | Value |\n| --- | --- |\n| a | 1 |\n\nAfter")
        assertEquals("| Name | Value |\n| --- | --- |\n| a | 1 |\n\n", terminatedTable.stablePrefix)
        assertEquals("After", terminatedTable.activeTail)
    }
}