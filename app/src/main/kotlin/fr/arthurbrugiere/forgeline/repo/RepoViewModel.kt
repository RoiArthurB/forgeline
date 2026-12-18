package fr.arthurbrugiere.forgeline.repo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.account.actingOn
import fr.arthurbrugiere.forgeline.core.data.issue.IssueRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.data.star.StarRepository
import fr.arthurbrugiere.forgeline.core.data.trending.RefreshResult
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.RepoViewer
import fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext
import fr.arthurbrugiere.forgeline.core.model.ConversationFilter
import fr.arthurbrugiere.forgeline.core.model.DiscussionSummary
import fr.arthurbrugiere.forgeline.core.model.FundingLink
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.Readme
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoDetails
import fr.arthurbrugiere.forgeline.core.model.RepoFile
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLanguage
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import fr.arthurbrugiere.forgeline.core.model.WorkflowRun
import fr.arthurbrugiere.forgeline.release.publishesReleases
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class RepoTab { README, CODE, ISSUES, PULLS, DISCUSSIONS, RELEASES, ACTIONS }

sealed interface Loadable<out T> {
    data object Idle : Loadable<Nothing>

    data object Loading : Loadable<Nothing>

    data class Loaded<T>(val value: T) : Loadable<T>

    data class Failed(val error: ForgeError) : Loadable<Nothing>
}

data class ListPaging(
    val next: Int? = null,
    val isLoading: Boolean = false,
    val failed: Boolean = false,
)

data class CodeState(val path: String = "", val entries: Loadable<List<RepoFile>> = Loadable.Idle)

data class RepoUiState(
    val requested: RepoId,
    val details: RepoDetails? = null,
    val readme: Readme? = null,
    val readmeContext: ReadmeContext? = null,
    val isRefreshing: Boolean = false,
    val error: ForgeError? = null,
    val starred: Boolean? = null,
    val starFailed: Boolean = false,
    val watching: Boolean? = null,
    val watchLevel: WatchLevel? = null,
    val watchLevels: List<WatchLevel> = emptyList(),
    val watchFailed: Boolean = false,
    val isForking: Boolean = false,
    val forkedTo: RepoId? = null,
    val forkError: ForgeError? = null,
    val tab: RepoTab = RepoTab.README,
    val code: CodeState = CodeState(),
    val issues: Loadable<List<IssueSummary>> = Loadable.Idle,
    val pulls: Loadable<List<IssueSummary>> = Loadable.Idle,
    val issueQuery: IssueQuery = IssueQuery(),
    val pullQuery: IssueQuery = IssueQuery(),
    val filters: Set<ConversationFilter> = emptySet(),
    val sorts: List<fr.arthurbrugiere.forgeline.core.model.ConversationSort> = emptyList(),
    val viewerLogin: String? = null,
    val labelNames: List<String>? = null,
    val issuePaging: ListPaging = ListPaging(),
    val pullPaging: ListPaging = ListPaging(),
    val pinned: List<IssueSummary> = emptyList(),
    val discussions: Loadable<List<DiscussionSummary>> = Loadable.Idle,
    val discussionPaging: ListPaging = ListPaging(),
    val releases: Loadable<List<Release>> = Loadable.Idle,
    val releasePaging: ListPaging = ListPaging(),
    val runs: Loadable<List<WorkflowRun>> = Loadable.Idle,
    val ref: String? = null,
    val refs: Loadable<GitRefs> = Loadable.Idle,
    val refReadme: Loadable<Readme?> = Loadable.Idle,
    val canAdminister: Boolean = false,
    val canPublishReleases: Boolean = false,
    val canManageLabels: Boolean = false,
    val tracksMilestones: Boolean = false,
    val hasHistory: Boolean = true,
    val hasPathHistory: Boolean = true,
    val workflowStarted: Boolean = false,
    val languages: List<RepoLanguage> = emptyList(),
    val funding: List<FundingLink> = emptyList(),
) {
    val tabs: List<RepoTab>
        get() = RepoTab.entries.filter {
            when (it) {
                RepoTab.ACTIONS -> details?.hasActions != false
                RepoTab.ISSUES -> details?.listsConversations != false && !(details?.hasIssues == false && details.id.forge.type.hidesIssuesWhenOff)
                RepoTab.PULLS -> details?.listsConversations != false && details?.listsPullRequests != false
                RepoTab.RELEASES -> details?.listsReleases != false
                RepoTab.DISCUSSIONS -> details?.hasDiscussions == true
                else -> true
            }
        }

    val browsedRef: String? get() = ref ?: details?.defaultBranch
}

