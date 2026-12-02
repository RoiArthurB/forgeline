package fr.arthurbrugiere.forgeline.discussion

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.input.then
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.ArrowCircleUp
import androidx.compose.material.icons.outlined.ArrowCircleUp
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext
import fr.arthurbrugiere.forgeline.core.model.Discussion
import fr.arthurbrugiere.forgeline.core.model.DiscussionComment
import fr.arthurbrugiere.forgeline.core.model.DiscussionReactions
import fr.arthurbrugiere.forgeline.core.model.DiscussionUpvotes
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftConfirmSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSendButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTag
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.core.ui.soft.rememberHoistedText
import fr.arthurbrugiere.forgeline.issue.Comment
import fr.arthurbrugiere.forgeline.issue.CommentMenu
import fr.arthurbrugiere.forgeline.issue.LocalMentionSource
import fr.arthurbrugiere.forgeline.issue.MentionPicker
import fr.arthurbrugiere.forgeline.issue.MentionableTextField
import fr.arthurbrugiere.forgeline.issue.PreviewToggle
import fr.arthurbrugiere.forgeline.issue.ReferenceOffer
import fr.arthurbrugiere.forgeline.issue.ReferenceSuggestionList
import fr.arthurbrugiere.forgeline.issue.SavedRepliesSheet
import fr.arthurbrugiere.forgeline.issue.Subscription
import fr.arthurbrugiere.forgeline.issue.TypedReference
import fr.arthurbrugiere.forgeline.issue.WritingAction
import fr.arthurbrugiere.forgeline.issue.WritingPreview
import fr.arthurbrugiere.forgeline.issue.discussionPeople
import fr.arthurbrugiere.forgeline.issue.loginsOn
import fr.arthurbrugiere.forgeline.issue.referenceMarks
import fr.arthurbrugiere.forgeline.issue.rememberMentionSource
import fr.arthurbrugiere.forgeline.issue.rememberReferenceWriter
import fr.arthurbrugiere.forgeline.issue.typedReferenceAt
import fr.arthurbrugiere.forgeline.navigation.DiscussionRoute
import fr.arthurbrugiere.forgeline.navigation.openForgeLink
import fr.arthurbrugiere.forgeline.pull.ThreadCommentEditor
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.session.signedInOn
import fr.arthurbrugiere.forgeline.ui.HeaderRepoLink
import fr.arthurbrugiere.forgeline.ui.LocalOpenCommit
import fr.arthurbrugiere.forgeline.ui.LocalOpenDiscussion
import fr.arthurbrugiere.forgeline.ui.LocalOpenRelease
import fr.arthurbrugiere.forgeline.ui.LocalOpenWiki
import fr.arthurbrugiere.forgeline.ui.Markdown
import fr.arthurbrugiere.forgeline.ui.SayOnce
import fr.arthurbrugiere.forgeline.ui.ShareLinkButton
import fr.arthurbrugiere.forgeline.ui.conversationContext
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.overBottomBarOrKeyboard
import fr.arthurbrugiere.forgeline.ui.relative
import fr.arthurbrugiere.forgeline.ui.rememberCustomTabOpener
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import fr.arthurbrugiere.forgeline.ui.staysAboveKeyboard
import kotlinx.coroutines.launch

