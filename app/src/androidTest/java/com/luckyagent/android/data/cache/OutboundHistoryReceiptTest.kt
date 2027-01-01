package com.luckyagent.android.data.cache

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.luckyagent.android.data.api.ProviderMessage
import com.luckyagent.android.ui.OutboundQueueItem
import com.luckyagent.android.ui.OutboundQueueStatus
import com.luckyagent.android.ui.confirmedOutboundIds
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OutboundHistoryReceiptTest {
    @Test
    fun laterPageOnlyConfirmsTaggedRequestInItsOwnAccount() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val base = "http://receipt.invalid"
        val session = "shared-session"
        val first = "fixture-one"
        val second = "fixture-two"
        val row = CachedOutboundMessage(session, "B", "same", "same", emptyList(), "Sending", "B", null, 1, 1)
        val echo = ProviderMessage(role = "user", content = "same")
        val finalA = ProviderMessage(role = "assistant", content = "answer A", runId = "A")
        val db = Room.inMemoryDatabaseBuilder(context, SessionCacheDatabase::class.java).build()
        try {
            val cache = SessionCacheRepository(context, db)
            cache.saveOutbound(base, row, first)
            cache.saveOutbound(base, row, second)
            suspend fun reconcile(rows: List<ProviderMessage>, start: Int) {
                cache.savePage(base, session, null, null, null,
                    MessagePage(rows, start, start + rows.size, start == 0), true, apiKey = first)
                val page = requireNotNull(cache.loadPage(base, session, first))
                val pending = cache.listOutbound(base, first).map {
                    OutboundQueueItem(it.clientMessageId, it.sessionId, it.preview, it.message,
                        requestId = it.requestId, status = OutboundQueueStatus.Sending)
                }
                confirmedOutboundIds(pending, page.messages).forEach { id ->
                    cache.removeOutbound(base, session, id, first)
                }
            }
            reconcile(listOf(echo, finalA), 0)
            assertEquals(listOf(row), cache.listOutbound(base, first))
            reconcile(listOf(finalA.copy(runId = "B", content = "answer B")), 2)
            assertEquals(emptyList<CachedOutboundMessage>(), cache.listOutbound(base, first))
            assertEquals(listOf(row), cache.listOutbound(base, second))
        } finally {
            db.close()
        }
    }
}
