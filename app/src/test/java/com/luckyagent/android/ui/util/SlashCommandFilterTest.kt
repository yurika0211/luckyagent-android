package com.luckyagent.android.ui.util

import com.luckyagent.android.data.api.RuntimeCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlashCommandFilterTest {
    @Test
    fun extractSlashQueryHandlesLeadingSlashAndRejectsInvalidForms() {
        assertEquals("", extractSlashCommandQuery("/"))
        assertEquals("st", extractSlashCommandQuery("/st"))
        assertEquals("my_cmd-2", extractSlashCommandQuery("/my_cmd-2"))

        assertNull(extractSlashCommandQuery(""))
        assertNull(extractSlashCommandQuery("hello"))
        assertNull(extractSlashCommandQuery(" /stop"))
        assertNull(extractSlashCommandQuery("//"))
        assertNull(extractSlashCommandQuery("//comment"))
        assertNull(extractSlashCommandQuery("/stop "))
        assertNull(extractSlashCommandQuery("/stop now"))
        assertNull(extractSlashCommandQuery("/stop\nmore"))
        assertNull(extractSlashCommandQuery("/123"))
        assertNull(extractSlashCommandQuery("/a!b"))
    }

    @Test
    fun availableCommandsDifferBetweenStandaloneAndRuntime() {
        val standalone = availableComposerCommands(
            serverCommands = listOf(RuntimeCommand("help", "/help", "Help")),
            connectionMode = "standalone",
            luckySupported = true,
        )
        assertEquals(listOf("search", "stop"), standalone.map { it.name })

        val runtimeWithLucky = availableComposerCommands(
            serverCommands = listOf(
                RuntimeCommand("help", "/help", "Show help"),
                RuntimeCommand("STOP", "/stop", "Server stop"),
            ),
            connectionMode = "runtime",
            luckySupported = true,
        )
        assertEquals(listOf("help", "STOP", "lucky"), runtimeWithLucky.map { it.name })

        val runtimeWithoutLucky = availableComposerCommands(
            serverCommands = listOf(RuntimeCommand("help", "/help", "Show help")),
            connectionMode = "runtime",
            luckySupported = false,
        )
        assertEquals(listOf("help", "stop"), runtimeWithoutLucky.map { it.name })
    }

    @Test
    fun filterRanksPrefixBeforeNameSubstringBeforeUsageOrDescriptionAndDedupes() {
        val catalog = listOf(
            RuntimeCommand("clear_chat", "/clear_chat", "Clean screen"),
            RuntimeCommand("chat_log", "/chat_log", "Inspect chat history"),
            RuntimeCommand("log", "/log", "Show runtime logs"),
            RuntimeCommand("help", "/help", "Search chat commands"),
            RuntimeCommand("CHAT_LOG", "/chat_log", "Duplicate should be dropped"),
        )

        val filtered = filterSlashCommands(catalog, "chat", limit = 8)
        assertEquals(listOf("chat_log", "clear_chat", "help"), filtered.map { it.name })

        val limited = filterSlashCommands(catalog, "", limit = 2)
        assertEquals(listOf("clear_chat", "chat_log"), limited.map { it.name })
    }

    @Test
    fun selectSlashCommandTextAppendsTrailingSpace() {
        assertEquals("/stop ", selectSlashCommandText(RuntimeCommand("stop", "/stop", "Stop")))
        assertEquals("/help ", selectSlashCommandText(RuntimeCommand("/help", "/help", "Help")))
    }

    @Test
    fun nextSlashSelectionIndexGuardsEmptyAndWrapsSafely() {
        assertNull(nextSlashSelectionIndex(currentIndex = 0, delta = 1, count = 0))
        assertNull(nextSlashSelectionIndex(currentIndex = 0, delta = -1, count = -3))
        assertEquals(1, nextSlashSelectionIndex(currentIndex = 0, delta = 1, count = 3))
        assertEquals(0, nextSlashSelectionIndex(currentIndex = 2, delta = 1, count = 3))
        assertEquals(2, nextSlashSelectionIndex(currentIndex = 0, delta = -1, count = 3))
    }
}