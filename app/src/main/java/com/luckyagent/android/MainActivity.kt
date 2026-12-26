package com.luckyagent.android

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.luckyagent.android.ui.AppViewModel
import com.luckyagent.android.ui.AppViewModelFactory
import com.luckyagent.android.ui.LuckyAgentAppRoot
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.ui.theme.resolveDarkTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var appViewModel: AppViewModel
    private var notificationRoute: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Drop the starting window as soon as Compose can draw. Do not hold it for the session API.
        setTheme(R.style.Theme_LuckyAgent)
        super.onCreate(savedInstanceState)
        val app = application as LuckyAgentApp
        val systemNight = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val initialDark = resolveDarkTheme(app.container.settingsRepository.snapshot().themeMode, systemNight)
        val initialBarStyle = if (initialDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = initialBarStyle,
            navigationBarStyle = initialBarStyle,
        )
        appViewModel = ViewModelProvider(this, AppViewModelFactory(app.container))[AppViewModel::class.java]
        handleIntent(intent)
        setContent {
            val settings by app.container.settingsRepository.settings.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = resolveDarkTheme(settings.themeMode, systemDark)
            DisposableEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
                onDispose {}
            }
            CloverTheme(
                darkTheme = darkTheme,
                fontScale = settings.fontScale,
                fontFamily = settings.fontFamily,
            ) {
                LuckyAgentAppRoot(vm = appViewModel)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        if (::appViewModel.isInitialized) appViewModel.setAppForeground(true)
    }

    override fun onStop() {
        if (::appViewModel.isInitialized) appViewModel.setAppForeground(false)
        super.onStop()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        val destination = intent?.getStringExtra(EXTRA_DESTINATION).orEmpty()
        val sessionId = intent?.getStringExtra(EXTRA_SESSION_ID).orEmpty()
        val taskId = intent?.getStringExtra(EXTRA_TASK_ID).orEmpty()
        val executionId = intent?.getStringExtra(EXTRA_EXECUTION_ID).orEmpty()
        if (destination.isBlank() && sessionId.isBlank() && taskId.isBlank()) return
        notificationRoute?.cancel()
        notificationRoute = lifecycleScope.launch {
            val startup = appViewModel.ui.first { it.settingsReady || it.settingsLoadFailed }
            if (!startup.settingsReady) return@launch
            when {
                executionId.isNotBlank() && taskId.isNotBlank() ->
                    appViewModel.openCronExecutionFromNotification(taskId, executionId)
                // A linked execution session opens that chat. The task id still
                // rides along so the card stays the return target.
                sessionId.isNotBlank() && taskId.isNotBlank() -> {
                    appViewModel.openWorkCardFromNotification(taskId, destination == "background")
                    appViewModel.openSessionFromNotification(sessionId)
                }
                sessionId.isNotBlank() -> appViewModel.openSessionFromNotification(sessionId)
                taskId.isNotBlank() -> appViewModel.openWorkCardFromNotification(taskId, destination == "background")
                destination.isNotBlank() -> appViewModel.openDestinationFromNotification(destination)
            }
        }
    }

    companion object {
        const val EXTRA_SESSION_ID = "session_id"
        const val EXTRA_DESTINATION = "destination"
        const val EXTRA_TASK_ID = "task_id"
        const val EXTRA_EXECUTION_ID = "execution_id"
    }
}
