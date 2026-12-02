package fr.arthurbrugiere.forgeline.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.search.InMemoryRecentSearches
import fr.arthurbrugiere.forgeline.core.data.search.MergedSearchPage
import fr.arthurbrugiere.forgeline.core.data.search.RecentSearches
import fr.arthurbrugiere.forgeline.core.data.search.SearchCursor
import fr.arthurbrugiere.forgeline.core.data.search.SearchRepository
import fr.arthurbrugiere.forgeline.core.data.yours.YourReposRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueSearchResult
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.SearchScope
import fr.arthurbrugiere.forgeline.core.model.SearchSort
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.model.matches
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SearchResult {
    data class Repository(val repo: RepoSummary) : SearchResult

    data class Issue(val result: IssueSearchResult) : SearchResult

    data class User(val user: UserSummary) : SearchResult
}

data class ScopeResults(
    val query: String? = null,
    val items: List<SearchResult> = emptyList(),
    val totalCount: Int? = null,
    val next: SearchCursor? = null,
    val isLoading: Boolean = false,
    val error: ForgeError? = null,
    val forges: List<ForgeInstance> = emptyList(),
    val refused: List<ForgeInstance> = emptyList(),
    val unsorted: List<ForgeInstance> = emptyList(),
) {
    val submitted: Boolean get() = query != null
    val hasMore: Boolean get() = next != null
    val showForge: Boolean get() = forges.size > 1
}

