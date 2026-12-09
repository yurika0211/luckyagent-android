package com.luckyagent.android.ui

import com.luckyagent.android.data.api.ProactiveDeliveryClaimDto
import com.luckyagent.android.data.api.ProactiveRecommendationDto
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemoryBannerStorage : ProactiveBannerStorage {
    private val dismissed = mutableSetOf<String>()
    private val acked = mutableSetOf<String>()
    private var pending = emptyList<PendingProactiveAck>()

    override fun getDismissedIds(): Set<String> = dismissed.toSet()
    override fun addDismissedId(recommendationId: String) {
        dismissed += recommendationId
    }
    override fun getAckedIds(): Set<String> = acked.toSet()
    override fun addAckedId(recommendationId: String) {
        acked += recommendationId
    }
    override fun getPendingAcks(): List<PendingProactiveAck> = pending
    override fun savePendingAcks(items: List<PendingProactiveAck>) {
        pending = items.toList()
    }
}

class ProactiveBannerCoordinatorTest {
    @Test
    fun unclaimedAndOtherDeviceRecommendationsAreHidden() {
        val storage = InMemoryBannerStorage()
        val coordinator = ProactiveBannerCoordinator(storage, object : ProactiveBannerTransport {
            override suspend fun ackDelivery(recommendationId: String, deviceId: String, claimToken: String) = Result.success(Unit)
            override suspend fun markSessionViewed(sessionId: String) = Result.success(Unit)
        })
        val recs = listOf(
            ProactiveRecommendationDto(recommendationId = "rec-other", safeTitle = "Other", safeSummary = "s", sessionId = "s1"),
            ProactiveRecommendationDto(recommendationId = "rec-unclaimed", safeTitle = "None", safeSummary = "s", sessionId = "s2"),
            ProactiveRecommendationDto(recommendationId = "rec-mine", safeTitle = "Mine", safeSummary = "ok", sessionId = "s3"),
        )
        val claims = listOf(
            ProactiveDeliveryClaimDto(recommendationId = "rec-other", deviceId = "android-2", claimToken = "t1", state = "claimed"),
            ProactiveDeliveryClaimDto(recommendationId = "rec-mine", deviceId = "android-1", claimToken = "t2", state = "claimed"),
        )
        val visible = coordinator.selectVisibleBanners(recs, claims, "android-1")
        assertEquals(listOf("rec-mine"), visible.map { it.recommendationId })
    }

    @Test
    fun dismissHidesLocallyWithoutNegativeFeedbackAndOpenOnlyMarksViewed() = runBlocking {
        val storage = InMemoryBannerStorage()
        val viewedSessions = mutableListOf<String>()
        var ackCalls = 0
        val coordinator = ProactiveBannerCoordinator(storage, object : ProactiveBannerTransport {
            override suspend fun ackDelivery(recommendationId: String, deviceId: String, claimToken: String): Result<Unit> {
                ackCalls++
                return Result.success(Unit)
            }
            override suspend fun markSessionViewed(sessionId: String): Result<Unit> {
                viewedSessions += sessionId
                return Result.success(Unit)
            }
        })
        val banner = ClaimedRecommendationBanner("rec-1", "default", "android-1", "clm-1", "Title", "Summary", "sess-9", "claimed")
        val opened = mutableListOf<String>()
        coordinator.openSession(banner) { opened += it }
        assertEquals(listOf("sess-9"), viewedSessions)
        assertEquals(listOf("sess-9"), opened)
        assertEquals(0, ackCalls)

        coordinator.dismissBanner(banner)
        val visible = coordinator.selectVisibleBanners(
            listOf(ProactiveRecommendationDto(recommendationId = "rec-1", safeTitle = "Title", safeSummary = "Summary", sessionId = "sess-9")),
            listOf(ProactiveDeliveryClaimDto(recommendationId = "rec-1", deviceId = "android-1", claimToken = "clm-1", state = "claimed")),
            "android-1",
        )
        assertTrue(visible.isEmpty())
    }

    @Test
    fun failedAckReconcilesOnRestartWithoutDuplicatingRecommendation() = runBlocking {
        val storage = InMemoryBannerStorage()
        var failAck = true
        val ackedTokens = mutableListOf<String>()
        val coordinator = ProactiveBannerCoordinator(storage, object : ProactiveBannerTransport {
            override suspend fun ackDelivery(recommendationId: String, deviceId: String, claimToken: String): Result<Unit> {
                if (failAck) return Result.failure(RuntimeException("offline"))
                ackedTokens += claimToken
                return Result.success(Unit)
            }
            override suspend fun markSessionViewed(sessionId: String) = Result.success(Unit)
        })
        val banner = ClaimedRecommendationBanner("rec-crash", "default", "android-1", "clm-7", "Title", "Summary", "sess-1", "claimed")
        assertFalse(coordinator.commitDisplayAndAck(banner))

        failAck = false
        val reconciled = coordinator.reconcilePendingAcks("android-1")
        assertEquals(1, reconciled)
        assertEquals(listOf("clm-7"), ackedTokens)

        val visible = coordinator.selectVisibleBanners(
            listOf(
                ProactiveRecommendationDto(recommendationId = "rec-crash", safeTitle = "Title", safeSummary = "Summary", sessionId = "sess-1"),
                ProactiveRecommendationDto(recommendationId = "rec-crash", safeTitle = "Title", safeSummary = "Summary", sessionId = "sess-1"),
            ),
            listOf(ProactiveDeliveryClaimDto(recommendationId = "rec-crash", deviceId = "android-1", claimToken = "clm-7", state = "acked")),
            "android-1",
        )
        assertEquals(1, visible.size)
    }
}
