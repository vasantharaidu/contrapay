package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.carryForwardDataStore by preferencesDataStore(name = "contrapay_carry_forward_prefs")

data class CarryForwardPreferences(
    val carryForwardEnabled: Boolean = false,
    val postedMonthKeys: Set<String> = emptySet()
)

/**
 * Stores the user's optional preference to carry forward last month's closing balance
 * into the current month's summary and exported statements.
 */
class CarryForwardPreferencesStore(private val context: Context) {

    private companion object {
        val KEY_CARRY_FORWARD_ENABLED = booleanPreferencesKey("carry_forward_enabled")
        val KEY_POSTED_MONTHS = stringSetPreferencesKey("posted_carry_forward_months")
    }

    val preferencesFlow: Flow<CarryForwardPreferences> = context.carryForwardDataStore.data.map { prefs ->
        CarryForwardPreferences(
            carryForwardEnabled = prefs[KEY_CARRY_FORWARD_ENABLED] ?: false,
            postedMonthKeys = prefs[KEY_POSTED_MONTHS] ?: emptySet()
        )
    }

    suspend fun setCarryForwardEnabled(enabled: Boolean) {
        context.carryForwardDataStore.edit { prefs ->
            prefs[KEY_CARRY_FORWARD_ENABLED] = enabled
        }
    }

    suspend fun markMonthCarryForwardPosted(userId: String, monthKey: String) {
        val token = "$userId|$monthKey"
        context.carryForwardDataStore.edit { prefs ->
            val current = prefs[KEY_POSTED_MONTHS] ?: emptySet()
            prefs[KEY_POSTED_MONTHS] = current + token
        }
    }
}
