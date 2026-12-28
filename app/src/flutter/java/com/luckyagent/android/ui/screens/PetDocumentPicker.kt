package com.luckyagent.android.ui.screens

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import io.flutter.plugin.common.MethodChannel
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_PACK_BYTES = 8 * 1024 * 1024
private class TooLarge : IOException()

private fun ContentResolver.readPet(uri: Uri): ByteArray {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) throw IOException()
    return openInputStream(uri)?.use { stream ->
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val count = stream.read(buffer)
            if (count <= 0) break
            if (bytes.size() + count > MAX_PACK_BYTES) throw TooLarge()
            bytes.write(buffer, 0, count)
        }
        bytes.toByteArray()
    } ?: throw IOException()
}

private class PendingPick(var reply: MethodChannel.Result? = null)

// Registered only by the settings engine. No persistable grants, filesystem
// paths from Dart or broad storage permission are needed.
@Composable
internal fun rememberPetPicker(): (MethodChannel.Result) -> Unit {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val pending = remember { PendingPick() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val reply = pending.reply ?: return@rememberLauncherForActivityResult
        pending.reply = null
        if (uri == null) {
            reply.success(null)
        } else {
            scope.launch {
                try {
                    reply.success(withContext(Dispatchers.IO) { resolver.readPet(uri) })
                } catch (_: TooLarge) {
                    reply.error("too_large", null, null)
                } catch (_: IOException) {
                    reply.error("read_failed", null, null)
                } catch (_: SecurityException) {
                    reply.error("access_denied", null, null)
                }
            }
        }
    }
    return { reply ->
        if (pending.reply != null) {
            reply.error("busy", null, null)
        } else {
            pending.reply = reply
            try {
                picker.launch(arrayOf("*/*"))
            } catch (_: RuntimeException) {
                pending.reply = null
                reply.error("picker_unavailable", null, null)
            }
        }
    }
}
