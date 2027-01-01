package com.luckyagent.android.ui

import com.luckyagent.android.data.api.MediaAttachment
import com.luckyagent.android.data.api.ProviderMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.async

class ChatSendQueueTest {
    @Test
    fun restoredQueueChecksReceiptRetentionAtDispatch() {
        val week = java.util.concurrent.TimeUnit.DAYS.toMillis(7)
        val now = 2 * week
        val queued = item("B", createdAt = now - week).copy(restoredQueued = true)
        assertTrue(!queued.copy(createdAt = now - week + 1).requiresReplayReview(now))
        assertTrue(queued.requiresReplayReview(now))
        assertTrue(queued.requiresReplayReview(now + 1))
        assertTrue(queued.copy(createdAt = 0).requiresReplayReview(now))
        assertTrue(queued.copy(createdAt = now + 1).requiresReplayReview(now))
        assertTrue(!queued.copy(restoredQueued = false).requiresReplayReview(now))
        assertTrue(!queued.copy(status = OutboundQueueStatus.Sending).requiresReplayReview(now))
    }

    @Test
    fun untaggedHistoryCannotRetireAnIdenticalRecoveringSibling() {
        val b = OutboundQueueItem("B", "session", "same", "same", status = OutboundQueueStatus.Sending)
        val echo = com.luckyagent.android.data.api.ProviderMessage(role = "user", content = "same")
        assertTrue(confirmedOutboundIds(listOf(b), listOf(echo)).isEmpty())
        assertEquals(setOf("B"), confirmedOutboundIds(listOf(b), listOf(echo.copy(clientMessageId = "B"))))
    }

    @Test
    fun oneHistoricalTurnCannotAcknowledgeAnIdenticalUnacknowledgedSend() {
        val a = item("A", message = "same", status = OutboundQueueStatus.Sending)
        val b = a.copy(id = "B", requestId = "run-B")
        val echo = userMessage("same")
        val finalA = ProviderMessage(role = "assistant", content = "answer", runId = "A")
        val history = listOf(echo, finalA)
        assertEquals(setOf("A"), confirmedOutboundIds(listOf(a, b), history))
        assertTrue(confirmedOutboundIds(listOf(b), history).isEmpty())
        assertTrue(confirmedOutboundIds(listOf(b), listOf(echo)).isEmpty())
        assertEquals(setOf("B"), confirmedOutboundIds(listOf(b), listOf(finalA.copy(runId = "run-B"))))
    }

    @Test
    fun diskCompletionIsRequiredForEveryDrainAndPreservesOrder() = kotlinx.coroutines.runBlocking {
        val queue = OutboundChatQueue()
        val first = item("a", status = OutboundQueueStatus.Persisting)
        val second = item("b", status = OutboundQueueStatus.Persisting)
        queue.add(first)
        queue.add(second)
        val sent = mutableListOf<String>()
        fun connected() = queue.drain("s1") { row ->
            sent += row.id
            queue.update(row.id, OutboundQueueStatus.Sending)
            true
        }
        val commit = kotlinx.coroutines.CompletableDeferred<Unit>()
        val disk = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { writeOutboxRow { commit.await() } }
        connected()
        queue.finishPersistence(second, true)
        connected()
        assertTrue(sent.isEmpty())
        assertTrue(confirmedOutboundIds(listOf(first), listOf(ProviderMessage(role = "user", content = first.message))).isEmpty())
        commit.complete(Unit)
        queue.finishPersistence(first, disk.await())
        connected()
        connected()
        assertEquals(listOf("a", "b"), sent)
    }

    @Test
    fun failedSaveIsRetryableButAStoppedOrStaleAttemptCannotReleaseTheRetry() = kotlinx.coroutines.runBlocking {
        val queue = OutboundChatQueue()
        val first = item("a", status = OutboundQueueStatus.Persisting)
        queue.add(first)
        val saved = writeOutboxRow { throw java.io.IOException("disk full") }
        val failed = requireNotNull(queue.finishPersistence(first, saved))
        assertEquals(OutboundQueueStatus.Failed, failed.status)
        assertEquals(first.message, failed.message)
        queue.drain("s1") { error("unsaved row sent") }
        val retry = requireNotNull(queue.update(first.id, OutboundQueueStatus.Persisting, clearError = true))
        assertNull(queue.finishPersistence(first, true))
        assertNull(queue.firstQueued("s1"))
        queue.removeSession("s1")
        assertNull(queue.finishPersistence(retry, true))
        assertTrue(queue.items("s1").isEmpty())
    }

