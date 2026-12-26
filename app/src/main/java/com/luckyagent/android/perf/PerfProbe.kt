package com.luckyagent.android.perf

import java.util.ArrayDeque
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Records elapsed time, heap delta and a short stack for one named section.
 * Disabled probes still run the work, so a release build does not change behavior.
 */
class PerfProbe(
    var enabled: Boolean = false,
    @PublishedApi internal val clock: PerfClock = PerfClock.system,
    @PublishedApi internal val memory: MemoryProbe = MemoryProbe.runtime,
    private val capacity: Int = DEFAULT_CAPACITY,
) {
    private val samples = ArrayDeque<PerfSample>(capacity)
    private val counters = ConcurrentHashMap<String, AtomicLong>()
    @PublishedApi internal val stackSampleCounter = AtomicLong()

    /** Set only while an opted-in diagnostic capture is active. */
    @Volatile
    var sink: ((PerfSample) -> Unit)? = null

    inline fun <T> measure(
        section: String,
        variant: PerfVariant = PerfVariant.TREATMENT,
        inputUnits: Int = 0,
        attributes: () -> Map<String, String> = { emptyMap() },
        block: () -> T,
    ): T {
        if (!enabled) return block()
        val before = memory.sample()
        val started = clock.nanos()
        // Keep timing for every span. A diagnostic upload only needs a sample
        // of full thread stacks, which are much more expensive than the timer.
        val stack = if (sink == null || stackSampleCounter.getAndIncrement() % 16L == 0L) {
            StackSampler.capture(skip = 1)
        } else UNSAMPLED_STACK
        try {
            return block()
        } finally {
            record(
                PerfSample(
                    section = section,
                    variant = variant,
                    elapsedNanos = (clock.nanos() - started).coerceAtLeast(0L),
                    memoryBefore = before,
                    memoryAfter = memory.sample(),
                    stack = stack,
                    inputUnits = inputUnits,
                    attributes = attributes(),
                ),
            )
        }
    }

    fun record(sample: PerfSample) {
        synchronized(samples) {
            while (samples.size >= capacity) samples.removeFirst()
            samples.addLast(sample)
        }
        sink?.invoke(sample)
    }

    /**
     * Records an already aggregated event without reading memory or capturing
     * a stack. This is the only form allowed on high-frequency UI paths.
     */
    fun recordLightweight(
        section: String,
        elapsedNanos: Long,
        variant: PerfVariant = PerfVariant.TREATMENT,
        inputUnits: Int = 0,
        attributes: Map<String, String> = emptyMap(),
    ) {
        if (!enabled) return
        record(
            PerfSample(
                section = section,
                variant = variant,
                elapsedNanos = elapsedNanos.coerceAtLeast(0L),
                memoryBefore = EMPTY_MEMORY_SAMPLE,
                memoryAfter = EMPTY_MEMORY_SAMPLE,
                stack = EMPTY_STACK,
                inputUnits = inputUnits,
                attributes = attributes,
            ),
        )
    }

    fun bumpCounter(name: String) {
        if (!enabled) return
        counters.computeIfAbsent(name) { AtomicLong() }.incrementAndGet()
    }

    fun drainCounter(name: String): Long = counters.remove(name)?.get() ?: 0L

    fun snapshot(): List<PerfSample> = synchronized(samples) { samples.toList() }

    fun clear() {
        synchronized(samples) { samples.clear() }
        counters.clear()
        stackSampleCounter.set(0L)
    }

    companion object {
        const val DEFAULT_CAPACITY = 256
        private val EMPTY_MEMORY_SAMPLE = MemorySample(0L, 0L, 0L)
        private val EMPTY_STACK = StackSnapshot("aggregated", emptyList())
        @PublishedApi internal val UNSAMPLED_STACK = StackSnapshot("unsampled", emptyList())

        val shared = PerfProbe(enabled = false)
    }
}
