package com.luckyagent.android.data.notification

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.luckyagent.android.MainActivity

enum class RuntimeNoticeKind(
    val channelId: String,
    val channelName: String,
    val titlePrefix: String,
    val importance: Int,
) {
    Chat("chat_completed", "对话完成", "对话完成", NotificationManager.IMPORTANCE_DEFAULT),
    Cron("cron_message", "定时结果", "定时结果", NotificationManager.IMPORTANCE_DEFAULT),
    Subagent("subagent_progress", "子代理结果", "子代理", NotificationManager.IMPORTANCE_DEFAULT),
    Background("background_progress", "后台任务结果", "后台任务", NotificationManager.IMPORTANCE_DEFAULT),
    Progress("runtime_progress", "任务进度", "进度", NotificationManager.IMPORTANCE_LOW),
}

class ChatNotificationHelper(private val context: Context) {
    private val manager by lazy { context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager }
    private val delivered by lazy { context.getSharedPreferences("chat_notification_dedupe", Context.MODE_PRIVATE) }

    data class CronNotificationCapability(
        val notificationsEnabled: Boolean,
        val channelEnabled: Boolean,
    )

    fun cronNotificationCapability(): CronNotificationCapability {
        val notificationsEnabled = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        val channelEnabled = if (Build.VERSION.SDK_INT < 26) {
            true
        } else {
            manager.getNotificationChannel(RuntimeNoticeKind.Cron.channelId)?.importance != NotificationManager.IMPORTANCE_NONE
        }
        return CronNotificationCapability(notificationsEnabled, channelEnabled)
    }

    @Synchronized
    fun notifyCompleted(sessionId: String, requestId: String?, content: String?) {
        post(
            kind = RuntimeNoticeKind.Chat,
            dedupeKey = "chat:${sessionId}:${requestId.orEmpty()}",
            notificationId = "chat:$sessionId:${requestId.orEmpty()}",
            title = "LuckyAgent · 对话完成",
            body = summarize(content),
            sessionId = sessionId,
            destination = "chat",
            ongoing = false,
            remember = !requestId.isNullOrBlank(),
        )
    }

    @Synchronized
    fun notifyCron(
        sessionId: String,
        eventId: String?,
        content: String?,
        failed: Boolean = false,
        taskId: String? = null,
        executionId: String? = null,
    ): Boolean {
        val stableId = executionId?.takeIf { it.isNotBlank() } ?: eventId.orEmpty()
        return post(
            kind = RuntimeNoticeKind.Cron,
            dedupeKey = "cron:$stableId",
            notificationId = "cron:$stableId",
            title = if (failed) "LuckyAgent · 定时失败" else "LuckyAgent · 定时完成",
            body = summarize(content),
            sessionId = sessionId,
            destination = "chat",
            ongoing = false,
            remember = true,
            taskId = taskId,
            executionId = executionId,
        )
    }

    @Synchronized
    fun notifyTask(
        kind: RuntimeNoticeKind,
        taskId: String,
        title: String,
        body: String,
        sessionId: String = "",
        terminal: Boolean = false,
        background: Boolean = kind == RuntimeNoticeKind.Background,
    ) {
        post(
            kind = kind,
            dedupeKey = "",
            notificationId = "${kind.channelId}:$taskId",
            title = title.ifBlank { "LuckyAgent · ${kind.titlePrefix}" },
            body = body.ifBlank { kind.titlePrefix },
            sessionId = sessionId,
            destination = if (background) "background" else "tasks",
            ongoing = !terminal,
            remember = false,
            taskId = taskId,
            quiet = !terminal,
        )
    }

    fun cancelTask(kind: RuntimeNoticeKind, taskId: String) {
        manager.cancel("${kind.channelId}:$taskId".hashCode())
    }