@Composable
fun DiscussionRoute(
    route: DiscussionRoute,
    session: SessionState,
    onBack: () -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onOpenIssue: (IssueRef) -> Unit,
    onOpenUser: (String) -> Unit,
    onSignIn: () -> Unit,
) {
    val repo = route.repo
    val viewModel = hiltViewModel<DiscussionViewModel, DiscussionViewModel.Factory>(key = "${repo.key}#discussion-${route.number}") { it.create(repo, route.number) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val suggestions by viewModel.references.offer.collectAsStateWithLifecycle()
    val openUrl = rememberCustomTabOpener()
    val openRelease = LocalOpenRelease.current
    val openDiscussion = LocalOpenDiscussion.current
    val openWiki = LocalOpenWiki.current
    val openCommit = LocalOpenCommit.current
    val openFile = fr.arthurbrugiere.forgeline.ui.LocalOpenFile.current
    val openGist = fr.arthurbrugiere.forgeline.ui.LocalOpenGist.current
    val atUnread = fr.arthurbrugiere.forgeline.ui.LocalUserSettings.current.openAtUnread
    LaunchedEffect(viewModel) { if (route.unread && atUnread) viewModel.openAtUnread(route.lastReadAtMillis?.let(java.time.Instant::ofEpochMilli)) }
    val mine = remember(session, repo.forge) { session.loginsOn(repo.forge) }
    val conversation = remember(state.discussion) { discussionPeople(state.discussion) }
    CompositionLocalProvider(LocalMentionSource provides rememberMentionSource(viewModel.mentions, conversation, mine)) {
        DiscussionScreen(
            state = state,
            signedIn = session.signedInOn(repo.forge),
            onBack = onBack,
            onRefresh = viewModel::refresh,
            onOpenRepo = onOpenRepo,
            onOpenUser = onOpenUser,
            onOpenInBrowser = openUrl,
            onLinkClick = { url -> openForgeLink(url, repo.forge, onOpenRepo, onOpenIssue, onOpenUser, openUrl, onOpenRelease = openRelease, onOpenDiscussion = openDiscussion, onOpenWiki = openWiki, onOpenCommit = openCommit, onOpenFile = openFile, onOpenGist = openGist) },
            onSignIn = onSignIn,
            onErrorShown = viewModel::errorShown,
            onSend = viewModel::send,
            onSetAnswer = viewModel::setAnswer,
            onSendErrorShown = viewModel::sendErrorShown,
            onReact = viewModel::react,
            onUpvote = viewModel::upvote,
            onEditComment = viewModel::editComment,
            onDeleteComment = viewModel::deleteComment,
            onEditDiscussion = viewModel::editDiscussion,
            onDeleteDiscussion = viewModel::deleteDiscussion,
            onReactionErrorShown = viewModel::reactionErrorShown,
            onScrolled = viewModel::scrolled,
            onToggleSubscribed = viewModel::toggleSubscribed,
            suggestions = suggestions,
            onReferenceTyped = viewModel.references::typed,
            onLoadSavedReplies = viewModel::loadSavedReplies,
        )
    }
}

private val ReplyInset = 40.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DiscussionScreen(
    state: DiscussionUiState,
    signedIn: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onOpenUser: (String) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    onSignIn: () -> Unit,
    onErrorShown: () -> Unit,
    modifier: Modifier = Modifier,
    onSend: (String, DiscussionComment?) -> Unit = { _, _ -> },
    onSetAnswer: (DiscussionComment, Boolean) -> Unit = { _, _ -> },
    onSendErrorShown: () -> Unit = {},
    onReact: (String, Reaction) -> Unit = { _, _ -> },
    onUpvote: (String) -> Unit = {},
    onEditComment: (DiscussionComment, String) -> Unit = { _, _ -> },
    onDeleteComment: (DiscussionComment) -> Unit = {},
    onEditDiscussion: (String, String) -> Unit = { _, _ -> },
    onDeleteDiscussion: () -> Unit = {},
    onReactionErrorShown: () -> Unit = {},
    onScrolled: () -> Unit = {},
    onToggleSubscribed: () -> Unit = {},
    suggestions: ReferenceOffer = ReferenceOffer(),
    onReferenceTyped: (TypedReference?) -> Unit = {},
    onLoadSavedReplies: () -> Unit = {},
    nowMillis: Long = rememberNow(state.discussion),
) {
    val colors = Soft.colors
    val discussion = state.discussion
    val summary = state.summary
    val forge = state.repo.forge.displayName
    val context = state.repo.conversationContext()
    val snackbar = remember { SnackbarHostState() }
    SayOnce(stringResource(R.string.trending_refresh_failed).takeIf { state.error != null && discussion != null }, snackbar, onErrorShown)
    val sendError = state.sendError
    SayOnce(
        sendError?.let {
            when {
                it == ForgeError.Unauthorized -> stringResource(R.string.issue_comment_error_expired, forge)
                it == ForgeError.Network -> stringResource(R.string.issue_comment_error_offline)
                it is ForgeError.Http && it.status in setOf(403, 404, 422) -> stringResource(R.string.issue_comment_error_refused)
                else -> stringResource(R.string.issue_comment_error)
            }
        },
        snackbar,
        onSendErrorShown,
    )
    SayOnce(stringResource(R.string.issue_reaction_failed).takeIf { state.reactionError != null }, snackbar, onReactionErrorShown)
    var draft by rememberSaveable { mutableStateOf("") }
    var replyingTo by rememberSaveable { mutableStateOf<String?>(null) }
    var reply by rememberSaveable { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var edited by rememberSaveable { mutableStateOf("") }
    var editedTitle by rememberSaveable { mutableStateOf("") }
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.sent) {
        when (val sent = state.sent?.first) {
            null -> Unit
            DiscussionViewModel.COMMENT -> draft = ""
            replyingTo -> {
                reply = ""
                replyingTo = null
            }
            DiscussionViewModel.EDIT_DISCUSSION, "edit:$editing" -> editing = null
            else -> if (sent == "delete:$replyingTo") replyingTo = null
        }
    }
    var pickingFor by rememberSaveable { mutableStateOf<String?>(null) }
    pickingFor?.let { key ->
        SavedRepliesSheet(state.savedReplies, forge, onRetry = onLoadSavedReplies, onPick = { picked ->
            pickingFor = null
            if (key == COMMENT_FIELD) draft = draft.adding(picked.body) else reply = reply.adding(picked.body)
        }, onDismiss = { pickingFor = null })
    }
    val savedRepliesFor = { key: String -> { onLoadSavedReplies(); pickingFor = key }.takeIf { state.offersSavedReplies } }
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
    discussion?.let { shown ->
        val asked = deleting ?: return@let
        val whole = asked == shown.id
        SoftConfirmSheet(
            title = stringResource(if (whole) R.string.discussion_delete_title else R.string.issue_comment_delete_title),
            body = stringResource(if (whole) R.string.discussion_delete_body else R.string.issue_comment_delete_body),
            confirm = stringResource(R.string.issue_comment_delete),
            cancel = stringResource(R.string.cancel),
            onConfirm = {
                deleting = null
                if (whole) onDeleteDiscussion() else shown.commentOrReply(asked)?.let(onDeleteComment)
            },
            onDismiss = { deleting = null },
        )
    }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val unreadMarkdown = remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val topInset = WindowInsets.statusBars.getTop(androidx.compose.ui.platform.LocalDensity.current)
    LaunchedEffect(state.scrollTo) {
        val key = state.scrollTo ?: return@LaunchedEffect
        val index = discussion?.let { listIndexOf(key, it, state.canComment) }
        if (index == null) {
            onScrolled()
            return@LaunchedEffect
        }
        val toEnd = key == DiscussionViewModel.END
        val offset = if (toEnd) 0 else -topInset
        listState.scrollToItem(index, offset)
        fun inPlace() = if (toEnd) !listState.canScrollForward else listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.offset == -offset
        val start = androidx.compose.runtime.withFrameMillis { it }
        var settledSince = start
        while (true) {
            val now = androidx.compose.runtime.withFrameMillis { it }
            if (listState.isScrollInProgress || now - settledSince >= SETTLE_MILLIS || now - start >= HOLD_LIMIT_MILLIS) break
            if (!inPlace()) listState.scrollToItem(index, offset) else if (unreadMarkdown.intValue == 0) continue
            settledSince = now
        }
        onScrolled()
    }
    val quoteInComment = { text: String ->
        draft = draft.trimEnd().let { if (it.isEmpty()) "${quoted(text)}\n\n" else "$it\n\n${quoted(text)}\n\n" }
        scope.launch { listState.animateScrollToItem((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)) }
        Unit
    }
    val quoteInReply = { thread: DiscussionComment, text: String ->
        val written = if (replyingTo == thread.id) reply.trimEnd() else ""
        reply = if (written.isEmpty()) "${quoted(text)}\n\n" else "$written\n\n${quoted(text)}\n\n"
        replyingTo = thread.id
    }

    fun reactTo(id: String?, reactions: DiscussionReactions): ((Reaction) -> Unit)? = if (id != null && reactions.canReact) ({ reaction -> onReact(id, reaction) }) else null
    androidx.compose.runtime.CompositionLocalProvider(fr.arthurbrugiere.forgeline.ui.LocalUnreadMarkdown provides unreadMarkdown) {
        Box(modifier.fillMaxSize().background(colors.ground)) {
            val pullState = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = state.isLoading && discussion != null,
                onRefresh = onRefresh,
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = state.isLoading && discussion != null,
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
                    contentPadding = PaddingValues(bottom = listBottomPadding()),
                    modifier = Modifier.fillMaxSize().sideSafeArea().imePadding(),
                ) {
                    item(key = "header") {
                        SoftHeader(
                            onBack = onBack,
                            backDescription = stringResource(R.string.navigate_up),
                            actions = {
                                ShareLinkButton(state.webUrl, (state.discussion?.summary ?: state.summary)?.title ?: "${state.repo.fullName}#${state.number}")
                                SoftIconButton(onClick = { onOpenInBrowser(state.webUrl) }) {
                                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = stringResource(R.string.repo_open_on_forge, forge), tint = Soft.colors.ink)
                                }
                            },
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                HeaderRepoLink(state.repo.fullName, onClick = { onOpenRepo(state.repo) })
                                Text(
                                    summary?.let { "${it.title} - #${it.number}" } ?: "#${state.number}",
                                    style = Soft.type.detailTitle,
                                    color = Soft.colors.ink,
                                    modifier = Modifier.semantics { heading() },
                                )
                                if (summary != null) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        summary.category?.let { SoftTag(it) }
                                        if (summary.isAnswered == true) SoftTag(stringResource(R.string.repo_discussion_answered))
                                        val upvotes = discussion?.upvoteTally ?: DiscussionUpvotes(summary.upvotes)
                                        val toggle = discussion?.id?.takeIf { upvotes.canGive }?.let { id -> { onUpvote(id) } }
                                        if (upvotes.count > 0 || toggle != null) Upvotes(upvotes, toggle)
                                    }
                                    val who = summary.author?.login ?: stringResource(R.string.deleted_account)
                                    summary.createdAt?.let {
                                        Text(stringResource(R.string.discussion_opened, who, relative(it, nowMillis)), style = Soft.type.secondary, color = Soft.colors.inkMuted)
                                    }
                                }
                            }
                        }
                    }
                    when {
                        discussion == null && state.error == ForgeError.Unauthorized && !signedIn -> item(key = "sign-in") {
                            SoftNotice(
                                stringResource(R.string.repo_discussions_sign_in_title),
                                stringResource(R.string.repo_discussions_sign_in_body, forge),
                                action = stringResource(R.string.sign_in),
                                onAction = onSignIn,
                                secondaryAction = stringResource(R.string.repo_open_on_forge, forge),
                                onSecondaryAction = { onOpenInBrowser(state.webUrl) },
                            )
                        }
                        discussion == null && state.error != null -> item(key = "error") {
                            val missing = state.error is ForgeError.Http && state.error.status == 404
                            SoftNotice(
                                stringResource(R.string.discussion_error_title),
                                if (missing) stringResource(R.string.discussion_missing_body) else stringResource(if (state.error == ForgeError.Network) R.string.trending_error_offline else R.string.sign_in_error_unknown),
                                action = stringResource(if (missing) R.string.repo_open_on_forge else R.string.retry, forge),
                                onAction = { if (missing) onOpenInBrowser(state.webUrl) else onRefresh() },
                            )
                        }
                        discussion == null -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.issue_loading), rows = 3) }
                        else -> {
                            item(key = "body") {
                                Comment(
                                    discussion.summary.author, discussion.body.ifBlank { stringResource(R.string.discussion_no_text) }, createdAt = null, discussion.reactions.counts,
                                    context, nowMillis, onOpenUser, onLinkClick, Modifier.padding(top = 12.dp),
                                    menu = CommentMenu(
                                        onQuote = { quoteInComment(discussion.body) }.takeIf { state.canComment && discussion.body.isNotBlank() },
                                        onEdit = {
                                            edited = discussion.body
                                            editedTitle = discussion.summary.title
                                            editing = discussion.id
                                        }.takeIf { discussion.canEdit && discussion.id != null },
                                        onDelete = { deleting = discussion.id }.takeIf { discussion.canDelete && discussion.id != null },
                                        onReact = reactTo(discussion.id, discussion.reactions),
                                    ),
                                    editor = if (editing != null && editing == discussion.id) {
                                        {
                                            DiscussionEditor(
                                                editedTitle, { editedTitle = it }, edited, { edited = it },
                                                busy = state.sending == DiscussionViewModel.EDIT_DISCUSSION,
                                                onCancel = { editing = null },
                                                onSave = { onEditDiscussion(editedTitle, edited) },
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    parted = false,
                                )
                            }
                            if (discussion.comments.isEmpty()) {
                                item(key = "none") {
                                    Text(
                                        stringResource(R.string.discussion_no_comments),
                                        style = Soft.type.body,
                                        color = colors.inkMuted,
                                        modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
                                    )
                                }
                            }
                            discussion.comments.forEach { comment ->
                                item(key = comment.id) {
                                    Entry(
                                        comment, context, nowMillis, onOpenUser, onLinkClick,
                                        onQuote = { quoteInReply(comment, comment.body) }.takeIf { state.canComment },
                                        onReact = reactTo(comment.id, comment.reactions),
                                        onUpvote = { onUpvote(comment.id) },
                                        onEdit = {
                                            edited = comment.body
                                            editing = comment.id
                                        }.takeIf { comment.canEdit },
                                        onDelete = { deleting = comment.id }.takeIf { comment.canDelete },
                                        editor = editorFor(comment, editing, edited, { edited = it }, state.sending, { editing = null }, onEditComment),
                                    )
                                }
                                items(comment.replies, key = { it.id }) { reply ->
                                    Entry(
                                        reply, context, nowMillis, onOpenUser, onLinkClick,
                                        onQuote = { quoteInReply(comment, reply.body) }.takeIf { state.canComment },
                                        onReact = reactTo(reply.id, reply.reactions),
                                        onUpvote = { onUpvote(reply.id) },
                                        onEdit = {
                                            edited = reply.body
                                            editing = reply.id
                                        }.takeIf { reply.canEdit },
                                        onDelete = { deleting = reply.id }.takeIf { reply.canDelete },
                                        editor = editorFor(reply, editing, edited, { edited = it }, state.sending, { editing = null }, onEditComment),
                                        isReply = true,
                                    )
                                }
                                if (state.canComment || comment.canMarkAnswer || comment.canUnmarkAnswer) {
                                    item(key = "actions-${comment.id}") {
                                        CommentActions(
                                            comment,
                                            canReply = state.canComment,
                                            replying = replyingTo == comment.id,
                                            onStartReply = {
                                                if (replyingTo != comment.id) reply = ""
                                                replyingTo = comment.id
                                            },
                                            onSetAnswer = { onSetAnswer(comment, it) },
                                            sending = state.sending,
                                        ) {
                                            Writing(
                                                key = comment.id,
                                                text = reply,
                                                onTextChange = { reply = it },
                                                placeholder = stringResource(R.string.discussion_reply_placeholder, comment.author?.login ?: stringResource(R.string.deleted_account)),
                                                sendDescription = stringResource(R.string.discussion_reply_send),
                                                busy = state.sending == comment.id,
                                                canSend = reply.isNotBlank() && state.sending == null,
                                                onSend = { onSend(reply, comment) },
                                                repo = state.repo,
                                                suggestions = suggestions,
                                                onReferenceTyped = onReferenceTyped,
                                                onSavedReplies = savedRepliesFor(comment.id),
                                            )
                                        }
                                    }
                                }
                            }
                            item(key = "end") {
                                Column(
                                    Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    when {
                                        state.readingRest -> Text(stringResource(R.string.discussion_reading_rest), style = Soft.type.secondary, color = colors.inkMuted)
                                        discussion.isPartial -> Text(stringResource(R.string.discussion_partial), style = Soft.type.secondary, color = colors.inkMuted)
                                    }
                                    if (discussion.locked) Text(stringResource(R.string.discussion_locked), style = Soft.type.secondary, color = colors.inkMuted)
                                    if (state.canComment) {
                                        Writing(
                                            key = COMMENT_FIELD,
                                            text = draft,
                                            onTextChange = { draft = it },
                                            placeholder = stringResource(R.string.discussion_comment_placeholder),
                                            sendDescription = stringResource(R.string.discussion_comment_send),
                                            busy = state.sending == DiscussionViewModel.COMMENT,
                                            canSend = draft.isNotBlank() && state.sending == null,
                                            onSend = { onSend(draft, null) },
                                            repo = state.repo,
                                            suggestions = suggestions,
                                            onReferenceTyped = onReferenceTyped,
                                            onSavedReplies = savedRepliesFor(COMMENT_FIELD),
                                        )
                                    }
                                    discussion.subscribed?.let { Subscription(it, state.isSubscribing, state.subscriptionError, onToggleSubscribed) }
                                    SoftTonalButton(stringResource(R.string.repo_open_on_forge, forge), { onOpenInBrowser(state.webUrl) })
                                }
                            }
                        }
                    }
                }
            }
            val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
            SoftStatusBarScrim(scrolled)
            SoftSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).overBottomBarOrKeyboard())
        }
    }
}

