package com.luckyagent.android.data.settings

import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryThemeTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun stopSettingsWriter() {
        scope.cancel()
    }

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
    fun settingsRepositoryPersistsThemeModeAndClearsHiddenSessionCards() = runBlocking {
        val prefs = InMemorySharedPreferences()
        val repo = openSettings(prefs)
        assertEquals("system", repo.snapshot().themeMode)
        assertEquals("wenkai", repo.snapshot().fontFamily)

        repo.update { it.copy(themeMode = "light") }
        assertEquals("light", repo.snapshot().themeMode)
        assertEquals("light", prefs.getString(SettingsRepository.KEY_THEME_MODE, null))

        repo.update { it.copy(themeMode = "invalid-mode") }
        assertEquals("system", repo.snapshot().themeMode)

        val reloaded = openSettings(prefs)
        assertEquals("system", reloaded.snapshot().themeMode)

        reloaded.update { it.copy(themeMode = "dark") }
        val reloadedDark = openSettings(prefs)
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
        val reloadedMedia = openSettings(prefs)
        assertEquals(42L, reloadedMedia.snapshot().avatarVersion)
        assertEquals(99L, reloadedMedia.snapshot().chatBackgroundVersion)
        assertEquals("serif", reloadedMedia.snapshot().fontFamily)

        reloadedMedia.update { it.copy(fontFamily = "sans") }
        val reloadedSans = openSettings(prefs)
        assertEquals("sans", reloadedSans.snapshot().fontFamily)

        reloadedSans.update { it.copy(fontFamily = "mono") }
        val reloadedMono = openSettings(prefs)
        assertEquals("mono", reloadedMono.snapshot().fontFamily)

        reloadedMono.update { it.copy(fontFamily = "comic-sans") }
        assertEquals("wenkai", reloadedMono.snapshot().fontFamily)
        val reloadedFallback = openSettings(prefs)
        assertEquals("wenkai", reloadedFallback.snapshot().fontFamily)
    }

    private suspend fun openSettings(prefs: SharedPreferences): SettingsRepository =
        SettingsRepository({ prefs }, scope, writeDelayMs = 0).also { it.awaitReady() }

}
