package com.luckyagent.android.ui.screens

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.luckyagent.android.data.settings.ClientSettings

private const val FieldLimit = 8 * 1024
private const val DetailLimit = 24 * 1024

// Do not send a known credential or a recognizable authorization payload into
// Flutter, even for an explicitly opened diagnostic. The secure Android viewer
// preserves the original text when a value is out of bounds or looks sensitive.
private val sensitiveValue = Regex(
    """(?i)(?:\b(?:bearer|basic)\s+[a-z0-9_+/.=-]{6,}|://[^\s/@]+@|[?&][^\s&=]+=[^\s&]+|-----BEGIN [A-Z ]*PRIVATE KEY-----)""",
)

private val sensitiveLabel = Regex(
    """(?i)(?:^|[-_.\s])(?:auth(?:orization)?|(?:api|private|access|signing|client|bot|provider)[-_.\s]?key|token|secret|passwd|password|passphrase|cookie|credentials?)(?:$|[-_.\s])""",
)
private val camelCaseBoundary = Regex("""(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])""")
private val escapedQuote = Regex("""\\+(?=["'])""")
private val diagnosticAssignment = Regex(
    """(?i)(?<![\w.-])["']?([a-z][a-z0-9_. -]{0,159})["']?\s*[:=]\s*(?=\S)""",
)

private fun isSensitiveLabel(label: String) =
    sensitiveLabel.containsMatchIn(camelCaseBoundary.replace(label, "_"))

// Check the entire key rather than using a word boundary inside a compound key:
// an underscore connects both words in the JVM regex engine.
private fun containsSensitiveAssignment(value: String) =
    diagnosticAssignment.findAll(escapedQuote.replace(value, "")).any { isSensitiveLabel(it.groupValues[1]) }

internal data class WorkspaceDetail(
    val title: String,
    val fields: List<Pair<String, String>>,
    // Paths or sources that must stay in Android are still available on demand.
    val nativeFields: List<Pair<String, String>> = emptyList(),
) {
    fun snapshot(settings: ClientSettings): Map<String, Any> {
        val credentials = (listOf(settings.apiKey, settings.standaloneApiKey) + settings.runtimeEndpoints.map { it.apiKey })
            .filter { it.isNotBlank() }
        fun safe(value: String) = value.length <= FieldLimit &&
            credentials.none { value.contains(it) } &&
            !sensitiveValue.containsMatchIn(value) && !containsSensitiveAssignment(value)

        var remaining = DetailLimit
        var protected = nativeFields.any { it.second.isNotBlank() }
        val rows = buildList {
            for ((label, value) in fields) {
                if (value.isBlank()) continue
                if (!safe(label) || !safe(value) || isSensitiveLabel(label) ||
                    label.length + value.length > remaining || size >= 100
                ) {
                    protected = true
                } else {
                    add(mapOf("label" to label, "value" to value))
                    remaining -= label.length + value.length
                }
            }
        }
        return mapOf(
            "title" to if (safe(title)) title else "详情",
            "fields" to rows,
            "protected" to protected,
        )
    }
}

@Composable
internal fun WorkspaceOriginalDialog(detail: WorkspaceDetail, dismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        title = { Text(detail.title) },
        text = {
            SelectionContainer {
                Text(
                    (detail.fields + detail.nativeFields).filter { it.second.isNotBlank() }
                        .joinToString("\n\n") { (label, value) -> "$label\n$value" },
                    Modifier.verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { Text("关闭") } },
    )
}