private const val SETTLE_MILLIS = 600L

private const val HOLD_LIMIT_MILLIS = 5_000L

internal fun listIndexOf(key: String, discussion: Discussion, canComment: Boolean): Int? {
    var index = if (discussion.comments.isEmpty()) 3 else 2
    discussion.comments.forEach { comment ->
        if (comment.id == key) return index
        index++
        comment.replies.forEach { reply ->
            if (reply.id == key) return index
            index++
        }
        if (canComment || comment.canMarkAnswer || comment.canUnmarkAnswer) index++
    }
    return index.takeIf { key == DiscussionViewModel.END }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CommentActions(
    comment: DiscussionComment,
    canReply: Boolean,
    replying: Boolean,
    onStartReply: () -> Unit,
    onSetAnswer: (Boolean) -> Unit,
    sending: String?,
    writing: @Composable () -> Unit,
) {
    Column(
        Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 20.dp + ReplyInset, end = 20.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (replying) writing()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canReply && !replying) SoftTonalButton(stringResource(R.string.discussion_reply), onClick = onStartReply)
            if (comment.canMarkAnswer && !comment.isAnswer) {
                SoftTonalButton(stringResource(R.string.discussion_mark_answer), onClick = { onSetAnswer(true) }, enabled = sending == null)
            }
            if (comment.canUnmarkAnswer && comment.isAnswer) {
                SoftTonalButton(stringResource(R.string.discussion_unmark_answer), onClick = { onSetAnswer(false) }, enabled = sending == null)
            }
        }
    }
}

