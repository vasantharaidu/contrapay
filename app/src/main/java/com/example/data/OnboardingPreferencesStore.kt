package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.contraOnboardingDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "contrapay_onboarding_prefs"
)

class OnboardingPreferencesStore(private val context: Context) {

    private object Keys {
        val COMPLETED_UIDS = stringSetPreferencesKey("completed_onboarding_uids")
    }

    val completedUidsFlow: Flow<Set<String>> = context.contraOnboardingDataStore.data
        .catch { e ->
            if (e is kotlinx.coroutines.CancellationException) throw e
            emit(emptyPreferences())
        }
        .map { prefs -> prefs[Keys.COMPLETED_UIDS] ?: emptySet() }

    suspend fun markCompleted(uid: String) {
        if (uid.isBlank()) return
        context.contraOnboardingDataStore.edit { prefs ->
            val current = prefs[Keys.COMPLETED_UIDS] ?: emptySet()
            prefs[Keys.COMPLETED_UIDS] = current + uid
        }
    }

    suspend fun resetForUser(uid: String) {
        if (uid.isBlank()) return
        context.contraOnboardingDataStore.edit { prefs ->
            val current = prefs[Keys.COMPLETED_UIDS] ?: emptySet()
            prefs[Keys.COMPLETED_UIDS] = current - uid
        }
    }
}
