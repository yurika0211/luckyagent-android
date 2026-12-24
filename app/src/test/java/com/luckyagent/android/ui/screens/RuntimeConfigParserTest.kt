package com.luckyagent.android.ui.screens

import com.luckyagent.android.data.settings.ClientSettings
import com.luckyagent.android.ui.AppDestination
import com.luckyagent.android.ui.AppUiState
import com.luckyagent.android.ui.applyRuntimeConfigReloadFailure
import com.luckyagent.android.ui.isCurrentRuntimeConfigSession
import com.luckyagent.android.ui.systemBackDestination

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeConfigParserTest {

    @Test
    fun validatesIntegersAndReturnsChineseErrors() {
        val ok = parseRuntimeConfigValue("integer", " 42 ")
        assertNull(ok.error)
        assertEquals(JsonPrimitive(42L), ok.element)

        val bad = parseRuntimeConfigValue("integer", "3.14")
        assertNull(bad.element)
        assertEquals("请输入有效整数", bad.error)
    }

    @Test
    fun validatesNumbersAndRejectsNonFiniteValues() {
        val ok = parseRuntimeConfigValue("number", "0.75")
        assertNull(ok.error)
        assertEquals(JsonPrimitive(0.75), ok.element)

        val nan = parseRuntimeConfigValue("number", "NaN")
        assertNull(nan.element)
        assertEquals("请输入有效数字", nan.error)

        val text = parseRuntimeConfigValue("number", "abc")
        assertNull(text.element)
        assertEquals("请输入有效数字", text.error)
    }

    @Test
    fun validatesJsonArrayAndObjectStrictly() {
        val arr = parseRuntimeConfigValue("array", "[\"a\", \"b\"]")
        assertNull(arr.error)
        assertTrue(arr.element is JsonArray)

        val wrongArr = parseRuntimeConfigValue("array", "{\"a\":1}")
        assertNull(wrongArr.element)
        assertEquals("请输入有效 JSON 数组", wrongArr.error)

        val obj = parseRuntimeConfigValue("object", "{\"timeout\":30}")
        assertNull(obj.error)
        assertTrue(obj.element is JsonObject)

        val wrongObj = parseRuntimeConfigValue("object", "[1,2]")
        assertNull(wrongObj.element)
        assertEquals("请输入有效 JSON 对象", wrongObj.error)
    }

    @Test
    fun preservesStringDraftVerbatim() {
        val str = parseRuntimeConfigValue("string", "  hello  ")
        assertNull(str.error)
        assertEquals(JsonPrimitive("  hello  "), str.element)
    }

    @Test
    fun rejectsInfinityBlankTrailingJsonAndSafelyHandlesNulls() {
        for (nonFinite in listOf("Infinity", "-Infinity", "+Infinity", "NaN")) {
            val res = parseRuntimeConfigValue("number", nonFinite)
            assertNull("expected null element for $nonFinite", res.element)
            assertEquals("请输入有效数字", res.error)
        }
        assertEquals("请输入有效整数", parseRuntimeConfigValue("integer", "   ").error)
        assertEquals("请输入有效数字", parseRuntimeConfigValue("number", "").error)
        assertEquals("请输入有效 JSON 数组", parseRuntimeConfigValue("array", "  ").error)
        assertEquals("请输入有效 JSON 对象", parseRuntimeConfigValue("object", "").error)
        assertEquals("请输入有效 JSON 数组", parseRuntimeConfigValue("array", "[1,2] extra").error)
        assertEquals("请输入有效 JSON 对象", parseRuntimeConfigValue("object", "{\"a\":1} trailing").error)

        assertEquals("", formatRuntimeConfigInitial(null))
        assertEquals("", formatRuntimeConfigInitial(JsonNull))
        assertEquals("abc", formatRuntimeConfigInitial(JsonPrimitive("abc")))

        assertFalse(runtimeConfigBoolean(null))
        assertFalse(runtimeConfigBoolean(JsonNull))
        assertFalse(runtimeConfigBoolean(JsonObject(emptyMap())))
        assertFalse(runtimeConfigBoolean(JsonArray(emptyList())))
        assertFalse(runtimeConfigBoolean(JsonPrimitive("not-a-bool")))
        assertTrue(runtimeConfigBoolean(JsonPrimitive(true)))
    }

    @Test
    fun canSubmitRequiresIdleValidDraftAndNoErrors() {
        assertTrue(runtimeConfigCanSubmit(loading = false, saving = false, hasDraft = true, invalidFieldCount = 0))
        assertFalse(runtimeConfigCanSubmit(loading = true, saving = false, hasDraft = true, invalidFieldCount = 0))
        assertFalse(runtimeConfigCanSubmit(loading = false, saving = true, hasDraft = true, invalidFieldCount = 0))
        assertFalse(runtimeConfigCanSubmit(loading = false, saving = false, hasDraft = false, invalidFieldCount = 0))
        assertFalse(runtimeConfigCanSubmit(loading = false, saving = false, hasDraft = true, invalidFieldCount = 1))
    }

    @Test
    fun reloadRuntimeConfigGuardsAgainstEndpointSwitchAndRevisionChange() {
        val snap = ClientSettings(apiBase = "http://10.0.0.1:8080", apiKey = "k1", useBearer = true)
        val same = ClientSettings(apiBase = "http://10.0.0.1:8080", apiKey = "k1", useBearer = true)
        val switched = ClientSettings(apiBase = "http://10.0.0.2:8080", apiKey = "k2", useBearer = true)

        assertTrue(isCurrentRuntimeConfigSession(same, snap, currentRevision = 3, revisionSnapshot = 3))
        assertFalse(isCurrentRuntimeConfigSession(switched, snap, currentRevision = 3, revisionSnapshot = 3))
        assertFalse(isCurrentRuntimeConfigSession(same, snap, currentRevision = 4, revisionSnapshot = 3))

        val loadingState = AppUiState(runtimeConfigLoading = true, runtimeConfigRevision = 3)
        val ignoredSwitch = applyRuntimeConfigReloadFailure(loadingState, switched, snap, 3, "网络错误")
        assertEquals(loadingState, ignoredSwitch)

        val applied = applyRuntimeConfigReloadFailure(loadingState, same, snap, 3, "重载失败")
        assertFalse(applied.runtimeConfigLoading)
        assertEquals("重载失败", applied.runtimeConfigError)
    }

    @Test
    fun systemBackFromRuntimeConfigReturnsToChat() {
        assertEquals(AppDestination.Chat, systemBackDestination(AppDestination.RuntimeConfig))
        assertEquals(AppDestination.Chat, systemBackDestination(AppDestination.Settings))
        assertNull(systemBackDestination(AppDestination.Chat))
    }
}