@Composable
private fun Upvotes(upvotes: DiscussionUpvotes, onToggle: (() -> Unit)? = null) {
    val count = upvotes.count
    val said = androidx.compose.ui.res.pluralStringResource(R.plurals.discussion_upvotes, count, count)
    if (onToggle == null) {
        Box(Modifier.clearAndSetSemantics { contentDescription = said }) {
            SoftTag(stringResource(R.string.discussion_upvotes, count))
        }
        return
    }
    val colors = Soft.colors
    val label = stringResource(R.string.discussion_upvote)
    Row(
        Modifier
            .clip(SoftTokens.TagCorner)
            .toggleable(value = upvotes.given, role = Role.Checkbox, onValueChange = { onToggle() })
            .minimumInteractiveComponentSize()
            .clearAndSetSemantics {
                contentDescription = "$label, $said"
                toggleableState = androidx.compose.ui.state.ToggleableState(upvotes.given)
                role = Role.Checkbox
                onClick { onToggle(); true }
            }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            if (upvotes.given) Icons.Filled.ArrowCircleUp else Icons.Outlined.ArrowCircleUp,
            contentDescription = null,
            tint = if (upvotes.given) colors.accent else colors.inkMuted,
            modifier = Modifier.size(18.dp),
        )
        Text(
            count.toString(),
            style = Soft.type.tag.copy(fontWeight = if (upvotes.given) FontWeight.SemiBold else Soft.type.tag.fontWeight),
            color = colors.ink,
        )
    }
}

