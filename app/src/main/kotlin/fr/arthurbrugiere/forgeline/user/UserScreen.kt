package fr.arthurbrugiere.forgeline.user

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Business
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.LinkKind
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.UserProfile
import fr.arthurbrugiere.forgeline.core.model.blobBaseUrl
import fr.arthurbrugiere.forgeline.core.model.rawBaseUrl
import fr.arthurbrugiere.forgeline.core.ui.format.compactCount
import fr.arthurbrugiere.forgeline.core.ui.format.iconRes
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChipTabs
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoicePill
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSectionTitle
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTag
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.gist.GistRow
import fr.arthurbrugiere.forgeline.navigation.UserRoute
import fr.arthurbrugiere.forgeline.navigation.openForgeLink
import fr.arthurbrugiere.forgeline.repo.ReadmeBody
import fr.arthurbrugiere.forgeline.repo.more
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.session.signedInOn
import fr.arthurbrugiere.forgeline.ui.Avatar
import fr.arthurbrugiere.forgeline.ui.LocalUserSettings
import fr.arthurbrugiere.forgeline.ui.RepoSummaryRow
import fr.arthurbrugiere.forgeline.ui.ShareLinkButton
import fr.arthurbrugiere.forgeline.ui.SignInToRead
import fr.arthurbrugiere.forgeline.ui.asksToSignIn
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.loadable
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.overBottomBarOrKeyboard
import fr.arthurbrugiere.forgeline.ui.rememberCustomTabOpener
import fr.arthurbrugiere.forgeline.ui.rememberLinkOpener
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun UserRoute(
    route: UserRoute,
    session: SessionState,
    onBack: () -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onSignIn: () -> Unit,
    onOpenIssue: (IssueRef) -> Unit = {},
    onOpenUser: (String) -> Unit = {},
    onOpenSettings: (organization: Boolean) -> Unit = {},
    onOpenPeople: ((Relation) -> Unit)? = null,
) {
    val viewModel = hiltViewModel<UserViewModel, UserViewModel.Factory>(key = "${route.host}/${route.login.lowercase()}") {
        it.create(route.forge, route.login)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val openUrl = rememberLinkOpener()
    val openDiscussion = fr.arthurbrugiere.forgeline.ui.LocalOpenDiscussion.current
    val openWiki = fr.arthurbrugiere.forgeline.ui.LocalOpenWiki.current
    val openCommit = fr.arthurbrugiere.forgeline.ui.LocalOpenCommit.current
    val openFile = fr.arthurbrugiere.forgeline.ui.LocalOpenFile.current
    val openGist = fr.arthurbrugiere.forgeline.ui.LocalOpenGist.current
    val openRelease = fr.arthurbrugiere.forgeline.ui.LocalOpenRelease.current
    val openTopic = fr.arthurbrugiere.forgeline.ui.LocalOpenTopic.current
    UserScreen(
        state = state,
        signedIn = session.signedInOn(route.forge),
        onBack = onBack,
        onSelectTab = viewModel::selectTab,
        onRetry = viewModel::retry,
        onToggleFollow = viewModel::toggleFollow,
        onSignIn = onSignIn,
        onOpenRepo = onOpenRepo,
        onOpenUrl = openUrl,
        onFollowFailureShown = viewModel::followFailureShown,
        onOpenSettings = { onOpenSettings(state.profile?.isOrganization == true) },
        onOpenPeople = onOpenPeople,
        onOpenGist = { id -> openGist?.invoke(route.forge, id) },
        onLoadMoreGists = viewModel::loadMore,
        onLoadMore = viewModel::loadMore,
        onSelectOrder = viewModel::selectOrder,
        onLinkClick = { url ->
            openForgeLink(
                url, route.forge, onOpenRepo, onOpenIssue, onOpenUser, openUrl, onOpenRelease = openRelease, onOpenDiscussion = openDiscussion,
                onOpenWiki = openWiki, onOpenCommit = openCommit, onOpenTopic = openTopic, onOpenFile = openFile, onOpenGist = openGist,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun UserScreen(
    state: UserUiState,
    signedIn: Boolean,
    onBack: () -> Unit,
    onSelectTab: (UserTab) -> Unit,
    onRetry: () -> Unit,
    onToggleFollow: () -> Unit,
    onSignIn: () -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onOpenUrl: (String) -> Unit,
    onFollowFailureShown: () -> Unit,
    modifier: Modifier = Modifier,
    onLinkClick: (String) -> Unit = onOpenUrl,
    onOpenSettings: () -> Unit = {},
    onOpenPeople: ((Relation) -> Unit)? = null,
    onOpenGist: (String) -> Unit = {},
    onLoadMoreGists: () -> Unit = {},
    onLoadMore: () -> Unit = {},
    onSelectOrder: (RepoOrder) -> Unit = {},
) {
    val profile = state.profile
    val snackbar = remember { SnackbarHostState() }
    val followFailed = stringResource(R.string.user_follow_failed)
    LaunchedEffect(state.followFailed) {
        if (state.followFailed) {
            snackbar.showSnackbar(followFailed)
            onFollowFailureShown()
        }
    }
    val colors = Soft.colors
    val listState = rememberLazyListState()
    val loadsMoreGists = state.tab == UserTab.GISTS && state.hasMoreGists
    LaunchedEffect(listState, loadsMoreGists) {
        if (!loadsMoreGists) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .distinctUntilChanged()
            .collect { last -> if (last != null && last >= listState.layoutInfo.totalItemsCount - 5) onLoadMoreGists() }
    }
    val nowMillis = rememberNow(state.gists)
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = listBottomPadding()),
            modifier = Modifier.fillMaxSize().sideSafeArea(),
        ) {
            item(key = "header") {
                SoftHeader(
                    onBack = onBack,
                    backDescription = stringResource(R.string.navigate_up),
                    actions = {
                        if (state.offersSettings) {
                            SoftIconButton(onClick = onOpenSettings) {
                                Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.owner_settings_open), tint = Soft.colors.ink)
                            }
                        }
                        ShareLinkButton("${state.forge.webUrl}/${state.login}", state.login)
                        SoftIconButton(onClick = { onOpenUrl("${state.forge.webUrl}/${state.login}") }) {
                            Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = stringResource(R.string.repo_open_on_forge, state.forge.displayName), tint = Soft.colors.ink)
                        }
                    },
                ) {
                    if (profile != null) {
                        Header(
                            profile, state.following, signedIn, onToggleFollow, onSignIn, onOpenUrl, social = state.forge.type.isSocial,
                            onOpenPeople = onOpenPeople?.takeIf { state.forge.type.listsFollowers && (signedIn || state.forge.type.listsFollowersSignedOut) },
                        )
                    } else {
                        Text(fr.arthurbrugiere.forgeline.ui.handleOf(state.login), style = Soft.type.hero, color = Soft.colors.ink, modifier = Modifier.semantics { heading() })
                    }
                }
            }
            state.contributions?.takeIf { profile != null }?.let { contributions ->
                item(key = "contributions") { ContributionGraph(contributions, today = remember { java.time.LocalDate.now() }) }
            }
            when {
                profile == null && state.error.asksToSignIn(signedIn) -> item(key = "sign-in") { SignInToRead(state.forge, onSignIn) }
                profile == null && state.error != null -> item(key = "error") {
                    SoftNotice(
                        stringResource(R.string.user_error_title),
                        stringResource(state.error.message),
                        action = stringResource(R.string.retry),
                        onAction = onRetry,
                    )
                }
                profile == null -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.user_loading), rows = 3, leadingDot = false) }
                else -> {
                    val tabs = UserTab.entries.filter { (it != UserTab.README || state.readme != null) && (it != UserTab.STARRED || state.forge.type.isSocial) && (it != UserTab.GISTS || state.showsGists) }
                    stickyHeader(key = "tabs") {
                        SoftChipTabs(
                            options = tabs.map {
                                stringResource(
                                    when (it) {
                                        UserTab.README -> R.string.user_tab_readme
                                        UserTab.REPOS -> R.string.user_tab_repos
                                        UserTab.GISTS -> R.string.user_tab_gists
                                        UserTab.STARRED -> R.string.user_tab_starred
                                    },
                                )
                            },
                            selected = tabs.indexOf(state.tab).coerceAtLeast(0),
                            onSelect = { onSelectTab(tabs[it]) },
                        )
                    }
                    val readme = state.readme
                    if (state.tab == UserTab.README && readme != null) {
                        item(key = "readme") {
                            val directory = readme.readme.path.substringBeforeLast('/', missingDelimiterValue = "").let { if (it.isEmpty()) "" else "$it/" }
                            val context = remember(readme) {
                                ReadmeContext(rawBaseUrl = readme.repo.rawBaseUrl("HEAD"), blobBaseUrl = readme.repo.blobBaseUrl("HEAD"), directory = directory)
                            }
                            ReadmeBody(readme.readme.markdown, context, onLinkClick)
                        }
                        return@LazyColumn
                    }
                    if (state.tab == UserTab.GISTS) {
                        loadable(state.gists, R.string.user_no_gists, onRetry) { gists ->
                            items(gists, key = { "gist-${it.id}" }) { gist -> GistRow(gist, nowMillis) { onOpenGist(gist.id) } }
                            when {
                                state.gistsMoreFailed -> item(key = "gists-retry") {
                                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { SoftTonalButton(stringResource(R.string.retry), onRetry) }
                                }
                                state.hasMoreGists -> item(key = "gists-more") {
                                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = colors.accent, trackColor = colors.surface)
                                    }
                                }
                            }
                        }
                        return@LazyColumn
                    }
                    val (list, empty) = when (state.tab) {
                        UserTab.STARRED -> state.starred to R.string.user_no_starred
                        else -> state.repos to R.string.user_no_repos
                    }
                    if (state.tab == UserTab.REPOS && state.pinned.isNotEmpty()) {
                        item(key = "pinned-title") { SoftSectionTitle(stringResource(R.string.user_pinned), Modifier.testTag(PINNED_TAG)) }
                        items(state.pinned, key = { "pinned-${it.id.fullName}" }) { RepoSummaryRow(it, onOpenRepo, showOwner = !it.id.owner.equals(state.login, ignoreCase = true)) }
                        item(key = "all-repos-title") { SoftSectionTitle(stringResource(R.string.user_all_repos)) }
                    }
                    if (state.tab == UserTab.REPOS && state.repoOrders.size > 1) {
                        item(key = "repo-order") {
                            Box(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), contentAlignment = Alignment.CenterEnd) {
                                SoftChoicePill(
                                    name = stringResource(R.string.choice_sort),
                                    options = state.repoOrders.map { stringResource(it.label) },
                                    selected = state.repoOrders.indexOf(state.repoOrder).coerceAtLeast(0),
                                    onSelect = { onSelectOrder(state.repoOrders[it]) },
                                    modifier = Modifier.testTag(REPO_ORDER_TAG),
                                )
                            }
                        }
                    }
                    loadable(list, empty, onRetry) { repos ->
                        items(repos, key = { "repo-${it.id.fullName}" }) {
                            RepoSummaryRow(it, onOpenRepo, showOwner = state.tab == UserTab.STARRED)
                        }
                        more(if (state.tab == UserTab.STARRED) state.starredPaging else state.reposPaging, onLoadMore)
                    }
                }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
        SoftSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).overBottomBarOrKeyboard())
    }
}

