package com.luckyagent.android.ui.components

import android.content.Context
import android.util.AndroidRuntimeException
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserReaderHostInstrumentedTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun providerUnavailableLeavesAnEmptyReleasableHost() = onMain {
        val host = BrowserReaderHost(context)
        assertNull(host.attachReader { throw AndroidRuntimeException("missing provider") })
        assertNull(host.attachReader { throw UnsatisfiedLinkError("broken provider") })
        host.releaseReader(rendererGone = false)
        assertEquals(0, host.childCount)
    }

    @Test
    fun rendererLossDetachesBeforeDestroyAndDoesNotRunNormalTeardown() = onMain {
        assumeNotNull(WebView.getCurrentWebViewPackage())
        val host = BrowserReaderHost(context)
        val reader = RecordingReader(context)
        host.attachReader { reader }
        reader.events.clear()
        host.releaseReader(rendererGone = true)
        host.releaseReader(rendererGone = false)
        assertEquals(0, host.childCount)
        assertEquals(listOf("destroy"), reader.events)
    }

    // Propagate assertions and assumptions to the instrumentation runner, not the UI looper.
    private fun onMain(block: () -> Unit) {
        var outcome: Result<Unit>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { outcome = runCatching(block) }
        checkNotNull(outcome).getOrThrow()
    }

    private class RecordingReader(context: Context) : WebView(context) {
        val events = mutableListOf<String>()
        override fun stopLoading() { events.add("stop"); super.stopLoading() }
        override fun onPause() { events.add("pause"); super.onPause() }
        override fun destroy() {
            assertNull(parent)
            events.add("destroy")
            super.destroy()
        }
    }
}
