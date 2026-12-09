package com.luckyagent.android.ui

import com.luckyagent.android.data.api.ProactiveDeliveryClaimDto
import com.luckyagent.android.data.api.ProactiveRecommendationDto

data class ClaimedRecommendationBanner(
    val recommendationId: String,
    val scopeId: String,
    val deviceId: String,
    val claimToken: String,
    val safeTitle: String,
    val safeSummary: String,
    val sessionId: String,
    val state: String,
)

data class PendingProactiveAck(
    val recommendationId: String,
    val scopeId: String,
    val deviceId: String,
    val claimToken: String,
)

interface ProactiveBannerStorage {
    fun getDismissedIds(): Set<String>
    fun addDismissedId(recommendationId: String)
    fun getAckedIds(): Set<String>
    fun addAckedId(recommendationId: String)
    fun getPendingAcks(): List<PendingProactiveAck>
    fun savePendingAcks(items: List<PendingProactiveAck>)
}

interface ProactiveBannerTransport {
    suspend fun ackDelivery(recommendationId: String, deviceId: String, claimToken: String): Result<Unit>
    suspend fun markSessionViewed(sessionId: String): Result<Unit>
}

class ProactiveBannerCoordinator(
    private val storage: ProactiveBannerStorage,
    private val transport: ProactiveBannerTransport,
) {
    fun selectVisibleBanners(
        recommendations: List<ProactiveRecommendationDto>,
        claims: List<ProactiveDeliveryClaimDto>,
        currentDeviceId: String,
    ): List<ClaimedRecommendationBanner> {
        val dismissed = storage.getDismissedIds()
        val claimsByRec = claims
            .filter { it.deviceId == currentDeviceId && it.claimToken.isNotBlank() && (it.state == "claimed" || it.state == "acked") }
            .associateBy { it.recommendationId }
        val seen = mutableSetOf<String>()
        val result = mutableListOf<ClaimedRecommendationBanner>()
        for (rec in recommendations) {
            if (rec.recommendationId.isBlank() || !seen.add(rec.recommendationId)) continue
            if (dismissed.contains(rec.recommendationId)) continue
            val claim = claimsByRec[rec.recommendationId] ?: continue
            result += ClaimedRecommendationBanner(
                recommendationId = rec.recommendationId,
                scopeId = rec.scopeId,
                deviceId = claim.deviceId,
                claimToken = claim.claimToken,
                safeTitle = rec.safeTitle,
                safeSummary = rec.safeSummary,
                sessionId = rec.sessionId,
                state = claim.state,
            )
        }
        return result
    }

    suspend fun commitDisplayAndAck(banner: ClaimedRecommendationBanner): Boolean {
        if (storage.getAckedIds().contains(banner.recommendationId)) return true
        val pending = storage.getPendingAcks().toMutableList()
        if (pending.none { it.recommendationId == banner.recommendationId }) {
            pending += PendingProactiveAck(
                recommendationId = banner.recommendationId,
                scopeId = banner.scopeId,
                deviceId = banner.deviceId,
                claimToken = banner.claimToken,
            )
            storage.savePendingAcks(pending)
        }
        val res = transport.ackDelivery(banner.recommendationId, banner.deviceId, banner.claimToken)
        return if (res.isSuccess) {
            storage.addAckedId(banner.recommendationId)
            storage.savePendingAcks(pending.filterNot { it.recommendationId == banner.recommendationId })
            true
        } else {
            false
        }
    }

    suspend fun reconcilePendingAcks(currentDeviceId: String): Int {
        val pending = storage.getPendingAcks()
        val remaining = mutableListOf<PendingProactiveAck>()
        var reconciled = 0
        for (item in pending) {
            if (item.deviceId != currentDeviceId) {
                remaining += item
                continue
            }
            val res = transport.ackDelivery(item.recommendationId, item.deviceId, item.claimToken)
            if (res.isSuccess) {
                storage.addAckedId(item.recommendationId)
                reconciled++
            } else {
                remaining += item
            }
        }
        storage.savePendingAcks(remaining)
        return reconciled
    }

    suspend fun openSession(banner: ClaimedRecommendationBanner, onNavigate: (String) -> Unit) {
        transport.markSessionViewed(banner.sessionId)
        onNavigate(banner.sessionId)
    }

    fun dismissBanner(banner: ClaimedRecommendationBanner) {
        storage.addDismissedId(banner.recommendationId)
    }
}
