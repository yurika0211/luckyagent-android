package com.luckyagent.android.data.settings

import android.content.SharedPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsFontFamilyTest {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @After
    fun stopSettingsWriter() {
        scope.cancel()
    }

    private class InMemoryPrefs : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = null }
            override fun clear() = apply { clearAll = true; pending.clear() }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clearAll) data.clear()
                pending.forEach { (k, v) -> if (v == null) data.remove(k) else data[k] = v }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    }

    @Test
    fun normalizeFontFamilySupportsSansSerifMonoAndFallbacksUnknownToSans() {
        assertEquals("sans", normalizeFontFamily("sans"))
        assertEquals("sans", normalizeFontFamily(" SANS "))
        assertEquals("serif", normalizeFontFamily("SERIF"))
        assertEquals("mono", normalizeFontFamily(" Mono "))
        assertEquals("sans", normalizeFontFamily("comic-sans"))
        assertEquals("sans", normalizeFontFamily(""))
        assertEquals("sans", normalizeFontFamily(null))
    }

    @Test
    fun settingsRepositoryPersistsAndReloadsMonoFontFamily() = runBlocking {
        val prefs = InMemoryPrefs()
        val repo = openSettings(prefs)
        assertEquals("sans", repo.snapshot().fontFamily)

        repo.update { it.copy(fontFamily = " MONO ") }
        assertEquals("mono", repo.snapshot().fontFamily)

        val reloaded = openSettings(prefs)
        assertEquals("mono", reloaded.snapshot().fontFamily)

        reloaded.update { it.copy(fontFamily = "invalid-font") }
        assertEquals("sans", reloaded.snapshot().fontFamily)
    }

    private suspend fun openSettings(prefs: SharedPreferences): SettingsRepository =
        SettingsRepository({ prefs }, scope, writeDelayMs = 0).also { it.awaitReady() }

}
