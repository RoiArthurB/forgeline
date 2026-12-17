package fr.arthurbrugiere.forgeline.user

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.user.UserRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.GistSummary
import fr.arthurbrugiere.forgeline.core.model.ProfileReadme
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.RepoPage
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.UserProfile
import fr.arthurbrugiere.forgeline.gist.listsGists
import fr.arthurbrugiere.forgeline.repo.ListPaging
import fr.arthurbrugiere.forgeline.repo.Loadable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class UserTab { README, REPOS, GISTS, STARRED }

data class UserUiState(
    val login: String,
    val forge: ForgeInstance = ForgeInstance.GitHub,
    val profile: UserProfile? = null,
    val error: ForgeError? = null,
    val tab: UserTab = UserTab.REPOS,
    val repos: Loadable<List<RepoSummary>> = Loadable.Idle,
    val starred: Loadable<List<RepoSummary>> = Loadable.Idle,
    val readme: ProfileReadme? = null,
    val following: Boolean? = null,
    val followFailed: Boolean = false,
    val contributions: fr.arthurbrugiere.forgeline.core.model.Contributions? = null,
    val offersSettings: Boolean = false,
    val gists: Loadable<List<GistSummary>> = Loadable.Idle,
    val gistsNextPage: Int? = 1,
    val gistsMoreFailed: Boolean = false,
    val repoOrder: RepoOrder = RepoOrder.RECENT,
    val repoOrders: List<RepoOrder> = emptyList(),
    val reposPaging: ListPaging = ListPaging(),
    val starredPaging: ListPaging = ListPaging(),
    val pinned: List<RepoSummary> = emptyList(),
) {
    val showsGists: Boolean get() = forge.type.listsGists && profile?.isOrganization == false && profile.publicGists > 0

    val hasMoreGists: Boolean get() = gists is Loadable.Loaded && gistsNextPage != null
}

