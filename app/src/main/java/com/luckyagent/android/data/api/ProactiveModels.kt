package com.luckyagent.android.data.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ProactiveRecommendationDto(
    @SerialName("RecommendationID") val recommendationId: String = "",
    @SerialName("ScopeID") val scopeId: String = "",
    @SerialName("TaskID") val taskId: String = "",
    @SerialName("SessionID") val sessionId: String = "",
    @SerialName("ResultRef") val resultRef: String = "",
    @SerialName("SafeTitle") val safeTitle: String = "",
    @SerialName("SafeSummary") val safeSummary: String = "",
    @SerialName("State") val state: String = "",
)

@Serializable
data class ProactiveDeliveryClaimDto(
    @SerialName("RecommendationID") val recommendationId: String = "",
    @SerialName("ScopeID") val scopeId: String = "",
    @SerialName("DeviceID") val deviceId: String = "",
    @SerialName("ClaimToken") val claimToken: String = "",
    @SerialName("State") val state: String = "",
)

@Serializable
data class ProactiveRecommendationsResponse(
    @SerialName("scope_id") val scopeId: String = "",
    val recommendations: List<ProactiveRecommendationDto> = emptyList(),
    val claims: List<ProactiveDeliveryClaimDto> = emptyList(),
)

@Serializable
data class ClaimProactiveRequest(
    @SerialName("recommendation_id") val recommendationId: String,
    @SerialName("device_id") val deviceId: String,
)

@Serializable
data class ClaimProactiveResponse(
    val claimed: Boolean = false,
    val claim: ProactiveDeliveryClaimDto = ProactiveDeliveryClaimDto(),
)

@Serializable
data class AckProactiveRequest(
    @SerialName("recommendation_id") val recommendationId: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("claim_token") val claimToken: String,
)

@Serializable
data class AckProactiveResponse(
    val acked: Boolean = false,
    @SerialName("already_acked") val alreadyAcked: Boolean = false,
)

@Serializable
data class ReconcileProactiveRequest(
    @SerialName("recommendation_id") val recommendationId: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("claim_token") val claimToken: String,
    val outcome: String,
)

@Serializable
data class SessionViewedResponse(
    @SerialName("session_id") val sessionId: String = "",
    val viewed: Boolean = false,
)
