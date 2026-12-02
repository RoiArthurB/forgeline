package fr.arthurbrugiere.forgeline.issue

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ConversationAction
import fr.arthurbrugiere.forgeline.core.model.HideReason
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.LinkedIssue
import fr.arthurbrugiere.forgeline.core.model.ProjectItem
import fr.arthurbrugiere.forgeline.core.model.ProjectStatus
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.SavedReply
import fr.arthurbrugiere.forgeline.core.model.SubIssues
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.model.webUrl
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoiceSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftConfirmSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftDangerButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.navigation.IssueRoute
import fr.arthurbrugiere.forgeline.navigation.openForgeLink
import fr.arthurbrugiere.forgeline.pull.PullActions
import fr.arthurbrugiere.forgeline.pull.PullDone
import fr.arthurbrugiere.forgeline.pull.PullRequestChecks
import fr.arthurbrugiere.forgeline.pull.PullRequestDecisions
import fr.arthurbrugiere.forgeline.pull.PullRequestUiState
import fr.arthurbrugiere.forgeline.pull.PullRequestViewModel
import fr.arthurbrugiere.forgeline.pull.ReviewThreads
import fr.arthurbrugiere.forgeline.pull.placeThreads
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.session.actingOn
import fr.arthurbrugiere.forgeline.session.signedInOn
import fr.arthurbrugiere.forgeline.ui.LocalBottomBarSpace
import fr.arthurbrugiere.forgeline.ui.LocalUnreadMarkdown
import fr.arthurbrugiere.forgeline.ui.LocalUserSettings
import fr.arthurbrugiere.forgeline.ui.Markdown
import fr.arthurbrugiere.forgeline.ui.SayOnce
import fr.arthurbrugiere.forgeline.ui.ShareLinkButton
import fr.arthurbrugiere.forgeline.ui.SignInToRead
import fr.arthurbrugiere.forgeline.ui.asksToSignIn
import fr.arthurbrugiere.forgeline.ui.conversationContext
import fr.arthurbrugiere.forgeline.ui.label
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.overBottomBarOrKeyboard
import fr.arthurbrugiere.forgeline.ui.readPicture
import fr.arthurbrugiere.forgeline.ui.relative
import fr.arthurbrugiere.forgeline.ui.rememberCustomTabOpener
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun IssueRoute(
    route: IssueRoute,
    onBack: () -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onOpenIssue: (IssueRef) -> Unit,
    onOpenUser: (String) -> Unit,
    session: SessionState,
    onSignIn: () -> Unit,
    onNewIssue: (RepoId) -> Unit,
    onMoved: (IssueRef) -> Unit,
    onEditIssue: (IssueRef) -> Unit = {},
    onOpenChanges: (IssueRef) -> Unit = {},
    onOpenChangesAt: (IssueRef, String) -> Unit = { ref, _ -> onOpenChanges(ref) },
    onOpenCommits: (IssueRef) -> Unit = {},
    onOpenRun: (RepoId, Long) -> Unit = { _, _ -> },
    onOpenCheck: (RepoId, Long, String) -> Unit = { _, _, _ -> },
) {
    val ref = route.issue
    val viewModel = hiltViewModel<IssueViewModel, IssueViewModel.Factory>(key = "${ref.repo.key}${if (ref.isPullRequest == true) "!" else "#"}${ref.number}") { it.create(ref) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val openUrl = rememberCustomTabOpener()
    val openDiscussion = fr.arthurbrugiere.forgeline.ui.LocalOpenDiscussion.current
    val openWiki = fr.arthurbrugiere.forgeline.ui.LocalOpenWiki.current
    val openCommit = fr.arthurbrugiere.forgeline.ui.LocalOpenCommit.current
    val openFile = fr.arthurbrugiere.forgeline.ui.LocalOpenFile.current
    val openGist = fr.arthurbrugiere.forgeline.ui.LocalOpenGist.current
    val openRelease = fr.arthurbrugiere.forgeline.ui.LocalOpenRelease.current
    val signedIn = session.signedInOn(ref.repo.forge)
    LaunchedEffect(signedIn, session.actingOn(ref.repo.forge)?.id) { viewModel.checkPermissions() }
    LaunchedEffect(state.movedTo) { state.movedTo?.let(onMoved) }
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
    val atUnread = LocalUserSettings.current.openAtUnread
    LaunchedEffect(viewModel) { if (route.unread && atUnread) viewModel.openAtUnread(route.lastReadAtMillis?.let(Instant::ofEpochMilli)) }
    val manage = remember(viewModel, openUrl) {
        ManageActions(
            onOpened = viewModel::manageOpened,
            onDoneShown = viewModel::manageDoneShown,
            onLoadLabels = viewModel::loadLabels,
            onLoadAssignable = viewModel::loadAssignable,
            onLoadMilestones = viewModel::loadMilestones,
            onSetLabels = viewModel::setLabels,
            onCreateLabel = viewModel::createLabel,
            onSetAssignees = viewModel::setAssignees,
            onSetReviewers = viewModel::setReviewers,
            onSetDraft = viewModel::setDraft,
            onSetMilestone = viewModel::setMilestone,
            onLoadTypes = viewModel::loadTypes,
            onSetType = viewModel::setIssueType,
            onClose = viewModel::close,
            onToggleLocked = viewModel::toggleLocked,
            onTogglePinned = viewModel::togglePinned,
            onDuplicate = {
                viewModel.duplicate()
                onNewIssue(ref.repo)
            },
            onTransfer = viewModel::transfer,
            onDelete = viewModel::delete,
            onSetDueDate = viewModel::setDueDate,
            onLoadTracking = viewModel::loadTracking,
            onToggleTimer = viewModel::toggleTimer,
            onAddTime = viewModel::addTime,
            onLoadDependencies = viewModel::loadDependencies,
            onAddDependency = viewModel::addDependency,
            onRemoveDependency = viewModel::removeDependency,
            onOpenOnForge = { openUrl(ref.webUrl(viewModel.state.value.issue?.pullRequest != null)) },
        )
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { viewModel.attach(withContext(Dispatchers.IO) { readPicture(context.contentResolver, uri) }) }
    }
    val comments = remember(viewModel, onEditIssue) {
        CommentActions(
            onQuote = viewModel::quote,
            onEdit = viewModel::startEditing,
            onCancelEdit = viewModel::cancelEditing,
            onDelete = viewModel::deleteComment,
            onSetHidden = viewModel::setCommentHidden,
            onAddSubIssue = viewModel::addSubIssue,
            onRemoveSubIssue = viewModel::removeSubIssue,
            onSubIssueErrorShown = viewModel::subIssueErrorShown,
            onSetProjectStatus = viewModel::setProjectStatus,
            onProjectErrorShown = viewModel::projectErrorShown,
            onLoadSavedReplies = viewModel::loadSavedReplies,
            onUseSavedReply = viewModel::useSavedReply,
            onDeleteErrorShown = viewModel::deleteErrorShown,
            onReact = viewModel::react,
            onReactionErrorShown = viewModel::reactionErrorShown,
            onPickPicture = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            onAttachErrorShown = viewModel::attachErrorShown,
            onReferenceTyped = viewModel.references::typed,
            onEditIssue = { onEditIssue(IssueRef(ref.repo, ref.number, viewModel.state.value.issue?.pullRequest != null)) },
        )
    }
    val suggestions by viewModel.references.offer.collectAsStateWithLifecycle()
    val pullRef = IssueRef(ref.repo, ref.number, isPullRequest = true)
    val pull = if (state.issue?.pullRequest != null) {
        hiltViewModel<PullRequestViewModel, PullRequestViewModel.Factory>(key = "pull-${ref.repo.key}-${ref.number}") { it.create(pullRef) }
    } else {
        null
    }
    val pullState = pull?.state?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(pullState?.done) { if (pullState?.done != null) viewModel.refresh() }
    LaunchedEffect(pullState?.reverted) {
        val reverted = pullState?.reverted ?: return@LaunchedEffect
        pull.revertedShown()
        onOpenIssue(reverted)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(pull, pullState?.checksRunning) {
        if (pull == null || pullState?.checksRunning != true) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(PullRequestViewModel.POLL_MILLIS)
                pull.pollChecks()
            }
        }
    }
    val pullActions = remember(pull, openUrl) {
        PullActions(
            onOpenChanges = { onOpenChanges(pullRef) },
            onOpenChangesAt = { path -> onOpenChangesAt(pullRef, path) },
            onOpenCommits = { onOpenCommits(pullRef) },
            onOpenRun = { runId -> onOpenRun(ref.repo, runId) },
            onOpenCheck = { checkId, name -> onOpenCheck(ref.repo, checkId, name) },
            onOpenUrl = openUrl,
            onMerge = { pull?.merge(it) },
            onMergeErrorShown = { pull?.mergeErrorShown() },
            onCancelMergeWhenChecksPass = { pull?.cancelMergeWhenChecksPass() },
            onUpdateBranch = { pull?.updateBranch() },
            onUpdateErrorShown = { pull?.updateErrorShown() },
            onRestoreBranch = { pull?.restoreBranch() },
            onRevert = { pull?.revert() },
            onRevertErrorShown = { pull?.revertErrorShown() },
            onReply = { thread, body -> pull?.reply(thread, body) },
            onEditThreadComment = { thread, comment, body -> pull?.editThreadComment(thread, comment, body) },
            onDeleteThreadComment = { thread, comment -> pull?.deleteThreadComment(thread, comment) },
            onToggleThreadReaction = { thread, comment, reaction -> pull?.toggleThreadReaction(thread, comment, reaction) },
            onSetResolved = { thread, resolved -> pull?.setResolved(thread, resolved) },
            onApplySuggestion = { thread, suggestion -> pull?.applySuggestion(thread, suggestion) },
            onDismissReview = { id, message -> pull?.dismissReview(id, message) },
            onThreadErrorShown = { pull?.threadErrorShown() },
            onReview = { verdict, body -> pull?.submitReview(verdict, body) },
            onReviewErrorShown = { pull?.reviewErrorShown() },
        )
    }
    val mine = remember(session, ref.repo.forge) { session.loginsOn(ref.repo.forge) }
    val conversation = remember(state.issue, state.items, state.me) { conversationPeople(state.issue, state.items, state.me) }
    CompositionLocalProvider(LocalMentionSource provides rememberMentionSource(viewModel.mentions, conversation, mine)) {
        IssueScreen(
            state = state,
            pull = pullState,
            pullActions = pullActions,
            comments = comments,
            suggestions = suggestions,
            canComment = signedIn,
            onDraftChange = viewModel::draftChanged,
            onSendComment = viewModel::sendComment,
            onToggleOpen = viewModel::toggleOpen,
            manage = manage,
            onSignIn = onSignIn,
            onCommentNoticeShown = viewModel::commentNoticeShown,
            onBack = onBack,
            onRefresh = viewModel::refresh,
            onLoadMore = viewModel::loadMore,
            onToEnd = viewModel::toEnd,
            onScrolled = viewModel::scrolled,
            onOpenIssue = onOpenIssue,
            onOpenRepo = onOpenRepo,
            onOpenUser = onOpenUser,
            onOpenInBrowser = openUrl,
            onLinkClick = { url -> openForgeLink(url, ref.repo.forge, onOpenRepo, onOpenIssue, onOpenUser, openUrl, onOpenRelease = openRelease, onOpenDiscussion = openDiscussion, onOpenWiki = openWiki, onOpenCommit = openCommit, onOpenFile = openFile, onOpenGist = openGist) },
            onErrorShown = viewModel::errorShown,
            onMarkReady = viewModel::markReady,
            onToggleSubscribed = viewModel::toggleSubscribed,
        )
    }
}