@HiltViewModel(assistedFactory = UserViewModel.Factory::class)
class UserViewModel @AssistedInject constructor(
    @Assisted private val forge: ForgeInstance,
    @Assisted private val login: String,
    private val repository: UserRepository,
    private val ownerSettings: fr.arthurbrugiere.forgeline.core.data.user.OwnerSettingsRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(forge: ForgeInstance, login: String): UserViewModel
    }

    private val _state = MutableStateFlow(UserUiState(login, forge, profile = repository.cachedUser(forge, login), repoOrders = repository.repoOrders(forge)))
    val state: StateFlow<UserUiState> = _state.asStateFlow()

    init {
        setTab(UserTab.REPOS, Loadable.Loading)
        viewModelScope.launch {
            when (val result = repository.user(forge, login)) {
                is ForgeResult.Success -> _state.update { it.copy(profile = result.value, error = null) }
                is ForgeResult.Failure -> _state.update { it.copy(error = result.error) }
            }
            loadTab(UserTab.REPOS)
            val organization = _state.value.profile?.isOrganization == true
            launch {
                val offered = ownerSettings.offersSettings(forge, login, organization)
                _state.update { it.copy(offersSettings = offered) }
            }
            if (!organization) {
                launch {
                    (repository.contributions(forge, login) as? ForgeResult.Success)?.value?.takeIf { it.total > 0 }?.let { found ->
                        _state.update { it.copy(contributions = found) }
                    }
                }
            }
            repository.profileReadme(forge, login, organization)?.let { readme ->
                _state.update { it.copy(readme = readme, tab = if (tabPicked) it.tab else UserTab.README) }
            }
        }
        viewModelScope.launch {
            val pinned = repository.pinnedRepos(forge, login)
            _state.update { it.copy(pinned = pinned) }
        }
        viewModelScope.launch {
            val following = repository.isFollowing(forge, login)
            _state.update { it.copy(following = following) }
        }
    }

    private var tabPicked = false

    fun selectTab(tab: UserTab) {
        tabPicked = true
        _state.update { it.copy(tab = tab) }
        if (tab == UserTab.GISTS) {
            if (_state.value.gists == Loadable.Idle) loadGists()
        } else if (tab.content(_state.value) == Loadable.Idle) {
            loadTab(tab)
        }
    }

    fun loadMore() {
        when (_state.value.tab) {
            UserTab.GISTS -> loadMoreGists()
            UserTab.REPOS, UserTab.STARRED -> loadMoreRepos(_state.value.tab)
            UserTab.README -> Unit
        }
    }

    fun selectOrder(order: RepoOrder) {
        if (order == _state.value.repoOrder || order !in _state.value.repoOrders) return
        _state.update { it.copy(repoOrder = order) }
        loadTab(UserTab.REPOS)
    }

    private fun paging(tab: UserTab) = if (tab == UserTab.STARRED) _state.value.starredPaging else _state.value.reposPaging

    private fun setPaging(tab: UserTab, paging: ListPaging) =
        _state.update { if (tab == UserTab.STARRED) it.copy(starredPaging = paging) else it.copy(reposPaging = paging) }

    private fun loadMoreRepos(tab: UserTab) {
        val paging = paging(tab)
        val page = paging.next ?: return
        if (paging.isLoading) return
        val order = _state.value.repoOrder
        setPaging(tab, paging.copy(isLoading = true, failed = false))
        viewModelScope.launch {
            val result = ask(tab, order, page)
            if (paging(tab).next != page || (tab == UserTab.REPOS && _state.value.repoOrder != order)) return@launch
            when (result) {
                is ForgeResult.Failure -> setPaging(tab, paging(tab).copy(isLoading = false, failed = true))
                is ForgeResult.Success -> {
                    _state.update { state ->
                        fun Loadable<List<RepoSummary>>.plus(more: List<RepoSummary>) =
                            if (this is Loadable.Loaded) Loadable.Loaded((value + more).distinctBy { it.id }) else this
                        if (tab == UserTab.STARRED) state.copy(starred = state.starred.plus(result.value.repos)) else state.copy(repos = state.repos.plus(result.value.repos))
                    }
                    setPaging(tab, ListPaging(next = result.value.nextPage))
                }
            }
        }
    }

    private suspend fun ask(tab: UserTab, order: RepoOrder, page: Int): ForgeResult<RepoPage> =
        if (tab == UserTab.STARRED) repository.starredPage(forge, login, page) else repository.repoPage(forge, login, order, page)

    fun loadMoreGists() {
        if (_state.value.hasMoreGists && !_state.value.gistsMoreFailed) loadGists()
    }

    private var gistsLoading: Job? = null

    private fun loadGists() {
        if (gistsLoading?.isActive == true) return
        val page = _state.value.gistsNextPage ?: return
        val first = _state.value.gists !is Loadable.Loaded
        _state.update { it.copy(gists = if (first) Loadable.Loading else it.gists, gistsMoreFailed = false) }
        gistsLoading = viewModelScope.launch {
            when (val result = repository.gists(forge, login, page)) {
                is ForgeResult.Success -> _state.update { state ->
                    val shown = (state.gists as? Loadable.Loaded)?.value.orEmpty()
                    val known = shown.mapTo(HashSet()) { it.id }
                    state.copy(
                        gists = Loadable.Loaded(shown + result.value.gists.filter { known.add(it.id) }),
                        gistsNextPage = result.value.nextPage?.takeIf { it > page && result.value.gists.isNotEmpty() },
                    )
                }
                is ForgeResult.Failure -> _state.update {
                    if (first) it.copy(gists = Loadable.Failed(result.error)) else it.copy(gistsMoreFailed = true)
                }
            }
        }
    }

    fun retry() {
        if (_state.value.tab == UserTab.GISTS) {
            if (_state.value.gists is Loadable.Failed) _state.update { it.copy(gists = Loadable.Idle) }
            loadGists()
            return
        }
        loadTab(_state.value.tab)
        if (_state.value.profile == null) {
            viewModelScope.launch {
                (repository.user(forge, login) as? ForgeResult.Success)?.let { result -> _state.update { it.copy(profile = result.value, error = null) } }
            }
        }
    }

    fun toggleFollow() {
        val current = _state.value.following ?: return
        val target = !current
        _state.update { it.copy(following = target, profile = it.profile?.adjustFollowers(if (target) 1 else -1)) }
        viewModelScope.launch {
            if (repository.setFollowing(forge, login, target) is ForgeResult.Failure) {
                _state.update {
                    it.copy(following = current, profile = it.profile?.adjustFollowers(if (target) -1 else 1), followFailed = true)
                }
            }
        }
    }

    fun followFailureShown() = _state.update { it.copy(followFailed = false) }

    private fun loadTab(tab: UserTab) {
        if (tab == UserTab.README || tab == UserTab.GISTS) return
        setTab(tab, Loadable.Loading)
        setPaging(tab, ListPaging())
        val order = _state.value.repoOrder
        viewModelScope.launch {
            val result = ask(tab, order, page = 1)
            if (tab == UserTab.REPOS && _state.value.repoOrder != order) return@launch
            when (result) {
                is ForgeResult.Success -> {
                    setTab(tab, Loadable.Loaded(result.value.repos))
                    setPaging(tab, ListPaging(next = result.value.nextPage))
                }
                is ForgeResult.Failure -> setTab(tab, Loadable.Failed(result.error))
            }
        }
    }

    private fun setTab(tab: UserTab, value: Loadable<List<RepoSummary>>) = _state.update {
        when (tab) {
            UserTab.REPOS -> it.copy(repos = value)
            UserTab.STARRED -> it.copy(starred = value)
            UserTab.README, UserTab.GISTS -> it
        }
    }

    private fun UserTab.content(state: UserUiState) = when (this) {
        UserTab.REPOS -> state.repos
        UserTab.STARRED -> state.starred
        UserTab.README, UserTab.GISTS -> Loadable.Loaded(emptyList())
    }

    private fun UserProfile.adjustFollowers(delta: Int) = copy(followers = (followers + delta).coerceAtLeast(0))
}
