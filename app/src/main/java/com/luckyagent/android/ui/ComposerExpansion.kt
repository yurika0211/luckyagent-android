package com.luckyagent.android.ui

import com.luckyagent.android.data.settings.ClientSettings

internal fun ClientSettings.sameComposerExpansionScope(other: ClientSettings): Boolean =
    sameTaskConnection(other) &&
        if (connectionMode == "standalone") {
            standaloneSessionId == other.standaloneSessionId &&
                standaloneApiBase == other.standaloneApiBase && standaloneApiKey == other.standaloneApiKey
        } else {
            sessionId == other.sessionId && wsUrl == other.wsUrl
        }

internal fun AppUiState.acceptsComposerExpansion(origin: AppUiState, stored: ClientSettings): Boolean =
    origin.settings.connectionMode != "standalone" &&
        taskConnection == origin.taskConnection && settings.sameComposerExpansionScope(origin.settings) &&
        stored.sameComposerExpansionScope(origin.settings)
