package com.luckyagent.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.luckyagent.android.ui.ChatBubble
import com.luckyagent.android.ui.screens.BubbleRow
import com.luckyagent.android.ui.theme.CloverTheme

/** Debug-only chat row so a screenshot can show a fenced code block. */
class FencePreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val body = """
            这段正文可以长按后选择一部分。

            ```kotlin
            fun greet(name: String): String {
                return "hello, " + name
            }
            ```
        """.trimIndent()
        setContent {
            CloverTheme {
                Column(Modifier.fillMaxSize().padding(top = 48.dp, start = 12.dp, end = 12.dp)) {
                    BubbleRow(
                        bubble = ChatBubble(id = "fence", role = "assistant", content = body),
                        avatarFile = "",
                        bubbleOpacity = 100,
                        imageHeaders = emptyMap(),
                        imageBaseUrl = "",
                        onDownload = {},
                        onQuote = {},
                        onCopy = {},
                    )
                }
            }
        }
    }
}
