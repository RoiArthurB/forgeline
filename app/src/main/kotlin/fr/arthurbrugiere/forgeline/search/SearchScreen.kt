package fr.arthurbrugiere.forgeline.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.SearchScope
import fr.arthurbrugiere.forgeline.core.model.SearchSort
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeIcon
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeMark
import fr.arthurbrugiere.forgeline.core.ui.format.compactCount
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChipTabs
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoicePill
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSectionTitle
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSwitch
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.navigation.ForgeLinks
import fr.arthurbrugiere.forgeline.ui.Avatar
import fr.arthurbrugiere.forgeline.ui.IssueSummaryRow
import fr.arthurbrugiere.forgeline.ui.RepoSummaryRow
import fr.arthurbrugiere.forgeline.ui.SignInToSearch
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import fr.arthurbrugiere.forgeline.you.NavigationRow
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun SearchRoute(
    onOpenRepo: (RepoId) -> Unit,
    onOpenIssue: (IssueRef) -> Unit,
    onOpenUser: (ForgeInstance, String) -> Unit,
    onBack: () -> Unit,
    onOpenLink: (NavKey) -> Unit = {},
    onSignIn: () -> Unit = {},
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SearchScreen(
        state = state,
        onQueryChange = viewModel::onQueryChange,
        onSubmit = viewModel::submit,
        onSelectScope = viewModel::selectScope,
        onSelectForge = viewModel::selectForge,
        onSelectSort = viewModel::selectSort,
        onLoadMore = viewModel::loadMore,
        onRetry = viewModel::retry,
        onOpenRepo = onOpenRepo,
        onOpenIssue = onOpenIssue,
        onOpenUser = onOpenUser,
        onBack = onBack,
        onOpenLink = onOpenLink,
        onSignIn = onSignIn,
        onSearchAgain = viewModel::searchAgain,
        onForgetRecent = viewModel::forgetRecent,
        onClearRecent = viewModel::clearRecent,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onSelectScope: (SearchScope) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onOpenIssue: (IssueRef) -> Unit,
    onOpenUser: (ForgeInstance, String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onSelectForge: (ForgeInstance?) -> Unit = {},
    onSelectSort: (SearchSort) -> Unit = {},
    nowMillis: Long = rememberNow(state.results),
    onOpenLink: (NavKey) -> Unit = {},
    onSignIn: () -> Unit = {},
    onSearchAgain: (String) -> Unit = {},
    onForgetRecent: (String) -> Unit = {},
    onClearRecent: () -> Unit = {},
) {
    val link = remember(state.query) { ForgeLinks.routeFor(state.query.trim()) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!state.results.submitted && state.query.isEmpty()) focus.requestFocus() }

    val colors = Soft.colors
    val results = state.results
    val listState = rememberLazyListState()
    LaunchedEffect(listState, results.hasMore) {
        if (!results.hasMore) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .distinctUntilChanged()
            .collect { last -> if (last != null && last >= listState.layoutInfo.totalItemsCount - 5) onLoadMore() }
    }
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = listBottomPadding()),
            modifier = Modifier.fillMaxSize().sideSafeArea().imePadding(),
        ) {
            item(key = "header") {
                SoftHeader(
                    onBack = onBack,
                    backDescription = stringResource(R.string.navigate_up),
                    actions = {
                        if (state.sorts.size > 1) {
                            SoftChoicePill(
                                name = stringResource(R.string.choice_sort),
                                options = state.sorts.map { stringResource(it.label) },
                                selected = state.sorts.indexOf(state.sort).coerceAtLeast(0),
                                onSelect = { onSelectSort(state.sorts[it]) },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                        if (state.forges.size > 1) {
                            SoftChoicePill(
                                name = stringResource(R.string.choice_forge),
                                options = listOf(stringResource(R.string.search_all_forges)) + state.forges.map { it.displayName },
                                selected = state.forges.indexOf(state.onlyForge) + 1,
                                onSelect = { onSelectForge(state.forges.getOrNull(it - 1)) },
                                leading = { index, color -> state.forges.getOrNull(index - 1)?.let { ForgeIcon(it, size = 18.dp, tint = color, contentDescription = null) } },
                                modifier = Modifier.padding(end = 8.dp),
                            )
                        }
                    },
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        SearchField(
                            query = state.query,
                            onQueryChange = onQueryChange,
                            onSubmit = {
                                keyboard?.hide()
                                if (link != null) onOpenLink(link) else onSubmit()
                            },
                            onClear = {
                                onQueryChange("")
                                focus.requestFocus()
                            },
                            focus = focus,
                            target = state.searchTarget(),
                        )
                        SoftSwitch(
                            options = SearchScope.entries.map { stringResource(it.label) },
                            selected = state.scope.ordinal,
                            onSelect = { onSelectScope(SearchScope.entries[it]) },
                        )
                    }
                }
            }
            if (link != null) {
                item(key = "link") {
                    NavigationRow(Icons.Outlined.Link, stringResource(R.string.search_open_link), { onOpenLink(link) }, summary = state.query.trim())
                }
            }
            if (state.showsRecent) {
                recent(
                    state.recent,
                    onPick = { query ->
                        keyboard?.hide()
                        onSearchAgain(query)
                    },
                    onForget = onForgetRecent,
                    onClear = onClearRecent,
                )
            }
            if (state.yours.isNotEmpty() && link == null) yours(state, onOpenRepo)
            if (link == null) results.refused.forEach { forge -> item(key = "sign-in-${forge.host}") { SignInToSearch(forge, onSignIn) } }
            if (link == null) {
                results.unsorted.forEach { forge ->
                    item(key = "unsorted-${forge.host}") {
                        SoftNotice(
                            stringResource(R.string.search_unsorted_title, forge.displayName),
                            stringResource(R.string.search_unsorted_body, forge.displayName, stringResource(state.sort.label)),
                            action = stringResource(R.string.search_sort_best_match),
                            onAction = { onSelectSort(SearchSort.BEST_MATCH) },
                        )
                    }
                }
            }
            val items = state.forgeItems
            when {
                !results.submitted && link != null -> Unit
                !results.submitted && state.yours.isNotEmpty() -> Unit
                !results.submitted && state.showsRecent -> Unit
                !results.submitted -> item(key = "intro") {
                    val target = state.searchTarget()
                    SoftNotice(
                        target?.let { stringResource(R.string.search_intro_title, it.displayName) } ?: stringResource(R.string.search_intro_title_all),
                        stringResource(if (target == ForgeInstance.GitHub) R.string.search_intro_body else R.string.search_intro_body_forgejo),
                    )
                }
                items.isEmpty() && results.isLoading -> item(key = "loading") {
                    SoftLoadingRows(stringResource(R.string.search_loading), rows = 4)
                }
                items.isEmpty() && results.error != null -> item(key = "error") {
                    SoftNotice(
                        stringResource(R.string.search_error_title),
                        stringResource(results.error.message),
                        action = stringResource(R.string.retry),
                        onAction = onRetry,
                    )
                }
                items.isEmpty() && results.forges.isNotEmpty() && (results.refused + results.unsorted).containsAll(results.forges) -> Unit
                items.isEmpty() && state.yours.isNotEmpty() -> Unit
                items.isEmpty() -> item(key = "empty") {
                    SoftNotice(stringResource(R.string.search_empty_title), stringResource(R.string.search_empty_body, results.query.orEmpty()), icon = Icons.Outlined.SearchOff)
                }
                else -> {
                    if (state.yours.isNotEmpty()) item(key = "everywhere") { SoftSectionTitle(stringResource(R.string.search_everywhere)) }
                    results.totalCount?.let { total ->
                        item(key = "count") {
                            Text(
                                pluralStringResource(R.plurals.search_results, total, compactCount(total)),
                                style = Soft.type.secondary,
                                color = colors.inkMuted,
                                modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                            )
                        }
                    }
                    itemsIndexed(items, key = { index, _ -> index }, contentType = { _, item -> item::class }) { _, item ->
                        fun ForgeInstance.named() = takeIf { results.showForge }
                        when (item) {
                            is SearchResult.Repository -> RepoSummaryRow(item.repo, onOpenRepo, forge = item.repo.id.forge.named())
                            is SearchResult.Issue -> IssueSummaryRow(
                                item.result.issue,
                                nowMillis,
                                onOpen = { number -> onOpenIssue(IssueRef(item.result.repo, number, item.result.issue.isPullRequest)) },
                                repo = item.result.repo,
                                forge = item.result.repo.forge.named(),
                            )
                            is SearchResult.User -> UserRow(item.user, item.user.forge.named(), onOpenUser)
                        }
                    }
                    when {
                        results.error != null -> item(key = "retry") {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                SoftTonalButton(stringResource(R.string.retry), onRetry)
                            }
                        }
                        results.hasMore -> item(key = "more") {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = colors.accent, trackColor = colors.surface)
                            }
                        }
                    }
                }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
    }
}

