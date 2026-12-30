package com.luckyagent.android.data.work

import java.io.ByteArrayInputStream
import java.util.zip.GZIPInputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PerfBatchTest {
    @Test
    fun streamsStableUtf8BatchesWithoutReadingTheRemainder() {
        var read = 0
        val lines = sequenceOf("first", "二", "third").onEach { read++ }
        val batches = gzipPerfBatches(lines, maxBytes = 7).iterator()
        val first = batches.next()

        assertEquals(2, read)
        assertEquals("first\n", decompress(first))
        assertEquals(listOf("二\n", "third\n"), batches.asSequence().map(::decompress).toList())
        assertArrayEquals(first, gzipPerfBatches(sequenceOf("first", "二"), maxBytes = 7).first())
    }

    private fun decompress(bytes: ByteArray): String =
        GZIPInputStream(ByteArrayInputStream(bytes)).bufferedReader().use { it.readText() }
}
