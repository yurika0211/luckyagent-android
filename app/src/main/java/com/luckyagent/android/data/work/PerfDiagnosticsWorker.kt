package com.luckyagent.android.data.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.luckyagent.android.LuckyAgentApp
import com.luckyagent.android.data.api.PerfDiagnosticsHttpException
import com.luckyagent.android.data.api.PerfDiagnosticsUploadRequest
import com.luckyagent.android.perf.PendingPerfCapture
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_BATCH_BYTES = 3 * 1024 * 1024

class PerfDiagnosticsWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val app = applicationContext as? LuckyAgentApp ?: return@withContext Result.failure()
        val settings = app.container.settingsRepository.awaitSettingsOrNull() ?: return@withContext Result.failure()
        if (!settings.performanceDiagnosticsEnabled || settings.connectionMode == "standalone") return@withContext Result.success()
        if (settings.apiBase.isBlank()) return@withContext Result.success()

        val captures = app.container.perfDiagnostics.pendingCaptures()
        for (capture in captures) {
            val upload = try {
                capture.eventsFile.bufferedReader().use { reader ->
                    uploadCapture(app, capture, gzipPerfBatches(reader.lineSequence()))
                }
            } catch (_: java.io.IOException) {
                // Turning diagnostics off can remove a queued file while this worker is stopping.
                if (!capture.eventsFile.exists()) continue
                return@withContext Result.retry()
            }
            when (upload) {
                UploadCaptureResult.Success, UploadCaptureResult.Discard ->
                    app.container.perfDiagnostics.deleteCapture(capture.directory)
                UploadCaptureResult.Retry -> return@withContext Result.retry()
            }
        }
        Result.success()
    }

    private suspend fun uploadCapture(
        app: LuckyAgentApp,
        capture: PendingPerfCapture,
        batches: Sequence<ByteArray>,
    ): UploadCaptureResult {
        for ((sequence, payload) in batches.withIndex()) {
            val request = PerfDiagnosticsUploadRequest(
                captureId = capture.manifest.captureId,
                sequence = sequence.toLong(),
                endpointHash = capture.manifest.endpointHash,
                sessionHash = capture.manifest.sessionHash,
                appVersion = capture.manifest.appVersion,
                deviceModel = capture.manifest.deviceModel,
                screenClass = capture.manifest.screenClass,
                startedAt = capture.manifest.startedAt,
                endedAt = capture.manifest.endedAt,
                sampleCount = capture.manifest.sampleCount,
                payloadBase64 = Base64.getEncoder().encodeToString(payload),
                payloadSHA256 = sha256(payload),
            )
            val result = try {
                app.container.api.uploadPerformanceDiagnostics(request)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            result?.onSuccess { response ->
                if (response.captureId != request.captureId || response.sequence != request.sequence) {
                    return UploadCaptureResult.Discard
                }
            }?.onFailure { error ->
                if (error is PerfDiagnosticsHttpException && error.statusCode in 400..499) {
                    return UploadCaptureResult.Discard
                }
            }
            if (result == null || result.isFailure) {
                val nextAttempt = capture.manifest.attempts + 1
                if (nextAttempt <= 1) {
                    app.container.perfDiagnostics.markAttempt(capture.directory, nextAttempt)
                    return UploadCaptureResult.Retry
                }
                return UploadCaptureResult.Discard
            }
        }
        return UploadCaptureResult.Success
    }

    private fun sha256(payload: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }

    private sealed interface UploadCaptureResult {
        data object Success : UploadCaptureResult
        data object Retry : UploadCaptureResult
        data object Discard : UploadCaptureResult
    }
}


// A capture stays on disk. Hold one batch at a time and keep the existing
// newline and compressed-byte boundaries for a retried (captureId, sequence).
internal fun gzipPerfBatches(lines: Sequence<String>, maxBytes: Int = MAX_BATCH_BYTES): Sequence<ByteArray> = sequence {
    val raw = ByteArrayOutputStream()
    fun compressBatch(): ByteArray {
        val compressed = ByteArrayOutputStream()
        GZIPOutputStream(compressed).use { raw.writeTo(it) }
        raw.reset()
        return compressed.toByteArray()
    }
    for (line in lines) {
        val bytes = (line + "\n").toByteArray(Charsets.UTF_8)
        if (raw.size() > 0 && raw.size() + bytes.size > maxBytes) yield(compressBatch())
        raw.write(bytes)
    }
    if (raw.size() > 0) yield(compressBatch())
}
