package fr.arthurbrugiere.forgeline.pull

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.Commit
import fr.arthurbrugiere.forgeline.core.model.DiffLine
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.LineComment
import fr.arthurbrugiere.forgeline.core.model.ReviewVerdict
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.issue.LocalMentionSource
import fr.arthurbrugiere.forgeline.issue.rememberMentionSource
import fr.arthurbrugiere.forgeline.navigation.ChangesRoute
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.ui.LocalBottomBarSpace
import fr.arthurbrugiere.forgeline.ui.SayOnce
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.relative
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import kotlinx.coroutines.launch

@Composable
fun ChangesRoute(route: ChangesRoute, session: SessionState, onBack: () -> Unit) {
    val target = route.target
    val viewModel = hiltViewModel<ChangesViewModel, ChangesViewModel.Factory>(key = "changes-$route") { it.create(target) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalMentionSource provides rememberMentionSource(viewModel.mentions, session, route.repo.forge)) {
        ChangesScreen(
            state = state,
            openAt = route.path,
            onBack = onBack,
            onRefresh = viewModel::refresh,
            onLoadMore = viewModel::loadMore,
            onErrorShown = viewModel::errorShown,
            onToggle = viewModel::toggle,
            onReveal = viewModel::reveal,
            onRevealFailedShown = viewModel::revealFailedShown,
            review = ReviewActions(
                onStartComment = viewModel::startComment,
                onCancelComment = viewModel::cancelComment,
                onAddComment = viewModel::addComment,
                onStartFileComment = viewModel::startFileComment,
                onToggleViewed = viewModel::toggleViewed,
                onRemoveComment = viewModel::removeComment,
                onEditComment = viewModel::editComment,
                onOpen = viewModel::openReview,
                onClose = viewModel::closeReview,
                onSubmit = viewModel::submitReview,
                onSentShown = viewModel::reviewSentShown,
            ),
        )
    }
}

class ReviewActions(
    val onStartComment: (String, DiffLine) -> Unit = { _, _ -> },
    val onCancelComment: () -> Unit = {},
    val onAddComment: (String, DiffLine?) -> Unit = { _, _ -> },
    val onStartFileComment: (String) -> Unit = {},
    val onToggleViewed: (String) -> Unit = {},
    val onRemoveComment: (LineComment) -> Unit = {},
    val onEditComment: (LineComment) -> Unit = {},
    val onOpen: () -> Unit = {},
    val onClose: () -> Unit = {},
    val onSubmit: (ReviewVerdict, String) -> Unit = { _, _ -> },
    val onSentShown: () -> Unit = {},
)