    @Test
    fun outboundStatusLabelIsSilentUntilFailure() {
        assertEquals("", outboundStatusLabel(OutboundQueueStatus.Queued))
        assertEquals("", outboundStatusLabel(OutboundQueueStatus.Sending))
        assertEquals("", outboundStatusLabel(OutboundQueueStatus.Accepted))
        assertEquals("", outboundStatusLabel(OutboundQueueStatus.ServerQueued))
        assertEquals("", outboundStatusLabel(OutboundQueueStatus.Running))
        assertEquals("未送达", outboundStatusLabel(OutboundQueueStatus.Failed))
    }

    @Test
    fun itemsKeepInsertionOrderAndAreIsolatedBySession() {
        val queue = OutboundChatQueue()
        queue.add(item("first", sessionId = "s1"))
        queue.add(item("second", sessionId = "s1"))
        queue.add(item("other-session", sessionId = "s2"))

        assertEquals(listOf("first", "second"), queue.items("s1").map { it.id })
        assertEquals(listOf("other-session"), queue.items("s2").map { it.id })
        assertTrue(queue.items("missing").isEmpty())
    }

    @Test
    fun updateAndFindByRequestTrackSendingState() {
        val queue = OutboundChatQueue()
        queue.add(item("message", sessionId = "s1"))

        val updated = queue.update(
            id = "message",
            status = OutboundQueueStatus.Sending,
            requestId = "request-1",
        )

        assertEquals(OutboundQueueStatus.Sending, updated!!.status)
        assertEquals("request-1", updated.requestId)
        assertEquals("message", queue.findByRequest("s1", "request-1")!!.id)
        assertNull(queue.findByRequest("s2", "request-1"))
    }

    @Test
    fun firstInFlightFindsTheOldestRowWhenTerminalFrameHasNoRequestId() {
        val queue = OutboundChatQueue()
        queue.add(item("queued", status = OutboundQueueStatus.Queued))
        queue.add(item("sending", status = OutboundQueueStatus.Sending))
        queue.add(item("running", status = OutboundQueueStatus.Running))

        assertEquals("sending", queue.firstInFlight("s1")!!.id)
    }

    @Test
    fun firstQueuedSkipsFailedAndAllowsTheRuntimeQueueToFill() {
        val queue = OutboundChatQueue()
        queue.add(item("failed", status = OutboundQueueStatus.Failed))
        queue.add(item("next"))
        queue.add(item("after"))

        assertEquals("next", queue.firstQueued("s1")!!.id)
        queue.update("next", status = OutboundQueueStatus.Sending)
        assertEquals("after", queue.firstQueued("s1")!!.id)
        queue.update("after", status = OutboundQueueStatus.Sending)
        assertNull(queue.firstQueued("s1"))
        queue.remove("next")
        queue.remove("after")
        assertNull(queue.firstQueued("s1"))
    }

    @Test
    fun sessionIdsIncludeEveryQueuedSession() {
        val queue = OutboundChatQueue()
        queue.add(item("one", sessionId = "s1"))
        queue.add(item("two", sessionId = "s2"))
        assertEquals(setOf("s1", "s2"), queue.sessionIds())
    }

    @Test
    fun retryCanMoveFailedItemBackToQueueAndClearError() {
        val queue = OutboundChatQueue()
        queue.add(item("retry", status = OutboundQueueStatus.Failed, error = "offline"))

        val retried = queue.update(
            id = "retry",
            status = OutboundQueueStatus.Queued,
            clearError = true,
        )

        assertEquals(OutboundQueueStatus.Queued, retried!!.status)
        assertNull(retried.error)
    }

    @Test
    fun removeReturnsItemAndDeletesIt() {
        val queue = OutboundChatQueue()
        val attachment = MediaAttachment(type = "image", fileName = "a.png")
        queue.add(item("with-media", attachments = listOf(attachment)))

        val removed = queue.remove("with-media")

        assertEquals(listOf(attachment), removed!!.attachments)
        assertNull(queue.remove("with-media"))
        assertTrue(queue.items("s1").isEmpty())
    }

