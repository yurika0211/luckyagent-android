package com.luckyagent.android.ui.screens

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.luckyagent.android.data.api.ApprovalOption
import com.luckyagent.android.data.api.PendingApproval
import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.theme.CloverTheme
import com.luckyagent.android.voice.CallState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the native menu and controls with no microphone, runtime or speech provider. */
@RunWith(AndroidJUnit4::class)
class ChatVoiceCallInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    @Test fun runtimeMenuRequiresExplicitDialAndAnExplicitRedialAfterFailure() {
        var open by mutableStateOf(false)
        var current by mutableStateOf<CallState?>(null)
        var waiting by mutableStateOf(false)
        var denied by mutableStateOf(false)
        var dials = 0
        compose.setContent {
            CloverTheme {
                ChatTopBar(
                    state = AppUiState(),
                    onMenu = {}, showMenu = false, onNewSession = {}, onOpenSettings = {},
                    onOpenModel = {}, onOpenCanvas = {}, onConnect = {},
                    onVoiceCall = { open = true },
                )
                if (open) VoiceCallPanel(
                    title = "测试会话", call = current, waiting = waiting, denied = denied,
                    approvals = emptyList(), approvalError = null, onDecision = { _, _, _ -> },
                    onDial = { dials++ }, onMute = {}, onSpeaker = {}, onInterrupt = {},
                    onHangUp = { open = false },
                )
            }
        }
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("语音通话").assertIsDisplayed().performClick()
        compose.onNodeWithText("服务器配置的语音服务", substring = true).assertIsDisplayed()
        compose.runOnIdle { assertEquals(0, dials) }
        // A semantics click alone succeeds even when the system clips the entire button.
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        compose.waitUntil(timeoutMillis = 6_000) {
            val root = automation.rootInActiveWindow ?: return@waitUntil false
            val frame = Rect().also { root.getBoundsInScreen(it) }
            // Compose exposes virtual children but does not implement the platform text search.
            fun visibleDial(node: AccessibilityNodeInfo): Boolean {
                if (node.text?.toString() == "拨打") {
                    val hit = Rect().also { node.getBoundsInScreen(it) }
                    return node.isVisibleToUser && !hit.isEmpty && frame.contains(hit)
                }
                for (i in 0 until node.childCount) {
                    val child = node.getChild(i) ?: continue
                    if (visibleDial(child)) return true
                }
                return false
            }
            visibleDial(root)
        }
        compose.onNodeWithText("拨打").assertIsDisplayed().performClick()
        compose.runOnIdle { waiting = true }
        compose.onNodeWithText("拨打").assertIsNotEnabled()
        compose.runOnIdle { waiting = false; denied = true }
        compose.onNodeWithText("需要麦克风权限", substring = true).performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(1, dials)
            denied = false
            current = CallState(status = "连接中", connecting = true)
        }
        compose.onNodeWithText("挂断").assertIsDisplayed()
        compose.onNodeWithText("拨打").assertDoesNotExist()
        compose.runOnIdle { current = CallState(status = "通话结束", error = "网络中断") }
        compose.onNodeWithText("网络中断").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, dials) }
        compose.onNodeWithText("重新拨打").performClick()
        compose.runOnIdle { assertEquals(2, dials) }
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("测试会话").assertDoesNotExist()
    }

    @Test fun standaloneMenuHasNoCallEntry() {
        compose.setContent {
            CloverTheme {
                ChatTopBar(
                    state = AppUiState(settings = ClientSettings(connectionMode = "standalone")),
                    onMenu = {}, showMenu = false, onNewSession = {}, onOpenSettings = {},
                    onOpenModel = {}, onOpenCanvas = {}, onConnect = {}, onVoiceCall = {},
                )
            }
        }
        compose.onNodeWithContentDescription("更多").performClick()
        compose.onNodeWithText("搜索此会话").assertIsDisplayed()
        compose.onNodeWithText("语音通话").assertDoesNotExist()
    }

    @Test fun minimizingAndRestoringKeepsControlsAndDoesNotRedial() {
        var minimized by mutableStateOf(false)
        var current by mutableStateOf(CallState(status = "正在连接", connecting = true))
        val actions = mutableListOf<String>()
        compose.setContent {
            CloverTheme {
                VoiceCallPanel(
                    title = "测试会话", call = current, waiting = false, denied = false,
                    approvals = emptyList(), approvalError = null, onDecision = { _, _, _ -> },
                    onDial = { actions += "dial" }, onMute = { current = current.copy(muted = it) },
                    onSpeaker = { current = current.copy(speaker = it) }, onInterrupt = {},
                    onHangUp = { actions += "end" }, minimized = minimized,
                    onMinimize = { minimized = true }, onRestore = { minimized = false },
                )
            }
        }
        compose.onNodeWithContentDescription("缩小通话").performClick()
        compose.onNodeWithText("测试会话").assertDoesNotExist()
        compose.runOnIdle { current = CallState(active = true, status = "正在聆听") }
        compose.onNodeWithText("通话中").performClick()
        compose.onNodeWithText("免提").performClick()
        compose.onNodeWithText("静音").performClick()
        compose.onNodeWithContentDescription("缩小通话").performClick()
        compose.onNodeWithText("已静音").performClick()
        compose.onNodeWithText("关免提").assertIsDisplayed()
        compose.onNodeWithText("开麦").assertIsDisplayed()
        compose.onNodeWithText("挂断").performClick()
        compose.runOnIdle { assertEquals(listOf("end"), actions) }
    }

    @Test fun captionsAndApprovalStayReachableAlongsideTheFourCallControls() {
        var current by mutableStateOf(
            CallState(active = true, status = "正在播放", transcript = "请查看任务", reply = "正在查询"),
        )
        val approval = PendingApproval(
            provider = "test", id = "query", method = "permission", summary = "查询任务",
            options = listOf(ApprovalOption("allow", "允许", "allow")),
        )
        val actions = mutableListOf<String>()
        compose.setContent {
            CloverTheme {
                VoiceCallPanel(
                    title = "测试会话", call = current, waiting = false, denied = false,
                    approvals = listOf(approval), approvalError = null,
                    onDecision = { item, choice, _ -> actions += "${item.id}-$choice" },
                    onDial = { error("An active call must not dial again") },
                    onMute = { current = current.copy(muted = it) },
                    onSpeaker = { current = current.copy(speaker = it) },
                    onInterrupt = { actions += "interrupt" },
                    onHangUp = { actions += "end" },
                )
            }
        }
        compose.onNodeWithText("请查看任务").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("正在查询").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("允许").performScrollTo().performClick()
        compose.onNodeWithText("静音").performClick()
        compose.onNodeWithText("开麦").assertIsDisplayed()
        compose.onNodeWithText("免提").performClick()
        compose.onNodeWithText("关免提").assertIsDisplayed()
        compose.onNodeWithText("打断").performClick()
        compose.onNodeWithText("挂断").performClick()
        compose.runOnIdle { assertEquals(listOf("query-allow", "interrupt", "end"), actions) }
    }
}