@Composable
fun ChangesScreen(
    state: ChangesUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onErrorShown: () -> Unit,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
    review: ReviewActions = ReviewActions(),
    openAt: String? = null,
    nowMillis: Long = rememberNow(state.commit),
    onReveal: (String, Int) -> Unit = { _, _ -> },
    onRevealFailedShown: () -> Unit = {},
) {
    val colors = Soft.colors
    val files = state.files
    val snackbar = remember { SnackbarHostState() }
    SayOnce(stringResource(R.string.changes_gap_failed).takeIf { state.revealFailed }, snackbar, onRevealFailedShown)
    val mark = colors.ink.copy(alpha = 0.16f)
    val coloring = remember(colors.isDark, mark) { DiffColoring(colors.isDark, SpanStyle(background = mark)) }
    val scope = rememberCoroutineScope()
    SayOnce(stringResource(R.string.changes_more_failed).takeIf { state.error != null && files != null }, snackbar, onErrorShown)
    SayOnce(stringResource(R.string.review_sent).takeIf { state.reviewSent }, snackbar, review.onSentShown)
    state.drafting?.let { LineRemarkSheet(it, onAdd = review.onAddComment, onDismiss = review.onCancelComment) }
    if (state.isReviewOpen) {
        ReviewSheet(state.verdicts, state.comments.size, state.isSending, state.reviewError, onSubmit = review.onSubmit, onDismiss = review.onClose)
    }
    val listState = rememberLazyListState()
    var picking by rememberSaveable { mutableStateOf(false) }
    if (picking && files != null) {
        FilesSheet(
            files,
            viewed = state.viewed,
            onPick = { path ->
                picking = false
                fileItemIndex(files, state::isExpanded, path)?.let { at -> scope.launch { listState.scrollToItem(at + 2) } }
            },
            onDismiss = { picking = false },
        )
    }
    var openedAt by rememberSaveable { mutableStateOf(openAt == null) }
    LaunchedEffect(files) {
        if (openedAt || openAt == null || files == null) return@LaunchedEffect
        val at = fileItemIndex(files, state::isExpanded, openAt) ?: return@LaunchedEffect
        openedAt = true
        listState.scrollToItem(at + 2)
    }
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = if (state.canReview) 96.dp else 24.dp),
            modifier = Modifier.fillMaxSize().sideSafeArea().padding(bottom = LocalBottomBarSpace.current),
        ) {
            item(key = "header") {
                val target = state.target
                SoftHeader(
                    title = when (target) {
                        is ChangesTarget.Pull -> stringResource(R.string.changes_title)
                        is ChangesTarget.OfCommit -> state.commit?.title ?: target.sha.take(7)
                        is ChangesTarget.Compared -> stringResource(R.string.changes_title)
                    },
                    onBack = onBack,
                    backDescription = stringResource(R.string.navigate_up),
                    actions = {
                        if (files != null && files.size > 1) {
                            SoftIconButton(onClick = { picking = true }) {
                                Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, contentDescription = stringResource(R.string.changes_files_list), tint = Soft.colors.ink)
                            }
                        }
                    },
                    content = {
                        when (target) {
                            is ChangesTarget.Pull -> Text(target.ref.label(), style = Soft.type.secondary, color = Soft.colors.inkMuted)
                            is ChangesTarget.OfCommit -> state.commit?.let { CommitFacts(it, nowMillis) }
                            is ChangesTarget.Compared -> Text("${target.base}...${target.head}", style = Soft.type.secondary, color = Soft.colors.inkMuted)
                        }
                    },
                )
            }
            when {
                files == null && state.error != null -> item(key = "error") {
                    SoftNotice(stringResource(R.string.changes_error_title), stringResource(state.error.message), action = stringResource(R.string.retry), onAction = onRefresh)
                }
                files == null -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.changes_loading), rows = 4, leadingDot = false) }
                files.isEmpty() -> item(key = "empty") { SoftNotice(stringResource(R.string.changes_empty_title), stringResource(R.string.changes_empty_body)) }
                else -> {
                    item(key = "summary") {
                        val summary = stringResource(
                            R.string.changes_summary,
                            pluralStringResource(R.plurals.issue_pr_files, files.size, files.size),
                            files.sumOf { it.file.additions },
                            files.sumOf { it.file.deletions },
                        )
                        Text(
                            if (state.nextPage != null) stringResource(R.string.changes_summary_more, summary) else summary,
                            style = Soft.type.secondary,
                            color = colors.inkMuted,
                            modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp),
                        )
                    }
                    fileDiffItems(
                        files,
                        isExpanded = state::isExpanded,
                        onToggle = onToggle,
                        onLineClick = review.onStartComment.takeIf { state.canReview },
                        onFileRemark = review.onStartFileComment.takeIf { state.canReview && state.remarksOnFiles },
                        viewed = state.viewed,
                        onToggleViewed = review.onToggleViewed.takeIf { state.canReview && state.marksFilesViewed },
                        comments = state.comments,
                        onRemoveComment = review.onRemoveComment,
                        onEditComment = review.onEditComment,
                        threads = state.threads,
                        context = DiffContext(
                            revealedLines = state::revealedLines,
                            revealing = state.revealing,
                            onReveal = onReveal,
                            coloring = coloring,
                        ),
                    )
                    if (state.nextPage != null) {
                        item(key = "more") {
                            LaunchedEffect(state.nextPage) { onLoadMore() }
                            SoftLoadingRows(stringResource(R.string.changes_loading), rows = 1, leadingDot = false)
                        }
                    }
                }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomBarSpace.current), horizontalAlignment = Alignment.CenterHorizontally) {
            SoftSnackbarHost(snackbar)
            if (state.canReview && files != null) {
                val remarks = state.comments.size
                SoftButton(
                    if (remarks == 0) stringResource(R.string.review_start) else pluralStringResource(R.plurals.review_finish, remarks, remarks),
                    onClick = review.onOpen,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                )
            }
        }
    }
}

internal fun IssueRef.label(): String = "${repo.fullName}${if (repo.forge.type.numbersMergeRequestsApart && isPullRequest == true) "!" else "#"}$number"

@Composable
private fun CommitFacts(commit: Commit, nowMillis: Long) {
    val colors = Soft.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CommitAvatars(commit, size = 20.dp)
            Text(commit.byline(nowMillis), style = Soft.type.secondary, color = colors.inkMuted)
        }
        commit.description?.let { Text(it, style = Soft.type.secondary.copy(fontFamily = FontFamily.Monospace), color = colors.ink) }
    }
}

@Composable
internal fun Commit.byline(nowMillis: Long): String {
    val author = author?.login ?: authorName
    val others = coAuthors.map { it.label }
    val authors = when {
        author == null || others.isEmpty() -> author
        others.size == 1 -> stringResource(R.string.commit_authors_two, author, others.single())
        else -> pluralStringResource(R.plurals.commit_authors_more, others.size, author, others.size)
    }
    return listOfNotNull(authors, date?.let { relative(it, nowMillis) }, shortSha).joinToString(" · ")
}