    @Test
    fun synchronousDispatchWhileSendingDoesNotDuplicateTheHead() {
        val queue = OutboundChatQueue()
        queue.add(item("a"))
        queue.add(item("b"))
        queue.add(item("c", sessionId = "s2"))
        val sent = mutableListOf<String>()
        queue.drain("s1") { next ->
            sent.add(next.id)
            queue.drain("s1") { error("re-entered for ${it.id}") }
            queue.drain("s2") {
                sent.add(it.id)
                queue.update(it.id, status = OutboundQueueStatus.Sending) != null
            }
            queue.update(next.id, status = OutboundQueueStatus.Sending) != null
        }
        assertEquals(listOf("a", "c", "b"), sent)
    }

    @Test
    fun unsuccessfulDrainLeavesHeadQueuedForRetry() {
        val queue = OutboundChatQueue()
        queue.add(item("one"))
        queue.drain("s1") { false }
        assertEquals("one", queue.firstQueued("s1")?.id)
        queue.drain("s1") {
            queue.update(it.id, status = OutboundQueueStatus.Sending) != null
        }
        assertNull(queue.firstQueued("s1"))
    }

    @Test
    fun stopReturnsOnlyCancelledRowsForPersistentDeletion() {
        val cached = listOf(
            item("running", status = OutboundQueueStatus.Running),
            item("waiting", status = OutboundQueueStatus.ServerQueued),
            item("other", sessionId = "s2"),
            item("local"),
        ).associateBy { it.id }.toMutableMap()
        val queue = OutboundChatQueue().apply { replace(cached.values.toList()) }

        val cancelled = queue.removeSession("s1")
        assertEquals(listOf("running", "waiting", "local"), cancelled.map { it.id })
        assertTrue(queue.removeSession("s1").isEmpty())
        assertNull(queue.update("running", status = OutboundQueueStatus.Running))

        cached["new"] = item("new")
        cancelled.forEach { cached.remove(it.id) }
        val restored = OutboundChatQueue().apply { replace(cached.values.toList()) }
        assertEquals(listOf("new"), restored.items("s1").map { it.id })
        assertEquals(listOf("other"), restored.items("s2").map { it.id })
    }

    @Test
    fun removeSessionClearsOnlyThatSessionsItems() {
        val queue = OutboundChatQueue()
        queue.add(item("one", sessionId = "s1"))
        queue.add(item("two", sessionId = "s2"))

        queue.removeSession("s1")

        assertTrue(queue.items("s1").isEmpty())
        assertEquals(listOf("two"), queue.items("s2").map { it.id })
    }

    @Test
    fun storedRequestIdRetiresTheOutboundRow() {
        val pending = listOf(item("outbound-1", message = "hi"))
        val history = listOf(userMessage("hi", clientMessageId = "outbound-1"))

        assertEquals(setOf("outbound-1"), confirmedOutboundIds(pending, history))
    }

    @Test
    fun restoredQueueOnlyRetiresTheRunIdentifiedInHistory() {
        val pending = listOf(item("A", message = "same"), item("B", message = "same"))
        val history = listOf(
            userMessage("same", createdAt = "2027-01-01T01:00:01Z"),
            ProviderMessage(role = "assistant", content = "finished", runId = "A"),
        )
        assertEquals(setOf("A"), confirmedOutboundIds(pending, history))
    }

