package com.luckyagent.android.ui.screens

import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.R
import com.luckyagent.android.ui.components.CloverMark
import com.luckyagent.android.ui.components.rememberSystemReducedMotion
import com.luckyagent.android.ui.components.shouldUseAgslShader
import com.luckyagent.android.ui.theme.CloverTheme
import io.flutter.embedding.android.FlutterTextureView
import io.flutter.embedding.android.FlutterView
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.dart.DartExecutor
import io.flutter.embedding.engine.renderer.FlutterUiDisplayListener
import io.flutter.plugin.common.MethodChannel
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun FlutterTaskHost(
    snapshot: Map<String, Any>,
    onOpenResult: () -> Unit,
    onFallback: () -> Unit,
    modifier: Modifier,
    overlayBackEnabled: Boolean = true,
    onAction: (String, String) -> Unit = { _, _ -> },
) {
    val overlay = remember { mutableStateOf<(() -> Unit)?>(null) }
    BackHandler(enabled = overlayBackEnabled && overlay.value != null) { overlay.value?.invoke() }
    val petPicker = if (snapshot["page"] == "settings") rememberPetPicker() else null
    val action = rememberUpdatedState(onAction)
    val open = rememberUpdatedState(onOpenResult)
    val fallback = rememberUpdatedState(onFallback)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val appearance = LocalFlutterPresentation.current
    val colors = MaterialTheme.colorScheme
    val clover = CloverTheme.colors
    val dark = CloverTheme.isDark
    val reduceMotion = rememberSystemReducedMotion() != false
    val styled = remember(snapshot, appearance, colors, clover, dark, reduceMotion) {
        val style = mapOf(
            "dark" to dark,
            "reduceMotion" to reduceMotion,
            "cloverRadialGlow" to shouldUseAgslShader(),
            "primary" to colors.primary.flutterColor(),
            "onPrimary" to colors.onPrimary.flutterColor(),
            "primaryContainer" to colors.primaryContainer.flutterColor(),
            "onPrimaryContainer" to colors.onPrimaryContainer.flutterColor(),
            "tertiary" to colors.tertiary.flutterColor(),
            "onTertiary" to colors.onTertiary.flutterColor(),
            "tertiaryContainer" to colors.tertiaryContainer.flutterColor(),
            "onTertiaryContainer" to colors.onTertiaryContainer.flutterColor(),
            "background" to colors.background.flutterColor(),
            "surface" to colors.surface.flutterColor(),
            "onSurface" to colors.onSurface.flutterColor(),
            "surfaceContainerLowest" to colors.surfaceContainerLowest.flutterColor(),
            "surfaceContainerLow" to colors.surfaceContainerLow.flutterColor(),
            "surfaceContainer" to colors.surfaceContainer.flutterColor(),
            "surfaceContainerHigh" to colors.surfaceContainerHigh.flutterColor(),
            "surfaceContainerHighest" to colors.surfaceContainerHighest.flutterColor(),
            "surfaceVariant" to colors.surfaceVariant.flutterColor(),
            "onSurfaceVariant" to colors.onSurfaceVariant.flutterColor(),
            "outline" to colors.outline.flutterColor(),
            "outlineVariant" to colors.outlineVariant.flutterColor(),
            "error" to colors.error.flutterColor(),
            "onError" to colors.onError.flutterColor(),
            "errorContainer" to colors.errorContainer.flutterColor(),
            "onErrorContainer" to colors.onErrorContainer.flutterColor(),
            "accentHover" to clover.accentHover.flutterColor(),
            "leaf" to clover.leaf.flutterColor(),
            "warning" to clover.warning.flutterColor(),
            "userBubble" to clover.userBubble.flutterColor(),
            "onUserBubble" to clover.onUserBubble.flutterColor(),
            "codeBg" to clover.codeBg.flutterColor(),
            "codeFg" to clover.codeFg.flutterColor(),
            "codeBorder" to clover.codeBorder.flutterColor(),
        )
        snapshot + ("appearance" to (appearance?.snapshot().orEmpty() + style))
    }
    val displayed = remember { mutableStateOf(false) }
    Box(modifier, propagateMinConstraints = true) {
        AndroidView(
            factory = { context ->
                TaskFrame(
                    context, lifecycle, { open.value() }, { fallback.value() },
                    { name, value -> action.value(name, value) },
                    { overlay.value = it },
                    { displayed.value = true },
                )
            },
            update = {
                it.petPicker = petPicker
                it.update(styled)
            },
            onRelease = { it.release() },
        )
        if (!displayed.value) {
            CloverMark(
                modifier = Modifier.align(Alignment.Center).wrapContentSize(),
                size = 42.dp,
                contentDescription = "正在打开页面",
            )
        }
    }
}