    private fun post(
        kind: RuntimeNoticeKind,
        dedupeKey: String,
        notificationId: String,
        title: String,
        body: String,
        sessionId: String,
        destination: String,
        ongoing: Boolean,
        remember: Boolean,
        taskId: String? = null,
        executionId: String? = null,
        quiet: Boolean = false,
    ): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        if (kind == RuntimeNoticeKind.Cron && !cronNotificationCapability().channelEnabled) return false
        if (remember && dedupeKey.isNotBlank() && delivered.getBoolean(dedupeKey, false)) return true
        val channelKind = if (quiet) RuntimeNoticeKind.Progress else kind
        ensureChannel(channelKind)
        val intent = Intent(context, MainActivity::class.java).apply {
            if (sessionId.isNotBlank()) putExtra(MainActivity.EXTRA_SESSION_ID, sessionId)
            putExtra(MainActivity.EXTRA_DESTINATION, destination)
            // Always carry the task so a missing execution session still opens
            // that card instead of the module list.
            taskId?.takeIf { it.isNotBlank() }?.let { putExtra(MainActivity.EXTRA_TASK_ID, it) }
            executionId?.takeIf { it.isNotBlank() }?.let { putExtra(MainActivity.EXTRA_EXECUTION_ID, it) }
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context,
            notificationId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channelKind.channelId)
            .setSmallIcon(com.luckyagent.android.R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pending)
            .setAutoCancel(!ongoing)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
            .setSilent(quiet)
            .setCategory(
                when {
                    quiet -> NotificationCompat.CATEGORY_STATUS
                    kind == RuntimeNoticeKind.Cron -> NotificationCompat.CATEGORY_REMINDER
                    kind == RuntimeNoticeKind.Chat -> NotificationCompat.CATEGORY_MESSAGE
                    else -> NotificationCompat.CATEGORY_STATUS
                },
            )
            .setPriority(
                if (kind == RuntimeNoticeKind.Cron && !quiet) {
                    NotificationCompat.PRIORITY_HIGH
                } else if (quiet) {
                    NotificationCompat.PRIORITY_LOW
                } else {
                    NotificationCompat.PRIORITY_DEFAULT
                },
            )
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        val notification = builder.build()
        try {
            manager.notify(notificationId.hashCode(), notification)
        } catch (_: SecurityException) {
            return false
        }
        if (remember && dedupeKey.isNotBlank()) {
            delivered.edit().apply {
                val all = delivered.all
                if (all.size >= MAX_DEDUPE_ENTRIES) {
                    val toRemove = all.keys.take(all.size - MAX_DEDUPE_ENTRIES + 1)
                    toRemove.forEach(::remove)
                }
                putBoolean(dedupeKey, true)
            }.apply()
        }
        return true
    }

    fun ensureChannel() {
        RuntimeNoticeKind.entries.forEach(::ensureChannel)
    }

    private fun ensureChannel(kind: RuntimeNoticeKind) {
        if (Build.VERSION.SDK_INT < 26) return
        // Cron results are ordinary high-importance reminders. They do not use
        // alarm categories or a full-screen intent.
        val alarm = kind == RuntimeNoticeKind.Cron
        val importance = if (alarm) NotificationManager.IMPORTANCE_HIGH else kind.importance
        val existing = manager.getNotificationChannel(kind.channelId)
        // Never recreate an existing channel: Android treats its importance as
        // a user choice, including IMPORTANCE_NONE (the disabled state).
        if (existing != null) return
        manager.createNotificationChannel(
            NotificationChannel(kind.channelId, kind.channelName, importance).apply {
                description = if (alarm) "定时任务到点时弹出，可在锁屏上看到" else "LuckyAgent ${kind.channelName}"
                lockscreenVisibility = if (alarm) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE
                if (kind == RuntimeNoticeKind.Progress) setSound(null, null)
            },
        )
    }

    private fun summarize(value: String?): String {
        val cleaned = value.orEmpty()
            .replace(codeFenceRegex, "[代码]")
            .replace(markdownDecorRegex, "")
            .replace(whitespaceRegex, " ")
            .trim()
        return when {
            cleaned.isBlank() -> "回复已完成"
            cleaned.length > 110 -> cleaned.take(110) + "…"
            else -> cleaned
        }
    }

    companion object {
        const val CHANNEL_ID = "chat_completed"
        private const val MAX_DEDUPE_ENTRIES = 500
        private val codeFenceRegex = Regex("```[\\s\\S]*?```")
        private val markdownDecorRegex = Regex("[`*_>#|]")
        private val whitespaceRegex = Regex("\\s+")
    }
}
