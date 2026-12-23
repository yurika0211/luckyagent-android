package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.AgentMessage
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Covers the M1 task-page and M3 collaboration copy already on screen. */
class TaskAcceptanceTest {
    @Test
    fun attentionAndActiveGroupsMatchTheTaskList() {
        assertTrue("blocked".taskNeedsAttention())
        assertTrue("failed".taskNeedsAttention())
        assertTrue("timeout".taskNeedsAttention())
        assertTrue("error".taskNeedsAttention())
        assertFalse("running".taskNeedsAttention())
        assertTrue("pending".taskIsActive())
        assertTrue("queued".taskIsActive())
        assertTrue("running".taskIsActive())
        assertTrue("in_progress".taskIsActive())
        assertFalse("completed".taskIsActive())
        assertFalse("cancelled".taskIsActive())
    }

    @Test
    fun statusModeAndSourceCopyStayStable() {
        assertEquals("排队中", friendlyTaskStatus("pending"))
        assertEquals("进行中", friendlyTaskStatus("running"))
        assertEquals("需要处理", friendlyTaskStatus("blocked"))
        assertEquals("已完成", friendlyTaskStatus("completed"))
        assertEquals("失败", friendlyTaskStatus("failed"))
        assertEquals("超时", friendlyTaskStatus("timeout"))
        assertEquals("已取消", friendlyTaskStatus("cancelled"))
        assertEquals("并行协作", localizedTaskMode("parallel"))
        assertEquals("分步流水线", localizedTaskMode("pipeline"))
        assertEquals("多轮辩论", localizedTaskMode("debate"))
        assertEquals("助手", localizedTaskSource("tool"))
        assertEquals("网关", localizedTaskSource("gateway"))
        assertEquals("后台", localizedTaskSource("autonomy"))
        assertEquals("协调器", localizedTaskRole("orchestrator"))
        assertEquals("子代理", localizedTaskRole("subagent"))
        assertEquals("执行节点", localizedTaskRole("worker-task"))
    }

    @Test
    fun collaborationCardsUseReadableChineseEventNames() {
        assertEquals("进度更新", localizedAgentMessageType("task_progress"))
        assertEquals("辩论发言", localizedAgentMessageType("debate_turn"))
        assertEquals("任务已创建", localizedEventType("task.created"))
        assertEquals("新增步骤", localizedEventType("task.child_created"))
        assertEquals("任务失败", localizedEventType("task.failed"))
        val summary = agentMessageSummary(
            AgentMessage(
                type = "debate_vote",
                from = "a",
                to = "b",
                payload = mapOf("vote" to JsonPrimitive("approve")),
            ),
        )
        assertEquals("投票：approve", summary)
    }
}
