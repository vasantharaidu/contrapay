package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.ActiveThemeConfig
import com.example.ui.theme.ContraLayoutMode
import com.example.ui.theme.ContraThemePack
import com.example.ui.theme.ContraTypographyStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.contraThemeDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "contrapay_theme_prefs"
)

class ThemePreferencesStore(private val context: Context) {

    private object Keys {
        val THEME_PACK = stringPreferencesKey("theme_pack")
        val LAYOUT_OVERRIDE = stringPreferencesKey("layout_override")
        val TYPOGRAPHY_OVERRIDE = stringPreferencesKey("typography_override")
        val HAPTICS_ENABLED = booleanPreferencesKey("haptics_enabled")
        val LANGUAGE = stringPreferencesKey("app_language")
        val COPY_PERSONA = stringPreferencesKey("copy_persona")
    }

    val themeConfigFlow: Flow<ActiveThemeConfig> = context.contraThemeDataStore.data
        .catch { e ->
            if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { prefs ->
            val pack = ContraThemePack.fromId(prefs[Keys.THEME_PACK])
            val layoutOverride = prefs[Keys.LAYOUT_OVERRIDE]?.let { ContraLayoutMode.fromIdOrNull(it) }
            val typoOverride = prefs[Keys.TYPOGRAPHY_OVERRIDE]?.let { ContraTypographyStyle.fromIdOrNull(it) }
            val haptics = prefs[Keys.HAPTICS_ENABLED] ?: true
            val language = AppLanguage.fromRaw(prefs[Keys.LANGUAGE])
            val persona = CopyPersona.fromRaw(prefs[Keys.COPY_PERSONA])
            ActiveThemeConfig(
                themePack = pack,
                layoutOverride = layoutOverride,
                typographyOverride = typoOverride,
                hapticsEnabled = haptics,
                language = language,
                copyPersona = persona
            )
        }

    suspend fun saveThemeConfig(config: ActiveThemeConfig) {
        context.contraThemeDataStore.edit { prefs ->
            prefs[Keys.THEME_PACK] = config.themePack.id
            if (config.layoutOverride != null) {
                prefs[Keys.LAYOUT_OVERRIDE] = config.layoutOverride.id
            } else {
                prefs.remove(Keys.LAYOUT_OVERRIDE)
            }
            if (config.typographyOverride != null) {
                prefs[Keys.TYPOGRAPHY_OVERRIDE] = config.typographyOverride.id
            } else {
                prefs.remove(Keys.TYPOGRAPHY_OVERRIDE)
            }
            prefs[Keys.HAPTICS_ENABLED] = config.hapticsEnabled
            prefs[Keys.LANGUAGE] = config.language.name
            prefs[Keys.COPY_PERSONA] = config.copyPersona.name
        }
    }

    suspend fun resetToDefaults() {
        saveThemeConfig(ActiveThemeConfig())
    }
}
