package fr.arthurbrugiere.forgeline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.markdown.DetailsLabels
import fr.arthurbrugiere.forgeline.core.markdown.LocalCopyCodeLabel
import fr.arthurbrugiere.forgeline.core.markdown.LocalDetailsLabels
import fr.arthurbrugiere.forgeline.core.markdown.LocalOpenPicture
import fr.arthurbrugiere.forgeline.core.markdown.LocalOpenPictureLabel
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.StartTab
import fr.arthurbrugiere.forgeline.core.model.SubjectType
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.credits.CreditsRoute
import fr.arthurbrugiere.forgeline.navigation.AppNavigator
import fr.arthurbrugiere.forgeline.navigation.DiscussionRoute
import fr.arthurbrugiere.forgeline.navigation.FeedRoute
import fr.arthurbrugiere.forgeline.navigation.InboxRoute
import fr.arthurbrugiere.forgeline.navigation.NewRepoRoute
import fr.arthurbrugiere.forgeline.navigation.PictureRoute
import fr.arthurbrugiere.forgeline.navigation.SettingsRoute
import fr.arthurbrugiere.forgeline.navigation.SettingsSectionRoute
import fr.arthurbrugiere.forgeline.navigation.TopLevelDestination
import fr.arthurbrugiere.forgeline.navigation.TrendingRoute
import fr.arthurbrugiere.forgeline.navigation.YouRoute
import fr.arthurbrugiere.forgeline.navigation.changesRoute
import fr.arthurbrugiere.forgeline.navigation.checkRoute
import fr.arthurbrugiere.forgeline.navigation.commitRoute
import fr.arthurbrugiere.forgeline.navigation.commitsRoute
import fr.arthurbrugiere.forgeline.navigation.compareRoute
import fr.arthurbrugiere.forgeline.navigation.comparedChangesRoute
import fr.arthurbrugiere.forgeline.navigation.historyRoute
import fr.arthurbrugiere.forgeline.navigation.newIssueRoute
import fr.arthurbrugiere.forgeline.navigation.releaseRoute
import fr.arthurbrugiere.forgeline.navigation.rememberAppNavigator
import fr.arthurbrugiere.forgeline.navigation.route
import fr.arthurbrugiere.forgeline.navigation.settingsRoute
import fr.arthurbrugiere.forgeline.navigation.userRoute
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.session.actingOn
import fr.arthurbrugiere.forgeline.signin.SignInRoute
import fr.arthurbrugiere.forgeline.trending.TrendingViewModel
import fr.arthurbrugiere.forgeline.welcome.TourRoute
import fr.arthurbrugiere.forgeline.you.NewRepoDestination
import fr.arthurbrugiere.forgeline.you.YouDestination
import fr.arthurbrugiere.forgeline.actions.JobLogRoute as JobLogDestination
import fr.arthurbrugiere.forgeline.actions.RunRoute as RunDestination
import fr.arthurbrugiere.forgeline.feed.FeedRoute as FeedDestination
import fr.arthurbrugiere.forgeline.file.FileRoute as FileDestination
import fr.arthurbrugiere.forgeline.inbox.InboxRoute as InboxDestination
import fr.arthurbrugiere.forgeline.issue.IssueRoute as IssueDestination
import fr.arthurbrugiere.forgeline.issue.NewIssueRoute as NewIssueDestination
import fr.arthurbrugiere.forgeline.navigation.CreditsRoute as CreditsKey
import fr.arthurbrugiere.forgeline.navigation.FileRoute as FileKey
import fr.arthurbrugiere.forgeline.navigation.IssueRoute as IssueKey
import fr.arthurbrugiere.forgeline.navigation.JobLogRoute as JobLogKey
import fr.arthurbrugiere.forgeline.navigation.NewIssueRoute as NewIssueKey
import fr.arthurbrugiere.forgeline.navigation.ReleaseRoute as ReleaseKey
import fr.arthurbrugiere.forgeline.navigation.RepoRoute as RepoKey
import fr.arthurbrugiere.forgeline.navigation.RunRoute as RunKey
import fr.arthurbrugiere.forgeline.navigation.SearchRoute as SearchKey
import fr.arthurbrugiere.forgeline.navigation.SignInRoute as SignInKey
import fr.arthurbrugiere.forgeline.navigation.UserRoute as UserKey
import fr.arthurbrugiere.forgeline.release.ReleaseRoute as ReleaseDestination
import fr.arthurbrugiere.forgeline.repo.RepoRoute as RepoDestination
import fr.arthurbrugiere.forgeline.search.SearchRoute as SearchDestination
import fr.arthurbrugiere.forgeline.settings.SettingsRoute as SettingsDestination
import fr.arthurbrugiere.forgeline.trending.TrendingRoute as TrendingDestination
import fr.arthurbrugiere.forgeline.user.UserRoute as UserDestination