@Composable
private fun Entry(
    comment: DiscussionComment,
    context: ReadmeContext,
    nowMillis: Long,
    onOpenUser: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    onQuote: (() -> Unit)?,
    onReact: ((Reaction) -> Unit)?,
    onUpvote: (() -> Unit)? = null,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    editor: (@Composable () -> Unit)? = null,
    isReply: Boolean = false,
) {
    val line = Soft.colors.track
    val thread = if (!isReply) {
        Modifier
    } else {
        Modifier.padding(start = ReplyInset).drawBehind {
            val x = 8.dp.toPx().let { if (layoutDirection == LayoutDirection.Ltr) it else size.width - it }
            drawLine(line, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        }
    }
    val upvotes = comment.upvoteTally
    val toggle = onUpvote?.takeIf { upvotes.canGive }
    val tags: (@Composable () -> Unit)? = if (comment.isAnswer || upvotes.count > 0 || toggle != null) {
        {
            if (comment.isAnswer) SoftTag(stringResource(R.string.discussion_answer), background = Soft.colors.fields[2])
            if (upvotes.count > 0 || toggle != null) Upvotes(upvotes, toggle)
        }
    } else {
        null
    }
    Comment(
        comment.author, comment.body, comment.createdAt, comment.reactions.counts, context, nowMillis, onOpenUser, onLinkClick, thread,
        menu = CommentMenu(onQuote = onQuote, onEdit = onEdit, onDelete = onDelete, onReact = onReact),
        editor = editor,
        tags = tags,
        parted = false,
    )
}

private fun editorFor(
    comment: DiscussionComment,
    editing: String?,
    edited: String,
    onChange: (String) -> Unit,
    sending: String?,
    onCancel: () -> Unit,
    onSave: (DiscussionComment, String) -> Unit,
): (@Composable () -> Unit)? = if (editing != comment.id) {
    null
} else {
    { ThreadCommentEditor(edited, onChange, busy = sending == "edit:${comment.id}", onCancel = onCancel, onSave = { onSave(comment, edited) }) }
}

@Composable
private fun DiscussionEditor(title: String, onTitleChange: (String) -> Unit, body: String, onBodyChange: (String) -> Unit, busy: Boolean, onCancel: () -> Unit, onSave: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftTextField(value = title, onValueChange = onTitleChange, placeholder = stringResource(R.string.discussion_title_placeholder), readOnly = busy, modifier = Modifier.fillMaxWidth())
        MentionableTextField(
            value = body, onValueChange = onBodyChange, placeholder = stringResource(R.string.discussion_editing),
            maxLines = 12, readOnly = busy, modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SoftTonalButton(stringResource(R.string.cancel), onClick = onCancel, enabled = !busy)
            SoftButton(stringResource(R.string.issue_comment_save), onClick = onSave, enabled = title.isNotBlank() && !busy)
        }
    }
}

