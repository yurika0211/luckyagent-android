package com.luckyagent.android.data.api

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LegacyDownloadTest {
    @get:Rule val folder = TemporaryFolder()
    private val name = "deliverables-bundle.zip"

    @Test
    fun simultaneousBundlesWithTheSameRequestedNameKeepBothPayloads() = runBlocking {
        withTimeout(10_000) {
            val directory = folder.newFolder()
            val existing = File(directory, name).apply { writeText("existing") }
            val ready = List(2) { CompletableDeferred<Unit>() }
            val downloads = List(2) { index ->
                async(Dispatchers.IO) {
                    saveLegacyDownload(directory, name) { stream ->
                        stream.write("message $index".toByteArray())
                        ready[index].complete(Unit)
                        ready[1 - index].await()
                    }
                }
            }
            val files = downloads.map { it.await() }
            assertEquals(listOf("message 0", "message 1"), files.map { it.readText() })
            assertEquals("existing", existing.readText())
            assertEquals(3, directory.listFiles()!!.size)
        }
    }

    @Test
    fun cancellingOneBundleRemovesOnlyItsPartialFile() = runBlocking {
        withTimeout(10_000) {
            val directory = folder.newFolder()
            val started = CompletableDeferred<Unit>()
            val cancelled = launch(Dispatchers.IO) {
                saveLegacyDownload(directory, name) { stream ->
                    stream.write("cancelled".toByteArray())
                    started.complete(Unit)
                    awaitCancellation()
                }
            }
            started.await()
            val saved = saveLegacyDownload(directory, name) { stream ->
                stream.write("message ".toByteArray())
                cancelled.cancelAndJoin()
                stream.write("2".toByteArray())
            }
            assertEquals(name, saved.name)
            assertEquals("message 2", saved.readText())
            assertEquals(listOf(saved), directory.listFiles()!!.toList())
        }
    }
}