@Composable
fun ForgelineApp(
    session: SessionState,
    onSignOut: (Account) -> Unit,
    link: NavKey? = null,
    onActAs: (accountId: String, then: () -> Unit) -> Unit = { _, then -> then() },
    onLinkOpened: () -> Unit = {},
    navigator: AppNavigator = rememberAppNavigator(),
    startTab: StartTab? = StartTab.AUTOMATIC,
    welcome: Boolean = false,
    onWelcomeSeen: () -> Unit = {},
) {
    var welcoming by rememberSaveable { mutableStateOf(false) }
    var toured by rememberSaveable { mutableStateOf(false) }
    val touredTrending = if (toured) hiltViewModel<TrendingViewModel>(key = TOUR_TRENDING) else null
    LaunchedEffect(link) {
        if (link != null) {
            navigator.openLink(link)
            onLinkOpened()
        }
    }
    if (!navigator.settled) {
        LaunchedEffect(session, startTab) {
            if (session !is SessionState.Loading && startTab != null) {
                navigator.settle(signedIn = session is SessionState.SignedIn, startTab = startTab)
                welcoming = welcome && session == SessionState.SignedOut && navigator.nothingOpened
                toured = welcoming
            }
        }
        Box(Modifier.fillMaxSize().background(Soft.colors.ground))
        return
    }
    if (welcoming && touredTrending != null) {
        val leave = { then: () -> Unit ->
            welcoming = false
            onWelcomeSeen()
            navigator.selectTab(TopLevelDestination.TRENDING)
            then()
        }
        TourRoute(
            trending = touredTrending,
            onBrowse = { leave {} },
            onOpenRepo = { repo -> leave { navigator.navigate(repo.route()) } },
            onSignIn = { choice -> leave { navigator.navigate(SignInKey(choice = choice.name)) } },
        )
        return
    }
    SoftNavigation(selected = navigator.currentTab, onSelect = navigator::selectTab) {
        CompositionLocalProvider(
            LocalOpenSearch provides { navigator.navigate(SearchKey) },
            LocalOpenCollections provides { navigator.navigate(fr.arthurbrugiere.forgeline.navigation.CollectionsRoute) },
            LocalOpenFirstIssues provides { navigator.navigate(fr.arthurbrugiere.forgeline.navigation.FirstIssuesRoute) },
            LocalOpenTopic provides { topic -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.TopicRoute(topic)) },
            LocalOpenForks provides { repo -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.ForksRoute(repo.forge.host, repo.owner, repo.name)) },
            fr.arthurbrugiere.forgeline.repo.planning.LocalPlanningLinks provides fr.arthurbrugiere.forgeline.repo.planning.PlanningLinks(
                openLabels = { repo -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.LabelsRoute(repo.forge.host, repo.owner, repo.name)) },
                openMilestones = { repo -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.MilestonesRoute(repo.forge.host, repo.owner, repo.name)) },
            ),
            LocalOpenGist provides { forge, id -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.GistRoute(forge.host, id)) },
            LocalOpenRepoPeople provides { repo, relation -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.PeopleRoute(repo.forge.host, repo.owner, relation, repo.name)) },
            LocalOpenRelease provides { repo, tag -> navigator.navigate(repo.releaseRoute(tag)) },
            LocalOpenDiscussion provides { repo, number -> navigator.navigate(DiscussionRoute(repo.forge.host, repo.owner, repo.name, number)) },
            LocalOpenCommit provides { repo, sha -> navigator.navigate(repo.commitRoute(sha)) },
            LocalOpenFile provides { repo, path, ref, lines -> navigator.navigate(FileKey(repo.forge.host, repo.owner, repo.name, path, ref, lines?.first, lines?.last)) },
            LocalOpenWiki provides { repo, page -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.WikiRoute(repo.forge.host, repo.owner, repo.name, page)) },
            LocalOpenPicture provides { url, description -> navigator.navigate(PictureRoute(url, description)) },
            LocalOpenPictureLabel provides stringResource(R.string.picture_view),
            LocalCopyCodeLabel provides stringResource(R.string.markdown_copy_code),
            LocalDetailsLabels provides DetailsLabels(stringResource(R.string.markdown_details), stringResource(R.string.markdown_details_expanded), stringResource(R.string.markdown_details_collapsed)),
        ) {
            ForgelineNavDisplay(navigator, session, onSignOut, onActAs, touredTrending)
        }
    }
}

