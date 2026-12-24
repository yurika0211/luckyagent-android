package com.luckyagent.android.data.settings

import android.content.SharedPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryThemeTest {

    private class InMemorySharedPreferences : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()
        private val listeners = linkedSetOf<SharedPreferences.OnSharedPreferenceChangeListener>()

        override fun getAll(): MutableMap<String, *> = data.toMutableMap()

        override fun getString(key: String?, defValue: String?): String? =
            (data[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int =
            (data[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (data[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (data[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (data[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = data.containsKey(key)

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = values?.toSet()
            }

            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = value
            }

            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) pending[key] = null
            }

            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
                pending.clear()
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) data.clear()
                val changed = mutableListOf<String>()
                pending.forEach { (k, v) ->
                    if (v == null) data.remove(k) else data[k] = v
                    changed += k
                }
                changed.forEach { k ->
                    listeners.toList().forEach { it.onSharedPreferenceChanged(this@InMemorySharedPreferences, k) }
                }
            }
        }

        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners += listener
        }

        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {
            if (listener != null) listeners -= listener
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun themeModeHelpersNormalizeAndRoundTrip() {
        val prefs = InMemorySharedPreferences()
        assertEquals("system", readThemeModeFromPrefs(prefs))

        assertEquals("dark", writeThemeModeToPrefs(prefs, " DARK "))
        assertEquals("dark", readThemeModeFromPrefs(prefs))

        assertEquals("system", writeThemeModeToPrefs(prefs, "sepia"))
        assertEquals("system", readThemeModeFromPrefs(prefs))
    }

    @Test
    fun settingsRepositoryPersistsThemeModeAndClearsHiddenSessionCards() {
        val prefs = InMemorySharedPreferences()
        val repo = SettingsRepository(prefs, json)
        assertEquals("system", repo.snapshot().themeMode)

        repo.update { it.copy(themeMode = "light") }
        assertEquals("light", repo.snapshot().themeMode)
        assertEquals("light", prefs.getString(SettingsRepository.KEY_THEME_MODE, null))

        repo.update { it.copy(themeMode = "invalid-mode") }
        assertEquals("system", repo.snapshot().themeMode)

        val reloaded = SettingsRepository(prefs, json)
        assertEquals("system", reloaded.snapshot().themeMode)

        reloaded.update { it.copy(themeMode = "dark") }
        val reloadedDark = SettingsRepository(prefs, json)
        assertEquals("dark", reloadedDark.snapshot().themeMode)

        reloadedDark.hideSessionCard("card-1")
        assertEquals(setOf("card-1"), reloadedDark.hiddenSessionCards())
        reloadedDark.clearHiddenSessionCards()
        assertTrue(reloadedDark.hiddenSessionCards().isEmpty())

        reloadedDark.update {
            it.copy(
                avatarFile = "avatar.png",
                avatarVersion = 42L,
                chatBackgroundFile = "chat-background.jpg",
                chatBackgroundVersion = 99L,
                fontFamily = "SERIF",
            )
        }
        val reloadedMedia = SettingsRepository(prefs, json)
        assertEquals(42L, reloadedMedia.snapshot().avatarVersion)
        assertEquals(99L, reloadedMedia.snapshot().chatBackgroundVersion)
        assertEquals("serif", reloadedMedia.snapshot().fontFamily)

        reloadedMedia.update { it.copy(fontFamily = "comic-sans") }
        assertEquals("sans", reloadedMedia.snapshot().fontFamily)
    }

    @Test
    fun chatBackgroundDimDefaultsToZeroAndPersistsRange() {
        val prefs = InMemorySharedPreferences()
        val repo = SettingsRepository(prefs, json)
        assertEquals(0, repo.snapshot().chatBackgroundDim)

        repo.update { it.copy(chatBackgroundDim = 25) }
        assertEquals(25, repo.snapshot().chatBackgroundDim)
        assertEquals(25, SettingsRepository(prefs, json).snapshot().chatBackgroundDim)

        repo.update { it.copy(chatBackgroundDim = 0) }
        assertEquals(0, repo.snapshot().chatBackgroundDim)
        assertEquals(0, SettingsRepository(prefs, json).snapshot().chatBackgroundDim)

        prefs.edit().putInt("chat_background_dim", 120).apply()
        assertEquals(70, SettingsRepository(prefs, json).snapshot().chatBackgroundDim)

        prefs.edit().putInt("chat_background_dim", -10).apply()
        assertEquals(0, SettingsRepository(prefs, json).snapshot().chatBackgroundDim)
    }
}
