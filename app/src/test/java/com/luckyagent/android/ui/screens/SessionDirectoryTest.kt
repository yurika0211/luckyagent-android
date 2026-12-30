package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.api.RuntimeSession
import com.luckyagent.android.data.cache.SessionCachePolicy
import com.luckyagent.android.ui.AppUiState
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class SessionDirectoryTest {
    @Test fun pinnedSessionsRemainInTheirProjectAndServiceRolesStaySeparate() {
        val main = RuntimeSession("main", pinned = true)
        val assigned = RuntimeSession("note", project = "Worker", pinned = true)
        val worker = RuntimeSession("job", project = "Worker", agentRole = "worker-task")
        val delegated = RuntimeSession("sub", agentRole = "subagent:1", pinned = true)
        val rows = listOf(main, assigned, delegated, worker)
        assertEquals(mapOf("Worker" to listOf(assigned)), projectSessions(rows))
        val sections = historyGroups(rows, "main", LocalDate.parse("2026-12-30"), ZoneId.of("UTC"))
        assertEquals(listOf("置顶", "委托任务", "后台节点"), sections.keys.toList())
        assertEquals(listOf(assigned, delegated, worker), sections.values.flatten())
    }

    @Test fun dateBoundariesUseLocalTimeInsteadOfTruncatingTheUtcString() {
        val times = listOf("2026-12-29T16:01:00Z", "2026-12-22T16:00:00Z", "2026-12-22T15:59:59Z")
        val rows = times.mapIndexed { i, stamp -> RuntimeSession("record$i", updatedAt = stamp) }
        val groups = historyGroups(rows, null, LocalDate.parse("2026-12-30"), ZoneId.of("Asia/Shanghai"))
        assertEquals(listOf("今天", "过去七天", "更早"), groups.keys.toList())
        assertEquals(rows, groups.values.flatten())
    }

    @Test fun idleReadReceiptIsQuietButCachedRefreshFailureRemainsVisible() {
        val idle = AppUiState(activityLine = "已读到这轮对话")
        assertNull(composerNotice(idle))
        assertEquals(SessionCachePolicy.OFFLINE_LABEL, composerNotice(idle.copy(showingOfflineCache = true)))
        assertEquals(SessionCachePolicy.REFRESH_FAILED_LABEL,
            composerNotice(idle.copy(showingOfflineCache = true, activityLine = SessionCachePolicy.REFRESH_FAILED_LABEL)))
    }
}