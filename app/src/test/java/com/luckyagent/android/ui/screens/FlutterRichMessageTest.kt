package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.ui.components.MdBlock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlutterRichMessageTest {
    @Test
    fun reusesNativeBlockParsingForTablesAndSpecialPreviews() {
        val source = """
            # 结果
            | 进度 | 状态 |
            | ---- | ---- |
            | 100% | 完成 |

            ```mermaid
            flowchart TD
            A --> B
            ```
        """.trimIndent()
        val parsed = requireNotNull(richMarkdownBlocks(source))
        assertTrue(parsed.any { it is MdBlock.Table })
        assertEquals("heading", richMarkdownDisplay(parsed.first())?.get("type"))
        val diagram = parsed.single { it is MdBlock.Mermaid }
        assertEquals(mapOf("type" to "platform", "label" to "流程图"), richMarkdownDisplay(diagram))
        assertNull(richMarkdownBlocks("x".repeat(100 * 1024)))
    }

    @Test
    fun keepsServerActionIdentifiersWithoutAcceptingUnrelatedNodes() {
        val props = Json.parseToJsonElement(
            """{"items":[{"id":"publish","label":"继续","detail":"提交发布计划"},{"id":""},42]}""",
        ).jsonObject
        val node = OpenUiNode(id = "node", type = "Actions", props = props)
        assertEquals(listOf(RichChoice("publish", "继续", "提交发布计划")), node.richChoices())
        assertTrue(node.copy(type = "List").richChoices().isEmpty())
    }
}
