package com.luckyagent.android.ui.components

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.luckyagent.android.data.openui.OpenUiNode
import com.luckyagent.android.data.openui.htmlDataPatch
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.ReplacedBubbleList
import java.util.concurrent.atomic.AtomicLong

// data_patch is delivered to the existing document. Everything else, including the
// policy, version, initial state and source, belongs to the identity of the document.
internal fun OpenUiNode.samePresentation(other: OpenUiNode): Boolean {
    if (this == other) return true
    if (type != "Html" && type != "WebWidget") return false
    // A full replacement can remove a previous patch. There is no "unpatch" JS API.
    if (htmlDataPatch() != null && other.htmlDataPatch() == null) return false
    val patches = setOf("data_patch", "dataPatch", "data")
    return id == other.id && type == other.type && policy == other.policy &&
        children == other.children && props.minus(patches) == other.props.minus(patches)
}

internal data class OpenUiAddress(val message: String, val tree: String, val node: String)

internal class OpenUiEntry(
    val session: OpenUiSession,
    val address: OpenUiAddress,
    var version: OpenUiNode,
) {
    val native by lazy { OpenUiNativeState() }
    // The existing ViewModel store already limits JSON size and count. Namespace its
    // key to prevent reuse after deletion, replacement or reuse of a tree in another row.
    val storageKey = "openui-" + sequence.incrementAndGet()
    var loaded by mutableStateOf(false)
    var svgScrollY = 0
    var snapshot: String? = null
    var snapshotPatch: String? = null
    var generation = 0L
    var parked: WebView? = null
        internal set

    private companion object {
        val sequence = AtomicLong()
    }
}

/** Owned by one chat composition. All mutations (including WebView callbacks) run on main. */
internal class OpenUiSession(
    val createPage: (Context) -> WebView = ::WebView,
) : ComponentCallbacks2 {
    private val entries = LinkedHashMap<OpenUiAddress, OpenUiEntry>(16, 0.75f, true)
    private val parked = LinkedHashSet<OpenUiEntry>()
    // Record attempts before navigation (a script can run before onPageFinished).
    // Once full, fail closed for automatic calls instead of forgetting older starts.
    private val started = hashSetOf<OpenUiAddress>()
    fun firstLoad(address: OpenUiAddress) = started.size < MAX_ENTRIES && started.add(address)

    val parkedCount get() = parked.size
    private var closed = false
    private var previous: List<ChatBubble>? = null

    fun entry(address: OpenUiAddress, node: OpenUiNode): OpenUiEntry {
        val current = entries[address]
        if (current != null && current.version.samePresentation(node)) return current
        return OpenUiEntry(this, address, node)
    }

    fun register(entry: OpenUiEntry) {
        if (closed) return
        val old = entries.put(entry.address, entry)
        if (old != null && old !== entry) discard(old)
        if (entries.size > MAX_ENTRIES) discard(entries.remove(entries.keys.first())!!)
    }

    fun reconcile(bubbles: List<ChatBubble>) {
        if (previous === bubbles) return
        // Streaming text normally replaces a single row. Do not rescan a long history per token.
        val old = previous
        previous = bubbles
        if (old != null && bubbles is ReplacedBubbleList && (bubbles.source === old ||
                (old is ReplacedBubbleList && old.source === bubbles.source &&
                    old.replacementIndex == bubbles.replacementIndex))) {
            val before = old[bubbles.replacementIndex]
            if (before.id == bubbles.replacement.id && before.openUi === bubbles.replacement.openUi) return
        }
        if (entries.isEmpty()) return
        val trees = bubbles.mapNotNull { row -> row.openUi?.let { row.id to it } }.toMap()
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val (address, entry) = iterator.next()
            val tree = trees[address.message]
            val current = tree?.takeIf { it.treeId == address.tree }?.nodes
                ?.singleOrNull { it.id == address.node }
            if (current == null || !entry.version.samePresentation(current)) {
                iterator.remove()
                discard(entry)
            } else {
                entry.version = current
            }
        }
    }

    fun take(entry: OpenUiEntry): WebView? {
        parked.remove(entry)
        return entry.parked.also { entry.parked = null }
    }

    fun park(entry: OpenUiEntry, view: WebView) {
        if (closed || entries[entry.address] !== entry) {
            view.destroy()
            return
        }
        take(entry)?.destroy()
        entry.parked = view
        parked.add(entry)
        if (parked.size > MAX_PARKED) take(parked.first())?.destroy()
    }

    private fun discard(entry: OpenUiEntry) {
        entry.generation++
        entry.snapshot = null
        take(entry)?.destroy()
    }

    fun trim() {
        while (parked.isNotEmpty()) take(parked.first())?.destroy()
    }

    fun close() {
        closed = true
        entries.values.forEach(::discard)
        entries.clear()
        started.clear()
        previous = null
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onLowMemory() = trim()
    override fun onTrimMemory(level: Int) = trim()

    companion object {
        const val MAX_ENTRIES = 96
        const val MAX_PARKED = 3
    }
}

@Composable
internal fun rememberOpenUiSession(
    sessionId: String,
    connection: Long,
    bubbles: List<ChatBubble>,
    createPage: (Context) -> WebView = ::WebView,
): OpenUiSession {
    val context = LocalContext.current.applicationContext
    val session = remember(sessionId, connection, context) { OpenUiSession(createPage) }
    DisposableEffect(session) {
        context.registerComponentCallbacks(session)
        onDispose {
            context.unregisterComponentCallbacks(session)
            session.close()
        }
    }
    SideEffect { session.reconcile(bubbles) }
    return session
}
