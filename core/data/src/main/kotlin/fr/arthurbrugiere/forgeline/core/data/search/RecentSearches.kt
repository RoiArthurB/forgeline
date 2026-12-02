package fr.arthurbrugiere.forgeline.core.data.search

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import fr.arthurbrugiere.forgeline.core.data.di.SettingsDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

interface RecentSearches {
    val queries: Flow<List<String>>

    suspend fun remember(query: String)

    suspend fun forget(query: String)

    suspend fun clear()
}

const val MAX_RECENT_SEARCHES = 8

fun List<String>.withRecent(query: String): List<String> {
    val text = query.trim()
    if (text.isEmpty()) return this
    return (listOf(text) + filterNot { it.equals(text, ignoreCase = true) }).take(MAX_RECENT_SEARCHES)
}

class InMemoryRecentSearches : RecentSearches {
    private val kept = MutableStateFlow(emptyList<String>())

    override val queries: Flow<List<String>> = kept.asStateFlow()

    override suspend fun remember(query: String) = kept.update { it.withRecent(query) }

    override suspend fun forget(query: String) = kept.update { it - query }

    override suspend fun clear() {
        kept.value = emptyList()
    }
}

@Singleton
class DataStoreRecentSearches @Inject constructor(
    @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
) : RecentSearches {
    override val queries: Flow<List<String>> = dataStore.data
        .map { prefs -> if (prefs[REMEMBER_SEARCHES] == false) emptyList() else decode(prefs[RECENT_SEARCHES]) }
        .distinctUntilChanged()

    override suspend fun remember(query: String) {
        dataStore.edit { prefs ->
            if (prefs[REMEMBER_SEARCHES] == false) return@edit
            prefs[RECENT_SEARCHES] = encode(decode(prefs[RECENT_SEARCHES]).withRecent(query))
        }
    }

    override suspend fun forget(query: String) {
        dataStore.edit { prefs -> prefs[RECENT_SEARCHES] = encode(decode(prefs[RECENT_SEARCHES]) - query) }
    }

    override suspend fun clear() {
        dataStore.edit { it.remove(RECENT_SEARCHES) }
    }

    private fun decode(stored: String?): List<String> =
        stored?.let { runCatching { Json.decodeFromString(QUERIES, it) }.getOrNull() }.orEmpty()

    private fun encode(queries: List<String>): String = Json.encodeToString(QUERIES, queries)

    private companion object {
        val QUERIES = ListSerializer(String.serializer())
    }
}

internal val RECENT_SEARCHES = stringPreferencesKey("recent_searches")

internal val REMEMBER_SEARCHES = booleanPreferencesKey("remember_searches")
