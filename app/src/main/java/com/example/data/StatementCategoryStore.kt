package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.contraStatementCategoryDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "contrapay_statement_categories"
)

data class LearnedCategoryRule(
    val baseCategory: LedgerCategory,
    val customCategoryName: String? = null
)

data class StatementCategoryPrefs(
    val customCategories: List<String> = emptyList(),
    val learnedMerchantMappings: Map<String, LearnedCategoryRule> = emptyMap()
)

/**
 * Stores user-created custom categories and smart merchant->category mappings learned from
 * previous recategorizations so future monthly statement imports auto-categorize intelligently.
 */
class StatementCategoryStore(private val context: Context) {

    private fun customCatKey(userId: String) = stringPreferencesKey("custom_cats_${sanitizeKey(userId)}")
    private fun learnedMapKey(userId: String) = stringPreferencesKey("learned_map_${sanitizeKey(userId)}")

    private fun sanitizeKey(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9_]"), "_").take(48).ifEmpty { "default" }

    fun prefsFlow(userId: String): Flow<StatementCategoryPrefs> =
        context.contraStatementCategoryDataStore.data
            .catch { e ->
                if (e is IOException) emit(emptyPreferences())
                else throw e
            }
            .map { prefs ->
                val cats = parseStringArray(prefs[customCatKey(userId)])
                val mappings = parseMappings(prefs[learnedMapKey(userId)])
                StatementCategoryPrefs(
                    customCategories = cats,
                    learnedMerchantMappings = mappings
                )
            }

    suspend fun addCustomCategory(userId: String, rawName: String): Boolean {
        val clean = rawName.trim().replace(Regex("""\s+"""), " ").replace("[", "").replace("]", "").take(32)
        if (clean.length < 2) return false
        var added = false
        context.contraStatementCategoryDataStore.edit { prefs ->
            val key = customCatKey(userId)
            val current = parseStringArray(prefs[key]).toMutableList()
            if (current.none { it.equals(clean, ignoreCase = true) } &&
                LedgerCategory.entries.none { it.displayName.equals(clean, ignoreCase = true) }
            ) {
                current.add(clean)
                current.sortBy { it.lowercase() }
                prefs[key] = JSONArray(current).toString()
                added = true
            }
        }
        return added
    }

    suspend fun removeCustomCategory(userId: String, rawName: String) {
        val target = rawName.trim()
        context.contraStatementCategoryDataStore.edit { prefs ->
            val key = customCatKey(userId)
            val current = parseStringArray(prefs[key]).filterNot { it.equals(target, ignoreCase = true) }
            prefs[key] = JSONArray(current).toString()
        }
    }

    suspend fun saveMerchantMapping(
        userId: String,
        merchantKey: String,
        baseCategory: LedgerCategory,
        customCategoryName: String?
    ) {
        val normKey = normalizeMerchantKey(merchantKey)
        if (normKey.length < 3) return
        context.contraStatementCategoryDataStore.edit { prefs ->
            val key = learnedMapKey(userId)
            val current = parseMappings(prefs[key]).toMutableMap()
            current[normKey] = LearnedCategoryRule(
                baseCategory = baseCategory,
                customCategoryName = customCategoryName?.trim()?.takeIf { it.isNotEmpty() }?.take(32)
            )
            // Cap stored dictionary at 400 recent merchants to keep prefs tiny & fast
            val capped = if (current.size > 400) {
                current.entries.toList().takeLast(400).associate { it.key to it.value }
            } else {
                current
            }
            val obj = JSONObject()
            for ((k, v) in capped) {
                val entry = JSONObject().apply {
                    put("cat", v.baseCategory.name)
                    if (!v.customCategoryName.isNullOrBlank()) {
                        put("custom", v.customCategoryName)
                    }
                }
                obj.put(k, entry)
            }
            prefs[key] = obj.toString()
        }
    }

    private fun parseStringArray(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim()
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun parseMappings(raw: String?): Map<String, LearnedCategoryRule> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val out = LinkedHashMap<String, LearnedCategoryRule>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optJSONObject(k) ?: continue
                val cat = LedgerCategory.fromRaw(v.optString("cat"))
                val custom = v.optString("custom").trim().takeIf { it.isNotEmpty() }
                out[k] = LearnedCategoryRule(cat, custom)
            }
            out
        }.getOrDefault(emptyMap())
    }

    companion object {
        fun normalizeMerchantKey(raw: String): String {
            return raw.lowercase()
                .replace(Regex("""\b\d{4,}\b"""), "")
                .replace(Regex("""[^a-z0-9@._ ]"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
                .take(48)
        }
    }
}
