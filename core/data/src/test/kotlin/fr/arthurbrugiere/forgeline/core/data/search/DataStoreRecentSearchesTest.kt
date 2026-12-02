package fr.arthurbrugiere.forgeline.core.data.search

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.settings.DataStoreUserSettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreRecentSearchesTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun TestScope.dataStore(): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = backgroundScope) {
            tmp.newFile("settings.preferences_pb").also { it.delete() }
        }

    @Test
    fun the_newest_search_comes_first_once_and_the_oldest_drop_off() = runTest {
        val store = dataStore()
        val recent = DataStoreRecentSearches(store)

        (1..10).forEach { recent.remember("query $it") }
        recent.remember("  Query 9 ")

        assertThat(DataStoreRecentSearches(store).queries.first())
            .containsExactly("Query 9", "query 10", "query 8", "query 7", "query 6", "query 5", "query 4", "query 3").inOrder()
    }

    @Test
    fun a_blank_search_is_not_remembered() = runTest {
        val recent = DataStoreRecentSearches(dataStore())

        recent.remember("   ")

        assertThat(recent.queries.first()).isEmpty()
    }

    @Test
    fun searches_are_forgotten_one_by_one_or_all_at_once() = runTest {
        val recent = DataStoreRecentSearches(dataStore())
        listOf("kotlin", "compose", "ktor").forEach { recent.remember(it) }

        recent.forget("compose")
        assertThat(recent.queries.first()).containsExactly("ktor", "kotlin").inOrder()

        recent.clear()
        assertThat(recent.queries.first()).isEmpty()
    }

    @Test
    fun turning_the_setting_off_forgets_them_and_keeps_new_ones_out() = runTest {
        val store = dataStore()
        val recent = DataStoreRecentSearches(store)
        val settings = DataStoreUserSettingsRepository(store)
        recent.remember("kotlin")

        settings.update { it.copy(rememberSearches = false) }
        recent.remember("compose")
        assertThat(recent.queries.first()).isEmpty()

        settings.update { it.copy(rememberSearches = true) }
        assertThat(recent.queries.first()).isEmpty()
        recent.remember("ktor")
        assertThat(recent.queries.first()).containsExactly("ktor")
    }

    @Test
    fun the_in_memory_list_keeps_the_same_order() = runTest {
        val recent = InMemoryRecentSearches()
        listOf("a", "b", "A").forEach { recent.remember(it) }

        assertThat(recent.queries.first()).containsExactly("A", "b").inOrder()
    }
}