    @Test
    fun identicalStoredTextCannotRetireUnsentRows() {
        val pending = listOf(
            item("first", message = "status?", createdAt = 1),
            item("second", message = "status?", createdAt = 2),
        )
        val history = listOf(userMessage("status?", createdAt = "1970-01-01T00:00:00.001Z"))

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun earlierIdenticalHistoryDoesNotRetireALaterUnsentRow() {
        val pending = listOf(item("later", message = "好", createdAt = 2_000))
        val history = listOf(userMessage("好", createdAt = "1970-01-01T00:00:00.001Z"))

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun queuedTextWithoutTimestampRemainsPending() {
        val pending = listOf(item("outbound-1", message = "status?", createdAt = 5_000))
        val history = listOf(userMessage("status?"))

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun anIdClaimedHistoryLineCannotAlsoConfirmAnotherRowByText() {
        val pending = listOf(
            item("claimed", message = "好", createdAt = 1),
            item("later", message = "好", createdAt = 2),
        )
        val history = listOf(userMessage("好", clientMessageId = "claimed", createdAt = "1970-01-01T00:00:02Z"))

        assertEquals(setOf("claimed"), confirmedOutboundIds(pending, history))
    }

    @Test
    fun unconfirmedRowsStayPending() {
        val pending = listOf(item("outbound-1", message = "never stored"))
        val history = listOf(userMessage("something else"), userMessage("and another"))

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun aPendingCopySitsBeforeItsOwnAnswerNotAfterIt() {
        val stored = listOf(
            bubble("u-1", "user", "question", "2026-10-29T10:00:00Z"),
            bubble("a-1", "assistant", "answer", "2026-10-29T10:00:05Z"),
        )
        val pending = listOf(bubble("out-1", "user", "question", "2026-10-29T10:00:00Z"))

        val shown = interleavePendingOutbound(stored, pending)

        assertEquals(listOf("u-1", "out-1", "a-1"), shown.map { it.id })
    }

    @Test
    fun aPendingRowNewerThanEveryStoredRowStaysAtTheEnd() {
        val stored = listOf(bubble("a-1", "assistant", "old answer", "2026-10-29T10:00:05Z"))
        val pending = listOf(bubble("out-1", "user", "next question", "2026-10-29T10:01:00Z"))

        val shown = interleavePendingOutbound(stored, pending)

        assertEquals(listOf("a-1", "out-1"), shown.map { it.id })
    }

    @Test
    fun aPendingRowWithoutATimestampIsNotGuessedIntoTheHistory() {
        val stored = listOf(
            bubble("u-1", "user", "question", "2026-10-29T10:00:00Z"),
            bubble("a-1", "assistant", "answer", "2026-10-29T10:00:05Z"),
        )
        val pending = listOf(bubble("out-1", "user", "question", null))

        val shown = interleavePendingOutbound(stored, pending)

        assertEquals(listOf("u-1", "a-1", "out-1"), shown.map { it.id })
    }

    @Test
    fun assistantTextNeverConfirmsAUserRow() {
        val pending = listOf(item("outbound-1", message = "hi"))
        val history = listOf(ProviderMessage(role = "assistant", content = "hi"))

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun acceptedFrameDoesNotOwnAnUntaggedHistoryRow() {
        val pending = listOf(
            item("inflight-1", status = OutboundQueueStatus.Accepted, message = "你好", createdAt = 120_000L),
        )
        val history = listOf(
            userMessage("你好", createdAt = "1970-01-01T00:01:55.000Z"),
        )

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun matchingTextCannotConfirmASentRowRegardlessOfClockSkew() {
        val pending = listOf(
            item("sent-1", status = OutboundQueueStatus.Sending, message = "你好", createdAt = 600_000L),
            item("failed-1", status = OutboundQueueStatus.Failed, message = "你好", createdAt = 600_000L),
        )
        val history = listOf(
            userMessage("你好", createdAt = "1970-01-01T00:01:00.000Z"),
        )

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun failedRowThatNeverLeftThePhoneDoesNotClaimAnOlderIdenticalHistoryLine() {
        val pending = listOf(
            item("failed-1", status = OutboundQueueStatus.Failed, message = "你好", createdAt = 600_000L),
        )
        val history = listOf(
            userMessage("你好", createdAt = "1970-01-01T00:01:00.000Z"),
        )

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun failedChipForANewGoodIsKeptWhenHistoryOnlyHasAnEarlierGood() {
        // History holds a 「好」 from an hour ago. The new 「好」 failed to send.
        val sentAt = 3_600_000L
        val pending = listOf(
            item("failed-1", status = OutboundQueueStatus.Failed, message = "好", createdAt = sentAt, error = "offline"),
        )
        val history = listOf(
            userMessage("好", createdAt = "1970-01-01T00:00:00.000Z"),
            ProviderMessage(role = "assistant", content = "好的", createdAt = "1970-01-01T00:00:01.000Z"),
        )

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun laterHistoryTextDoesNotRetireAFailedChip() {
        val pending = listOf(
            item("failed-1", status = OutboundQueueStatus.Failed, message = "你好", createdAt = 120_000L, error = "offline"),
        )
        val history = listOf(
            userMessage("你好", createdAt = "1970-01-01T00:02:00.000Z"),
        )

        val confirmed = confirmedOutboundIds(pending, history)

        assertTrue(confirmed.isEmpty())
    }

    @Test
    fun failedChipNeedsAHistoryTimestampToClaimByText() {
        val pending = listOf(
            item("failed-1", status = OutboundQueueStatus.Failed, message = "好", createdAt = 5_000L),
        )

        assertTrue(confirmedOutboundIds(pending, listOf(userMessage("好"))).isEmpty())
    }

    @Test
    fun untaggedHistoryDoesNotRetireEitherFailedRow() {
        val pending = listOf(
            item("failed-1", status = OutboundQueueStatus.Failed, message = "好", createdAt = 1_000L),
            item("failed-2", status = OutboundQueueStatus.Failed, message = "好", createdAt = 2_000L),
        )
        val history = listOf(userMessage("好", createdAt = "1970-01-01T00:00:03.000Z"))

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun failedChipIsDeletedByClientMessageIdEvenWhenTheServerClockIsEarlier() {
        // The id echo does not depend on either clock, so skew cannot keep the chip.
        val pending = listOf(
            item("failed-1", status = OutboundQueueStatus.Failed, message = "你好", createdAt = 600_000L),
        )
        val history = listOf(
            userMessage("你好", clientMessageId = "failed-1", createdAt = "1970-01-01T00:01:00.000Z"),
        )

        assertEquals(setOf("failed-1"), confirmedOutboundIds(pending, history))
    }

    @Test
    fun queuedRowIsNotRetiredByAMuchEarlierIdenticalHistoryLine() {
        val pending = listOf(
            item("queued-early", status = OutboundQueueStatus.Queued, message = "你好", createdAt = 600_000L),
        )
        val history = listOf(
            userMessage("你好", createdAt = "1970-01-01T00:01:00.000Z"),
        )

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun socketNotUpYetConnectsWithoutForceAndOnlyWritesTheStatusLine() {
        val connects = mutableListOf<Boolean>()

        val activity = holdOutboundUntilSocketReady { force -> connects += force }

        assertEquals(listOf(false), connects)
        assertEquals(SOCKET_NOT_READY_ACTIVITY, activity)
        assertEquals("正在连接，连上后自动发出", activity)
    }

    @Test
    fun queuedRowStillRejectsEarlierIdenticalHistoryWithinClockSkewWindow() {
        val pending = listOf(
            item("queued-1", status = OutboundQueueStatus.Queued, message = "你好", createdAt = 120_000L),
        )
        val history = listOf(
            userMessage("你好", createdAt = "1970-01-01T00:01:55.000Z"),
        )

        assertTrue(confirmedOutboundIds(pending, history).isEmpty())
    }

    @Test
    fun findByRequestOrIdMatchesRequestIdOrClientId() {
        val queue = OutboundChatQueue()
        queue.add(item("out-1"))
        queue.update("out-1", requestId = "req-9")

        assertEquals("out-1", queue.findByRequestOrId("s1", "req-9")?.id)
        assertEquals("out-1", queue.findByRequestOrId("s1", "out-1")?.id)
    }

    private fun bubble(
        id: String,
        role: String,
        content: String,
        createdAt: String?,
    ) = ChatBubble(id = id, role = role, content = content, createdAt = createdAt)

    private fun userMessage(
        content: String,
        clientMessageId: String? = null,
        createdAt: String? = null,
    ) = ProviderMessage(
        role = "user",
        content = content,
        clientMessageId = clientMessageId,
        createdAt = createdAt,
    )

    private fun item(
        id: String,
        sessionId: String = "s1",
        status: OutboundQueueStatus = OutboundQueueStatus.Queued,
        error: String? = null,
        attachments: List<MediaAttachment> = emptyList(),
        message: String = "message-$id",
        createdAt: Long = 0,
    ) = OutboundQueueItem(
        id = id,
        sessionId = sessionId,
        preview = id,
        message = message,
        attachments = attachments,
        status = status,
        error = error,
        createdAt = createdAt,
    )
}