private const val COMMENT_FIELD = ""

private fun String.adding(more: String): String = trimEnd().let { if (it.isEmpty()) more else "$it\n\n$more" }

@Composable
private fun Writing(
    key: String,
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String,
    sendDescription: String,
    busy: Boolean,
    canSend: Boolean,
    onSend: () -> Unit,
    repo: RepoId,
    suggestions: ReferenceOffer,
    onReferenceTyped: (TypedReference?) -> Unit,
    onSavedReplies: (() -> Unit)?,
) {
    val marks = repo.referenceMarks
    val hoisted = rememberHoistedText(text, onTextChange)
    val field = hoisted.state
    val references = rememberReferenceWriter(field, { text, selection -> typedReferenceAt(text, selection, marks)?.copy(field = key) }, onReferenceTyped)
    DisposableEffect(Unit) { onDispose { onReferenceTyped(null) } }
    var previewing by rememberSaveable { mutableStateOf(false) }
    val showPreview = previewing && text.isNotBlank()
    Column(Modifier.fillMaxWidth().staysAboveKeyboard(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showPreview) {
            WritingPreview(text, repo)
        } else {
            SoftTextField(
                state = field,
                inputTransformation = hoisted.reporting.then(references.reporting),
                placeholder = placeholder,
                singleLine = false,
                maxLines = 8,
                readOnly = busy,
                modifier = Modifier.fillMaxWidth(),
            )
            ReferenceSuggestionList(suggestions.takeIf { it.field == key } ?: ReferenceOffer()) { picked ->
                if (references.pick(picked.number)) onReferenceTyped(null)
            }
            MentionPicker(field)
        }
        Row(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            onSavedReplies?.let { WritingAction(Icons.Outlined.BookmarkBorder, stringResource(R.string.issue_saved_replies), onClick = it) }
            if (text.isNotBlank()) PreviewToggle(showPreview) { previewing = !showPreview }
            SoftSendButton(onClick = onSend, description = sendDescription, enabled = canSend, busy = busy)
        }
    }
}

internal fun quoted(text: String): String = text.trim().lines().joinToString("\n") { "> $it".trimEnd() }
