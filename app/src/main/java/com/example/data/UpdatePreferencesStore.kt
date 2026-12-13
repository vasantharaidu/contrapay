package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.contraUpdateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "contrapay_update_prefs"
)

enum class InAppUpdateMode {
    AUTOMATIC_IMMEDIATE,
    MANUAL_FLEXIBLE
}

data class UpdatePreferences(
    val autoCheckOnLaunch: Boolean = true,
    val installMode: InAppUpdateMode = InAppUpdateMode.AUTOMATIC_IMMEDIATE,
    val lastCheckedMillis: Long = 0L,
    val dismissedVersionTag: String = ""
)

class UpdatePreferencesStore(private val context: Context) {

    private object Keys {
        val AUTO_CHECK_ON_LAUNCH = booleanPreferencesKey("auto_check_on_launch")
        val INSTALL_MODE = stringPreferencesKey("in_app_update_install_mode")
        val LAST_CHECKED_MILLIS = longPreferencesKey("last_checked_millis")
        val DISMISSED_VERSION_TAG = stringPreferencesKey("dismissed_version_tag")
    }

    val preferencesFlow: Flow<UpdatePreferences> = context.contraUpdateDataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences())
            else throw e
        }
        .map { prefs ->
            val rawMode = prefs[Keys.INSTALL_MODE]
            val parsedMode = InAppUpdateMode.entries.firstOrNull { it.name == rawMode }
                ?: InAppUpdateMode.AUTOMATIC_IMMEDIATE
            UpdatePreferences(
                autoCheckOnLaunch = prefs[Keys.AUTO_CHECK_ON_LAUNCH] ?: true,
                installMode = parsedMode,
                lastCheckedMillis = prefs[Keys.LAST_CHECKED_MILLIS] ?: 0L,
                dismissedVersionTag = prefs[Keys.DISMISSED_VERSION_TAG] ?: ""
            )
        }

    suspend fun setAutoCheckOnLaunch(enabled: Boolean) {
        context.contraUpdateDataStore.edit { prefs ->
            prefs[Keys.AUTO_CHECK_ON_LAUNCH] = enabled
        }
    }

    suspend fun setInstallMode(mode: InAppUpdateMode) {
        context.contraUpdateDataStore.edit { prefs ->
            prefs[Keys.INSTALL_MODE] = mode.name
        }
    }

    suspend fun recordCheckTimestamp(timestampMillis: Long = System.currentTimeMillis()) {
        context.contraUpdateDataStore.edit { prefs ->
            prefs[Keys.LAST_CHECKED_MILLIS] = timestampMillis
        }
    }

    suspend fun setDismissedVersion(versionTag: String) {
        context.contraUpdateDataStore.edit { prefs ->
            prefs[Keys.DISMISSED_VERSION_TAG] = versionTag.trim()
        }
    }
}