private fun LazyListScope.recent(queries: List<String>, onPick: (String) -> Unit, onForget: (String) -> Unit, onClear: () -> Unit) {
    item(key = "recent-title") {
        Row(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SoftSectionTitle(stringResource(R.string.search_recent), Modifier.weight(1f))
            Text(
                stringResource(R.string.search_recent_clear),
                style = Soft.type.control,
                color = Soft.colors.accent,
                modifier = Modifier
                    .padding(end = 8.dp, top = 10.dp)
                    .clip(SoftTokens.RowCorner)
                    .softPressable(role = Role.Button, onClick = onClear)
                    .heightIn(min = 48.dp)
                    .wrapContentHeight()
                    .padding(horizontal = 8.dp),
            )
        }
    }
    items(queries, key = { "recent-$it" }, contentType = { "recent" }) { query ->
        val colors = Soft.colors
        Row(
            Modifier
                .widthIn(max = SoftTokens.MaxReadingWidth)
                .fillMaxWidth()
                .animateItem()
                .softPressable(role = Role.Button) { onPick(query) }
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.History, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(20.dp))
            Text(
                query,
                style = Soft.type.body,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 14.dp),
            )
            SoftIconButton(onClick = { onForget(query) }) {
                Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.search_recent_forget, query), tint = colors.inkMuted)
            }
        }
    }
}