@HiltViewModel(assistedFactory = RepoViewModel.Factory::class)
class RepoViewModel @AssistedInject constructor(
    @Assisted private val requested: RepoId,
    private val repos: RepoRepository,
    private val stars: StarRepository,
    accounts: AccountRepository,
    private val conversations: IssueRepository,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(requested: RepoId): RepoViewModel
    }

    private val snapshot = repos.observe(requested)
    private val local = MutableStateFlow(RepoUiState(requested, hasHistory = repos.hasHistory(requested.forge), hasPathHistory = repos.hasPathHistory(requested.forge), filters = repos.conversationFilters(requested.forge), sorts = repos.conversationSorts(requested.forge), watchLevels = stars.watchLevels(requested.forge), tracksMilestones = conversations.managesMilestones(requested.forge)))

    val state: StateFlow<RepoUiState> = combine(snapshot, local) { snapshot, local ->
        val details = snapshot.details
        val readme = if (local.ref == null) snapshot.readme else (local.refReadme as? Loadable.Loaded)?.value
        local.copy(
            details = details,
            readme = readme,
            readmeContext = details?.let { readmeContext(it, local.ref ?: it.defaultBranch, readme) },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RepoUiState(requested))

    private val firstRefresh = CompletableDeferred<Unit>()

    private var writtenStar: Boolean? = null
    private var lookedUpFor: String? = null

    init {
        viewModelScope.launch {
            refreshDetails(force = false)
            firstRefresh.complete(Unit)
        }
        viewModelScope.launch {
            combine(canonicalIds(), accounts.accounts, accounts.activeAccount, accounts.acting) { id, all, active, acting -> id to actingOn(id.forge, all, active, acting) }
                .distinctUntilChanged()
                .collect { (id, acting) ->
                    val account = acting?.id
                    local.update { it.copy(viewerLogin = acting?.user?.login) }
                    if (lookedUpFor != null && account != lookedUpFor) writtenStar = null
                    lookedUpFor = account
                    viewModelScope.launch {
                        (repos.languages(id) as? ForgeResult.Success)?.value?.let { languages -> local.update { it.copy(languages = languages) } }
                    }
                    viewModelScope.launch {
                        firstRefresh.await()
                        val branch = snapshot.first().details?.defaultBranch ?: return@launch
                        val funding = repos.funding(id, branch)
                        local.update { it.copy(funding = funding) }
                    }
                    viewModelScope.launch {
                        val viewer = if (account == null) RepoViewer(starred = null, watching = null) else stars.viewer(id)
                        local.update { it.copy(starred = writtenStar.takeIf { account != null } ?: viewer.starred, watching = viewer.watching, watchLevel = viewer.watchLevel) }
                    }
                    viewModelScope.launch {
                        firstRefresh.await()
                        val access = if (account == null) RepoAccess.NONE else conversations.access(id)
                        val administers = account != null && repos.hasSettings(id.forge) && access == RepoAccess.ADMIN
                        val publishes = account != null && id.forge.type.publishesReleases && access >= RepoAccess.WRITE
                        val managesLabels = account != null && conversations.managesLabels(id.forge) && access >= RepoAccess.WRITE
                        local.update { it.copy(canAdminister = administers, canPublishReleases = publishes, canManageLabels = managesLabels) }
                    }
                }
        }

        viewModelScope.launch {
            repos.releasesChanged.collect { changed ->
                if (changed == canonicalId() && local.value.releases != Loadable.Idle) loadTab(RepoTab.RELEASES)
            }
        }

        viewModelScope.launch {
            conversations.changed.collect { ref ->
                if (ref.repo != canonicalId()) return@collect
                if (local.value.issues != Loadable.Idle) loadTab(RepoTab.ISSUES)
                if (local.value.pulls != Loadable.Idle) loadTab(RepoTab.PULLS)
            }
        }
    }

    fun selectTab(tab: RepoTab) {
        local.update { it.copy(tab = tab) }
        if (tab.content(local.value) == Loadable.Idle) loadTab(tab)
    }

    fun showOpen(open: Boolean) {
        val tab = local.value.tab
        if (query(tab)?.open == open) return
        setQuery(tab) { it.copy(open = open) }
        searching[tab]?.cancel()
        loadTab(tab)
    }

    fun search(text: String) {
        val tab = local.value.tab
        if (query(tab)?.text == text) return
        setQuery(tab) { it.copy(text = text) }
        searching[tab]?.cancel()
        searching[tab] = viewModelScope.launch {
            delay(SEARCH_PAUSE_MILLIS)
            loadTab(tab)
        }
    }

    private val searching = mutableMapOf<RepoTab, Job>()

    fun filter(filter: ConversationFilter, value: String?) {
        val tab = local.value.tab
        val current = query(tab) ?: return
        val next = current.filteredBy(filter, value)
        if (next == current) return
        setQuery(tab) { next }
        searching[tab]?.cancel()
        loadTab(tab)
    }

    fun sort(sort: fr.arthurbrugiere.forgeline.core.model.ConversationSort) {
        val tab = local.value.tab
        val current = query(tab) ?: return
        if (current.sort == sort || sort !in local.value.sorts) return
        setQuery(tab) { it.copy(sort = sort) }
        searching[tab]?.cancel()
        loadTab(tab)
    }

    fun loadLabelNames() {
        if (local.value.labelNames != null) return
        viewModelScope.launch {
            val names = (conversations.labels(canonicalId()) as? ForgeResult.Success)?.value?.map { it.name }.orEmpty()
            local.update { it.copy(labelNames = names) }
        }
    }

    private fun query(tab: RepoTab): IssueQuery? = when (tab) {
        RepoTab.ISSUES -> local.value.issueQuery
        RepoTab.PULLS -> local.value.pullQuery
        else -> null
    }

    private fun setQuery(tab: RepoTab, change: (IssueQuery) -> IssueQuery) = local.update {
        when (tab) {
            RepoTab.ISSUES -> it.copy(issueQuery = change(it.issueQuery))
            RepoTab.PULLS -> it.copy(pullQuery = change(it.pullQuery))
            else -> it
        }
    }

    fun retryTab() {
        if (local.value.tab == RepoTab.README) loadRefReadme() else loadTab(local.value.tab)
    }

    fun loadRefs() {
        if (local.value.refs is Loadable.Loaded || local.value.refs == Loadable.Loading) return
        local.update { it.copy(refs = Loadable.Loading) }
        viewModelScope.launch {
            val result = repos.refs(canonicalId())
            local.update { it.copy(refs = result.toLoadable()) }
        }
    }

    fun selectRef(name: String) {
        viewModelScope.launch {
            val details = snapshot.map { it.details }.filterNotNull().first()
            val ref = name.takeUnless { it == details.defaultBranch }
            local.update { it.copy(ref = ref, refReadme = Loadable.Idle, code = CodeState()) }
            loadRefReadme()
            if (local.value.tab == RepoTab.CODE) loadTab(RepoTab.CODE)
        }
    }

    fun refresh() {
        viewModelScope.launch { refreshDetails(force = true) }
        if (local.value.tab == RepoTab.README) loadRefReadme() else loadTab(local.value.tab)
    }

    fun openDirectory(path: String) {
        local.update { it.copy(code = CodeState(path = path)) }
        loadTab(RepoTab.CODE)
    }

    fun openParentDirectory() = openDirectory(local.value.code.path.substringBeforeLast('/', missingDelimiterValue = ""))

    fun toggleStar() = setStarred(!(local.value.starred ?: false))

    fun star() = setStarred(true)

    private fun setStarred(target: Boolean) {
        writtenStar = target
        local.update { it.copy(starred = target) }
        viewModelScope.launch {
            val id = canonicalId()
            if (stars.setStarred(id, target) is ForgeResult.Failure) {
                writtenStar = null
                local.update { it.copy(starred = !target, starFailed = true) }
            }
        }
    }

    fun toggleWatch() {
        val target = !(local.value.watching ?: return)
        local.update { it.copy(watching = target) }
        viewModelScope.launch {
            if (stars.setWatching(canonicalId(), target) is ForgeResult.Failure) {
                local.update { it.copy(watching = !target, watchFailed = true) }
            }
        }
    }

    fun fork() {
        if (local.value.isForking) return
        local.update { it.copy(isForking = true, forkError = null) }
        viewModelScope.launch {
            val result = stars.fork(canonicalId())
            local.update {
                when (result) {
                    is ForgeResult.Success -> it.copy(isForking = false, forkedTo = result.value)
                    is ForgeResult.Failure -> it.copy(isForking = false, forkError = result.error)
                }
            }
        }
    }

    fun forkOpened() = local.update { it.copy(forkedTo = null) }

    fun forkErrorShown() = local.update { it.copy(forkError = null) }

    fun setWatchLevel(level: WatchLevel) {
        val previous = local.value.watchLevel ?: return
        if (level == previous || level !in local.value.watchLevels) return
        local.update { it.copy(watchLevel = level, watching = level == WatchLevel.WATCHING) }
        viewModelScope.launch {
            if (stars.setWatchLevel(canonicalId(), level) is ForgeResult.Failure) {
                local.update { it.copy(watchLevel = previous, watching = previous == WatchLevel.WATCHING, watchFailed = true) }
            }
        }
    }

    fun watchFailureShown() = local.update { it.copy(watchFailed = false) }

    fun workflowStarted() {
        local.update { it.copy(workflowStarted = true) }
        viewModelScope.launch {
            delay(WORKFLOW_QUEUE_MILLIS)
            loadTab(RepoTab.ACTIONS)
        }
    }

    fun workflowStartShown() = local.update { it.copy(workflowStarted = false) }

    fun errorShown() = local.update { it.copy(error = null) }

    fun starFailureShown() = local.update { it.copy(starFailed = false) }

    private suspend fun refreshDetails(force: Boolean) {
        local.update { it.copy(isRefreshing = true, error = null) }
        val result = repos.refresh(requested, force)
        local.update { it.copy(isRefreshing = false, error = (result as? RefreshResult.Failed)?.error) }
    }

    private fun loadRefReadme() {
        val ref = local.value.ref ?: return
        local.update { it.copy(refReadme = Loadable.Loading) }
        viewModelScope.launch {
            val result = repos.readme(canonicalId(), ref)
            local.update { if (it.ref == ref) it.copy(refReadme = result.toLoadable()) else it }
        }
    }

    fun loadMore() {
        val tab = local.value.tab
        if (tab == RepoTab.DISCUSSIONS) return loadMoreDiscussions()
        if (tab == RepoTab.RELEASES) return loadMoreReleases()
        val query = query(tab) ?: return
        val paging = paging(tab)
        val page = paging.next ?: return
        if (paging.isLoading) return
        setPaging(tab) { it.copy(isLoading = true, failed = false) }
        viewModelScope.launch {
            val id = canonicalId()
            val asked = query.copy(page = page)
            val result = if (tab == RepoTab.ISSUES) repos.issues(id, asked) else repos.pullRequests(id, asked)
            if (query != query(tab) || paging(tab).next != page) return@launch
            when (result) {
                is ForgeResult.Failure -> setPaging(tab) { it.copy(isLoading = false, failed = true) }
                is ForgeResult.Success -> {
                    local.update { state ->
                        fun Loadable<List<IssueSummary>>.plus(more: List<IssueSummary>) =
                            if (this is Loadable.Loaded) Loadable.Loaded((value + more).distinctBy { it.number }) else this
                        if (tab == RepoTab.ISSUES) state.copy(issues = state.issues.plus(result.value)) else state.copy(pulls = state.pulls.plus(result.value))
                    }
                    setPaging(tab) { ListPaging(next = (page + 1).takeIf { result.value.size >= IssueQuery.PAGE_SIZE }) }
                }
            }
        }
    }

    private var releasesNext: Int? = null

    private fun loadMoreReleases() {
        val page = releasesNext ?: return
        if (local.value.releasePaging.isLoading) return
        local.update { it.copy(releasePaging = it.releasePaging.copy(isLoading = true, failed = false)) }
        viewModelScope.launch {
            val result = repos.releasePage(canonicalId(), page)
            if (releasesNext != page) return@launch
            when (result) {
                is ForgeResult.Failure -> local.update { it.copy(releasePaging = it.releasePaging.copy(isLoading = false, failed = true)) }
                is ForgeResult.Success -> {
                    releasesNext = result.value.nextPage
                    local.update { state ->
                        val listed = (state.releases as? Loadable.Loaded)?.value.orEmpty()
                        state.copy(
                            releases = Loadable.Loaded((listed + result.value.releases).distinctBy { it.tag }),
                            releasePaging = ListPaging(next = result.value.nextPage),
                        )
                    }
                }
            }
        }
    }

    private var discussionsAfter: String? = null

    private fun loadMoreDiscussions() {
        val after = discussionsAfter ?: return
        if (local.value.discussionPaging.isLoading) return
        local.update { it.copy(discussionPaging = it.discussionPaging.copy(isLoading = true, failed = false)) }
        viewModelScope.launch {
            val result = repos.discussions(canonicalId(), after)
            if (discussionsAfter != after) return@launch
            when (result) {
                is ForgeResult.Failure -> local.update { it.copy(discussionPaging = it.discussionPaging.copy(isLoading = false, failed = true)) }
                is ForgeResult.Success -> {
                    discussionsAfter = result.value.next
                    local.update { state ->
                        val listed = (state.discussions as? Loadable.Loaded)?.value.orEmpty()
                        state.copy(
                            discussions = Loadable.Loaded((listed + result.value.items).distinctBy { it.number }),
                            discussionPaging = ListPaging(next = result.value.next?.let { (state.discussionPaging.next ?: 2) + 1 }),
                        )
                    }
                }
            }
        }
    }

    private fun paging(tab: RepoTab) = if (tab == RepoTab.ISSUES) local.value.issuePaging else local.value.pullPaging

    private fun setPaging(tab: RepoTab, change: (ListPaging) -> ListPaging) = local.update {
        when (tab) {
            RepoTab.ISSUES -> it.copy(issuePaging = change(it.issuePaging))
            RepoTab.PULLS -> it.copy(pullPaging = change(it.pullPaging))
            else -> it
        }
    }

    private fun remembered(tab: RepoTab): List<Any>? {
        val details = state.value.details ?: return null
        return when (tab) {
            RepoTab.CODE -> repos.rememberedContents(details.id, local.value.code.path, local.value.ref ?: details.defaultBranch)
            RepoTab.ISSUES -> repos.rememberedIssues(details.id, local.value.issueQuery)
            RepoTab.PULLS -> repos.rememberedPullRequests(details.id, local.value.pullQuery)
            RepoTab.RELEASES -> repos.rememberedReleases(details.id)
            else -> null
        }
    }

    private fun loadTab(tab: RepoTab) {
        if (tab == RepoTab.README) return
        val remembered = remembered(tab)
        setTab(tab, remembered?.let { Loadable.Loaded(it) } ?: Loadable.Loading)
        val ref = local.value.ref
        val path = local.value.code.path
        val query = query(tab)
        viewModelScope.launch {
            val details = snapshot.map { it.details }.filterNotNull().first()
            val id = details.id
            val result: ForgeResult<Any> = when (tab) {
                RepoTab.CODE -> if (details.isEmpty) ForgeResult.Success(emptyList<RepoFile>()) else repos.contents(id, path, ref ?: details.defaultBranch)
                RepoTab.ISSUES -> {
                    if (query?.isDefault == true) launch { (repos.pinnedIssues(id) as? ForgeResult.Success)?.let { pinned -> local.update { it.copy(pinned = pinned.value) } } }
                    repos.issues(id, query ?: IssueQuery())
                }
                RepoTab.PULLS -> repos.pullRequests(id, query ?: IssueQuery())
                RepoTab.DISCUSSIONS -> when (val page = repos.discussions(id)) {
                    is ForgeResult.Failure -> page
                    is ForgeResult.Success -> ForgeResult.Success(page.value.items).also { discussionsAfter = page.value.next }
                }
                RepoTab.RELEASES -> when (val page = repos.releasePage(id, 1)) {
                    is ForgeResult.Failure -> page
                    is ForgeResult.Success -> ForgeResult.Success(page.value.releases).also { releasesNext = page.value.nextPage }
                }
                RepoTab.ACTIONS -> repos.workflowRuns(id)
                RepoTab.README -> return@launch
            }
            if (tab == RepoTab.CODE && (local.value.ref != ref || local.value.code.path != path)) return@launch
            if (query != query(tab)) return@launch
            if (result is ForgeResult.Failure && remembered != null) return@launch
            setTab(tab, result.toLoadable())
        }
    }

    private fun <T> ForgeResult<T>.toLoadable(): Loadable<T> = when (this) {
        is ForgeResult.Success -> Loadable.Loaded(value)
        is ForgeResult.Failure -> Loadable.Failed(error)
    }

    @Suppress("UNCHECKED_CAST")
    private fun setTab(tab: RepoTab, value: Loadable<Any>) = local.update { state ->
        val paging = ListPaging(next = 2.takeIf { ((value as? Loadable.Loaded)?.value as? List<*>)?.size?.let { it >= IssueQuery.PAGE_SIZE } == true })
        when (tab) {
            RepoTab.CODE -> state.copy(code = state.code.copy(entries = value as Loadable<List<RepoFile>>))
            RepoTab.ISSUES -> state.copy(issues = value as Loadable<List<IssueSummary>>, issuePaging = paging)
            RepoTab.PULLS -> state.copy(pulls = value as Loadable<List<IssueSummary>>, pullPaging = paging)
            RepoTab.DISCUSSIONS -> state.copy(
                discussions = value as Loadable<List<DiscussionSummary>>,
                discussionPaging = ListPaging(next = 2.takeIf { value is Loadable.Loaded<*> && discussionsAfter != null }),
            )
            RepoTab.RELEASES -> state.copy(
                releases = value as Loadable<List<Release>>,
                releasePaging = ListPaging(next = releasesNext.takeIf { value is Loadable.Loaded<*> }),
            )
            RepoTab.ACTIONS -> state.copy(runs = value as Loadable<List<WorkflowRun>>)
            RepoTab.README -> state
        }
    }

    private fun RepoTab.content(state: RepoUiState): Loadable<*> = when (this) {
        RepoTab.README -> Loadable.Loaded(Unit)
        RepoTab.CODE -> state.code.entries
        RepoTab.ISSUES -> state.issues
        RepoTab.PULLS -> state.pulls
        RepoTab.DISCUSSIONS -> state.discussions
        RepoTab.RELEASES -> state.releases
        RepoTab.ACTIONS -> state.runs
    }

    private fun canonicalIds() = snapshot.map { it.details?.id }.filterNotNull().distinctUntilChanged()

    private suspend fun canonicalId(): RepoId = canonicalIds().first()

    companion object {
        const val WORKFLOW_QUEUE_MILLIS = 3_000L

        const val SEARCH_PAUSE_MILLIS = 400L
    }

    private fun readmeContext(details: RepoDetails, ref: String, readme: Readme?): ReadmeContext {
        val directory = readme?.path?.substringBeforeLast('/', missingDelimiterValue = "")?.let { if (it.isEmpty()) "" else "$it/" }.orEmpty()
        return ReadmeContext(
            rawBaseUrl = repos.rawBaseUrl(details.id, ref),
            blobBaseUrl = repos.blobBaseUrl(details.id, ref),
            directory = directory,
        )
    }
}
