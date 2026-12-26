package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.openui.OpenUiDelta
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.data.openui.openUiNodeKey
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.components.MdBlock
import com.luckyagent.android.ui.components.deliverableIdentifier
import com.luckyagent.android.ui.util.chatMediaFromAttachmentJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlutterRichMessageTest {
    @Test
    fun zipRejectsDuplicateEventsUntilCompletionButAllowsOtherMessages() {
        val base = "https://host.test"
        val files = chatMediaFromAttachmentJson(
            """{"attachments":[
                {"file_id":"a.pdf","file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2Fa.pdf"},
                {"file_url":"/api/v1/artifacts?path=workspace%2Fdeliverables%2Fb.csv"},
                {"file_id":"c.pdf","file_url":"/api/v1/artifacts?path=uploads%2Fc.pdf"}
            ]}""",
        )
        val first = ChatBubble(id = "a", role = "assistant", content = "", attachments = files)
        val second = first.copy(id = "b")
        val bundles = RichBundleDownloads()
        val completed = mutableListOf<() -> Unit>()
        val download: (List<String>, () -> Unit) -> Unit = { targets, done ->
            assertEquals(listOf("a.pdf", "b.csv"), targets)
            completed += done
        }

        // The host preserves the upload's original file_id. It grants no delivery actions.
        assertEquals("c.pdf", files.last().descriptor.fileId)
        assertNull(deliverableIdentifier(files.last(), base))
        assertEquals(listOf("a.pdf", "b.csv"), bundles.snapshot(first, base)["bundleTargets"])
        bundles.start(first.copy(attachments = files.drop(1)), base, download)
        assertTrue(completed.isEmpty())

        bundles.start(first, base, download)
        bundles.start(first.copy(), base, download)
        assertEquals(1, completed.size)
        assertEquals(true, bundles.snapshot(first, base)["bundleInFlight"])
        assertEquals(false, bundles.snapshot(second, base)["bundleInFlight"])
        bundles.start(second, base, download)
        assertEquals(2, completed.size)
        completed.first().invoke()
        assertEquals(false, bundles.snapshot(first, base)["bundleInFlight"])
        assertEquals(true, bundles.snapshot(second, base)["bundleInFlight"])
        bundles.start(first, base, download)
        assertEquals(3, completed.size)
    }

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

    @Test
    fun mapsHtmlAndWebWidgetToInteractiveDemoPlatformCardAndConvergesActions() {
        val htmlNode = OpenUiNode(id = "h", type = "Html")
        val widgetNode = OpenUiNode(id = "w", type = "WebWidget")
        assertEquals(
            mapOf("index" to 0, "title" to "", "caption" to "", "type" to "platform", "label" to "查看互动演示"),
            htmlNode.richDisplay(0, null, canAct = true),
        )
        assertEquals("查看互动演示", widgetNode.richDisplay(1, null, canAct = true)["label"])

        val actionsNode = OpenUiNode(
            id = "act",
            type = "Actions",
            props = Json.parseToJsonElement(
                """{"variant":"quick_reply","single_use":true,"selected_id":"b","items":[{"id":"a","label":"甲"},{"id":"b","label":"乙"}]}""",
            ).jsonObject,
        )
        val converged = actionsNode.richDisplay(0, selected = null, canAct = true, treeState = "complete", isHistoricalTurn = false, inFlight = false)
        assertEquals(false, converged["enabled"])
        @Suppress("UNCHECKED_CAST")
        val choices = converged["choices"] as List<Map<String, Any>>
        assertEquals(false, choices[0]["selected"])
        assertEquals(true, choices[1]["selected"])

        val historical = actionsNode.copy(
            props = Json.parseToJsonElement("""{"items":[{"id":"a","label":"甲"}]}""").jsonObject,
        ).richDisplay(0, selected = null, canAct = true, treeState = "complete", isHistoricalTurn = true, inFlight = false)
        assertEquals(false, historical["enabled"])

        val bubbles = listOf(
            ChatBubble(id = "u1", role = "user", content = "q1"),
            ChatBubble(id = "a1", role = "assistant", content = "ans1"),
            ChatBubble(id = "u2", role = "user", content = "q2"),
            ChatBubble(id = "a2", role = "assistant", content = "ans2"),
        )
        assertTrue(isHistoricalBubbleTurn(bubbles, "a1"))
        assertFalse(isHistoricalBubbleTurn(bubbles, "a2"))
    }

    @Test
    fun trailingProseAndProcessStepsDoNotLockOpenUiBubbleUntilNextUserOrOpenUiTurn() {
        val tree1 = OpenUiDelta(treeId = "t1", state = "waiting_input", nodes = listOf(OpenUiNode(id = "act1", type = "Actions")))
        val tree2 = OpenUiDelta(treeId = "t2", state = "waiting_input", nodes = listOf(OpenUiNode(id = "act2", type = "Actions")))

        val withTrailingProse = listOf(
            ChatBubble(id = "u1", role = "user", content = "q1"),
            ChatBubble(id = "a1", role = "assistant", content = "", openUi = tree1),
            ChatBubble(id = "r1", role = "reasoning", content = "thinking"),
            ChatBubble(id = "a2", role = "assistant", content = "补充说明"),
        )
        assertFalse(isHistoricalBubbleTurn(withTrailingProse, "a1"))
        assertTrue(historicalOpenUiBubbleIds(withTrailingProse).isEmpty())

        val withNextOpenUi = withTrailingProse + ChatBubble(id = "a3", role = "assistant", content = "", openUi = tree2)
        assertTrue(isHistoricalBubbleTurn(withNextOpenUi, "a1"))
        assertFalse(isHistoricalBubbleTurn(withNextOpenUi, "a3"))
        assertEquals(setOf("a1"), historicalOpenUiBubbleIds(withNextOpenUi))
    }

    @Test
    fun richChoicesHandlesNullsFallbackIdsAndNodeScopedSelection() {
        val node = OpenUiNode(
            id = "pick",
            type = "Actions",
            props = Json.parseToJsonElement(
                """{"items":[{"id":null,"label":"甲","detail":{"nested":1}},{"label":"乙"}]}""",
            ).jsonObject,
        )
        assertEquals(
            listOf(
                RichChoice("pick:0", "甲", ""),
                RichChoice("pick:1", "乙", ""),
            ),
            node.richChoices(),
        )
        val key = openUiNodeKey("t1", "pick")
        val display = node.richDisplay(
            index = 0,
            selected = mapOf(key to "pick:1")[key],
            canAct = true,
            treeState = "waiting_input",
        )
        @Suppress("UNCHECKED_CAST")
        val choices = display["choices"] as List<Map<String, Any>>
        assertEquals(false, choices[0]["selected"])
        assertEquals(true, choices[1]["selected"])
    }
}