@Composable
private fun Header(
    profile: UserProfile,
    following: Boolean?,
    signedIn: Boolean,
    onToggleFollow: () -> Unit,
    onSignIn: (() -> Unit)?,
    onOpenUrl: (String) -> Unit,
    social: Boolean = true,
    onOpenPeople: ((Relation) -> Unit)? = null,
) {
    val colors = Soft.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Avatar(profile.avatarUrl, profile.login, size = 72.dp, placeholderColor = colors.surface, placeholderContentColor = colors.inkMuted)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                profile.name?.let { Text(it, style = Soft.type.hero, color = colors.ink, modifier = Modifier.semantics { heading() }) }
                Text(fr.arthurbrugiere.forgeline.ui.handleOf(profile.login), style = Soft.type.secondary, color = colors.inkMuted, modifier = if (profile.name == null) Modifier.semantics { heading() } else Modifier)
                profile.pronouns?.let { Text(it, style = Soft.type.meta, color = colors.inkMuted, modifier = Modifier.testTag(PRONOUNS_TAG)) }
                if (profile.isOrganization) SoftTag(stringResource(R.string.user_organization), background = colors.surface)
            }
        }
        profile.status?.let { fr.arthurbrugiere.forgeline.owner.statusSummary(it) }?.let {
            Text(it, style = Soft.type.secondary, color = colors.ink, modifier = Modifier.testTag(STATUS_TAG))
        }
        profile.bio?.let { Text(it, style = Soft.type.lead, color = colors.ink, modifier = Modifier.widthIn(max = SoftTokens.MaxMeasure)) }
        profile.company?.let { Detail(Icons.Outlined.Business, it) }
        profile.location?.let { Detail(Icons.Outlined.LocationOn, it) }
        val roomy = LocalUserSettings.current.roomyTargets
        if (profile.website != null || profile.links.isNotEmpty() || profile.sponsorsUrl != null) {
            Column(verticalArrangement = Arrangement.spacedBy(if (roomy) 0.dp else 10.dp)) {
                profile.sponsorsUrl?.let { url ->
                    Detail(Icons.Outlined.FavoriteBorder, stringResource(R.string.user_sponsor), Modifier.linkRow(roomy) { onOpenUrl(url) }, link = true)
                }
                profile.website?.let { site ->
                    val url = if (site.startsWith("http")) site else "https://$site"
                    Detail(Icons.Outlined.Link, site.removePrefix("https://").removePrefix("http://"), Modifier.linkRow(roomy) { onOpenUrl(url) }, link = true)
                }
                profile.links.forEach { link ->
                    val kind = when (link.kind) {
                        LinkKind.EMAIL -> stringResource(R.string.user_link_email)
                        LinkKind.WEB -> stringResource(R.string.user_link_website)
                        else -> link.kind.displayName
                    }
                    val icon = link.kind.iconRes?.let { painterResource(it) } ?: rememberVectorPainter(if (link.kind == LinkKind.EMAIL) Icons.Outlined.MailOutline else Icons.Outlined.Link)
                    Detail(
                        icon,
                        link.label,
                        Modifier
                            .linkRow(roomy, kind) { onOpenUrl(link.url) }
                            .semantics(mergeDescendants = true) { contentDescription = "$kind, ${link.label}" },
                        link = true,
                    )
                }
            }
        }
        if (!profile.isOrganization && social) {
            if (onOpenPeople == null) {
                Text(
                    stringResource(R.string.user_followers, compactCount(profile.followers), compactCount(profile.following)),
                    style = Soft.type.meta,
                    color = colors.inkMuted,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.People, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.accent)
                    PeopleCount(stringResource(R.string.user_followers_count, compactCount(profile.followers))) { onOpenPeople(Relation.FOLLOWERS) }
                    Text("·", style = Soft.type.meta, color = colors.inkMuted)
                    PeopleCount(stringResource(R.string.user_following_count, compactCount(profile.following))) { onOpenPeople(Relation.FOLLOWING) }
                }
            }
        }
        val action = Modifier.padding(top = 4.dp)
        when {
            !social -> Unit
            !signedIn -> if (onSignIn != null) SoftButton(stringResource(R.string.user_follow), onSignIn, action)
            following == true -> Box(
                action.clip(SoftTokens.ControlCorner).background(colors.surface).clickable(role = Role.Button, onClick = onToggleFollow).heightIn(min = 48.dp).padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.user_following), style = Soft.type.control, color = colors.ink) }
            following == false -> SoftButton(stringResource(R.string.user_follow), onToggleFollow, action)
            else -> Unit
        }
    }
}

