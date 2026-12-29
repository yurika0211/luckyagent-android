package com.luckyagent.android.data.api

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.luckyagent.android.BuildConfig
import com.luckyagent.android.data.settings.SettingsRepository
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.util.resolveAttachmentDownloadUrl
import com.luckyagent.android.perf.PerfProbe
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.logging.HttpLoggingInterceptor
import okio.BufferedSink
import okio.utf8Size
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit

/** Saved chat attachment. [uri] is a MediaStore content Uri on API 29+, otherwise a file Uri. */
data class AttachmentDownload(
    val uri: Uri,
    val displayName: String,
)

/** API 26–28 has no MediaStore pending entries. Publish only to a name reserved by this request. */
internal suspend fun saveLegacyDownload(
    directory: File,
    displayName: String,
    write: suspend (OutputStream) -> Unit,
): File {
    require(displayName.isNotBlank() && displayName != "." && displayName != ".." &&
        '/' !in displayName && '\\' !in displayName)
    directory.mkdirs()
    val partial = File.createTempFile(".download-", ".part", directory)
    try {
        partial.outputStream().use { write(it) }
        currentCoroutineContext().ensureActive()
        val dot = displayName.lastIndexOf('.').takeIf { it > 0 } ?: displayName.length
        val stem = displayName.substring(0, dot)
        val extension = displayName.substring(dot)
        var target = File(directory, displayName)
        var number = 1
        while (!target.createNewFile()) {
            currentCoroutineContext().ensureActive()
            target = File(directory, "$stem-${number++}$extension")
        }
        try {
            currentCoroutineContext().ensureActive()
            Files.move(partial.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return target
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    } finally {
        partial.delete()
    }
}

internal fun ClientSettings.sessionRequest(id: String? = null, query: String = ""): Request.Builder {
    val path = "/api/v1/sessions"
    if (id != null) {
        require(id == id.trim()) { "invalid session id" }
        return managementRequest(path, id)
    }
    val request = managementRequest(path)
    if (query.isNotBlank()) {
        request.url(request.build().url.newBuilder().addQueryParameter("q", query).build())
    }
    return request
}

private data class ManagementConnectionSnapshot(val settings: ClientSettings)

internal fun Request.managementConnection(): ClientSettings? =
    tag(ManagementConnectionSnapshot::class.java)?.settings

internal fun ClientSettings.managementRequest(path: String, vararg segments: String): Request.Builder {
    val endpoint = (apiBase.trim().trimEnd('/') + path).toHttpUrlOrNull()
        ?: error("服务地址无效")
    val target = endpoint.newBuilder()
    for (raw in segments) {
        val segment = raw.trim()
        require(segment.isNotEmpty() && segment != "." && segment != "..") { "invalid item id" }
        target.addPathSegment(segment)
    }
    return Request.Builder().url(target.build())
        .tag(ManagementConnectionSnapshot::class.java, ManagementConnectionSnapshot(this))
}

internal fun ClientSettings.managementQueryRequest(path: String, query: Map<String, String>): Request.Builder {
    val request = managementRequest(path)
    val target = request.build().url.newBuilder()
    query.forEach { (name, value) -> target.addQueryParameter(name, value) }
    return request.url(target.build())
}

internal fun ClientSettings.attachmentDownloadRequest(raw: String): Request {
    val target = resolveAttachmentDownloadUrl(raw, apiBase)?.toHttpUrlOrNull()
        ?: error("附件 URL 无效")
    val base = apiBase.trim().toHttpUrlOrNull()
    val sameOrigin = base != null && target.host == base.host && target.port == base.port && target.scheme == base.scheme
    val auth = if (sameOrigin) this else copy(apiKey = "")
    return Request.Builder().url(target)
        .tag(ManagementConnectionSnapshot::class.java, ManagementConnectionSnapshot(auth))
        .get().build()
}

/** Streams picker content into OkHttp without holding a full attachment in RAM. */
private class ContentResolverRequestBody(
    private val resolver: ContentResolver,
    private val uri: Uri,
    private val mime: String,
) : okhttp3.RequestBody() {
    override fun contentType() = mime.toMediaType()

    override fun contentLength(): Long = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(cursor.getColumnIndexOrThrow(OpenableColumns.SIZE)) else -1L
        } ?: -1L
    }.getOrDefault(-1L)

    override fun writeTo(sink: BufferedSink) {
        val input = resolver.openInputStream(uri) ?: error("无法读取所选文件")
        input.use {
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            val output = sink.outputStream()
            while (true) {
                val read = it.read(buffer)
                if (read < 0) break
                total += read
                require(total <= 31L * 1024L * 1024L) { "文件不能超过 31 MB" }
                output.write(buffer, 0, read)
            }
        }
    }
}

