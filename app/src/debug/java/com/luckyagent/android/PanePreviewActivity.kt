package com.luckyagent.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.screens.ProcessTimeline
import com.luckyagent.android.ui.theme.CloverText3
import com.luckyagent.android.ui.theme.CloverTheme

/** Debug-only screen so a screenshot can show the fixed-height reasoning pane. */
class PanePreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = (1..40).joinToString("\n") { n ->
            "思考第 $n 行，这段文字应该留在固定高度里面"
        }
        val older = ChatBubble(
            id = "old",
            role = "reasoning",
            content = "更早一轮",
            reasoningHasContent = true,
            reasoningRound = 1,
        )
        val current = ChatBubble(
            id = "now",
            role = "reasoning",
            content = body,
            reasoningHasContent = true,
            reasoningRound = 2,
            streaming = true,
        )
        setContent {
            CloverTheme {
                Column(Modifier.fillMaxSize().padding(top = 48.dp)) {
                    Text(
                        "用户：把思考收进固定高度",
                        color = CloverText3,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    ProcessTimeline(
                        steps = listOf(older, current),
                        isResponding = true,
                        showCurrentRound = true,
                        imageHeaders = emptyMap(),
                        imageBaseUrl = "",
                        onDownload = {},
                        onQuote = {},
                        onCopy = {},
                        onOpenThinking = {},
                    )
                    Text(
                        "最终回复还是原来的气泡。",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}