@Composable
private fun PeopleCount(text: String, onClick: () -> Unit) {
    val roomy = LocalUserSettings.current.roomyTargets
    Box(
        Modifier.clip(SoftTokens.ControlCorner).clickable(role = Role.Button, onClick = onClick).heightIn(min = if (roomy) 48.dp else 32.dp).padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Soft.type.meta, color = Soft.colors.accent)
    }
}

private fun Modifier.linkRow(roomy: Boolean, label: String? = null, onClick: () -> Unit): Modifier = clip(SoftTokens.ControlCorner)
    .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
    .heightIn(min = if (roomy) 48.dp else 0.dp)

@Composable
private fun Detail(icon: ImageVector, text: String, modifier: Modifier = Modifier, link: Boolean = false) = Detail(rememberVectorPainter(icon), text, modifier, link)

@Composable
private fun Detail(icon: Painter, text: String, modifier: Modifier = Modifier, link: Boolean = false) {
    val colors = Soft.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = if (link) colors.accent else colors.inkMuted)
        Text(text, style = Soft.type.secondary, color = if (link) colors.accent else colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

internal const val REPO_ORDER_TAG = "repo_order"

internal const val PINNED_TAG = "pinned_repos"

internal val RepoOrder.label: Int
    get() = when (this) {
        RepoOrder.RECENT -> R.string.repo_order_recent
        RepoOrder.LEAST_RECENT -> R.string.repo_order_least_recent
        RepoOrder.NAME -> R.string.repo_order_name
        RepoOrder.NAME_DESC -> R.string.repo_order_name_desc
        RepoOrder.MOST_STARS -> R.string.repo_order_most_stars
        RepoOrder.FEWEST_STARS -> R.string.repo_order_fewest_stars
    }

internal const val PRONOUNS_TAG = "profile_pronouns"

internal const val STATUS_TAG = "profile_status"
