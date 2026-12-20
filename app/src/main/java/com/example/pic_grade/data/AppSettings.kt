package com.example.pic_grade.data

import android.content.Context
import android.content.res.Configuration
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.pic_grade.PicgradeApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

val Context.dataStore by preferencesDataStore(name = "settings")

class AppSettings(
    private val context: Context? = null,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Main)
) {
    var isDarkTheme by mutableStateOf(false)
    var language by mutableStateOf("es")
    var spaceFreed by mutableStateOf(0L)

    private var lastThemeUpdate = 0L
    private var lastLanguageUpdate = 0L

    fun toggleTheme() {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastThemeUpdate < 300) return
        lastThemeUpdate = currentTime

        isDarkTheme = !isDarkTheme
        coroutineScope.launch {
            try {
                context?.updateTheme(isDarkTheme)

                context?.let {
                    spaceFreed = it.getSpaceFreedFlow().first()
                }
                Log.d("AppSettings", "Theme updated to: ${if (isDarkTheme) "dark" else "light"}")
            } catch (e: Exception) {
                Log.e("AppSettings", "Error updating theme: ${e.message}")

                isDarkTheme = !isDarkTheme
            }
        }
    }

    fun updateLanguage(newLanguage: String) {
        if (language == newLanguage) return

        val currentTime = System.currentTimeMillis()
        if (currentTime - lastLanguageUpdate < 500) return
        lastLanguageUpdate = currentTime

        val currentSpaceFreed = spaceFreed

        val previousLanguage = language
        language = newLanguage

        coroutineScope.launch {
            try {
                context?.updateLanguage(newLanguage)

                context?.let { ctx ->
                    try {
                        withContext(Dispatchers.IO) {
                            PicgradeApplication.getInstance().updateAppLanguage(newLanguage)
                        }
                    } catch (e: Exception) {
                        Log.e("AppSettings", "Error updating language at application level: ${e.message}")

                        try {
                            val locale = Locale(newLanguage)
                            Locale.setDefault(locale)

                            val config = Configuration(ctx.resources.configuration)
                            config.setLocale(locale)

                            withContext(Dispatchers.Main) {
                                @Suppress("DEPRECATION")
                                ctx.resources.updateConfiguration(config, ctx.resources.displayMetrics)
                            }
                        } catch (e: Exception) {
                            Log.e("AppSettings", "Error updating language configuration: ${e.message}")
                        }
                    }
                }

                spaceFreed = currentSpaceFreed

                Log.d("AppSettings", "Language updated from $previousLanguage to $newLanguage")
            } catch (e: Exception) {
                Log.e("AppSettings", "Error changing language: ${e.message}")
                language = previousLanguage
            }
        }
    }

    fun addFreedSpace(bytes: Long) {
        if (bytes <= 0) return

        spaceFreed += bytes
        coroutineScope.launch {
            try {
                context?.updateSpaceFreed(spaceFreed)
                Log.d("AppSettings", "Espacio liberado actualizado: +$bytes bytes, total: $spaceFreed bytes")
            } catch (e: Exception) {
                Log.e("AppSettings", "Error updating freed space: ${e.message}")

                spaceFreed -= bytes
            }
        }
    }

    fun loadSettings() {
        coroutineScope.launch {
            context?.let { ctx ->
                try {
                    isDarkTheme = ctx.getThemeFlow().first()
                    language = ctx.getLanguageFlow().first()
                    spaceFreed = ctx.getSpaceFreedFlow().first()
                    Log.d("AppSettings", "Settings loaded: theme=${if (isDarkTheme) "dark" else "light"}, language=$language, space freed=$spaceFreed")
                } catch (e: Exception) {
                    Log.e("AppSettings", "Error loading settings: ${e.message}")
                }
            }
        }
    }

    companion object {
        val DARK_THEME_KEY = booleanPreferencesKey("dark_theme")
        val LANGUAGE_KEY = stringPreferencesKey("language")
        val SPACE_FREED_KEY = longPreferencesKey("space_freed")
    }
}

fun Context.getThemeFlow(): Flow<Boolean> {
    return dataStore.data.map { preferences ->
        preferences[AppSettings.DARK_THEME_KEY] ?: false
    }
}

fun Context.getLanguageFlow(): Flow<String> {
    return dataStore.data.map { preferences ->
        preferences[AppSettings.LANGUAGE_KEY] ?: "es"
    }
}

fun Context.getSpaceFreedFlow(): Flow<Long> {
    return dataStore.data.map { preferences ->
        preferences[AppSettings.SPACE_FREED_KEY] ?: 0L
    }
}

suspend fun Context.updateTheme(isDarkTheme: Boolean) {
    dataStore.edit { preferences ->
        preferences[AppSettings.DARK_THEME_KEY] = isDarkTheme
    }
}

suspend fun Context.updateLanguage(language: String) {
    dataStore.edit { preferences ->
        preferences[AppSettings.LANGUAGE_KEY] = language
    }
}

suspend fun Context.updateSpaceFreed(bytes: Long) {
    dataStore.edit { preferences ->
        preferences[AppSettings.SPACE_FREED_KEY] = bytes
    }
}