data class SearchUiState(
    val query: String = "",
    val scope: SearchScope = SearchScope.REPOSITORIES,
    val results: ScopeResults = ScopeResults(),
    val forges: List<ForgeInstance> = emptyList(),
    val onlyForge: ForgeInstance? = null,
    val yours: List<RepoSummary> = emptyList(),
    val sort: SearchSort = SearchSort.BEST_MATCH,
    val sorts: List<SearchSort> = listOf(SearchSort.BEST_MATCH),
    val recent: List<String> = emptyList(),
) {
    val showsRecent: Boolean get() = query.isBlank() && recent.isNotEmpty()

    val forgeItems: List<SearchResult> by lazy {
        if (yours.isEmpty()) return@lazy results.items
        val ids = yours.mapTo(HashSet()) { it.id }
        results.items.filterNot { it is SearchResult.Repository && it.repo.id in ids }
    }
}

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val search: SearchRepository,
    yourRepos: YourReposRepository,
    private val recent: RecentSearches = InMemoryRecentSearches(),
) : ViewModel() {
    private val query = savedState.getStateFlow(QUERY_KEY, "")
    private val scope = savedState.getStateFlow(SCOPE_KEY, SearchScope.REPOSITORIES)
    private val results = MutableStateFlow<Map<SearchScope, ScopeResults>>(emptyMap())

    private val submitted: String? get() = savedState[SUBMITTED_KEY]

    private val onlyHost = savedState.getStateFlow<String?>(FORGE_KEY, null)
    private val forges = search.forges.stateIn(viewModelScope, SharingStarted.Eagerly, listOf(ForgeInstance.GitHub))
    private val onlyForge: ForgeInstance? get() = onlyHost.value?.let { host -> forges.value.firstOrNull { it.host == host } }

    private val sorts = MutableStateFlow(SearchScope.entries.associateWith { savedState.get<SearchSort>(sortKey(it)) ?: SearchSort.BEST_MATCH })

    private fun offered(target: SearchScope, forges: List<ForgeInstance>, only: ForgeInstance?): List<SearchSort> =
        search.sorts(target, listOfNotNull(only).ifEmpty { forges })

    private fun sortOf(target: SearchScope): SearchSort =
        sorts.value[target]?.takeIf { it in offered(target, forges.value, onlyForge) } ?: SearchSort.BEST_MATCH

    private val yours = combine(query, scope, yourRepos.observe(), onlyHost) { query, scope, yours, host ->
        if (scope != SearchScope.REPOSITORIES || query.trim().length < MIN_YOURS_QUERY || yours == null) return@combine emptyList()
        yours.repos.filter { (host == null || it.id.forge.host == host) && it.matches(query) }
    }

    val state: StateFlow<SearchUiState> = combine(query, scope, results, forges, onlyHost) { query, scope, results, forges, host ->
        SearchUiState(query, scope, results[scope] ?: ScopeResults(), forges, forges.firstOrNull { it.host == host })
    }.combine(yours) { state, yours -> state.copy(yours = yours) }
        .combine(sorts) { state, chosen ->
            val available = offered(state.scope, state.forges, state.onlyForge)
            state.copy(sort = chosen[state.scope]?.takeIf { it in available } ?: SearchSort.BEST_MATCH, sorts = available)
        }.combine(recent.queries) { state, queries -> state.copy(recent = queries) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState(query.value, scope.value))

    init {
        if (submitted != null) load(scope.value, cursor = null)
        viewModelScope.launch {
            search.signedIn.drop(1).collect { signedIn ->
                if (results.value.values.any { found -> found.refused.any { it in signedIn } }) {
                    results.value = emptyMap()
                    load(scope.value, cursor = null)
                }
            }
        }
    }

    fun onQueryChange(text: String) {
        savedState[QUERY_KEY] = text
    }

    fun submit() {
        val text = query.value.trim().takeIf { it.isNotEmpty() } ?: return
        savedState[SUBMITTED_KEY] = text
        results.value = emptyMap()
        load(scope.value, cursor = null)
        viewModelScope.launch { recent.remember(text) }
    }

    fun searchAgain(query: String) {
        savedState[QUERY_KEY] = query
        submit()
    }

    fun forgetRecent(query: String) {
        viewModelScope.launch { recent.forget(query) }
    }

    fun clearRecent() {
        viewModelScope.launch { recent.clear() }
    }

    fun selectScope(selected: SearchScope) {
        savedState[SCOPE_KEY] = selected
        val text = submitted ?: return
        if (results.value[selected]?.query != text) load(selected, cursor = null)
    }

    fun selectForge(forge: ForgeInstance?) {
        if (forge?.host == onlyHost.value) return
        savedState[FORGE_KEY] = forge?.host
        results.value = emptyMap()
        if (submitted != null) load(scope.value, cursor = null)
    }

    fun selectSort(sort: SearchSort) {
        val target = scope.value
        if (sortOf(target) == sort) return
        savedState[sortKey(target)] = sort
        sorts.update { it + (target to sort) }
        results.update { it - target }
        if (submitted != null) load(target, cursor = null)
    }

    fun loadMore() {
        val current = results.value[scope.value] ?: return
        val next = current.next ?: return
        if (!current.isLoading && current.error == null) load(scope.value, next)
    }

    fun retry() {
        val current = results.value[scope.value]
        load(scope.value, cursor = if (current == null || current.items.isEmpty()) null else current.next ?: return)
    }

    private fun load(target: SearchScope, cursor: SearchCursor?) {
        val text = submitted ?: return
        results.update { all ->
            val previous = all[target]?.takeIf { cursor != null } ?: ScopeResults(query = text)
            all + (target to previous.copy(isLoading = true, error = null))
        }
        val sort = sortOf(target)
        viewModelScope.launch {
            val result: ForgeResult<MergedSearchPage<SearchResult>> = when (target) {
                SearchScope.REPOSITORIES -> search.repositories(text, cursor, onlyForge, sort).map { SearchResult.Repository(it) }
                SearchScope.ISSUES -> search.issues(text, cursor, onlyForge, sort).map { SearchResult.Issue(it) }
                SearchScope.USERS -> search.users(text, cursor, onlyForge).map { SearchResult.User(it) }
            }
            if (submitted != text || sortOf(target) != sort) return@launch
            results.update { all ->
                val current = all[target] ?: ScopeResults(query = text)
                val updated = when (result) {
                    is ForgeResult.Failure -> current.copy(isLoading = false, error = result.error)
                    is ForgeResult.Success -> current.copy(
                        items = current.items + result.value.items,
                        totalCount = if (cursor == null) result.value.totalCount else current.totalCount,
                        next = result.value.next,
                        isLoading = false,
                        forges = result.value.forges,
                        refused = if (cursor == null) result.value.refused else current.refused,
                        unsorted = if (cursor == null) result.value.unsorted else current.unsorted,
                    )
                }
                all + (target to updated)
            }
        }
    }

    private fun <T> ForgeResult<MergedSearchPage<T>>.map(transform: (T) -> SearchResult): ForgeResult<MergedSearchPage<SearchResult>> =
        when (this) {
            is ForgeResult.Failure -> this
            is ForgeResult.Success -> ForgeResult.Success(MergedSearchPage(value.items.map(transform), value.totalCount, value.next, value.forges, value.refused, value.unsorted))
        }

    private companion object {
        const val MIN_YOURS_QUERY = 2
        const val QUERY_KEY = "query"
        const val SUBMITTED_KEY = "submitted"
        const val SCOPE_KEY = "scope"
        const val FORGE_KEY = "forge"

        fun sortKey(scope: SearchScope) = "sort-$scope"
    }
}
