package com.luckyagent.android.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.luckyagent.android.data.api.RuntimeSession
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.canCreateSessionInGroup
import com.luckyagent.android.ui.sessionGroups

internal fun sessionDrawerGroups(state: AppUiState): List<Map<String, Any>> =
    sessionGroups(state.sessions).map { group ->
        mapOf(
            "key" to group.key,
            "name" to group.name,
            "canCreate" to canCreateSessionInGroup(group.name),
            "rows" to group.sessions.map { session ->
                val selected = session.id == state.settings.sessionId
                val row = sessionDrawerRowContent(
                    session,
                    draftSummary = state.draftPreviews[session.id],
                    unread = !selected && (session.messageCount ?: 0) > 0 && session.id !in state.readSessionIds,
                )
                mapOf(
                    "id" to row.id,
                    "title" to row.title,
                    "summary" to row.summary,
                    "meta" to row.meta,
                    "pinned" to row.pinned,
                    "unread" to row.unread,
                    "selected" to selected,
                    "working" to (row.id in state.workingSessionIds),
                )
            },
        )
    }

@Composable
internal fun FlutterSessions(
    state: AppUiState,
    onSelect: (String) -> Unit,
    onCreate: () -> Unit,
    onCreateInGroup: (String) -> Unit,
    onQueryChange: (String) -> Unit,
    onLongPress: (RuntimeSession) -> Unit,
    onRefresh: () -> Unit,
    onFallback: () -> Unit,
    modifier: Modifier,
    isCurrent: () -> Boolean,
) {
    // Streaming tokens should not rebuild the full session list.
    val groups = remember(
        state.sessions, state.settings.sessionId, state.draftPreviews,
        state.readSessionIds, state.workingSessionIds,
    ) { sessionDrawerGroups(state) }
    FlutterTaskHost(
        snapshot = mapOf(
            "page" to "sessions",
            "query" to state.sessionQuery,
            "loading" to state.sessionsLoading,
            "error" to state.sessionsError.orEmpty(),
            "offline" to state.showingOfflineCache,
            "groups" to groups,
        ),
        onOpenResult = {},
        onFallback = onFallback,
        modifier = modifier,
        onAction = action@{ name, value ->
            if (!isCurrent()) return@action
            when (name) {
                "query" -> onQueryChange(value)
                "search" -> {
                    onQueryChange(value)
                    onRefresh()
                }
                "create" -> onCreate()
                "createInGroup" -> groups.firstOrNull {
                    it["key"] == value && it["canCreate"] == true
                }?.let { onCreateInGroup(it["name"] as String) }
                "select", "manage" -> state.sessions.firstOrNull {
                    it.id == value && value.isNotBlank()
                }?.let { if (name == "select") onSelect(it.id) else onLongPress(it) }
            }
        },
    )
}
