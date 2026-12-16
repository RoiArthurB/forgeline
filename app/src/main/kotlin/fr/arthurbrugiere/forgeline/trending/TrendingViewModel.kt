package fr.arthurbrugiere.forgeline.trending

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.settings.UserSettingsRepository
import fr.arthurbrugiere.forgeline.core.data.star.StarRepository
import fr.arthurbrugiere.forgeline.core.data.trending.RefreshResult
import fr.arthurbrugiere.forgeline.core.data.trending.TrendingRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.DescriptionLength
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.core.model.TrendingRepo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TrendingItem(val repo: TrendingRepo, val starred: Boolean?)

data class TrendingUiState(
    val period: TrendingPeriod = TrendingPeriod.DAILY,
    val items: List<TrendingItem> = emptyList(),
    val updatedAtMillis: Long? = null,
    val isRefreshing: Boolean = false,
    val error: ForgeError? = null,
    val starFailed: Boolean = false,
    val showForge: Boolean = false,
    val forges: List<ForgeInstance> = emptyList(),
    val onlyForge: ForgeInstance? = null,
    val descriptions: DescriptionLength = DescriptionLength.ONE,
    val language: String? = null,
    val languages: List<String> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TrendingViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val trending: TrendingRepository,
    private val stars: StarRepository,
    accounts: AccountRepository,
    private val settings: UserSettingsRepository,
) : ViewModel() {
    private val periodKept = savedState.contains(PERIOD_KEY)
    private val period = savedState.getStateFlow(PERIOD_KEY, TrendingPeriod.DAILY)
    private val language = settings.settings.map { it.trendingLanguage }.distinctUntilChanged()
    private var shownLanguage: String? = null
    private val snapshot = combine(period, language) { period, language -> period to language }
        .flatMapLatest { (period, language) -> trending.observe(period, language) }
    private val starred = MutableStateFlow<Map<RepoId, Boolean>>(emptyMap())
    private val refreshing = MutableStateFlow(false)
    private val error = MutableStateFlow<ForgeError?>(null)
    private val starFailed = MutableStateFlow(false)

    private val written = mutableMapOf<RepoId, Boolean>()
    private var lookedUpFor: String? = null

    private val onlyHost = savedState.getStateFlow<String?>(FORGE_KEY, null)

    val state: StateFlow<TrendingUiState> = combine(
        combine(period, onlyHost) { period, host -> period to host },
        snapshot,
        starred,
        combine(refreshing, error, starFailed) { r, e, f -> Flags(r, e, f) },
        settings.settings.map { it.trendingDescriptions to it.trendingLanguage }.distinctUntilChanged(),
    ) { (period, host), snapshot, starred, flags, (descriptions, language) ->
        val only = snapshot.forges.firstOrNull { it.host == host }?.takeIf { snapshot.forges.size > 1 }
        val repos = if (only == null) snapshot.repos else snapshot.unbalanced.filter { it.id.forge == only }
        TrendingUiState(
            period = period,
            items = repos.map { TrendingItem(it, starred[it.id]) },
            updatedAtMillis = snapshot.fetchedAtMillis,
            isRefreshing = flags.refreshing,
            error = flags.error,
            starFailed = flags.starFailed,
            showForge = snapshot.forges.size > 1 && only == null,
            forges = snapshot.forges,
            onlyForge = only,
            descriptions = descriptions,
            language = language,
            languages = (POPULAR_LANGUAGES + snapshot.languages + listOfNotNull(language)).distinctBy { it.lowercase() }.sortedBy { it.lowercase() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrendingUiState(period = period.value))

    init {
        viewModelScope.launch {
            if (!periodKept) savedState[PERIOD_KEY] = settings.settings.first().trendingPeriod
            combine(period, language) { period, language -> period to language }.collect { (period, language) ->
                shownLanguage = language
                refresh(period, force = false, language = language)
            }
        }
        viewModelScope.launch {
            combine(
                snapshot.map { snapshot -> snapshot.unbalanced.map { it.id } }.distinctUntilChanged(),
                accounts.activeAccount.map { it?.id }.distinctUntilChanged(),
            ) { ids, accountId -> ids to accountId }
                .collect { (ids, accountId) ->
                    if (lookedUpFor != null && accountId != lookedUpFor) written.clear()
                    lookedUpFor = accountId
                    starred.value = if (accountId == null || ids.isEmpty()) emptyMap() else stars.starredStatus(ids) + written
                }
        }
    }

    fun selectPeriod(period: TrendingPeriod) {
        error.value = null
        savedState[PERIOD_KEY] = period
    }

    fun selectLanguage(language: String?) {
        error.value = null
        viewModelScope.launch { settings.update { it.copy(trendingLanguage = language) } }
    }

    fun selectForge(forge: ForgeInstance?) {
        savedState[FORGE_KEY] = forge?.host
    }

    fun refresh() {
        viewModelScope.launch { refresh(period.value, force = true, language = shownLanguage) }
    }

    fun toggleStar(repo: RepoId) = setStarred(repo, !(starred.value[repo] ?: false))

    fun star(repo: RepoId) = setStarred(repo, true)

    private fun setStarred(repo: RepoId, target: Boolean) {
        written[repo] = target
        starred.update { it + (repo to target) }
        viewModelScope.launch {
            if (stars.setStarred(repo, target) is ForgeResult.Failure) {
                written.remove(repo)
                starred.update { it + (repo to !target) }
                starFailed.value = true
            }
        }
    }

    fun errorShown() {
        error.value = null
    }

    fun starFailureShown() {
        starFailed.value = false
    }

    private suspend fun refresh(period: TrendingPeriod, force: Boolean, language: String?) {
        refreshing.value = true
        error.value = null
        val result = trending.refresh(period, force, language)
        error.value = (result as? RefreshResult.Failed)?.error
        refreshing.value = false
    }

    private data class Flags(
        val refreshing: Boolean,
        val error: ForgeError?,
        val starFailed: Boolean,
    )

    private companion object {
        const val PERIOD_KEY = "period"
        const val FORGE_KEY = "forge"

        val POPULAR_LANGUAGES = listOf(
            "C", "C#", "C++", "Dart", "Elixir", "Go", "Haskell", "Java", "JavaScript", "Kotlin", "Lua",
            "Nix", "OCaml", "PHP", "Python", "Ruby", "Rust", "Scala", "Shell", "Swift", "TypeScript", "Zig",
        )
    }
}
