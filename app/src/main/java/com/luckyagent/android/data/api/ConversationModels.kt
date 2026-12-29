package com.luckyagent.android.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class MainConversationResponse(
    @SerialName("session_id") val sessionId: String = "",
)

@Serializable
data class ConversationTask(
    val sequence: Long = 0,
    @SerialName("task_id") val taskId: String,
    @SerialName("execution_session_id") val executionSessionId: String? = null,
    @SerialName("delivery_session_id") val deliverySessionId: String,
    val status: String,
    val title: String = "",
    val summary: String = "",
) {
    val canCancel: Boolean
        get() = status in setOf("queued", "running", "waiting_approval", "blocked", "suspended", "partial")
}

@Serializable
data class ConversationInbox(
    val items: List<ConversationTask> = emptyList(),
    @SerialName("read_through") val readThrough: Long = 0,
)

@Serializable
data class ConversationReturnOffer(
    val ticket: String,
    val items: List<ConversationTask> = emptyList(),
    val recap: String = "",
)

@Serializable
data class ConversationReturnResponse(val offer: ConversationReturnOffer? = null)

@Serializable
data class ConversationMutation(
    val acked: Boolean = false,
    val cancelled: Boolean = false,
    val shown: Boolean = false,
    val recorded: Boolean = false,
)
