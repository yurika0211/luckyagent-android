package com.luckyagent.android.ui.screens

/** Main-thread only. A new AndroidView can start before the previous one is released. */
internal class FlutterVisits {
    class Lease

    private val active = mutableSetOf<Lease>()

    fun acquire(): Lease = Lease().also { active.add(it) }

    /** Only the last successful release may clear the shared crash marker. */
    fun release(lease: Lease?): Boolean = lease != null && active.remove(lease) && active.isEmpty()
}