@Composable
private fun ForgelineNavDisplay(
    navigator: AppNavigator,
    session: SessionState,
    onSignOut: (Account) -> Unit,
    onActAs: (String, () -> Unit) -> Unit,
    touredTrending: TrendingViewModel?,
) {
    val signIn = { navigator.signIn() }
    val signInThen = { forge: ForgeInstance, then: () -> Unit -> navigator.signIn(forge, then) }
    val openRepo = { id: RepoId -> navigator.navigate(id.route()) }
    val openIssue = { ref: IssueRef -> navigator.navigate(ref.route()) }
    val openUser = { forge: ForgeInstance, login: String -> navigator.navigate(forge.userRoute(login)) }
    val browseTrending = { navigator.selectTab(TopLevelDestination.TRENDING) }
    val provider = entryProvider<NavKey> {
        entry<InboxRoute> {
            InboxDestination(
                session = session,
                onSignIn = signIn,
                onBrowseTrending = browseTrending,
                onOpenIssue = openIssue,
                onOpenThread = { thread ->
                    val open = { thread.route()?.let(navigator::navigate) ?: openRepo(thread.repo) }
                    val acting = session.actingOn(thread.repo.forge)
                    if (acting != null && thread.accountId.isNotEmpty() && acting.id != thread.accountId) onActAs(thread.accountId, open) else open()
                },
            )
        }
        entry<FeedRoute> {
            FeedDestination(session, onSignIn = signIn, onOpenRepo = openRepo, onOpenIssue = openIssue, onOpenUser = openUser, onBrowseTrending = browseTrending)
        }
        entry<TrendingRoute> {
            TrendingDestination(session, onSignIn = signInThen, onOpenRepo = openRepo, viewModel = touredTrending ?: hiltViewModel())
        }
        entry<DiscussionRoute> { key ->
            fr.arthurbrugiere.forgeline.discussion.DiscussionRoute(
                key, session, onBack = navigator::goBack, onOpenRepo = openRepo, onOpenIssue = openIssue, onOpenUser = { openUser(key.repo.forge, it) }, onSignIn = signIn,
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.WikiRoute> { key ->
            fr.arthurbrugiere.forgeline.wiki.WikiRoute(
                key, onBack = navigator::goBack,
                onOpenPage = { repo, page -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.WikiRoute(repo.forge.host, repo.owner, repo.name, page)) },
                onOpenRepo = openRepo, onOpenIssue = openIssue, onOpenUser = { openUser(key.repo.forge, it) },
            )
        }
        entry<PictureRoute> { key -> PictureScreen(key, onBack = navigator::goBack, onOpenInBrowser = rememberCustomTabOpener()) }
        entry<FileKey> { key ->
            FileDestination(
                key, onBack = navigator::goBack, onOpenRepo = openRepo, onOpenIssue = openIssue, onOpenUser = { openUser(key.repo.forge, it) },
                onOpenHistory = { file -> navigator.navigate(file.id.historyRoute(file.ref, file.path)) },
                onOpenBlame = { file -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.BlameRoute(file.id.forge.host, file.id.owner, file.id.name, file.path, file.ref)) },
                onEdit = { file -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.EditFileRoute(file.id.forge.host, file.id.owner, file.id.name, file.path, file.ref)) },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.EditFileRoute> { key ->
            fr.arthurbrugiere.forgeline.file.EditFileRoute(
                key, onBack = navigator::goBack,
                onCommitted = { change ->
                    val from = change.fromBranch
                    if (from == null) {
                        navigator.goBack()
                    } else {
                        navigator.replaceCurrent(fr.arthurbrugiere.forgeline.navigation.NewPullRequestRoute(key.host, key.owner, key.name, head = change.branch, base = from, title = change.message))
                    }
                },
            )
        }
        entry<IssueKey> { key ->
            CompositionLocalProvider(fr.arthurbrugiere.forgeline.issue.LocalCommentingAs provides session.actingOn(key.issue.repo.forge)?.user?.login) {
                IssueDestination(
                    key, onBack = navigator::goBack, onOpenRepo = openRepo, onOpenIssue = openIssue, onOpenUser = { openUser(key.issue.repo.forge, it) },
                    session = session, onSignIn = signIn,
                    onNewIssue = { id -> navigator.navigate(id.newIssueRoute()) },
                    onMoved = { navigator.replaceCurrent(it.route()) },
                    onEditIssue = { navigator.navigate(it.repo.newIssueRoute().copy(edit = it.number, editIsPullRequest = it.isPullRequest)) },
                    onOpenChanges = { navigator.navigate(it.changesRoute()) },
                    onOpenChangesAt = { ref, path -> navigator.navigate(ref.changesRoute(path)) },
                    onOpenCommits = { navigator.navigate(it.commitsRoute()) },
                    onOpenRun = { id, runId -> navigator.navigate(RunKey(id.forge.host, id.owner, id.name, runId)) },
                    onOpenCheck = { id, checkId, name -> navigator.navigate(id.checkRoute(checkId, name)) },
                )
            }
        }
        entry<fr.arthurbrugiere.forgeline.navigation.CheckRoute> { key ->
            fr.arthurbrugiere.forgeline.pull.CheckRoute(key, onBack = navigator::goBack, onOpenRepo = openRepo, onOpenIssue = openIssue, onOpenUser = { openUser(key.repo.forge, it) })
        }
        entry<fr.arthurbrugiere.forgeline.navigation.BlameRoute> { key ->
            fr.arthurbrugiere.forgeline.pull.BlameRoute(key, onBack = navigator::goBack, onOpenCommit = { sha -> navigator.navigate(key.repo.commitRoute(sha)) }, onSignIn = signIn, onOpenRepo = openRepo)
        }
        entry<fr.arthurbrugiere.forgeline.navigation.NewPullRequestRoute> { key ->
            fr.arthurbrugiere.forgeline.pull.NewPullRequestRoute(key, session, onBack = navigator::goBack, onCreated = { navigator.replaceCurrent(it.route()) })
        }
        entry<fr.arthurbrugiere.forgeline.navigation.ChangesRoute> { key -> fr.arthurbrugiere.forgeline.pull.ChangesRoute(key, session, onBack = navigator::goBack) }
        entry<fr.arthurbrugiere.forgeline.navigation.CommitsRoute> { key ->
            fr.arthurbrugiere.forgeline.pull.CommitsRoute(key, onBack = navigator::goBack, onOpenCommit = { sha -> navigator.navigate(key.repo.commitRoute(sha)) }, onOpenRepo = openRepo)
        }
        entry<NewIssueKey> { key ->
            NewIssueDestination(
                key, session = session, onBack = navigator::goBack, onSignIn = signIn,
                onCreated = { navigator.replaceCurrent(it.route()) },
            )
        }
        entry<ReleaseKey> { key ->
            ReleaseDestination(
                key, onBack = navigator::goBack, onOpenRepo = openRepo, onOpenIssue = openIssue, onOpenUser = { openUser(key.repo.forge, it) },
                onOpenRelease = { repo, tag -> navigator.navigate(repo.releaseRoute(tag)) },
                onCompare = { repo, base, head -> navigator.navigate(repo.compareRoute(base, head)) },
                onEdit = { repo, tag -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.NewReleaseRoute(repo.forge.host, repo.owner, repo.name, "", editing = tag)) },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.CompareRoute> { key ->
            fr.arthurbrugiere.forgeline.pull.CompareRoute(
                key, onBack = navigator::goBack,
                onOpenCommit = { sha -> navigator.navigate(key.repo.commitRoute(sha)) },
                onOpenFiles = { repo, base, head -> navigator.navigate(repo.comparedChangesRoute(base, head)) },
            )
        }
        entry<RunKey> { key ->
            RunDestination(
                route = key,
                session = session,
                onBack = navigator::goBack,
                onOpenJob = { repo, job -> navigator.navigate(JobLogKey(repo.forge.host, repo.owner, repo.name, key.runId, job.id, job.name)) },
                onOpenArtifact = { repo, runId, artifact ->
                    navigator.navigate(fr.arthurbrugiere.forgeline.navigation.ArtifactRoute(repo.forge.host, repo.owner, repo.name, runId, artifact.id, artifact.name, artifact.sizeBytes))
                },
                onOpenRepo = openRepo,
                onOpenIssue = openIssue,
                onOpenUser = { openUser(key.repo.forge, it) },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.ArtifactRoute> { key ->
            fr.arthurbrugiere.forgeline.actions.ArtifactRoute(
                key, onBack = navigator::goBack, onSignIn = signIn, onOpenRepo = openRepo, onOpenIssue = openIssue, onOpenUser = { openUser(key.repo.forge, it) },
            )
        }
        entry<JobLogKey> { key -> JobLogDestination(key, onBack = navigator::goBack, onSignIn = signIn) }
        entry<UserKey> { key ->
            UserDestination(
                key, session = session, onBack = navigator::goBack, onOpenRepo = openRepo, onSignIn = signIn,
                onOpenIssue = openIssue, onOpenUser = { openUser(key.forge, it) },
                onOpenSettings = { organization -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.OwnerSettingsRoute(key.host, key.login, organization)) },
                onOpenPeople = { relation -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.PeopleRoute(key.host, key.login, relation)) },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.GistsRoute> { key ->
            fr.arthurbrugiere.forgeline.gist.GistsRoute(key, onBack = navigator::goBack, onOpenGist = { navigator.navigate(fr.arthurbrugiere.forgeline.navigation.GistRoute(key.host, it)) })
        }
        entry<fr.arthurbrugiere.forgeline.navigation.GistRoute> { key ->
            val openUrl = rememberCustomTabOpener()
            fr.arthurbrugiere.forgeline.gist.GistRoute(
                key, onBack = navigator::goBack, onOpenUser = { openUser(key.forge, it) },
                onLinkClick = { url -> fr.arthurbrugiere.forgeline.navigation.openForgeLink(url, key.forge, openRepo, openIssue, { openUser(key.forge, it) }, openUrl, onOpenGist = { forge, id -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.GistRoute(forge.host, id)) }) },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.PeopleRoute> { key ->
            fr.arthurbrugiere.forgeline.user.PeopleRoute(key, onBack = navigator::goBack, onOpenUser = { openUser(key.forge, it) })
        }
        entry<fr.arthurbrugiere.forgeline.navigation.OwnerSettingsRoute> { key ->
            fr.arthurbrugiere.forgeline.owner.OwnerSettingsRoute(
                key, onBack = navigator::goBack, onSignIn = signIn,
                onRenamed = { renamed ->
                    navigator.goBack()
                    navigator.replaceCurrent(UserKey(key.host, renamed))
                },
                onDeleted = {
                    navigator.goBack()
                    navigator.goBack()
                },
            )
        }
        entry<RepoKey> { key ->
            RepoDestination(
                route = key,
                session = session,
                onBack = navigator::goBack,
                onOpenRepo = openRepo,
                onOpenFile = { id, path, ref, lines -> navigator.navigate(FileKey(id.forge.host, id.owner, id.name, path, ref, lines?.first, lines?.last)) },
                onOpenIssue = openIssue,
                onNewIssue = { id -> navigator.navigate(id.newIssueRoute()) },
                onOpenRun = { id, runId -> navigator.navigate(RunKey(id.forge.host, id.owner, id.name, runId)) },
                onOpenUser = { openUser(key.repo.forge, it) },
                onSignIn = signIn,
                onSignInThen = signInThen,
                onOpenHistory = { id, ref, path -> navigator.navigate(id.historyRoute(ref, path)) },
                onOpenCompare = { id, base, head -> navigator.navigate(id.compareRoute(base, head)) },
                onNewPullRequest = { id -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.NewPullRequestRoute(id.forge.host, id.owner, id.name)) },
                onOpenSettings = { id -> navigator.navigate(id.settingsRoute()) },
                onNewDiscussion = { id -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.NewDiscussionRoute(id.forge.host, id.owner, id.name)) },
                onNewRelease = { id, target -> navigator.navigate(fr.arthurbrugiere.forgeline.navigation.NewReleaseRoute(id.forge.host, id.owner, id.name, target)) },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.NewReleaseRoute> { key ->
            fr.arthurbrugiere.forgeline.release.NewReleaseRoute(
                key, session, onBack = navigator::goBack, onSignIn = signIn,
                onPublished = { repo, tag -> navigator.replaceCurrent(repo.releaseRoute(tag)) },
                onSaved = navigator::goBack,
                onDeleted = {
                    navigator.goBack()
                    navigator.goBack()
                },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.NewDiscussionRoute> { key ->
            fr.arthurbrugiere.forgeline.discussion.NewDiscussionRoute(
                key, session, onBack = navigator::goBack, onSignIn = signIn,
                onCreated = { repo, number -> navigator.replaceCurrent(DiscussionRoute(repo.forge.host, repo.owner, repo.name, number)) },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.RepoSettingsRoute> { key ->
            fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsRoute(
                key, onBack = navigator::goBack, onSignIn = signIn,
                onRenamed = { renamed ->
                    navigator.goBack()
                    navigator.replaceCurrent(renamed.route())
                },
                onDeleted = {
                    navigator.goBack()
                    navigator.goBack()
                },
            )
        }
        entry<YouRoute> {
            YouDestination(
                session,
                onSignIn = signIn,
                onOpenSettings = { navigator.navigate(SettingsRoute) },
                onOpenProfile = { account -> openUser(account.forge, account.user.login) },
                onOpenOwner = openUser,
                onOpenRepo = openRepo,
                onNewRepo = { navigator.navigate(NewRepoRoute) },
            )
        }
        entry<NewRepoRoute> {
            NewRepoDestination(session, onBack = navigator::goBack, onSignIn = signIn, onCreated = { navigator.replaceCurrent(it.route()) })
        }
        entry<SettingsRoute> {
            SettingsDestination(
                session = session,
                onSignIn = signIn,
                onSignOut = onSignOut,
                onActAs = { onActAs(it.id) {} },
                onBack = navigator::goBack,
                onOpenCredits = { navigator.navigate(CreditsKey) },
                onOpenSection = { navigator.navigate(SettingsSectionRoute(it)) },
            )
        }
        entry<SettingsSectionRoute> { key ->
            SettingsDestination(
                session = session,
                onSignIn = signIn,
                onSignOut = onSignOut,
                onActAs = { onActAs(it.id) {} },
                onBack = navigator::goBack,
                onOpenCredits = { navigator.navigate(CreditsKey) },
                section = key.section,
            )
        }
        entry<SignInKey> { key ->
            SignInRoute(
                onBack = navigator::goBack,
                onSignedIn = navigator::signedIn,
                forge = key.forge,
                choice = fr.arthurbrugiere.forgeline.signin.SignInForge.entries.firstOrNull { it.name == key.choice },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.CollectionsRoute> {
            fr.arthurbrugiere.forgeline.collections.CollectionsRoute(
                onBack = navigator::goBack,
                onOpenCollection = { navigator.navigate(fr.arthurbrugiere.forgeline.navigation.CollectionRoute(it)) },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.CollectionRoute> { key ->
            fr.arthurbrugiere.forgeline.collections.CollectionRoute(key, onBack = navigator::goBack, onOpenRepo = openRepo)
        }
        entry<fr.arthurbrugiere.forgeline.navigation.FirstIssuesRoute> {
            fr.arthurbrugiere.forgeline.firstissues.FirstIssuesRoute(onBack = navigator::goBack, onOpenIssue = openIssue)
        }
        entry<fr.arthurbrugiere.forgeline.navigation.TopicRoute> { key ->
            fr.arthurbrugiere.forgeline.topic.TopicRoute(key, onBack = navigator::goBack, onOpenRepo = openRepo, onSignIn = signIn)
        }
        entry<fr.arthurbrugiere.forgeline.navigation.ForksRoute> { key ->
            fr.arthurbrugiere.forgeline.repo.ForksRoute(key, onBack = navigator::goBack, onOpenRepo = openRepo)
        }
        entry<fr.arthurbrugiere.forgeline.navigation.LabelsRoute> { key ->
            fr.arthurbrugiere.forgeline.repo.planning.LabelsRoute(key, onBack = navigator::goBack)
        }
        entry<fr.arthurbrugiere.forgeline.navigation.MilestonesRoute> { key ->
            fr.arthurbrugiere.forgeline.repo.planning.MilestonesRoute(
                key, onBack = navigator::goBack,
                onOpenMilestone = { milestone ->
                    navigator.navigate(
                        fr.arthurbrugiere.forgeline.navigation.MilestoneRoute(key.host, key.owner, key.name, milestone.id, milestone.state == fr.arthurbrugiere.forgeline.core.model.MilestoneState.CLOSED),
                    )
                },
            )
        }
        entry<fr.arthurbrugiere.forgeline.navigation.MilestoneRoute> { key ->
            fr.arthurbrugiere.forgeline.repo.planning.MilestoneRoute(
                key, onBack = navigator::goBack,
                onOpenIssue = { number, isPullRequest -> openIssue(IssueRef(key.repo, number, isPullRequest = isPullRequest)) },
            )
        }
        entry<SearchKey> {
            SearchDestination(onOpenRepo = openRepo, onOpenIssue = openIssue, onOpenUser = openUser, onBack = navigator::goBack, onOpenLink = navigator::navigate, onSignIn = signIn)
        }
        entry<CreditsKey> {
            CreditsRoute(onBack = navigator::goBack)
        }
    }
    val entriesByTab = TopLevelDestination.entries.associateWith { tab ->
        rememberDecoratedNavEntries(
            backStack = navigator.backStackOf(tab),
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            entryProvider = { key ->
                val entry = provider(key)
                NavEntry(key, contentKey = "${tab.name}/${entry.contentKey}", metadata = entry.metadata) {
                    entry.Content()
                }
            },
        )
    }
    NavDisplay(
        entries = navigator.visibleBackStacks().flatMap { entriesByTab.getValue(it) },
        onBack = navigator::goBack,
    )
}

private const val TOUR_TRENDING = "tour"
