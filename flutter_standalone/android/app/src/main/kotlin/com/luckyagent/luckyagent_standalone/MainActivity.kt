package com.luckyagent.luckyagent_standalone

import android.app.Activity
import android.content.Intent
import android.net.Uri
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugin.common.StandardMethodCodec
import java.io.IOException
import kotlin.concurrent.thread

class MainActivity : FlutterActivity() {
    private data class AttachmentExport(val bytes: ByteArray, val result: MethodChannel.Result)

    private var files: MethodChannel? = null
    private var legacy: MethodChannel? = null
    private var pairing: MethodChannel? = null
    private var links: MethodChannel? = null
    private var export: AttachmentExport? = null
    private var delivery: DeliveryPlayer? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        val messenger = flutterEngine.dartExecutor.binaryMessenger
        delivery = DeliveryPlayer(applicationContext, flutterEngine)
        legacy = MethodChannel(messenger, "luckyagent.standalone/legacy",
            StandardMethodCodec.INSTANCE, messenger.makeBackgroundTaskQueue())
        legacy?.setMethodCallHandler { call, result ->
            val source = LegacyAndroidData(applicationContext)
            when (call.method) {
                "available" -> result.success(source.available())
                "snapshot" -> try {
                    result.success(source.snapshot())
                } catch (_: Exception) {
                    result.error("legacy_unreadable", "Cannot read legacy settings or histories", null)
                }
                else -> result.notImplemented()
            }
        }
        pairing = MethodChannel(messenger, "luckyagent.standalone/pairing",
            StandardMethodCodec.INSTANCE, messenger.makeBackgroundTaskQueue())
        pairing?.setMethodCallHandler { call, result ->
            if (call.method != "decodeImage") {
                result.notImplemented()
                return@setMethodCallHandler
            }
            val bytes = call.arguments as? ByteArray
            result.success(bytes?.let { runCatching { PairingQrImage.decode(it) }.getOrNull() })
        }
        links = MethodChannel(messenger, "luckyagent.standalone/links")
        links?.setMethodCallHandler { call, result ->
            if (call.method != "openBrowser") {
                result.notImplemented()
                return@setMethodCallHandler
            }
            val url = (call.arguments as? String)?.let(Uri::parse)
            if (url == null || url.scheme != "https" || url.host.isNullOrBlank() ||
                url.encodedUserInfo != null || url.port !in setOf(-1, 443)
            ) {
                result.success(false)
                return@setMethodCallHandler
            }
            val opened = runCatching {
                startActivity(Intent(Intent.ACTION_VIEW, url).addCategory(Intent.CATEGORY_BROWSABLE))
            }.isSuccess
            result.success(opened)
        }
        files = MethodChannel(messenger, "luckyagent.standalone/files")
        files?.setMethodCallHandler { call, result ->
            if (call.method != "saveAttachment") {
                result.notImplemented()
                return@setMethodCallHandler
            }
            val bytes = call.argument<ByteArray>("bytes")
            val name = call.argument<String>("name")
            if (bytes == null || bytes.size > MAX_BYTES || name.isNullOrBlank() ||
                name.length > 180 || name.any { it == '/' || it == '\\' || it.code < 32 }
            ) {
                result.error("invalid_file", "Invalid attachment export", null)
                return@setMethodCallHandler
            }
            if (export != null) {
                result.error("busy", "An attachment export is already open", null)
                return@setMethodCallHandler
            }
            export = AttachmentExport(bytes, result)
            val chooser = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_TITLE, name)
            }
            try {
                @Suppress("DEPRECATION")
                startActivityForResult(chooser, SAVE_ATTACHMENT)
            } catch (_: android.content.ActivityNotFoundException) {
                export = null
                result.error("picker_unavailable", "No document picker available", null)
            }
        }
    }

    @Deprecated("Activity result for the document provider")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != SAVE_ATTACHMENT) return
        val pending = export ?: return
        val destination = data?.data
        if (resultCode != Activity.RESULT_OK || destination == null) {
            export = null
            pending.result.success(false)
            return
        }
        thread(name = "attachment-export") {
            val saved = runCatching {
                contentResolver.openOutputStream(destination, "w")?.use { it.write(pending.bytes) }
                    ?: throw IOException("The selected document is unavailable")
            }.isSuccess
            runOnUiThread {
                if (export === pending) {
                    export = null
                    if (saved) pending.result.success(true)
                    else pending.result.error("write_failed", "Could not save attachment", null)
                }
            }
        }
    }

    override fun onStop() {
        delivery?.stop()
        super.onStop()
    }

    override fun cleanUpFlutterEngine(flutterEngine: FlutterEngine) {
        delivery?.dispose()
        delivery = null
        legacy?.setMethodCallHandler(null)
        legacy = null
        pairing?.setMethodCallHandler(null)
        pairing = null
        links?.setMethodCallHandler(null)
        links = null
        files?.setMethodCallHandler(null)
        files = null
        export?.result?.success(false)
        export = null
        super.cleanUpFlutterEngine(flutterEngine)
    }

    private companion object {
        const val SAVE_ATTACHMENT = 34720
        const val MAX_BYTES = 31 * 1024 * 1024
    }
}
