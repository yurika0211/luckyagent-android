package com.luckyagent.android.ui.components

import com.luckyagent.android.data.openui.OpenUiNode
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenUiTreePresentationTest {

    @Test
    fun shouldRenderOuterNodeHeadingSkipsHtmlSandboxes() {
        val htmlNode = OpenUiNode(
            id = "h1",
            type = "Html",
            props = buildJsonObject {
                put("title", "控制台")
                put("caption", "副标题")
                put("html", "<p>ok</p>")
            },
        )
        val widgetNode = OpenUiNode(
            id = "w1",
            type = "WebWidget",
            props = buildJsonObject {
                put("title", "交互面板")
                put("html", "<p>ok</p>")
            },
        )
        assertFalse(shouldRenderOuterNodeHeading(htmlNode))
        assertFalse(shouldRenderOuterNodeHeading(widgetNode))

        listOf("Table", "Chart", "List", "Image", "Actions", "Citation", "Map", "Markdown", "Svg").forEach { type ->
            assertTrue(type, shouldRenderOuterNodeHeading(OpenUiNode(id = "n_$type", type = type)))
        }
    }

    @Test
    fun shouldShowTreeStreamingLabelSuppressesDuplicateLabelForHtmlSandboxes() {
        val table = OpenUiNode(id = "t1", type = "Table")
        val list = OpenUiNode(id = "l1", type = "List")
        val html = OpenUiNode(id = "h1", type = "Html")
        val widget = OpenUiNode(id = "w1", type = "WebWidget")

        assertFalse(shouldShowTreeStreamingLabel(isStreaming = false, nodes = listOf(table)))
        assertFalse(shouldShowTreeStreamingLabel(isStreaming = false, nodes = listOf(html)))
        assertTrue(shouldShowTreeStreamingLabel(isStreaming = true, nodes = emptyList()))
        assertTrue(shouldShowTreeStreamingLabel(isStreaming = true, nodes = listOf(table, list)))
        assertFalse(shouldShowTreeStreamingLabel(isStreaming = true, nodes = listOf(html)))
        assertFalse(shouldShowTreeStreamingLabel(isStreaming = true, nodes = listOf(widget)))
        assertFalse(shouldShowTreeStreamingLabel(isStreaming = true, nodes = listOf(table, html)))
        assertFalse(shouldShowTreeStreamingLabel(isStreaming = true, nodes = listOf(table, widget)))
    }

    @Test
    fun openUiImageFooterTextOmitsAltSourceAndUrlOrPathCredits() {
        val altAndSourceOnly = OpenUiNode(
            id = "img1",
            type = "Image",
            props = buildJsonObject {
                put("src", "/api/v1/artifacts?path=workspace%2Fshot.png")
                put("alt", "截屏描述文本")
                put("source", "https://cdn.example.com/shot.png")
            },
        )
        assertNull(openUiImageFooterText(altAndSourceOnly))

        val filteredCredits = listOf(
            "http://example.com/a.png",
            "https://cdn.example.com/b.jpg",
            "HTTP://EXAMPLE.COM/UPPER.PNG",
            "data:image/png;base64,iVBORw0KGgo=",
            "file:///tmp/photo.png",
            "/api/v1/artifacts?path=workspace%2Fa.png",
            "workspace/reports/chart.png",
            "WORKSPACE/out/fig.png",
            "s3://bucket/chart.png",
        )
        filteredCredits.forEach { rawCredit ->
            val node = OpenUiNode(
                id = "img_filtered",
                type = "Image",
                props = buildJsonObject {
                    put("alt", "不应显示的 alt")
                    put("credit", rawCredit)
                    put("source", "不应显示的 source")
                },
            )
            assertNull("Expected credit to be filtered: $rawCredit", openUiImageFooterText(node))

            val withCaption = OpenUiNode(
                id = "img_caption_only",
                type = "Image",
                props = buildJsonObject {
                    put("alt", "不应显示的 alt")
                    put("caption", "季度营收趋势")
                    put("credit", rawCredit)
                },
            )
            assertEquals("季度营收趋势", openUiImageFooterText(withCaption))
        }
    }

    @Test
    fun openUiImageFooterTextPreservesCaptionAndHumanCreditAndDeduplicates() {
        val captionOnly = OpenUiNode(
            id = "img2",
            type = "Image",
            props = buildJsonObject {
                put("alt", "alt text")
                put("caption", "  产品架构总览  ")
            },
        )
        assertEquals("产品架构总览", openUiImageFooterText(captionOnly))

        val creditOnly = OpenUiNode(
            id = "img3",
            type = "Image",
            props = buildJsonObject {
                put("credit", "NASA / JPL")
            },
        )
        assertEquals("NASA / JPL", openUiImageFooterText(creditOnly))

        val both = OpenUiNode(
            id = "img4",
            type = "Image",
            props = buildJsonObject {
                put("alt", "alt text ignored")
                put("caption", "火星地貌")
                put("credit", "NASA / JPL")
                put("source", "https://nasa.gov/img.png")
            },
        )
        assertEquals("火星地貌 · NASA / JPL", openUiImageFooterText(both))

        val duplicate = OpenUiNode(
            id = "img5",
            type = "Image",
            props = buildJsonObject {
                put("caption", "内部统计图")
                put("credit", "  内部统计图  ")
            },
        )
        assertEquals("内部统计图", openUiImageFooterText(duplicate))
    }
}