class LuckyAgentApi(
    private val settingsRepository: SettingsRepository,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private val logging = HttpLoggingInterceptor().apply {
        level = HttpLoggingInterceptor.Level.BASIC
    }

    private val client: OkHttpClient = SharedHttpClient.base.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val snap = chain.request().managementConnection()
                ?: throw java.io.IOException("Missing request connection")
            val req = chain.request().newBuilder()
            val key = snap.apiKey.trim()
            if (key.isNotEmpty()) {
                if (snap.useBearer) {
                    req.header("Authorization", "Bearer $key")
                } else {
                    req.header("X-API-Key", key)
                }
            }
            req.header("Accept", "application/json")
            chain.proceed(req.build())
        }
        .apply {
            // BASIC logging is useful during local development, but it adds
            // work to every request and is unnecessary in a release build.
            if (BuildConfig.DEBUG) addInterceptor(logging)
        }
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val managementClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val pluginClient = managementClient.newBuilder()
        .readTimeout(100, TimeUnit.SECONDS)
        .callTimeout(110, TimeUnit.SECONDS)
        .build()

    suspend fun listPlugins(
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<PluginListResponse> =
        pluginRequest("/api/v1/plugins", "GET", origin = origin)

    suspend fun installPlugin(request: PluginInstallRequest): Result<PluginChangeResponse> =
        pluginRequest("/api/v1/plugins", "POST", json.encodeToString(request))

    suspend fun setPluginEnabled(
        name: String,
        enabled: Boolean,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<PluginChangeResponse> =
        pluginRequest(pluginPath(name) + if (enabled) "/enable" else "/disable", "POST", "{}", origin = origin)

    suspend fun updatePlugin(name: String, trust: Boolean): Result<PluginChangeResponse> =
        pluginRequest(pluginPath(name) + "/update", "POST", json.encodeToString(PluginUpdateRequest(trust)))

    suspend fun removePlugin(name: String): Result<PluginChangeResponse> =
        pluginRequest(pluginPath(name), "DELETE")

    private fun pluginPath(name: String): String {
        require(name.length in 1..48 && Regex("[a-z0-9]+(?:-[a-z0-9]+)*").matches(name)) { "插件名称无效" }
        return "/api/v1/plugins/$name"
    }

    // Capture the selected host before suspension, never on the IO worker.
    private suspend inline fun <T> withManagementConnection(
        connection: ClientSettings = settingsRepository.snapshot(),
        crossinline block: suspend (ClientSettings) -> T,
    ): T {
        return withContext(Dispatchers.IO) { block(connection) }
    }

    private suspend inline fun <reified T> pluginRequest(
        path: String,
        method: String,
        payload: String? = null,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<T> =
        withManagementConnection(origin) { connection ->
            try {
                val request = connection.managementRequest(path)
                    .method(method, payload?.toRequestBody(jsonMedia))
                    .build()
                pluginClient.newCall(request).readResponse { response ->
                    val body = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        if (response.code == 404 && method == "GET" && path == "/api/v1/plugins") {
                            error("服务端尚不支持插件管理，请升级 LuckyAgent 服务后重试。")
                        }
                        error("插件操作失败（${response.code}）：${gatewayError(body)}")
                    }
                    Result.success(json.decodeFromString<T>(body))
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
        }

    private inline fun <T> runApiCatching(block: () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Throwable) {
            Result.failure(error)
        }

    suspend fun uploadAttachment(
        resolver: ContentResolver,
        uri: Uri,
        fileName: String,
        origin: ClientSettings,
    ): Result<MediaAttachment> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val mime = resolver.getType(uri) ?: "application/octet-stream"
            val fileBody = ContentResolverRequestBody(resolver, uri, mime)
            fileBody.contentLength().takeIf { it >= 0L }?.let { length ->
                require(length <= MaxUploadBytes) { "文件不能超过 31 MB" }
            }
            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, fileBody)
                .build()
            val request = connection.managementRequest("/api/v1/uploads").post(multipart).build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("upload ${resp.code}: $body")
                json.decodeFromString(UploadResponse.serializer(), body).attachments.firstOrNull()
                    ?: error("服务器没有返回附件信息")
            }
        }
    }

    private companion object {
        const val MaxUploadBytes = 31L * 1024L * 1024L
        const val MaxDownloadBytes = 31L * 1024L * 1024L
    }

    /**
     * Downloads with a captured connection. Only that origin receives a key.
     */
    suspend fun downloadAttachment(
        context: Context,
        attachment: MediaAttachment,
        origin: ClientSettings = settingsRepository.snapshot(),
        onProgress: (bytesCopied: Long, contentLength: Long?) -> Unit = { _, _ -> },
    ): Result<AttachmentDownload> =
        withManagementConnection(origin) { connection ->
            runApiCatching {
                val rawUrl = attachment.fileUrl?.trim().orEmpty()
                require(rawUrl.isNotBlank()) { "附件没有可下载的 URL" }
                val request = connection.attachmentDownloadRequest(rawUrl)
                val fileName = attachment.fileName
                    ?.trim()
                    ?.replace('/', '_')
                    ?.replace('\\', '_')
                    ?.takeIf { it.isNotBlank() }
                    ?: "luckyagent-attachment"
                val destinationName = uniqueDownloadName(context, fileName)
                val mime = attachment.mimeType?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
                val downloadClient = if (request.managementConnection()?.apiKey.isNullOrBlank()) client else managementClient
                downloadClient.newCall(request).readResponse { response ->
                    if (!response.isSuccessful) {
                        val snippet = response.body?.string().orEmpty()
                            .replace(Regex("\\s+"), " ")
                            .trim()
                            .take(180)
                        error(
                            if (snippet.isEmpty()) "HTTP ${response.code}"
                            else "HTTP ${response.code}: $snippet",
                        )
                    }
                    val body = response.body ?: error("服务器返回了空文件")
                    val contentLength = body.contentLength().takeIf { it >= 0L }
                    if (contentLength != null && contentLength > MaxDownloadBytes) {
                        error("文件不能超过 31 MB")
                    }
                    body.byteStream().use { source ->
                        streamAttachmentBody(context, source, destinationName, mime, contentLength, onProgress)
                    }
                }
            }
        }

    private suspend fun streamAttachmentBody(
        context: Context,
        source: java.io.InputStream,
        displayName: String,
        mime: String,
        contentLength: Long?,
        onProgress: (bytesCopied: Long, contentLength: Long?) -> Unit,
    ): AttachmentDownload {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = context.contentResolver.insert(collection, values)
                ?: error("无法写入系统下载目录")
            try {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: error("无法写入系统下载目录")
                output.use { copyDownloadStream(source, it, contentLength, onProgress) }
                val published = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
                context.contentResolver.update(uri, published, null, null)
                return AttachmentDownload(uri, displayName)
            } catch (cancelled: CancellationException) {
                context.contentResolver.delete(uri, null, null)
                throw cancelled
            } catch (error: Throwable) {
                context.contentResolver.delete(uri, null, null)
                throw error
            }
        }
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: error("应用下载目录不可用")
        val target = saveLegacyDownload(dir, displayName) {
            copyDownloadStream(source, it, contentLength, onProgress)
        }
        return AttachmentDownload(Uri.fromFile(target), target.name)
    }

    private suspend fun copyDownloadStream(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        contentLength: Long?,
        onProgress: (bytesCopied: Long, contentLength: Long?) -> Unit,
    ) {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var copied = 0L
        var lastEmitMs = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            output.write(buffer, 0, count)
            copied += count
            if (copied > MaxDownloadBytes) error("文件不能超过 31 MB")
            val now = android.os.SystemClock.elapsedRealtime()
            val finished = contentLength != null && copied >= contentLength
            if (lastEmitMs == 0L || now - lastEmitMs >= 100L || finished) {
                lastEmitMs = now
                onProgress(copied, contentLength)
            }
        }
        onProgress(copied, contentLength)
    }

    private fun uniqueDownloadName(context: Context, requested: String): String {
        if (!mediaStoreDownloadExists(context, requested)) return requested
        val dot = requested.lastIndexOf('.')
        val stem = if (dot > 0) requested.substring(0, dot) else requested
        val ext = if (dot > 0) requested.substring(dot) else ""
        return "$stem-${System.currentTimeMillis()}$ext"
    }

    private fun mediaStoreDownloadExists(context: Context, displayName: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        return context.contentResolver.query(
            collection,
            arrayOf(MediaStore.Downloads._ID),
            "${MediaStore.Downloads.DISPLAY_NAME} = ?",
            arrayOf(displayName),
            null,
        )?.use { it.moveToFirst() } ?: false
    }

    suspend fun inspectContext(sessionId: String): Result<ContextInspectResponse> =
        withManagementConnection { connection ->
            runApiCatching {
                val id = sessionId.trim()
                require(id.isNotEmpty()) { "session id required" }
                val request = connection.managementQueryRequest("/api/v1/context", mapOf(
                        "session_id" to id,
                        "inspect" to "1",
                        "include_messages" to "1",
                ))
                    .get()
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("context ${resp.code}: $body")
                    json.decodeFromString(ContextInspectResponse.serializer(), body)
                }
            }
        }

    suspend fun listApprovals(origin: ClientSettings = settingsRepository.snapshot()): Result<List<PendingApproval>> =
        withManagementConnection(origin) { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/approvals").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("approvals ${resp.code}: $body")
                json.decodeFromString(ApprovalsResponse.serializer(), body).approvals.orEmpty()
            }
        }
    }

    suspend fun resolveApproval(
        approval: PendingApproval,
        decision: String,
        input: String = "",
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
            runApiCatching {
                val payload = json.encodeToString(
                    ApprovalResolutionRequest.serializer(),
                    ApprovalResolutionRequest(
                        provider = approval.provider,
                        approvalId = approval.id,
                        decision = decision,
                        input = input,
                    ),
                )
                val request = connection.managementRequest("/api/v1/approvals")
                    .post(payload.toRequestBody(jsonMedia))
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("resolve approval ${resp.code}: $body")
                }
            }
        }

    suspend fun soul(): Result<SoulInfo> = withManagementConnection { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/soul").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("soul ${resp.code}: $body")
                json.decodeFromString(SoulInfo.serializer(), body)
            }
        }
    }

    /**
     * Rewrites a composer draft without opening a session.
     * The server owns the expand instruction; the client only sends the draft.
     */
    suspend fun expandDraft(
        draft: String,
        timeoutMs: Long? = null,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<String> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val message = draft.trim()
            require(message.isNotEmpty()) { "草稿是空的" }
            val payload = json.encodeToString(DraftExpandRequest(message = message))
            val request = connection.managementRequest("/api/v1/chat/complete")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            val call = managementClient.newCall(request)
            timeoutMs?.takeIf { it > 0 }?.let { call.timeout().timeout(it, TimeUnit.MILLISECONDS) }
            call.readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error(gatewayError(body))
                val decoded = json.decodeFromString(DraftExpandResponse.serializer(), body)
                decoded.error?.takeIf { it.isNotBlank() }?.let { error(it) }
                decoded.response.trim().ifBlank { error("扩写没有返回文字") }
            }
        }
    }

    suspend fun healthDetail(): Result<String> = healthDetailTimed().map { it.body }

    data class HealthDetailReading(val body: String, val rttMs: Long)

    /** Body plus client RTT of this same GET. Failures carry no elapsed time. */
    suspend fun healthDetailTimed(): Result<HealthDetailReading> = withManagementConnection { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/health/detail").get().build()
            val started = SystemClock.elapsedRealtime()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                val rttMs = (SystemClock.elapsedRealtime() - started).coerceAtLeast(0)
                if (!resp.isSuccessful) error("health detail ${resp.code}: $body")
                HealthDetailReading(body = body.ifBlank { "{}" }, rttMs = rttMs)
            }
        }
    }

    suspend fun healthLive(): Result<String> = withManagementConnection { connection ->
        var status = 0
        var bytes = 0
        PerfProbe.shared.measure(
            section = "api.health_live",
            attributes = {
                mapOf(
                    "path" to "/api/v1/health/live",
                    "status_code" to status.toString(),
                    "response_bytes" to bytes.toString(),
                )
            },
        ) {
            runApiCatching {
            val request = connection.managementRequest("/api/v1/health/live").get().build()
            managementClient.newCall(request).readResponse { resp ->
                status = resp.code
                val body = resp.body?.string().orEmpty()
                bytes = body.utf8Size().toInt()
                if (!resp.isSuccessful) error("health ${resp.code}: $body")
                body.ifBlank { """{"ok":true}""" }
            }
            }
        }
    }

    suspend fun uploadPerformanceDiagnostics(
        request: PerfDiagnosticsUploadRequest,
    ): Result<PerfDiagnosticsUploadResponse> = withManagementConnection { connection ->
        runApiCatching {
            val payload = json.encodeToString(request)
            val httpRequest = connection.managementRequest("/api/v1/diagnostics/perf")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(httpRequest).readResponse { response ->
                val body = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw PerfDiagnosticsHttpException(response.code, body)
                }
                json.decodeFromString<PerfDiagnosticsUploadResponse>(body)
            }
        }
    }

    suspend fun listModels(
        kind: String? = null,
        refresh: Boolean = false,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<ModelsResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val query = buildMap<String, String> {
                kind?.trim()?.takeIf { it.isNotEmpty() }?.let { put("kind", it) }
                if (refresh) put("refresh", "1")
            }
            val request = connection.managementQueryRequest("/api/v1/models", query).get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("models ${resp.code}: $body")
                val decoded = json.decodeFromString(ModelsResponse.serializer(), body)
                decoded.error?.takeIf { it.isNotBlank() }?.let { error(it) }
                decoded
            }
        }
    }

    suspend fun switchModel(
        kind: String,
        model: String,
        provider: String? = null,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> =
        withManagementConnection(origin) { connection ->
            runApiCatching {
                require(kind.isNotBlank()) { "model kind required" }
                require(model.isNotBlank()) { "model id required" }
                val payload = json.encodeToString(
                    SwitchModelRequest(
                        kind = kind,
                        model = model,
                        provider = provider?.takeIf { it.isNotBlank() },
                    ),
                )
                val request = connection.managementRequest("/api/v1/models/switch")
                    .post(payload.toRequestBody(jsonMedia))
                    .header("Content-Type", "application/json")
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("model switch ${resp.code}: $body")
                }
            }
        }

    suspend fun getModelEffort(
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<ModelEffortResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/models/effort").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("model effort ${resp.code}: $body")
                json.decodeFromString(ModelEffortResponse.serializer(), body)
            }
        }
    }

    suspend fun setModelEffort(
        effort: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<ModelEffortResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            require(effort.isNotBlank()) { "effort required" }
            val payload = json.encodeToString(ModelEffortRequest(effort.trim().lowercase()))
            val request = connection.managementRequest("/api/v1/models/effort")
                .put(payload.toRequestBody(jsonMedia)).header("Content-Type", "application/json").build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("model effort ${resp.code}: $body")
                json.decodeFromString(ModelEffortResponse.serializer(), body)
            }
        }
    }

    suspend fun getRuntimeConfig(
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<RuntimeConfigSnapshot> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/config").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("config ${resp.code}: $body")
                RuntimeConfigSnapshot(json.parseToJsonElement(body).jsonObject, resp.header("ETag"))
            }
        }
    }

    suspend fun getRuntimeConfigSchema(): Result<RuntimeConfigSchema> = withManagementConnection { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/config/schema").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("config schema ${resp.code}: $body")
                json.decodeFromString(RuntimeConfigSchema.serializer(), body)
            }
        }
    }

    suspend fun patchRuntimeConfig(
        patch: JsonObject,
        clearSecrets: List<String> = emptyList(),
        ifMatch: String? = null,
        dryRun: Boolean = false,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<RuntimeConfigPatchResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val payload = json.encodeToString(RuntimeConfigPatchEnvelope(patch, clearSecrets, ifMatch, dryRun))
            val request = connection.managementRequest("/api/v1/config")
                .patch(payload.toRequestBody(jsonMedia)).header("Content-Type", "application/json").build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("config patch ${resp.code}: $body")
                json.decodeFromString(RuntimeConfigPatchResponse.serializer(), body)
            }
        }
    }

    /** Compatibility path for runtimes that only expose full PUT updates. */
    suspend fun putRuntimeConfig(config: JsonObject, ifMatch: String? = null): Result<RuntimeConfigSnapshot> = withManagementConnection { connection ->
        runApiCatching {
            val requestBuilder = connection.managementRequest("/api/v1/config")
                .put(config.toString().toRequestBody(jsonMedia)).header("Content-Type", "application/json")
            if (!ifMatch.isNullOrBlank()) requestBuilder.header("If-Match", ifMatch)
            managementClient.newCall(requestBuilder.build()).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("config update ${resp.code}: $body")
                RuntimeConfigSnapshot(json.parseToJsonElement(body).jsonObject, resp.header("ETag"))
            }
        }
    }

    suspend fun reloadRuntimeConfig(): Result<String> = withManagementConnection { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/config/reload").post("".toRequestBody(jsonMedia)).build()
            managementClient.newCall(request).readResponse { response ->
                if (!response.isSuccessful) error("重载失败（${response.code}）")
                response.body?.string().orEmpty()
            }
        }
    }

    suspend fun listSessions(
        query: String = "",
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<List<RuntimeSession>> = withManagementConnection(origin) { connection ->
        var status = 0
        var bytes = 0
        PerfProbe.shared.measure(
            section = "api.list_sessions",
            attributes = {
                mapOf(
                    "path" to "/api/v1/sessions",
                    "status_code" to status.toString(),
                    "response_bytes" to bytes.toString(),
                    "query_present" to (!query.isBlank()).toString(),
                )
            },
        ) {
            runApiCatching {
                // The server pages sessions (default 50, max 200). Treating the
                // first page as the whole list made older sessions vanish from
                // the drawer and from the local cache, so walk every page.
                val pageSize = 200
                val all = ArrayList<RuntimeSession>()
                var offset = 0
                var pages = 0
                while (true) {
                    val params = buildMap {
                        if (query.isNotBlank()) put("q", query)
                        put("limit", pageSize.toString())
                        put("offset", offset.toString())
                    }
                    val request = connection.managementQueryRequest("/api/v1/sessions", params).get().build()
                    val page = managementClient.newCall(request).readResponse { resp ->
                        status = resp.code
                        val body = resp.body?.string().orEmpty()
                        bytes += body.utf8Size().toInt()
                        if (!resp.isSuccessful) error("sessions ${resp.code}: $body")
                        json.decodeFromString(SessionsResponse.serializer(), body)
                    }
                    val received = page.sessions
                    all += received
                    pages += 1
                    val total = page.total
                    val more = when {
                        received.isEmpty() -> false
                        page.hasMore == true -> true
                        page.hasMore == false -> false
                        total != null -> all.size < total
                        page.limit != null -> received.size >= page.limit
                        else -> received.size >= pageSize
                    }
                    if (!more || pages >= 500) break
                    offset += received.size
                }
                all
            }
        }
    }

    suspend fun createSession(
        title: String = "Android session",
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<RuntimeSession> =
        withManagementConnection(origin) { connection ->
            runApiCatching {
                val payload = json.encodeToString(SessionCreateRequest(title = title))
                val request = connection.sessionRequest()
                    .post(payload.toRequestBody(jsonMedia))
                    .header("Content-Type", "application/json")
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("create session ${resp.code}: $body")
                    json.decodeFromString(RuntimeSession.serializer(), body)
                }
            }
        }

    suspend fun patchSession(
        id: String,
        patch: SessionPatchRequest,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<RuntimeSession> =
        withManagementConnection(origin) { connection ->
            runApiCatching {
                val payload = json.encodeToString(patch)
                val request = connection.sessionRequest(id)
                    .patch(payload.toRequestBody(jsonMedia))
                    .header("Content-Type", "application/json")
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("update session ${resp.code}: $body")
                    runApiCatching {
                        json.decodeFromString(RuntimeSession.serializer(), body)
                    }.getOrElse {
                        RuntimeSession(
                            id = id,
                            title = patch.title,
                            pinned = patch.pinned == true,
                            project = patch.project,
                        )
                    }
                }
            }
        }

    suspend fun renameSession(
        id: String,
        title: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<RuntimeSession> =
        patchSession(id, SessionPatchRequest(title = title), origin)

    suspend fun deleteSession(
        id: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> =
        withManagementConnection(origin) { connection ->
            runApiCatching {
                val request = connection.sessionRequest(id)
                    .delete()
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("delete session ${resp.code}: $body")
                }
            }
        }

    suspend fun sessionHistory(
        sessionId: String,
        limit: Int? = 40,
        offset: Int = 0,
        /** When true, request full message bodies (include=full). Default uses server preview caps. */
        includeFull: Boolean = false,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<SessionHistoryFetch> =
        withManagementConnection(origin) { connection ->
            var status = 0
            var bytes = 0
            PerfProbe.shared.measure(
                section = "api.session_history",
                inputUnits = limit ?: 0,
                attributes = {
                    mapOf(
                        "path" to "/api/v1/sessions/$sessionId",
                        "limit" to (limit?.toString() ?: "null"),
                        "offset" to offset.toString(),
                        "include" to if (includeFull) "full" else "preview",
                        "status_code" to status.toString(),
                        "response_bytes" to bytes.toString(),
                    )
                },
            ) {
                runApiCatching {
                val query = buildMap {
                    limit?.let { put("limit", it.coerceIn(1, 500).toString()) }
                    put("offset", offset.coerceAtLeast(0).toString())
                    if (includeFull) {
                        put("include", "full")
                    }
                }
                    val pinned = connection.sessionRequest(sessionId)
                    val target = pinned.build().url.newBuilder()
                    query.forEach { (name, value) -> target.addQueryParameter(name, value) }
                    val request = pinned.url(target.build()).get().build()
                    managementClient.newCall(request).readResponse { resp ->
                    status = resp.code
                    val body = resp.body?.string().orEmpty()
                    bytes = body.utf8Size().toInt()
                    sessionHistoryFetch(resp.code, body) { raw ->
                        json.decodeFromString(SessionHistory.serializer(), raw)
                    }
                }
                }
            }
        }

    /** POST /api/v1/sessions/{id}/compact — compress session history into a boundary. */
    suspend fun compactSession(
        sessionId: String,
        dryRun: Boolean = false,
        forceLocal: Boolean = false,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<CompactSessionResult> =
        withManagementConnection(origin) { connection ->
            runApiCatching {
                val id = sessionId.trim()
                require(id.isNotEmpty()) { "session id required" }
                val payload = json.encodeToString(
                    CompactSessionRequest.serializer(),
                    CompactSessionRequest(dryRun = dryRun, forceLocal = forceLocal),
                )
                val request = connection.managementRequest("/api/v1/sessions", id, "compact")
                    .post(payload.toRequestBody(jsonMedia))
                    .header("Content-Type", "application/json")
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("compact session ${resp.code}: $body")
                    json.decodeFromString(CompactSessionResult.serializer(), body)
                }
            }
        }

    /**
     * GET /api/v1/memory returns tier stats only.
     * Prefer /api/v1/memory/recall?q=... for readable entries.
     */
    suspend fun memoryStats(): Result<MemoryStats> = withManagementConnection { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/memory").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("memory stats ${resp.code}: $body")
                json.decodeFromString(MemoryListResponse.serializer(), body).stats
                    ?: MemoryStats()
            }
        }
    }

    suspend fun recallMemory(query: String, limit: Int = 50): Result<List<MemoryEntry>> =
        withManagementConnection { connection ->
            runApiCatching {
                val q = query.trim().ifBlank { "project" }
                val request = connection.managementQueryRequest(
                    "/api/v1/memory/recall", mapOf("q" to q, "limit" to limit.toString()),
                )
                    .get()
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("memory recall ${resp.code}: $body")
                    val decoded = json.decodeFromString(MemoryListResponse.serializer(), body)
                    when {
                        decoded.results.isNotEmpty() -> decoded.results
                        decoded.entries.isNotEmpty() -> decoded.entries
                        else -> emptyList()
                    }
                }
            }
        }

    suspend fun memoryGraph(
        limit: Int = 300,
        includeIsolated: Boolean = false,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<MemoryGraphResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val query = buildMap {
                put("limit", limit.toString())
                if (includeIsolated) put("isolated", "1")
            }
            val request = connection.managementQueryRequest("/api/v1/memory/graph", query)
                .get()
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("memory graph ${resp.code}: $body")
                json.decodeFromString(MemoryGraphResponse.serializer(), body)
            }
        }
    }

    suspend fun memoryRecallTrace(query: String, graphDepth: Int): Result<MemorySearchTrace> = withManagementConnection { connection ->
        runApiCatching {
            val request = connection.managementQueryRequest("/api/v1/memory/recall/trace", mapOf(
                    "q" to query.trim(),
                    "graph_depth" to graphDepth.coerceIn(1, 3).toString(),
            ))
                .get()
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("memory trace ${resp.code}: $body")
                json.decodeFromString(MemorySearchTrace.serializer(), body)
            }
        }
    }

    suspend fun sessionToolTrace(
        sessionId: String,
        limit: Int = 100,
        offset: Int = 0,
    ): Result<SessionToolTrace> = withManagementConnection { connection ->
        runApiCatching {
            val id = sessionId.trim()
            require(id.isNotEmpty()) { "session id required" }
            val query = mapOf(
                "limit" to limit.coerceIn(1, 200).toString(),
                "offset" to offset.coerceAtLeast(0).toString(),
            )
            val request = connection.managementSegmentsQueryRequest("/api/v1/sessions", arrayOf(id, "tools"), query)
                .get()
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("trajectory ${resp.code}: $body")
                json.decodeFromString(SessionToolTrace.serializer(), body)
            }
        }
    }

    suspend fun listGateways(
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<List<GatewayStatus>> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/gateways").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("gateways ${resp.code}: $body")
                val decoded = json.decodeFromString(GatewaysResponse.serializer(), body)
                when {
                    decoded.gateways.isNotEmpty() -> decoded.gateways
                    decoded.items.isNotEmpty() -> decoded.items
                    else -> emptyList()
                }
            }
        }
    }

    /** Starts a gateway in the host `lh serve` process. Other settings are read from host config. */
    suspend fun startGateway(
        platform: String,
        token: String? = null,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val name = normalizeGatewayName(platform)
            val payload = json.encodeToString(
                GatewayStartRequest.serializer(),
                GatewayStartRequest(token = token?.trim()?.takeIf { it.isNotEmpty() }),
            )
            val request = connection.managementRequest("/api/v1/gateways/$name/start")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("start gateway $name ${resp.code}: ${gatewayError(body)}")
            }
        }
    }

    /** Stops a gateway that is registered in the host `lh serve` process. */
    suspend fun stopGateway(
        platform: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val name = normalizeGatewayName(platform)
            val request = connection.managementRequest("/api/v1/gateways/$name/stop")
                .post("".toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("stop gateway $name ${resp.code}: ${gatewayError(body)}")
            }
        }
    }

    private fun normalizeGatewayName(platform: String): String {
        val name = platform.trim().lowercase()
        require(name.isNotEmpty() && name.all { it.isLetterOrDigit() || it == '-' || it == '_' }) {
            "invalid gateway name"
        }
        return name
    }

    private fun gatewayError(body: String): String {
        if (body.isBlank()) return "request failed"
        return runApiCatching {
            json.decodeFromString(GatewayErrorResponse.serializer(), body).error
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: body.take(500)
    }

    suspend fun listSkills(
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<SkillsResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/skills").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("skills ${resp.code}: $body")
                json.decodeFromString(SkillsResponse.serializer(), body)
            }
        }
    }

    suspend fun listCommands(): Result<List<RuntimeCommand>> = withManagementConnection { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/commands").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("commands ${resp.code}: $body")
                json.decodeFromString(CommandCatalogResponse.serializer(), body).commands
            }
        }
    }

    suspend fun listCronJobs(origin: ClientSettings = settingsRepository.snapshot()): Result<CronListResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/cron").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("cron ${resp.code}: $body")
                json.decodeFromString(CronListResponse.serializer(), body)
            }
        }
    }

    suspend fun createCronJob(requestBody: CronCreateRequest): Result<CronJob> = withManagementConnection { connection ->
        runApiCatching {
            val payload = json.encodeToString(CronCreateRequest.serializer(), requestBody)
            val request = connection.managementRequest("/api/v1/cron")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("create cron ${resp.code}: $body")
                json.decodeFromString(CronJob.serializer(), body)
            }
        }
    }

    suspend fun updateCronJob(id: String, action: String): Result<CronJob> = withManagementConnection { connection ->
        runApiCatching {
            require(id.isNotBlank()) { "cron id required" }
            val payload = json.encodeToString(CronActionRequest.serializer(), CronActionRequest(action))
            val request = connection.managementRequest("/api/v1/cron", id)
                .patch(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("update cron ${resp.code}: $body")
                json.decodeFromString(CronJob.serializer(), body)
            }
        }
    }

    suspend fun deleteCronJob(id: String): Result<Unit> = withManagementConnection { connection ->
        runApiCatching {
            require(id.isNotBlank()) { "cron id required" }
            val request = connection.managementRequest("/api/v1/cron", id)
                .delete()
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("delete cron ${resp.code}: $body")
            }
        }
    }

    suspend fun registerCronDevice(
        registration: CronDeviceRegistration,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<CronDevice> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val payload = json.encodeToString(CronDeviceRegistration.serializer(), registration)
            val request = connection.managementRequest("/api/v1/cron/results/devices")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("register cron device ${resp.code}: $body")
                json.decodeFromString(CronDevice.serializer(), body)
            }
        }
    }

    suspend fun pendingCronResults(
        deviceId: String, limit: Int = 1,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<CronPendingResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            require(deviceId.isNotBlank()) { "cron device id required" }
            val request = connection.managementQueryRequest("/api/v1/cron/results/pending", mapOf("device_id" to deviceId, "limit" to limit.coerceIn(1, 10).toString()))
                .get()
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("cron pending ${resp.code}: $body")
                json.decodeFromString(CronPendingResponse.serializer(), body)
            }
        }
    }

    suspend fun cronExecutions(taskId: String): Result<CronExecutionsResponse> = withManagementConnection { connection ->
        runApiCatching {
            require(taskId.isNotBlank()) { "cron task id required" }
            val request = connection.managementRequest("/api/v1/cron/results/tasks", taskId, "executions")
                .get()
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("cron executions ${resp.code}: $body")
                json.decodeFromString(CronExecutionsResponse.serializer(), body)
            }
        }
    }

    suspend fun ackCronDelivery(
        deliveryId: String, deviceId: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
        runApiCatching {
            require(deliveryId.isNotBlank()) { "cron delivery id required" }
            require(deviceId.isNotBlank()) { "cron device id required" }
            val payload = json.encodeToString(CronAckRequest.serializer(), CronAckRequest(deviceId.trim()))
            val request = connection.managementRequest("/api/v1/cron/results/deliveries", deliveryId, "ack")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("ack cron delivery ${resp.code}: $body")
            }
        }
    }

    suspend fun runCommand(
        command: String,
        args: String,
        sessionId: String,
    ): Result<CommandExecution> = withManagementConnection { connection ->
        runApiCatching {
            val payload = json.encodeToString(CommandRequest(command = command, args = args, sessionId = sessionId))
            val request = connection.managementRequest("/api/v1/commands")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("command ${resp.code}: $body")
                json.decodeFromString(CommandExecution.serializer(), body)
            }
        }
    }

    suspend fun listTaskRecords(
        limit: Int = 200,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<List<TaskRecord>> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            val request = pinned.managementQueryRequest("/api/v1/tasks", mapOf("limit" to limit.coerceIn(1, 200).toString()))
                .get()
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("tasks ${resp.code}: $body")
                json.decodeFromString(TaskListResponse.serializer(), body).tasks
            }
        }
    }

    suspend fun getAutonomyDashboard(state: String? = null, limit: Int = 200): Result<AutonomyDashboardResponse> =
        withManagementConnection { connection ->
            runApiCatching {
                val query = buildMap {
                    state?.trim()?.takeIf { it.isNotEmpty() }?.let { put("state", it) }
                    put("limit", limit.coerceIn(1, 200).toString())
                }
                val request = connection.managementQueryRequest("/api/v1/autonomy/dashboard", query)
                    .get()
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("autonomy dashboard ${resp.code}: $body")
                    json.decodeFromString(AutonomyDashboardResponse.serializer(), body)
                }
            }
        }

    suspend fun getAutonomyTask(
        id: String,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<AutonomyTaskDetailResponse> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(id.isNotBlank()) { "background task id required" }
            val request = pinned.managementRequest("/api/v1/autonomy/tasks", id).get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("background task ${resp.code}: $body")
                json.decodeFromString(AutonomyTaskDetailResponse.serializer(), body)
            }
        }
    }

    suspend fun getTaskRecord(
        id: String,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<TaskRecord> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(id.isNotBlank()) { "task id required" }
            val request = pinned.managementRequest("/api/v1/tasks", id).get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("task ${resp.code}: $body")
                json.decodeFromString(TaskRecord.serializer(), body)
            }
        }
    }

    suspend fun getTaskTree(
        id: String,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<TaskTreeNode> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(id.isNotBlank()) { "task id required" }
            val request = pinned.managementRequest("/api/v1/tasks", id, "tree").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("task tree ${resp.code}: $body")
                json.decodeFromString(TaskTreeNode.serializer(), body)
            }
        }
    }

    suspend fun getTaskEvents(
        id: String,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<List<TaskEvent>> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(id.isNotBlank()) { "task id required" }
            val request = pinned.managementRequest("/api/v1/tasks", id, "events").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("task events ${resp.code}: $body")
                json.decodeFromString(TaskEventsResponse.serializer(), body).events
            }
        }
    }

    suspend fun listBlackboard(
        taskId: String,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<List<BlackboardEntry>> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(taskId.isNotBlank()) { "task id required" }
            val request = pinned.managementQueryRequest("/api/v1/agents/blackboard", mapOf("task_id" to taskId))
                .get()
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("blackboard ${resp.code}: $body")
                json.decodeFromString(BlackboardResponse.serializer(), body).items
            }
        }
    }

    suspend fun listAgentMessages(
        taskId: String,
        limit: Int = 50,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<List<AgentMessage>> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(taskId.isNotBlank()) { "task id required" }
            val query = mapOf("task_id" to taskId, "limit" to limit.coerceIn(1, 200).toString())
            val request = pinned.managementQueryRequest("/api/v1/agents/messages", query).get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("agent messages ${resp.code}: $body")
                json.decodeFromString(AgentMessagesResponse.serializer(), body).messages
            }
        }
    }

    suspend fun getTaskResult(
        id: String,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<String?> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(id.isNotBlank()) { "task id required" }
            val request = pinned.managementRequest("/api/v1/tasks", id, "result").get().build()
            managementClient.newCall(request).readResponse { resp ->
                // A task can have a valid tree before its result is written.
                if (resp.code == 404) return@readResponse null
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("task result ${resp.code}: $body")
                json.decodeFromString(TaskResultResponse.serializer(), body).result
            }
        }
    }

    /** Planner/MDP trace for a task. Older tasks legitimately return 404. */
    suspend fun getTaskTrace(
        id: String,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<kotlinx.serialization.json.JsonElement> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(id.isNotBlank()) { "task id required" }
            val request = pinned.managementRequest("/api/v1/tasks", id, "trace").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("task trace ${resp.code}: $body")
                json.parseToJsonElement(body)
            }
        }
    }

    suspend fun listLegacyTasks(
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<List<LegacyCollabTask>> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            val request = pinned.managementRequest("/api/v1/agents/tasks").get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("legacy tasks ${resp.code}: $body")
                json.decodeFromString(LegacyTasksResponse.serializer(), body).tasks
            }
        }
    }

    suspend fun getLegacyTask(
        id: String,
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<LegacyCollabTask> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(id.isNotBlank()) { "task id required" }
            val request = pinned.managementQueryRequest("/api/v1/agents/task", mapOf("id" to id))
                .get()
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("legacy task ${resp.code}: $body")
                json.decodeFromString(LegacyCollabTask.serializer(), body)
            }
        }
    }

    suspend fun cancelTask(
        id: String,
        origin: TaskOrigin,
        reason: String = "cancelled by user",
        connection: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(connection) { pinned ->
        runApiCatching {
            require(id.isNotBlank()) { "task id required" }
            val request = if (origin == TaskOrigin.Legacy) {
                pinned.managementQueryRequest("/api/v1/agents/cancel", mapOf("id" to id))
                    .post("".toRequestBody(jsonMedia))
                    .header("Content-Type", "application/json")
                    .build()
            } else {
                val payload = "{\"reason\":${json.encodeToString(reason)}}"
                pinned.managementRequest("/api/v1/tasks", id, "cancel")
                    .post(payload.toRequestBody(jsonMedia))
                    .header("Content-Type", "application/json")
                    .build()
            }
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("cancel task ${resp.code}: $body")
            }
        }
    }

    suspend fun getJson(path: String, method: String = "GET"): Result<String> = withManagementConnection { connection ->
        runApiCatching {
            val builder = connection.managementRequest("/" + path.trimStart('/'))
            val request = if (method.equals("POST", true)) builder.post("".toRequestBody(jsonMedia)).build() else builder.get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("${resp.code}: $body")
                body
            }
        }
    }

    suspend fun mainConversation(origin: ClientSettings): Result<MainConversationResponse> =
        conversationCall(origin, MainConversationResponse.serializer(), "main")

    suspend fun defaultConversationAbsent(origin: ClientSettings): Result<Boolean> =
        withManagementConnection(origin) { connection ->
            runApiCatching {
                val request = connection.managementRequest("/api/v1/sessions", "android-main")
                    .head().build()
                // Older servers use GET for the history route. A missing ID is
                // consistently rejected before the method is dispatched.
                managementClient.newCall(request).readResponse { it.code == 404 }
            }
        }

    suspend fun conversationInbox(id: String, origin: ClientSettings): Result<ConversationInbox> =
        conversationCall(origin, ConversationInbox.serializer(), id, "delivery")

    suspend fun ackConversationInbox(id: String, through: Long, origin: ClientSettings): Result<ConversationMutation> =
        conversationCall(origin, ConversationMutation.serializer(), id, "delivery", "read",
            payload = JsonObject(mapOf("through" to JsonPrimitive(through))))

    suspend fun cancelConversationTask(id: String, taskId: String, origin: ClientSettings): Result<ConversationMutation> =
        conversationCall(origin, ConversationMutation.serializer(), id, "delivery", "cancel",
            payload = JsonObject(mapOf("task_id" to JsonPrimitive(taskId))))

    suspend fun claimConversationReturn(id: String, deviceId: String, origin: ClientSettings): Result<ConversationReturnResponse> =
        conversationCall(origin, ConversationReturnResponse.serializer(), id, "return", "claim",
            payload = JsonObject(mapOf(
                "device_id" to JsonPrimitive(deviceId),
                "mode" to JsonPrimitive(origin.mainReturnMode),
                "low_frequency" to JsonPrimitive(origin.mainReturnLowFrequency),
            )))

    suspend fun ackConversationReturn(
        id: String,
        deviceId: String,
        ticket: String,
        show: Boolean,
        origin: ClientSettings,
    ): Result<ConversationMutation> =
        conversationCall(origin, ConversationMutation.serializer(), id, "return", "ack",
            payload = JsonObject(mapOf(
                "device_id" to JsonPrimitive(deviceId),
                "ticket" to JsonPrimitive(ticket),
                "show" to JsonPrimitive(show),
            )))

    suspend fun conversationReturnFeedback(
        id: String,
        ticket: String,
        helpful: Boolean?,
        intrusive: Boolean?,
        origin: ClientSettings,
    ): Result<ConversationMutation> =
        conversationCall(origin, ConversationMutation.serializer(), id, "return", "feedback",
            payload = JsonObject(buildMap {
                put("ticket", JsonPrimitive(ticket))
                helpful?.let { put("helpful", JsonPrimitive(it)) }
                intrusive?.let { put("intrusive", JsonPrimitive(it)) }
            }))

    private suspend fun <T> conversationCall(
        origin: ClientSettings,
        serializer: kotlinx.serialization.KSerializer<T>,
        vararg path: String,
        payload: JsonObject? = null,
    ): Result<T> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val request = connection.managementRequest("/api/v1/sessions", *path)
            if (payload != null) request.post(payload.toString().toRequestBody(jsonMedia))
            managementClient.newCall(request.build()).readResponse { response ->
                if (!response.isSuccessful) error("conversation request " + response.code)
                json.decodeFromString(serializer, response.body?.string().orEmpty())
            }
        }
    }

    suspend fun getProactiveRecommendations(deviceId: String): Result<ProactiveRecommendationsResponse> =
        withManagementConnection { connection ->
            runApiCatching {
                val request = connection.managementQueryRequest("/api/v1/proactive/recommendations", mapOf("device_id" to deviceId))
                    .get()
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("proactive recommendations ${resp.code}: $body")
                    json.decodeFromString(ProactiveRecommendationsResponse.serializer(), body)
                }
            }
        }

    suspend fun claimProactiveRecommendation(recommendationId: String, deviceId: String): Result<ClaimProactiveResponse> =
        withManagementConnection { connection ->
            runApiCatching {
                val payload = json.encodeToString(
                    ClaimProactiveRequest.serializer(),
                    ClaimProactiveRequest(recommendationId = recommendationId, deviceId = deviceId),
                )
                val request = connection.managementRequest("/api/v1/proactive/recommendations/claim")
                    .post(payload.toRequestBody(jsonMedia))
                    .header("Content-Type", "application/json")
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("claim proactive ${resp.code}: $body")
                    json.decodeFromString(ClaimProactiveResponse.serializer(), body)
                }
            }
        }

    suspend fun ackProactiveRecommendation(
        recommendationId: String,
        deviceId: String,
        claimToken: String,
    ): Result<AckProactiveResponse> =
        withManagementConnection { connection ->
            runApiCatching {
                val payload = json.encodeToString(
                    AckProactiveRequest.serializer(),
                    AckProactiveRequest(recommendationId = recommendationId, deviceId = deviceId, claimToken = claimToken),
                )
                val request = connection.managementRequest("/api/v1/proactive/recommendations/ack")
                    .post(payload.toRequestBody(jsonMedia))
                    .header("Content-Type", "application/json")
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("ack proactive ${resp.code}: $body")
                    json.decodeFromString(AckProactiveResponse.serializer(), body)
                }
            }
        }

    suspend fun markSessionViewed(sessionId: String): Result<SessionViewedResponse> =
        withManagementConnection { connection ->
            runApiCatching {
                val request = connection.managementRequest("/api/v1/sessions", sessionId, "viewed")
                    .post("".toRequestBody(jsonMedia))
                    .header("Content-Type", "application/json")
                    .build()
                managementClient.newCall(request).readResponse { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("mark viewed ${resp.code}: $body")
                    json.decodeFromString(SessionViewedResponse.serializer(), body)
                }
            }
        }

    suspend fun setSkillEnabled(
        name: String,
        enabled: Boolean,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val trimmed = name.trim()
            require(trimmed.isNotEmpty() && !trimmed.contains('/') && !trimmed.contains('\\')) { "skill name invalid" }
            managementVoidCall(
                connection = connection,
                method = "POST",
                path = "/api/v1/skills",
                trimmed,
                if (enabled) "enable" else "disable",
                payload = "{}",
                label = "skill lifecycle",
            )
        }
    }

    // Bound to the card's native origin. Ignore session IDs from HTML/JS.
    private fun terminalScope(origin: ClientSettings) =
        mapOf("session_id" to origin.sessionId.ifBlank { "android-main" })

    suspend fun listTerminalTasks(
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<TerminalTasksResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            managementGetJson(
                connection = connection,
                path = "/api/v1/terminal/tasks",
                query = terminalScope(origin),
                label = "terminal tasks",
            )
        }
    }

    suspend fun getTerminalTaskOutput(
        taskId: String,
        offset: Long = 0L,
        limit: Int = 65_536,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<TerminalTaskOutputResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val id = taskId.trim()
            require(id.isNotEmpty()) { "terminal task id required" }
            val query = terminalScope(origin) + mapOf(
                "offset" to offset.coerceAtLeast(0L).toString(),
                "limit" to limit.coerceIn(1, 32_768).toString(),
            )
            val request = connection.managementSegmentsQueryRequest(
                "/api/v1/terminal/tasks",
                arrayOf(id, "output"),
                query,
            ).get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("terminal output ${resp.code}: ${gatewayError(body)}")
                json.decodeFromString(TerminalTaskOutputResponse.serializer(), body)
            }
        }
    }

    suspend fun sendTerminalInput(
        taskId: String,
        input: String,
        eof: Boolean = false,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val id = taskId.trim()
            require(id.isNotEmpty()) { "terminal task id required" }
            val payload = json.encodeToString(TerminalInputRequest.serializer(), TerminalInputRequest(input = input, eof = eof))
            managementVoidCall(
                connection = connection,
                method = "POST",
                path = "/api/v1/terminal/tasks",
                id,
                "input",
                payload = payload,
                query = terminalScope(origin),
                label = "terminal input",
            )
        }
    }

    suspend fun killTerminalTask(
        taskId: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val id = taskId.trim()
            require(id.isNotEmpty()) { "terminal task id required" }
            managementVoidCall(
                connection = connection,
                method = "POST",
                path = "/api/v1/terminal/tasks",
                id,
                "kill",
                payload = "{}",
                query = terminalScope(origin),
                label = "terminal kill",
            )
        }
    }

    suspend fun queryRuntimeLogs(
        level: String? = null,
        component: String? = null,
        q: String? = null,
        afterSeq: Long = 0L,
        limit: Int = 200,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<RuntimeLogsResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val query = buildMap {
                level?.trim()?.takeIf { it.isNotEmpty() }?.let { put("level", it) }
                component?.trim()?.takeIf { it.isNotEmpty() }?.let { put("component", it) }
                q?.trim()?.takeIf { it.isNotEmpty() }?.let { put("q", it) }
                if (afterSeq > 0L) put("after_seq", afterSeq.toString())
                put("limit", limit.coerceIn(1, 2000).toString())
            }
            managementGetJson(
                connection = connection,
                path = "/api/v1/logs",
                query = query,
                label = "runtime logs",
            )
        }
    }

    suspend fun exportRuntimeLogs(
        format: String = "ndjson",
        level: String? = null,
        component: String? = null,
        q: String? = null,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<String> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val fmt = format.trim().lowercase().ifEmpty { "ndjson" }
            require(fmt == "ndjson" || fmt == "json") { "unsupported log export format" }
            val query = buildMap {
                put("format", fmt)
                level?.trim()?.takeIf { it.isNotEmpty() }?.let { put("level", it) }
                component?.trim()?.takeIf { it.isNotEmpty() }?.let { put("component", it) }
                q?.trim()?.takeIf { it.isNotEmpty() }?.let { put("q", it) }
            }
            val request = connection.managementQueryRequest("/api/v1/logs/export", query).get().build()
            managementClient.newCall(request).readResponse { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("export logs ${resp.code}: ${gatewayError(body)}")
                body
            }
        }
    }

    suspend fun getUsageInsights(
        window: String? = null,
        sessionId: String? = null,
        groupBy: String? = null,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<UsageInsightsResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val query = buildMap {
                window?.trim()?.takeIf { it.isNotEmpty() }?.let { put("window", it) }
                sessionId?.trim()?.takeIf { it.isNotEmpty() }?.let { put("session_id", it) }
                groupBy?.trim()?.takeIf { it.isNotEmpty() }?.let { put("group_by", it) }
            }
            managementGetJson(
                connection = connection,
                path = "/api/v1/usage/insights",
                query = query,
                label = "usage insights",
            )
        }
    }

    suspend fun listWorkspaceFiles(
        path: String = "",
        recursive: Boolean = false,
        limit: Int = 200,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<WorkspaceFilesResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val query = buildMap {
                path.trim().takeIf { it.isNotEmpty() }?.let { put("path", it) }
                if (recursive) put("recursive", "true")
                put("limit", limit.coerceIn(1, 1000).toString())
            }
            managementGetJson(
                connection = connection,
                path = "/api/v1/workspace/files",
                query = query,
                label = "workspace files",
            )
        }
    }

    suspend fun previewWorkspaceFile(
        path: String,
        startLine: Int = 1,
        maxLines: Int = 200,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<WorkspaceFilePreviewResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val targetPath = path.trim()
            require(targetPath.isNotEmpty()) { "workspace file path required" }
            val query = mapOf(
                "path" to targetPath,
                "start_line" to startLine.coerceAtLeast(1).toString(),
                "max_lines" to maxLines.coerceIn(1, 500).toString(),
            )
            managementGetJson(
                connection = connection,
                path = "/api/v1/workspace/file",
                query = query,
                label = "workspace file",
            )
        }
    }

    suspend fun listWorkspaceLocks(
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<WorkspaceLocksResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            managementGetJson(
                connection = connection,
                path = "/api/v1/workspace/locks",
                label = "workspace locks",
            )
        }
    }

    suspend fun addWorkspaceLock(
        path: String,
        reason: String = "",
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<WorkspaceLock> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val targetPath = path.trim()
            require(targetPath.isNotEmpty()) { "workspace lock path required" }
            val payload = json.encodeToString(
                WorkspaceLockRequest.serializer(),
                WorkspaceLockRequest(path = targetPath, reason = reason.trim()),
            )
            managementSendJson(
                connection = connection,
                method = "POST",
                path = "/api/v1/workspace/locks",
                payload = payload,
                label = "add workspace lock",
            )
        }
    }

    suspend fun removeWorkspaceLock(
        path: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val targetPath = path.trim()
            require(targetPath.isNotEmpty()) { "workspace lock path required" }
            managementVoidCall(
                connection = connection,
                method = "DELETE",
                path = "/api/v1/workspace/locks",
                query = mapOf("path" to targetPath),
                label = "remove workspace lock",
            )
        }
    }

    suspend fun listDeliverables(
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<DeliverablesResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            managementGetJson(
                connection = connection,
                path = "/api/v1/deliverables",
                label = "deliverables",
            )
        }
    }

    suspend fun stageDeliverable(
        path: String,
        name: String = "",
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<DeliverableEntry> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val targetPath = path.trim()
            require(targetPath.isNotEmpty()) { "deliverable path required" }
            val payload = json.encodeToString(
                DeliverableStageRequest.serializer(),
                DeliverableStageRequest(path = targetPath, name = name.trim()),
            )
            val request = connection.managementRequest("/api/v1/deliverables/stage")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("stage deliverable ${resp.code}: ${gatewayError(raw)}")
                val wrapped = json.decodeFromString(DeliverableStageResponse.serializer(), raw)
                wrapped.deliverable ?: json.decodeFromString(DeliverableEntry.serializer(), raw)
            }
        }
    }

    suspend fun createDeliverableLink(
        deliverable: String,
        ttlSeconds: Long? = null,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<DeliverableLinkResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            settingsRepository.awaitReady()
            val target = deliverable.trim()
            require(target.isNotEmpty()) { "deliverable required" }
            val payload = json.encodeToString(
                DeliverableLinkRequest.serializer(),
                DeliverableLinkRequest(deliverable = target, ttlSeconds = ttlSeconds?.takeIf { it > 0L }),
            )
            // The built-in widget sends the 8-byte hex ID. Native attachments use ID + extension.
            // Keep the wire value unchanged and share a single retry key across those two paths.
            val stem = target.substringBeforeLast('.')
            val requestId = if (stem.matches(Regex("[0-9a-f]{16}"))) stem else target
            val pending = settingsRepository.beginShareRequest(connection.apiBase, requestId)
            val request = connection.managementRequest("/api/v1/deliverables/links")
                .header("Idempotency-Key", pending.second)
                .post(payload.toRequestBody(jsonMedia))
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.code == 409 && raw.contains("link request already completed")) {
                    settingsRepository.finishShareRequest(pending)
                    error("上次请求已创建分享链接，请在附件列表中核实或撤销")
                }
                if (!resp.isSuccessful) {
                    // A failed retry (including 401/429) cannot disprove a previous successful POST.
                    error("create deliverable link ${resp.code}: ${gatewayError(raw)}")
                }
                json.decodeFromString<DeliverableLinkResponse>(raw).also {
                    check(it.url.isNotBlank() || !it.link?.url.isNullOrBlank()) { "分享结果未知，请在附件列表中核实" }
                    settingsRepository.finishShareRequest(pending)
                }
            }
        }
    }

    suspend fun revokeDeliverableLink(
        token: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val trimmed = token.trim()
            require(trimmed.isNotEmpty()) { "deliverable link token required" }
            managementVoidCall(
                connection = connection,
                method = "DELETE",
                path = "/api/v1/deliverables/links",
                trimmed,
                label = "revoke deliverable link",
            )
        }
    }

    suspend fun fetchDeliverableBundle(
        deliverables: List<String>,
        bundleName: String = "",
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<ByteArray> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val clean = deliverables.map { it.trim() }.filter { it.isNotEmpty() }
            require(clean.isNotEmpty()) { "deliverables required" }
            val payload = json.encodeToString(
                DeliverableBundleRequest.serializer(),
                DeliverableBundleRequest(deliverables = clean, bundleName = bundleName.trim()),
            )
            val request = connection.managementRequest("/api/v1/deliverables/bundle")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                if (!resp.isSuccessful) {
                    val snippet = resp.body?.string().orEmpty().take(300)
                    error("deliverable bundle ${resp.code}: ${gatewayError(snippet)}")
                }
                val body = resp.body ?: error("服务器返回了空文件")
                val contentLength = body.contentLength().takeIf { it >= 0L }
                if (contentLength != null && contentLength > MaxDownloadBytes) {
                    error("文件不能超过 31 MB")
                }
                body.byteStream().use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MaxDownloadBytes) error("文件不能超过 31 MB")
                        out.write(buffer, 0, read)
                    }
                    out.toByteArray()
                }
            }
        }
    }

    suspend fun downloadDeliverableBundle(
        deliverables: List<String>,
        bundleName: String = "",
        context: Context,
        origin: ClientSettings = settingsRepository.snapshot(),
        onProgress: (bytesCopied: Long, contentLength: Long?) -> Unit = { _, _ -> },
    ): Result<AttachmentDownload> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val clean = deliverables.map { it.trim() }.filter { it.isNotEmpty() }
            require(clean.isNotEmpty()) { "deliverables required" }
            val safeName = bundleName.trim()
                .replace('/', '_')
                .replace('\\', '_')
                .replace("..", "_")
                .takeIf { it.isNotBlank() }
                ?.let { if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip" }
                ?: "deliverables-bundle.zip"
            val destinationName = uniqueDownloadName(context, safeName)
            val payload = json.encodeToString(
                DeliverableBundleRequest.serializer(),
                DeliverableBundleRequest(deliverables = clean, bundleName = bundleName.trim()),
            )
            val request = connection.managementRequest("/api/v1/deliverables/bundle")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                if (!resp.isSuccessful) {
                    val snippet = resp.body?.string().orEmpty().take(300)
                    error("deliverable bundle ${resp.code}: ${gatewayError(snippet)}")
                }
                val body = resp.body ?: error("服务器返回了空文件")
                val contentLength = body.contentLength().takeIf { it >= 0L }
                if (contentLength != null && contentLength > MaxDownloadBytes) {
                    error("文件不能超过 31 MB")
                }
                body.byteStream().use { source ->
                    streamAttachmentBody(context, source, destinationName, "application/zip", contentLength, onProgress)
                }
            }
        }
    }

    suspend fun listToolDownloads(
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<ToolDownloadsResponse> = withManagementConnection(origin) { connection ->
        runApiCatching {
            managementGetJson(
                connection = connection,
                path = "/api/v1/tools/downloads",
                label = "tool downloads",
            )
        }
    }

    suspend fun installToolDownload(
        name: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<ToolDownloadEntry> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val trimmed = name.trim()
            require(trimmed.isNotEmpty()) { "tool name required" }
            val payload = json.encodeToString(
                ToolDownloadInstallRequest.serializer(),
                ToolDownloadInstallRequest(name = trimmed),
            )
            val request = connection.managementRequest("/api/v1/tools/downloads/install")
                .post(payload.toRequestBody(jsonMedia))
                .header("Content-Type", "application/json")
                .build()
            managementClient.newCall(request).readResponse { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("install tool download ${resp.code}: ${gatewayError(raw)}")
                val wrapped = json.decodeFromString(ToolDownloadInstallResponse.serializer(), raw)
                wrapped.tool ?: json.decodeFromString(ToolDownloadEntry.serializer(), raw)
            }
        }
    }

    suspend fun deleteToolDownload(
        name: String,
        origin: ClientSettings = settingsRepository.snapshot(),
    ): Result<Unit> = withManagementConnection(origin) { connection ->
        runApiCatching {
            val trimmed = name.trim()
            require(trimmed.isNotEmpty()) { "tool name required" }
            managementVoidCall(
                connection = connection,
                method = "DELETE",
                path = "/api/v1/tools/downloads",
                trimmed,
                label = "delete tool download",
            )
        }
    }

    private fun ClientSettings.managementSegmentsQueryRequest(
        path: String,
        segments: Array<out String>,
        query: Map<String, String>,
    ): Request.Builder {
        val request = managementRequest(path, *segments)
        if (query.isNotEmpty()) {
            val target = request.build().url.newBuilder()
            query.forEach { (name, value) -> target.addQueryParameter(name, value) }
            request.url(target.build())
        }
        return request
    }

    private suspend inline fun <reified T> managementGetJson(
        connection: ClientSettings,
        path: String,
        query: Map<String, String> = emptyMap(),
        label: String,
    ): T {
        val request = (if (query.isEmpty()) connection.managementRequest(path) else connection.managementQueryRequest(path, query))
            .get()
            .build()
        return managementClient.newCall(request).readResponse { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("$label ${resp.code}: ${gatewayError(body)}")
            json.decodeFromString<T>(body)
        }
    }

    private suspend inline fun <reified T> managementSendJson(
        connection: ClientSettings,
        method: String,
        path: String,
        vararg segments: String,
        payload: String? = null,
        label: String,
    ): T {
        val body = payload?.toRequestBody(jsonMedia)
        val builder = connection.managementRequest(path, *segments).method(method, body)
        if (payload != null) builder.header("Content-Type", "application/json")
        return managementClient.newCall(builder.build()).readResponse { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("$label ${resp.code}: ${gatewayError(raw)}")
            json.decodeFromString<T>(raw)
        }
    }

    private suspend fun managementVoidCall(
        connection: ClientSettings,
        method: String,
        path: String,
        vararg segments: String,
        query: Map<String, String> = emptyMap(),
        payload: String? = null,
        label: String,
    ) {
        val body = payload?.toRequestBody(jsonMedia)
        val builder = connection.managementSegmentsQueryRequest(path, segments, query).method(method, body)
        if (payload != null) builder.header("Content-Type", "application/json")
        managementClient.newCall(builder.build()).readResponse { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) error("$label ${resp.code}: ${gatewayError(raw)}")
        }
    }
}