private fun Color.flutterColor(): Long = toArgb().toLong() and 0xffffffffL

private val activeVisits = FlutterVisits()

// One engine per visit. It never owns the Activity, back stack or connection.
private class TaskFrame(
    context: Context,
    private val lifecycle: Lifecycle,
    private val open: () -> Unit,
    private val fallback: () -> Unit,
    private val action: (String, String) -> Unit,
    private val setOverlay: ((() -> Unit)?) -> Unit,
    private val onDisplayed: () -> Unit,
) : FrameLayout(context), FlutterUiDisplayListener {
    private val prefs = context.getSharedPreferences("m1_flutter", Context.MODE_PRIVATE)
    var petPicker: ((MethodChannel.Result) -> Unit)? = null
    private var lease: FlutterVisits.Lease? = null
    private var engine: FlutterEngine? = null
    private var view: FlutterView? = null
    private var channel: MethodChannel? = null
    private var snapshot: Map<String, Any>? = null
    private var version = 0
    private var rendered = 0
    private var published = 0
    private val chat get() = snapshot?.get("page") == "chat" || snapshot?.get("page") == "sessions"
    private var firstFrame = false
    private var ready = false
    private var closed = false
    // A detached View no longer has its old handler when Compose calls onRelease.
    private val deadlines = Handler(Looper.getMainLooper())
    private var waitStartedAt = 0L
    private val timeout = Runnable {
        if (closed || (firstFrame && rendered == version)) return@Runnable
        if (BuildConfig.DEBUG) {
            val elapsed = SystemClock.uptimeMillis() - waitStartedAt
            Log.w("FlutterTaskHost", "elapsed=$elapsed ready=$ready firstFrame=$firstFrame rendered=$rendered version=$version")
        }
        fail()
    }
    private val observer = LifecycleEventObserver { _, event ->
        val life = engine?.lifecycleChannel ?: return@LifecycleEventObserver
        when (event) {
            Lifecycle.Event.ON_RESUME -> life.appIsResumed()
            Lifecycle.Event.ON_PAUSE -> life.appIsInactive()
            Lifecycle.Event.ON_STOP -> life.appIsPaused()
            Lifecycle.Event.ON_DESTROY -> release()
            else -> Unit
        }
    }

    fun update(data: Map<String, Any>) {
        if (closed || snapshot == data) return
        // A stream of refreshes must not keep postponing a stalled frame's deadline.
        if (version == 0 || (firstFrame && rendered == version)) {
            // Software-rendered emulators can take several seconds to compile the first debug frame.
            val debugWorkspaceStart = BuildConfig.DEBUG && version == 0 && data.containsKey("page") &&
                (Build.HARDWARE == "ranchu" || Build.HARDWARE == "goldfish")
            waitStartedAt = SystemClock.uptimeMillis()
            deadlines.postDelayed(timeout, if (debugWorkspaceStart) 25_000L else 5_000L)
        }
        snapshot = data
        version++
        if (engine == null) {
            try {
                start()
            } catch (_: RuntimeException) {
                fail()
            } catch (_: LinkageError) {
                fail()
            }
        } else if (ready && (!chat || published == rendered)) {
            publish()
        }
    }

    private fun start() {
        // Write before loading native code so a failed engine cannot trap the next launch.
        if (lease != null) return
        if (!prefs.edit().putBoolean("in_progress", true).commit()) return fail()
        lease = activeVisits.acquire()
        val runtime = FlutterEngine(context.applicationContext, null, false)
        engine = runtime
        val texture = FlutterTextureView(context).apply { isOpaque = false }
        val flutter = FlutterView(context, texture)
        view = flutter
        flutter.addOnFirstFrameRenderedListener(this)
        flutter.attachToFlutterEngine(runtime)
        addView(flutter, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val bridge = MethodChannel(runtime.dartExecutor.binaryMessenger, "luckyagent/task_detail/v1")
        channel = bridge
        bridge.setMethodCallHandler { call, reply ->
            if (call.method == "petDirectory" || call.method == "petPick") {
                if (closed) return@setMethodCallHandler
                val page = snapshot?.get("page")
                if (call.method == "petDirectory" && (page == "settings" || page == "chat" || page == "tasks")) {
                    reply.success(context.noBackupFilesDir.resolve("pets-v1").absolutePath)
                } else if (call.method == "petPick" && page == "settings" && petPicker != null) {
                    petPicker?.invoke(reply)
                } else {
                    reply.notImplemented()
                }
                return@setMethodCallHandler
            }
            if (call.method == "wenKaiFonts") {
                if (!closed) loadWenKaiFonts(reply)
                return@setMethodCallHandler
            }
            reply.success(null)
            if (closed) return@setMethodCallHandler
            when (call.method) {
                "ready" -> {
                    ready = true
                    publish()
                }
                "rendered" -> if (call.arguments == published) {
                    rendered = published
                    confirm()
                    // Coalesce stream deltas while a frame is being drawn. An acknowledged
                    // frame is progress even if a newer snapshot is already available.
                    if (chat && rendered < version) {
                        if (firstFrame) {
                            deadlines.removeCallbacks(timeout)
                            waitStartedAt = SystemClock.uptimeMillis()
                            deadlines.postDelayed(timeout, 5_000L)
                        }
                        publish()
                    }
                }
                "overlay" -> setOverlay(
                    if (call.arguments == true) ({ bridge.invokeMethod("back", null) }) else null,
                )
                "action" -> {
                    val args = call.arguments as? Map<*, *> ?: return@setMethodCallHandler
                    val source = args["version"] as? Int ?: return@setMethodCallHandler
                    val valid = if (chat) source in 1..published else source == version && rendered == version
                    if (snapshot?.containsKey("page") == true && valid) {
                        action(
                            args["name"] as? String ?: return@setMethodCallHandler,
                            args["value"] as? String ?: return@setMethodCallHandler,
                        )
                    }
                }
                "openResult" -> if (call.arguments == version && rendered == version &&
                    snapshot?.get("canOpen") == true) open()
                else -> fail()
            }
        }
        runtime.dartExecutor.executeDartEntrypoint(DartExecutor.DartEntrypoint.createDefault())
        lifecycle.addObserver(observer)
    }

    private fun loadWenKaiFonts(reply: MethodChannel.Result) {
        lifecycle.coroutineScope.launch {
            val fonts = withContext(Dispatchers.IO) {
                try {
                    listOf(
                        resources.openRawResource(R.font.clover_wenkai_regular).use { it.readBytes() },
                        resources.openRawResource(R.font.clover_wenkai_medium).use { it.readBytes() },
                    )
                } catch (_: IOException) {
                    null
                } catch (_: Resources.NotFoundException) {
                    null
                }
            }
            if (!closed) reply.success(fonts)
        }
    }

    private fun publish() {
        published = version
        channel?.invokeMethod("snapshot", snapshot.orEmpty() + ("version" to version))
    }

    override fun onFlutterUiDisplayed() {
        firstFrame = true
        confirm()
    }

    override fun onFlutterUiNoLongerDisplayed() = Unit

    private fun confirm() {
        if (firstFrame && (rendered == version || (chat && rendered > 0))) {
            onDisplayed()
            if (rendered == version) deadlines.removeCallbacks(timeout)
        }
    }

    private fun fail() {
        if (!closed) fallback()
    }

    fun release() {
        if (closed) return
        closed = true
        petPicker = null
        deadlines.removeCallbacks(timeout)
        lifecycle.removeObserver(observer)
        setOverlay(null)
        channel?.setMethodCallHandler(null)
        view?.removeOnFirstFrameRenderedListener(this)
        view?.detachFromFlutterEngine()
        engine?.lifecycleChannel?.appIsDetached()
        engine?.destroy()
        if (activeVisits.release(lease)) prefs.edit().remove("in_progress").apply()
    }
}
