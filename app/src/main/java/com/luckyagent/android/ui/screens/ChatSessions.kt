package com.luckyagent.android.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.luckyagent.android.data.api.RuntimeSession
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.canCreateSessionInGroup
import com.luckyagent.android.ui.isFixedRoleSession
import com.luckyagent.android.ui.projectForNewSession
import com.luckyagent.android.ui.sessionGroups
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal sealed interface DrawerEdit {
    data class Create(val title: String, val project: String?) : DrawerEdit
    data class Rename(val id: String, val title: String) : DrawerEdit
    data class Project(val id: String, val project: String) : DrawerEdit
    data class Pin(val id: String, val pinned: Boolean) : DrawerEdit
    data class Delete(val id: String) : DrawerEdit
}

@Serializable
private data class DrawerInput(val target: String, val text: String, val original: String)

private fun RuntimeSession.editTitle() = title?.takeIf { it.isNotBlank() } ?: id

internal fun List<RuntimeSession>.uniqueDrawerSession(id: String) =
    if (id.isBlank() || id != id.trim() || id == "." || id == "..") null else singleOrNull { it.id == id }

// A dialog can outlive the snapshot that opened it. Resolve against the live list.
internal fun drawerEdit(name: String, value: String, sessions: List<RuntimeSession>): DrawerEdit? {
    val (target, text, original) = runCatching { Json.decodeFromString<DrawerInput>(value) }.getOrNull()
        ?: return null
    val title = text.trim()
    if (name == "create") {
        if (title.isEmpty()) return null
        if (target.isEmpty()) return DrawerEdit.Create(title, null)
        val group = sessionGroups(sessions).singleOrNull { it.key == target } ?: return null
        if (!canCreateSessionInGroup(group.name) || group.name != original) return null
        return DrawerEdit.Create(title, projectForNewSession(group.name))
    }
    val session = sessions.uniqueDrawerSession(target) ?: return null
    return when (name) {
        "rename" -> if (title.isNotEmpty() && session.editTitle() == original) DrawerEdit.Rename(target, title) else null
        "project" -> if (!isFixedRoleSession(session) && session.project.orEmpty() == original) {
            DrawerEdit.Project(target, text.trim())
        } else null
        "pin" -> if (session.pinned.toString() == original) DrawerEdit.Pin(target, !session.pinned) else null
        "delete" -> if (session.editTitle() == original) DrawerEdit.Delete(target) else null
        else -> null
    }
}


internal fun sessionDrawerGroups(state: AppUiState): List<Map<String, Any>> =
    sessionGroups(state.sessions).map { group ->
        mapOf(
            "key" to group.key,
            "name" to group.name,
            "newProject" to projectForNewSession(group.name).orEmpty(),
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
                    "editTitle" to session.editTitle(),
                    "project" to session.project.orEmpty(),
                    "fixedRole" to row.fixedRole,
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
    liveSessions: () -> List<RuntimeSession>,
    onEdit: (DrawerEdit) -> Unit,
    onQueryChange: (String) -> Unit,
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
            "projects" to remember(state.sessions) {
                state.sessions.mapNotNull { it.project?.trim()?.takeIf(String::isNotEmpty) }.distinct().take(8)
            },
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
                "select" -> liveSessions().uniqueDrawerSession(value)?.let { onSelect(it.id) }
                else -> drawerEdit(name, value, liveSessions())?.let(onEdit)
            }
        },
    )
}