private fun LazyListScope.yours(state: SearchUiState, onOpenRepo: (RepoId) -> Unit) {
    item(key = "yours-title") { SoftSectionTitle(stringResource(R.string.search_yours)) }
    item(key = "yours") {
        var expanded by rememberSaveable(state.query) { mutableStateOf(false) }
        val shown = if (expanded) state.yours else state.yours.take(YOURS_FOLDED)
        val showForge = state.forges.size > 1
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            shown.forEach { repo -> RepoSummaryRow(repo, onOpenRepo, forge = repo.id.forge.takeIf { showForge }, highlight = state.query) }
            val more = state.yours.size - shown.size
            if (more > 0) NavigationRow(Icons.Outlined.ExpandMore, pluralStringResource(R.plurals.search_yours_more, more, more), { expanded = true })
        }
    }
}

private const val YOURS_FOLDED = 3

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit, onSubmit: () -> Unit, onClear: () -> Unit, focus: FocusRequester, target: ForgeInstance?) {
    val colors = Soft.colors
    SoftTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = target?.let { stringResource(R.string.search_hint, it.displayName) } ?: stringResource(R.string.search_hint_all),
        background = colors.surface,
        leading = { Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.inkMuted) },
        trailing = {
            if (query.isNotEmpty()) {
                SoftIconButton(onClick = onClear) {
                    Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.search_clear), tint = colors.inkMuted)
                }
            } else {
                Spacer(Modifier.height(48.dp))
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        onKeyboardAction = { onSubmit() },
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Composable
internal fun UserRow(user: UserSummary, forge: ForgeInstance?, onOpenUser: (ForgeInstance, String) -> Unit) {
    val colors = Soft.colors
    Row(
        Modifier
            .widthIn(max = SoftTokens.MaxReadingWidth)
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .softPressable { onOpenUser(user.forge, user.login) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(user.avatarUrl, user.login, size = 40.dp, placeholderColor = colors.surface, placeholderContentColor = colors.inkMuted)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(user.login, style = Soft.type.body, color = colors.ink)
            val organization = stringResource(R.string.search_organization).takeIf { user.isOrganization }
            val commits = user.contributions?.let { pluralStringResource(R.plurals.people_contributions, it, compactCount(it)) }
            if (organization != null || forge != null || commits != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    forge?.let { ForgeMark(it, style = Soft.type.meta, color = colors.inkMuted) }
                    organization?.let { Text(it, style = Soft.type.meta, color = colors.inkMuted) }
                    commits?.let { Text(it, style = Soft.type.meta, color = colors.inkMuted) }
                }
            }
        }
    }
}

private val SearchScope.label: Int
    get() = when (this) {
        SearchScope.REPOSITORIES -> R.string.search_scope_repositories
        SearchScope.ISSUES -> R.string.search_scope_issues
        SearchScope.USERS -> R.string.search_scope_users
    }

private val SearchSort.label: Int
    get() = when (this) {
        SearchSort.BEST_MATCH -> R.string.search_sort_best_match
        SearchSort.STARS -> R.string.search_sort_stars
        SearchSort.UPDATED -> R.string.search_sort_updated
        SearchSort.NEWEST -> R.string.search_sort_newest
    }

private fun SearchUiState.searchTarget(): ForgeInstance? = onlyForge ?: forges.singleOrNull() ?: ForgeInstance.GitHub.takeIf { forges.isEmpty() }