class CommentActions(
    val onQuote: (String) -> Unit = {},
    val onEdit: (Long) -> Unit = {},
    val onCancelEdit: () -> Unit = {},
    val onDelete: (Long) -> Unit = {},
    val onDeleteErrorShown: () -> Unit = {},
    val onEditIssue: () -> Unit = {},
    val onReact: (Long?, Reaction) -> Unit = { _, _ -> },
    val onReactionErrorShown: () -> Unit = {},
    val onPickPicture: () -> Unit = {},
    val onAttachErrorShown: () -> Unit = {},
    val onReferenceTyped: (TypedReference?) -> Unit = {},
    val onSetHidden: (Long, HideReason?) -> Unit = { _, _ -> },
    val onAddSubIssue: (String) -> Unit = {},
    val onRemoveSubIssue: (IssueRef) -> Unit = {},
    val onSubIssueErrorShown: () -> Unit = {},
    val onSetProjectStatus: (ProjectItem, ProjectStatus?) -> Unit = { _, _ -> },
    val onProjectErrorShown: () -> Unit = {},
    val onLoadSavedReplies: () -> Unit = {},
    val onUseSavedReply: (SavedReply) -> Unit = {},
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IssueScreen(
    state: IssueUiState,
    canComment: Boolean,
    onDraftChange: (String) -> Unit,
    onSendComment: () -> Unit,
    onToggleOpen: () -> Unit,
    onSignIn: () -> Unit,
    onCommentNoticeShown: () -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenIssue: (IssueRef) -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onOpenUser: (String) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    onErrorShown: () -> Unit,
    modifier: Modifier = Modifier,
    manage: ManageActions = ManageActions(),
    comments: CommentActions = CommentActions(),
    nowMillis: Long = rememberNow(state.issue, state.items),
    suggestions: ReferenceOffer = ReferenceOffer(),
    onToEnd: () -> Unit = {},
    onScrolled: () -> Unit = {},
    pull: PullRequestUiState? = null,
    pullActions: PullActions = PullActions(),
    onMarkReady: () -> Unit = {},
    onToggleSubscribed: () -> Unit = {},
) {
    val issue = state.issue
    var managing by rememberSaveable { mutableStateOf(false) }
    if (managing) IssueManageSheet(state, manage, onDismiss = { managing = false }, suggestions = suggestions, onReferenceTyped = comments.onReferenceTyped)
    val isPullRequest = issue?.pullRequest != null
    val webUrl = state.ref.webUrl(isPullRequest)
    val context = state.ref.repo.conversationContext()
    val snackbar = remember { SnackbarHostState() }
    val refreshFailed = stringResource(R.string.trending_refresh_failed)
    LaunchedEffect(state.error, issue != null) {
        if (state.error != null && issue != null) {
            snackbar.showSnackbar(refreshFailed)
            onErrorShown()
        }
    }

    SayOnce(stringResource(R.string.issue_comment_delete_failed).takeIf { state.deleteError != null }, snackbar, comments.onDeleteErrorShown)
    SayOnce(stringResource(R.string.issue_sub_issues_failed).takeIf { state.subIssueError != null }, snackbar, comments.onSubIssueErrorShown)
    SayOnce(stringResource(R.string.issue_project_status_failed).takeIf { state.projectError != null }, snackbar, comments.onProjectErrorShown)
    val attachFailed = state.attachError?.let { error ->
        stringResource(
            when {
                error is ForgeError.Http && error.status == 413 -> R.string.issue_attach_too_large
                error is ForgeError.Http && (error.status == 403 || error.status == 404) -> R.string.issue_attach_refused
                error == ForgeError.Unreadable -> R.string.issue_attach_unreadable
                else -> R.string.issue_attach_failed
            },
        )
    }
    SayOnce(attachFailed, snackbar, comments.onAttachErrorShown)
    SayOnce(stringResource(R.string.issue_reaction_failed).takeIf { state.reactionError != null }, snackbar, comments.onReactionErrorShown)
    val scheduled = stringResource(R.string.merge_scheduled)
    val updating = stringResource(R.string.pull_branch_updating)
    val committed = stringResource(R.string.thread_suggestion_committed)
    val restored = stringResource(R.string.pull_branch_restored, issue?.pullRequest?.headRef.orEmpty())
    var dismissing by rememberSaveable { mutableStateOf<Long?>(null) }
    val canDismiss = canComment && state.access >= RepoAccess.WRITE && pull?.dismissesReviews == true
    dismissing?.let { id -> DismissReviewSheet(isSending = pull?.busyThread == "review-$id", onDismissReview = { message -> pullActions.onDismissReview(id, message) }) { dismissing = null } }
    LaunchedEffect(pull?.done) {
        when (pull?.done?.first) {
            PullDone.DISMISSED -> dismissing = null
            PullDone.SCHEDULED -> snackbar.showSnackbar(scheduled)
            PullDone.UPDATED -> snackbar.showSnackbar(updating)
            PullDone.SUGGESTION_COMMITTED -> snackbar.showSnackbar(committed)
            PullDone.BRANCH_RESTORED -> snackbar.showSnackbar(restored)
            else -> Unit
        }
    }
    val threadFailed = pull?.threadError?.let { error ->
        stringResource(
            when {
                error == ForgeError.Conflict -> R.string.thread_suggestion_conflict
                error == ForgeError.Unsupported -> R.string.thread_suggestion_unsupported
                error is ForgeError.Http && (error.status == 403 || error.status == 404) -> R.string.issue_state_error_refused
                else -> R.string.issue_state_error
            },
        )
    }
    SayOnce(threadFailed, snackbar, pullActions.onThreadErrorShown)
    SayOnce(stringResource(R.string.pull_restore_failed).takeIf { pull?.mergeError != null && issue?.state != IssueState.OPEN }, snackbar, pullActions.onMergeErrorShown)
    SayOnce(stringResource(R.string.pull_revert_failed).takeIf { pull?.revertError != null }, snackbar, pullActions.onRevertErrorShown)
    SayOnce(stringResource(R.string.pull_branch_update_failed).takeIf { pull?.updateError != null }, snackbar, pullActions.onUpdateErrorShown)
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    deleting?.let { id ->
        SoftConfirmSheet(
            title = stringResource(R.string.issue_comment_delete_title),
            body = stringResource(R.string.issue_comment_delete_body),
            confirm = stringResource(R.string.issue_comment_delete),
            cancel = stringResource(R.string.cancel),
            danger = true,
            onConfirm = {
                deleting = null
                comments.onDelete(id)
            },
            onDismiss = { deleting = null },
        )
    }
    var hiding by rememberSaveable { mutableStateOf<Long?>(null) }
    hiding?.let { id ->
        SoftSheet(stringResource(R.string.issue_comment_hide_title), onDismiss = { hiding = null }) {
            HideReason.entries.forEach { reason ->
                SoftTonalButton(
                    stringResource(reason.label),
                    onClick = {
                        hiding = null
                        comments.onSetHidden(id, reason)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    val canWrite = canComment && !(issue?.isLocked == true && state.access < RepoAccess.WRITE)

    val postedOutOfSight = stringResource(R.string.issue_comment_posted_out_of_sight)
    LaunchedEffect(state.commentPostedOutOfSight) {
        if (state.commentPostedOutOfSight) {
            onCommentNoticeShown()
            snackbar.showSnackbar(postedOutOfSight)
        }
    }

    val colors = Soft.colors
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val unread = remember { mutableIntStateOf(0) }
    var sent by remember { mutableIntStateOf(0) }
    val topInset = WindowInsets.statusBars.getTop(LocalDensity.current)
    LaunchedEffect(state.scrollTo) {
        val (index, offset) = when (val target = state.scrollTo) {
            null -> return@LaunchedEffect
            ScrollTarget.End -> TIMELINE_START + state.items.size + (if (state.nextPage != null) 1 else 0) to 0
            is ScrollTarget.Item -> TIMELINE_START + target.index to -topInset
        }
        val mine = ++sent
        listState.scrollToItem(index, offset)
        fun inPlace() = when (state.scrollTo) {
            ScrollTarget.End -> !listState.canScrollForward
            else -> listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.offset == -offset
        }
        val start = withFrameMillis { it }
        var settledSince = start
        while (true) {
            val now = withFrameMillis { it }
            if (sent != mine || listState.isScrollInProgress || now - settledSince >= SETTLE_MILLIS || now - start >= HOLD_LIMIT_MILLIS) break
            if (!inPlace()) listState.scrollToItem(index, offset) else if (unread.intValue == 0) continue
            settledSince = now
        }
        onScrolled()
    }
    CompositionLocalProvider(LocalUnreadMarkdown provides unread) {
        Box(modifier.fillMaxSize().background(colors.ground)) {
            val pullState = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = state.isRefreshing && issue != null,
                onRefresh = onRefresh,
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = state.isRefreshing && issue != null,
                        modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars),
                        containerColor = colors.raised,
                        color = colors.accent,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    contentPadding = PaddingValues(bottom = listBottomPadding(extra = 24.dp + JumpSize)),
                    modifier = Modifier.fillMaxSize().sideSafeArea().imePadding(),
                ) {
                    item(key = "header") {
                        SoftHeader(
                            onBack = onBack,
                            backDescription = stringResource(R.string.navigate_up),
                            actions = {
                                if (state.canManage(signedIn = canComment)) {
                                    Row(
                                        Modifier
                                            .clip(SoftTokens.Pill)
                                            .background(Soft.colors.ground)
                                            .clickable(role = Role.Button, onClick = { managing = true })
                                            .heightIn(min = 40.dp)
                                            .padding(start = 10.dp, end = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Outlined.Tune, contentDescription = null, tint = Soft.colors.ink, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(stringResource(R.string.manage_title), style = Soft.type.control, color = Soft.colors.ink, maxLines = 1)
                                    }
                                }
                                ShareLinkButton(webUrl, issue?.title ?: "${state.ref.repo.fullName}#${state.ref.number}")
                                SoftIconButton(onClick = { onOpenInBrowser(webUrl) }) {
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = stringResource(R.string.repo_open_on_forge, state.ref.repo.forge.displayName), tint = Soft.colors.ink)
                                }
                            },
                        ) {
                            Header(state.ref, issue, nowMillis, onOpenRepo, onOpenUser, pull, pullActions)
                        }
                    }
                    when {
                        issue == null && state.error.asksToSignIn(canComment) -> item(key = "sign-in") { SignInToRead(state.ref.repo.forge, onSignIn) }
                        issue == null && state.error != null -> item(key = "error") {
                            SoftNotice(
                                stringResource(R.string.issue_error_title),
                                stringResource(state.error.message),
                                action = stringResource(R.string.retry),
                                onAction = onRefresh,
                            )
                        }
                        issue == null -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.issue_loading), rows = 3) }
                        else -> {
                            item(key = "body") {
                                Comment(
                                    author = issue.author,
                                    body = issue.body ?: stringResource(R.string.issue_no_description),
                                    createdAt = issue.createdAt,
                                    reactions = issue.reactions,
                                    context = context,
                                    nowMillis = nowMillis,
                                    onOpenUser = onOpenUser,
                                    onLinkClick = onLinkClick,
                                    modifier = Modifier.padding(top = 12.dp),
                                    menu = CommentMenu(
                                        onQuote = issue.body?.takeIf { canWrite }?.let { text -> { comments.onQuote(text) } },
                                        onEdit = comments.onEditIssue.takeIf { state.canEditIssue },
                                        onDelete = null,
                                        onReact = if (canComment && state.reacts) ({ reaction -> comments.onReact(null, reaction) }) else null,
                                    ),
                                )
                            }
                            val (threadsUnder, threadsAfter) = placeThreads(state.items, pull?.threads.orEmpty())
                            val canCommit = canWrite && issue.state == IssueState.OPEN &&
                                (state.access >= RepoAccess.WRITE || (state.me != null && issue.author?.login == state.me))
                            itemsIndexed(state.items, key = { index, item -> item.key(index) }) { _, item ->
                                val editor: (@Composable () -> Unit)? = if (item is TimelineItem.Comment && item.id == state.editing) {
                                    { Composer(state, canComment, onDraftChange, onSendComment, onToggleOpen, onSignIn, comments.onCancelEdit, comments.onPickPicture, inPlace = true, suggestions = suggestions, onReferenceTyped = comments.onReferenceTyped) }
                                } else null
                                TimelineEntry(item, context, nowMillis, onOpenUser, onOpenIssue, onLinkClick, editor, onDismissReview = if (canDismiss) ({ dismissing = it }) else null, headRef = issue.pullRequest?.headRef, here = issue.ref.repo) { comment ->
                                    CommentMenu(
                                        onQuote = if (canWrite) ({ comments.onQuote(comment.body) }) else null,
                                        onEdit = if (canWrite && state.canEdit(comment)) ({ comments.onEdit(comment.id) }) else null,
                                        onDelete = if (state.canDelete(comment)) ({ deleting = comment.id }) else null,
                                        onReact = if (canComment && state.reacts) ({ reaction -> comments.onReact(comment.id, reaction) }) else null,
                                        onHide = if (comment.canHide && comment.hidden == null) ({ hiding = comment.id }) else null,
                                        onUnhide = if (comment.canHide && comment.hidden != null) ({ comments.onSetHidden(comment.id, null) }) else null,
                                    )
                                }
                                val under = (item as? TimelineItem.Review)?.let { threadsUnder[it.id] }
                                if (pull != null && under != null) {
                                    ReviewThreads(
                                        under, pull, pullActions, canReply = canWrite, context, nowMillis, onOpenUser, onLinkClick,
                                        Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 12.dp + TimelineGutter, end = 12.dp),
                                        canCommit = canCommit,
                                        branch = issue.pullRequest?.headRef.orEmpty(),
                                        titled = false,
                                    )
                                }
                            }
                            if (state.nextPage != null) {
                                item(key = "more") {
                                    Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                        if (state.isLoadingMore) {
                                            CircularProgressIndicator(color = colors.accent, trackColor = colors.surface)
                                        } else {
                                            SoftTonalButton(stringResource(R.string.issue_load_more), onLoadMore)
                                        }
                                    }
                                }
                            }
                            if (pull != null && threadsAfter.isNotEmpty()) {
                                item(key = "threads") {
                                    ReviewThreads(
                                        threadsAfter, pull, pullActions, canReply = canWrite, context, nowMillis, onOpenUser, onLinkClick,
                                        Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 24.dp),
                                        canCommit = canCommit,
                                        branch = issue.pullRequest?.headRef.orEmpty(),
                                    )
                                }
                            }
                            if (state.closingPulls.isNotEmpty()) {
                                item(key = "closing-pulls") {
                                    Column(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 24.dp)) {
                                        Text(
                                            stringResource(R.string.issue_closing_pulls),
                                            style = Soft.type.name,
                                            color = colors.ink,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp).semantics { heading() },
                                        )
                                        state.closingPulls.forEach { pull ->
                                            Text(
                                                listOfNotNull(
                                                    "#${pull.ref.number} ${pull.title}",
                                                    pull.ref.repo.fullName.takeIf { pull.ref.repo != state.ref.repo },
                                                    stringResource(
                                                        when (pull.state) {
                                                            IssueState.MERGED -> R.string.feed_state_merged
                                                            IssueState.CLOSED -> R.string.feed_state_closed
                                                            else -> R.string.feed_state_open
                                                        },
                                                    ),
                                                ).joinToString(" · "),
                                                style = Soft.type.body,
                                                color = colors.ink,
                                                modifier = Modifier.fillMaxWidth().softPressable { onOpenIssue(pull.ref) }.padding(horizontal = 8.dp, vertical = 12.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            state.subIssues?.let { subs ->
                                val mayChange = canComment && state.access >= RepoAccess.TRIAGE
                                if (subs.parent != null || subs.children.isNotEmpty() || mayChange) {
                                    item(key = "sub-issues") {
                                        SubIssuesSection(
                                            subs, state.ref.repo, mayChange, onOpenIssue, comments.onAddSubIssue, comments.onRemoveSubIssue,
                                            suggestions = suggestions, onReferenceTyped = comments.onReferenceTyped,
                                        )
                                    }
                                }
                            }
                            state.projects?.takeIf { it.isNotEmpty() }?.let { projects ->
                                item(key = "projects") {
                                    ProjectsSection(projects, mayChange = canComment, comments.onSetProjectStatus)
                                }
                            }
                            if (!pull?.checks.isNullOrEmpty()) {
                                item(key = "checks") {
                                    PullRequestChecks(
                                        pull.checks,
                                        pullActions,
                                        Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 24.dp),
                                    )
                                }
                            }
                            item(key = "composer") {
                                if (!state.isEditingInPlace) {
                                    Composer(
                                        state, canComment, onDraftChange, onSendComment, onToggleOpen, onSignIn, comments.onCancelEdit, comments.onPickPicture,
                                        suggestions = suggestions, onReferenceTyped = comments.onReferenceTyped, onToggleSubscribed = onToggleSubscribed,
                                        onSavedReplies = { comments.onLoadSavedReplies() }, onUseSavedReply = comments.onUseSavedReply,
                                        decisions = {
                                            if (pull != null) {
                                                PullRequestDecisions(
                                                    issue, pull, pullActions,
                                                    onReady = onMarkReady.takeIf { ConversationAction.DRAFT in state.actions },
                                                    isMarkingReady = state.isMarkingReady,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
            SoftStatusBarScrim(scrolled)
            val turnInSight by remember {
                derivedStateOf { listState.layoutInfo.run { visibleItemsInfo.lastOrNull()?.index == totalItemsCount - 1 } }
            }
            val atEnd by remember { derivedStateOf { !listState.canScrollForward } }
            if (issue != null) {
                Column(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .sideSafeArea()
                        .imePadding()
                        .padding(end = 16.dp, bottom = LocalBottomBarSpace.current + 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (scrolled) {
                        JumpButton(Icons.Outlined.KeyboardArrowUp, stringResource(R.string.issue_to_top)) {
                            sent++
                            scope.launch { listState.scrollToItem(0) }
                        }
                    }
                    if (!turnInSight || (atEnd && state.nextPage != null)) {
                        JumpButton(Icons.Outlined.KeyboardArrowDown, stringResource(R.string.issue_to_end), busy = state.isLoadingMore, onClick = onToEnd)
                    }
                }
            }
            SoftSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).overBottomBarOrKeyboard())
        }
    }
}

const val COMMENT_TAG = "comment"

private const val TIMELINE_START = 2

private val JumpSize = 48.dp

private const val SETTLE_MILLIS = 600L

private const val HOLD_LIMIT_MILLIS = 5_000L

@Composable
private fun JumpButton(icon: ImageVector, label: String, busy: Boolean = false, onClick: () -> Unit) {
    val colors = Soft.colors
    Box(
        Modifier
            .shadow(8.dp, SoftTokens.TileCorner, ambientColor = colors.ink.copy(alpha = 0.18f), spotColor = colors.ink.copy(alpha = 0.18f))
            .clip(SoftTokens.TileCorner)
            .background(colors.raised)
            .softPressable(role = Role.Button) { if (!busy) onClick() }
            .size(JumpSize)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(22.dp), color = colors.accent, trackColor = colors.surface, strokeWidth = 2.5.dp)
        } else {
            Icon(icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(26.dp))
        }
    }
}

internal fun formatDay(day: LocalDate): String = day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DismissReviewSheet(isSending: Boolean, onDismissReview: (String) -> Unit, onDismiss: () -> Unit) {
    var message by rememberSaveable { mutableStateOf("") }
    SoftSheet(stringResource(R.string.review_dismiss), onDismiss) {
        Text(stringResource(R.string.review_dismiss_body), style = Soft.type.secondary, color = Soft.colors.inkMuted)
        SoftTextField(value = message, onValueChange = { message = it }, placeholder = stringResource(R.string.review_dismiss_placeholder), singleLine = false, maxLines = 6, readOnly = isSending)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SoftTonalButton(stringResource(R.string.cancel), onDismiss)
            SoftDangerButton(stringResource(R.string.review_dismiss_confirm), onClick = { onDismissReview(message) }, enabled = message.isNotBlank() && !isSending)
        }
    }
}

@Composable
private fun ProjectsSection(projects: List<ProjectItem>, mayChange: Boolean, onSetStatus: (ProjectItem, ProjectStatus?) -> Unit) {
    val colors = Soft.colors
    var picking by remember { mutableStateOf<ProjectItem?>(null) }
    Column(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 24.dp)) {
        Text(
            stringResource(R.string.issue_projects),
            style = Soft.type.name,
            color = colors.ink,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp).semantics { heading() },
        )
        projects.forEach { project ->
            val movable = mayChange && project.canChange && project.statuses.isNotEmpty()
            Text(
                stringResource(R.string.issue_project_line, project.title, project.status ?: stringResource(R.string.issue_project_no_status)),
                style = Soft.type.body,
                color = colors.ink,
                modifier = Modifier.fillMaxWidth()
                    .then(if (movable) Modifier.softPressable(role = androidx.compose.ui.semantics.Role.Button) { picking = project } else Modifier)
                    .padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
    picking?.let { project ->
        val options = project.statuses.map { it.name } + stringResource(R.string.issue_project_no_status)
        SoftChoiceSheet(
            title = stringResource(R.string.issue_project_move, project.title),
            options = options,
            selected = project.statuses.indexOfFirst { it.name == project.status }.takeIf { it >= 0 } ?: project.statuses.size,
            onSelect = { index ->
                onSetStatus(project, project.statuses.getOrNull(index))
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun SubIssuesSection(
    subs: SubIssues,
    home: RepoId,
    mayChange: Boolean,
    onOpenIssue: (IssueRef) -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (IssueRef) -> Unit,
    suggestions: ReferenceOffer = ReferenceOffer(),
    onReferenceTyped: (TypedReference?) -> Unit = {},
) {
    val colors = Soft.colors
    var typed by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }
    fun line(issue: LinkedIssue) = listOfNotNull("#${issue.ref.number} ${issue.title}", issue.ref.repo.fullName.takeIf { issue.ref.repo != home }).joinToString(" · ")
    Column(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 24.dp)) {
        subs.parent?.let { parent ->
            Text(
                stringResource(R.string.issue_part_of, line(parent)),
                style = Soft.type.body,
                color = colors.ink,
                modifier = Modifier.fillMaxWidth().softPressable { onOpenIssue(parent.ref) }.padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
        if (subs.children.isNotEmpty()) {
            Text(
                stringResource(R.string.issue_sub_issues_done, subs.done, subs.children.size),
                style = Soft.type.name,
                color = colors.ink,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp).semantics { heading() },
            )
        }
        subs.children.forEach { child ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    line(child),
                    style = Soft.type.body,
                    color = if (child.state == IssueState.OPEN) colors.ink else colors.inkMuted,
                    textDecoration = if (child.state == IssueState.OPEN) null else androidx.compose.ui.text.style.TextDecoration.LineThrough,
                    modifier = Modifier.weight(1f).softPressable { onOpenIssue(child.ref) }.padding(horizontal = 8.dp, vertical = 12.dp),
                )
                if (mayChange) {
                    SoftIconButton(onClick = { onRemove(child.ref) }) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.issue_sub_issue_remove, child.ref.number), tint = colors.inkMuted)
                    }
                }
            }
        }
        if (mayChange && !adding) {
            SoftTonalButton(stringResource(R.string.issue_sub_issue_start), onClick = { adding = true }, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp))
        }
        if (mayChange && adding) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ReferenceField(
                    "sub-issue", typed, { typed = it }, stringResource(R.string.issue_sub_issue_number), home.referenceMarks, suggestions, onReferenceTyped,
                    Modifier.weight(1f),
                )
                SoftTonalButton(
                    stringResource(R.string.issue_sub_issue_add),
                    onClick = {
                        onAdd(typed)
                        typed = ""
                        adding = false
                    },
                    enabled = typed.trim().removePrefix("#").toIntOrNull() != null,
                )
            }
        }
    }
}
