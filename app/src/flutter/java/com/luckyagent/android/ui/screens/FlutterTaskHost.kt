package com.luckyagent.android.ui.screens

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ProgressBar
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.luckyagent.android.BuildConfig
import io.flutter.embedding.android.FlutterTextureView
import io.flutter.embedding.android.FlutterView
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.dart.DartExecutor
import io.flutter.embedding.engine.renderer.FlutterUiDisplayListener
import io.flutter.plugin.common.MethodChannel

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
    val action = rememberUpdatedState(onAction)
    val open = rememberUpdatedState(onOpenResult)
    val fallback = rememberUpdatedState(onFallback)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val appearance = LocalFlutterPresentation.current
    val colors = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val styled = remember(snapshot, appearance, colors, dark) {
        if (appearance == null) snapshot else snapshot + ("appearance" to (appearance.snapshot() + mapOf(
            "dark" to dark,
            "primary" to colors.primary.flutterColor(),
            "onPrimary" to colors.onPrimary.flutterColor(),
            "primaryContainer" to colors.primaryContainer.flutterColor(),
            "onPrimaryContainer" to colors.onPrimaryContainer.flutterColor(),
            "background" to colors.background.flutterColor(),
            "surface" to colors.surface.flutterColor(),
            "onSurface" to colors.onSurface.flutterColor(),
            "surfaceVariant" to colors.surfaceVariant.flutterColor(),
            "onSurfaceVariant" to colors.onSurfaceVariant.flutterColor(),
            "outline" to colors.outline.flutterColor(),
            "error" to colors.error.flutterColor(),
        )))
    }
    AndroidView(
        modifier = modifier,
        factory = { context ->
            TaskFrame(
                context, lifecycle, { open.value() }, { fallback.value() },
                { name, value -> action.value(name, value) },
                { overlay.value = it },
            )
        },
        update = { it.update(styled) },
        onRelease = { it.release() },
    )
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
) : FrameLayout(context), FlutterUiDisplayListener {
    private val prefs = context.getSharedPreferences("m1_flutter", Context.MODE_PRIVATE)
    private val loading = ProgressBar(context).apply { contentDescription = "正在打开页面" }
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
        addView(loading, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        val bridge = MethodChannel(runtime.dartExecutor.binaryMessenger, "luckyagent/task_detail/v1")
        channel = bridge
        bridge.setMethodCallHandler { call, reply ->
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
            loading.visibility = GONE
            if (rendered == version) deadlines.removeCallbacks(timeout)
        }
    }

    private fun fail() {
        if (!closed) fallback()
    }

    fun release() {
        if (closed) return
        closed = true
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
