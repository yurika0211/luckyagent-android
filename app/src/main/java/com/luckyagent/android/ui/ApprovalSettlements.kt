package com.luckyagent.android.ui

/** Keeps an enqueued WebSocket decision hidden until confirmed or eligible for retry. */
internal class ApprovalSettlements(private val nowMillis: () -> Long) {
    private val pending = mutableMapOf<String, Long>()
    var generation: Long = 0
        private set

    fun reset() {
        generation++
        pending.clear()
    }

    fun isPending(id: String): Boolean {
        val deadline = pending[id] ?: return false
        if (deadline > nowMillis()) return true
        pending.remove(id)
        return false
    }

    fun begin(id: String): Boolean {
        val now = nowMillis()
        pending.values.removeAll { it <= now }
        if (isPending(id)) return false
        pending[id] = Long.MAX_VALUE
        return true
    }

    fun awaitConfirmation(id: String) {
        if (id in pending) pending[id] = nowMillis() + 15_000
    }

    fun complete(id: String) {
        pending.remove(id)
    }
}
