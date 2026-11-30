package fr.arthurbrugiere.forgeline.pull

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Commit
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.Check
import fr.arthurbrugiere.forgeline.core.model.CheckState
import fr.arthurbrugiere.forgeline.core.model.IssueDetails
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.MergeBlocker
import fr.arthurbrugiere.forgeline.core.model.MergeInfo
import fr.arthurbrugiere.forgeline.core.model.MergeMethod
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.ReviewThread
import fr.arthurbrugiere.forgeline.core.model.ReviewVerdict
import fr.arthurbrugiere.forgeline.core.model.ThreadComment
import fr.arthurbrugiere.forgeline.core.model.overall
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftCheckRow
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoiceRow
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftColors
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftConfirmSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftDangerButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.ui.message

class PullActions(
    val onOpenChanges: () -> Unit = {},
    val onOpenChangesAt: ((String) -> Unit)? = null,
    val onOpenCommits: () -> Unit = {},
    val onOpenRun: (Long) -> Unit = {},
    val onOpenCheck: (Long, String) -> Unit = { _, _ -> },
    val onOpenUrl: (String) -> Unit = {},
    val onMerge: (MergeChoice) -> Unit = {},
    val onMergeErrorShown: () -> Unit = {},
    val onCancelMergeWhenChecksPass: () -> Unit = {},
    val onUpdateBranch: () -> Unit = {},
    val onUpdateErrorShown: () -> Unit = {},
    val onRestoreBranch: () -> Unit = {},
    val onRevert: () -> Unit = {},
    val onRevertErrorShown: () -> Unit = {},
    val onReply: (ReviewThread, String) -> Unit = { _, _ -> },
    val onSetResolved: (ReviewThread, Boolean) -> Unit = { _, _ -> },
    val onEditThreadComment: (ReviewThread, ThreadComment, String) -> Unit = { _, _, _ -> },
    val onDeleteThreadComment: (ReviewThread, ThreadComment) -> Unit = { _, _ -> },
    val onToggleThreadReaction: (ReviewThread, ThreadComment, Reaction) -> Unit = { _, _, _ -> },
    val onApplySuggestion: (ReviewThread, List<String>) -> Unit = { _, _ -> },
    val onDismissReview: (Long, String) -> Unit = { _, _ -> },
    val onThreadErrorShown: () -> Unit = {},
    val onReview: (ReviewVerdict, String) -> Unit = { _, _ -> },
    val onReviewErrorShown: () -> Unit = {},
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PullRequestPanel(issue: IssueDetails, actions: PullActions, modifier: Modifier = Modifier) {
    val pr = issue.pullRequest ?: return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PanelPill(Icons.AutoMirrored.Outlined.InsertDriveFile, pluralStringResource(R.plurals.pull_files_changed, pr.changedFiles, pr.changedFiles), onClick = actions.onOpenChanges)
        PanelPill(Icons.Outlined.Commit, pluralStringResource(R.plurals.issue_pr_commits, pr.commits, pr.commits), onClick = actions.onOpenCommits)
    }
}

@Composable
fun PullRequestDecisions(issue: IssueDetails, state: PullRequestUiState, actions: PullActions, onReady: (() -> Unit)? = null, isMarkingReady: Boolean = false) {
    val pr = issue.pullRequest ?: return
    if (!state.signedIn) return
    if (issue.state != IssueState.OPEN) {
        PullRequestAfterwards(state, actions)
        return
    }
    var reviewing by rememberSaveable { mutableStateOf(false) }
    var merging by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.done) {
        reviewing = false
        merging = false
    }
    val checks = state.checks.orEmpty()
    if (reviewing) {
        ReviewSheet(state.verdicts, remarks = 0, isSending = state.isSending, error = state.reviewError, onSubmit = actions.onReview) {
            reviewing = false
            actions.onReviewErrorShown()
        }
    }
    val mergeInfo = state.mergeInfo
    if (merging && mergeInfo != null) {
        MergeSheet(mergeInfo, pr.headRef, pr.isDraft, state.isMerging, state.mergeError, checks, actions.onMerge, actions.onCancelMergeWhenChecksPass) {
            merging = false
            actions.onMergeErrorShown()
        }
    }
    SoftTonalButton(stringResource(R.string.review_start), onClick = { reviewing = true })
    if (mergeInfo?.behind == true && mergeInfo.canMerge && !mergeInfo.mergesWhenChecksPass) {
        SoftTonalButton(stringResource(if (state.isUpdating) R.string.pull_updating_branch else R.string.pull_update_branch), onClick = actions.onUpdateBranch, enabled = !state.isUpdating)
    }
    if (pr.isDraft && onReady != null) {
        SoftButton(stringResource(R.string.pull_ready_for_review), onClick = onReady, enabled = !isMarkingReady)
    } else if (mergeInfo?.canMerge == true) {
        if (mergeInfo.mergesWhenChecksPass) {
            SoftTonalButton(stringResource(R.string.merge_start_scheduled), onClick = { merging = true })
        } else if (checks.overall() in UNSETTLED || mergeInfo.blockers.isNotEmpty()) {
            SoftTonalButton(stringResource(R.string.merge_start), onClick = { merging = true })
        } else {
            SoftButton(stringResource(R.string.merge_start), onClick = { merging = true })
        }
    }
}

@Composable
private fun PullRequestAfterwards(state: PullRequestUiState, actions: PullActions) {
    val info = state.mergeInfo ?: return
    var confirming by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.reverted, state.revertError) { if (state.reverted != null || state.revertError != null) confirming = false }
    if (confirming) {
        SoftConfirmSheet(
            title = stringResource(R.string.pull_revert_title),
            body = stringResource(R.string.pull_revert_body),
            confirm = stringResource(if (state.isReverting) R.string.pull_reverting else R.string.pull_revert),
            cancel = stringResource(R.string.cancel),
            confirmEnabled = !state.isReverting,
            onConfirm = actions.onRevert,
            onDismiss = { confirming = false },
        )
    }
    if (info.deletedBranch != null) {
        SoftTonalButton(stringResource(R.string.pull_restore_branch), onClick = actions.onRestoreBranch, enabled = !state.isMerging)
    }
    if (info.canRevert) SoftTonalButton(stringResource(R.string.pull_revert), onClick = { confirming = true })
}

@Composable
fun PullRequestChecks(checks: List<Check>, actions: PullActions, modifier: Modifier = Modifier) {
    val overall = checks.overall() ?: return
    val colors = Soft.colors
    val ordered = checks.sortedBy { if (it.state == CheckState.FAILURE) -1 else it.state.ordinal }
    val (unsettled, settled) = ordered.partition { it.state in UNSETTLED }
    var showSettled by rememberSaveable { mutableStateOf(false) }
    val listed = if (showSettled || checks.size <= SETTLED_SHOWN_UP_TO) ordered else unsettled
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 8.dp).semantics { heading() },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(28.dp).background(overall.tint(colors), SoftTokens.TileCorner), contentAlignment = Alignment.Center) {
                Icon(overall.icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(checksSummary(checks), style = Soft.type.name, color = colors.ink)
        }
        listed.forEach { check -> CheckRow(check, actions) }
        if (listed.size < ordered.size) {
            Text(
                pluralStringResource(R.plurals.checks_show_settled, settled.size, settled.size),
                style = Soft.type.control,
                color = colors.inkMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SoftTokens.RowCorner)
                    .clickable(role = Role.Button) { showSettled = true }
                    .heightIn(min = 48.dp)
                    .padding(start = 48.dp, end = 8.dp, top = 14.dp, bottom = 14.dp),
            )
        }
    }
}

private const val SETTLED_SHOWN_UP_TO = 5

@Composable
private fun CheckRow(check: Check, actions: PullActions) {
    val colors = Soft.colors
    val open: (() -> Unit)? = check.runId?.let { id -> { actions.onOpenRun(id) } }
        ?: check.checkId?.let { id -> { actions.onOpenCheck(id, check.name) } }
        ?: check.url?.let { url -> { actions.onOpenUrl(url) } }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(SoftTokens.RowCorner)
            .then(if (open != null) Modifier.clickable(role = Role.Button, onClick = open) else Modifier)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp)
            .semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).background(check.state.tint(colors), SoftTokens.TileCorner), contentAlignment = Alignment.Center) {
            Icon(check.state.icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(check.name, style = Soft.type.control, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(stringResource(check.state.label), check.description).joinToString(" · "),
                style = Soft.type.meta,
                color = colors.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (open != null) Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(18.dp))
    }
}

private val UNSETTLED = setOf(CheckState.FAILURE, CheckState.PENDING)

@Composable
private fun PanelPill(icon: ImageVector, label: String, onClick: () -> Unit, tint: Color = Soft.colors.surface) {
    val colors = Soft.colors
    Row(
        Modifier
            .clip(SoftTokens.Pill)
            .background(colors.ground)
            .softPressable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp).background(tint, SoftTokens.TileCorner), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text(label, style = Soft.type.control, color = colors.ink)
    }
}

@Composable
internal fun checksSummary(checks: List<Check>): String {
    val failed = checks.count { it.state == CheckState.FAILURE }
    val pending = checks.count { it.state == CheckState.PENDING }
    return when {
        failed > 0 -> pluralStringResource(R.plurals.checks_failed, checks.size, failed, checks.size)
        pending > 0 -> pluralStringResource(R.plurals.checks_running, checks.size, pending, checks.size)
        else -> pluralStringResource(R.plurals.checks_passed, checks.size, checks.size)
    }
}

internal val CheckState.icon: ImageVector
    get() = when (this) {
        CheckState.SUCCESS -> Icons.Outlined.Check
        CheckState.FAILURE -> Icons.Outlined.Close
        CheckState.PENDING -> Icons.Outlined.Schedule
        CheckState.SKIPPED -> Icons.Outlined.Remove
    }

internal fun CheckState.tint(colors: SoftColors): Color = when (this) {
    CheckState.SUCCESS -> colors.fields[2]
    CheckState.FAILURE -> colors.fields[0]
    CheckState.PENDING -> colors.fields[1]
    CheckState.SKIPPED -> colors.surface
}

internal val CheckState.label: Int
    get() = when (this) {
        CheckState.SUCCESS -> R.string.check_passed
        CheckState.FAILURE -> R.string.check_failed
        CheckState.PENDING -> R.string.check_running
        CheckState.SKIPPED -> R.string.check_skipped
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MergeSheet(
    info: MergeInfo,
    branch: String,
    isDraft: Boolean,
    isMerging: Boolean,
    error: ForgeError?,
    checks: List<Check>,
    onMerge: (MergeChoice) -> Unit,
    onCancelWhenChecksPass: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Soft.colors
    var method by rememberSaveable { mutableStateOf(info.methods.firstOrNull() ?: MergeMethod.MERGE) }
    var deleteBranch by rememberSaveable { mutableStateOf(info.deleteBranch == true) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.ground,
        contentColor = colors.ink,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.merge_title), style = Soft.type.name, color = colors.ink, modifier = Modifier.semantics { heading() })
            val blocked = when {
                isDraft -> listOf(R.string.merge_blocked_draft)
                info.blockers.isNotEmpty() -> info.blockers.map { it.label }
                info.mergeable == false -> listOf(R.string.merge_blocked)
                info.mergeable == null -> listOf(R.string.merge_checking)
                else -> emptyList()
            }
            val standing = checks.overall()
            if (standing in UNSETTLED) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(standing!!.tint(colors)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(standing.icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(checksSummary(checks), style = Soft.type.secondary, color = colors.ink)
                }
            }
            if (blocked.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.fields[0]).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    blocked.forEach { Text(stringResource(it), style = Soft.type.secondary, color = colors.ink) }
                }
            }
            if (info.mergesWhenChecksPass) {
                Text(
                    stringResource(R.string.merge_scheduled),
                    style = Soft.type.secondary,
                    color = colors.ink,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.fields[1]).padding(14.dp),
                )
            }
            Column(Modifier.selectableGroup()) {
                info.methods.forEach { option ->
                    SoftChoiceRow(stringResource(option.label), method == option, { method = option }, summary = stringResource(option.summary))
                }
            }
            if (info.deleteBranch != null) {
                SoftCheckRow(stringResource(R.string.merge_delete_branch, branch), deleteBranch, { deleteBranch = it }, summary = stringResource(R.string.merge_delete_branch_summary))
            }
            if (error != null) {
                Text(
                    stringResource(R.string.merge_failed, (error as? ForgeError.Http)?.message ?: stringResource(error.message)),
                    style = Soft.type.secondary,
                    color = colors.accent,
                )
            }
            val canTry = !isMerging && !isDraft && info.methods.isNotEmpty()
            val enabled = canTry && info.mergeable != false && MergeBlocker.CONFLICTS !in info.blockers
            val enabledWhenChecksPass = enabled || (canTry && info.blockers.isNotEmpty() && info.blockers.all { it == MergeBlocker.CHECKS })
            val now = MergeChoice(method, deleteBranch)
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SoftTonalButton(stringResource(R.string.cancel), onDismiss)
                when {
                    info.mergesWhenChecksPass -> SoftTonalButton(stringResource(R.string.merge_unschedule), onCancelWhenChecksPass, enabled = !isMerging)
                    standing == CheckState.PENDING && info.canMergeWhenChecksPass && !isDraft -> {
                        SoftTonalButton(stringResource(R.string.merge_now), onClick = { onMerge(now) }, enabled = enabled)
                        SoftButton(stringResource(if (isMerging) R.string.merge_merging else R.string.merge_when_checks_pass), onClick = { onMerge(now.copy(whenChecksPass = true)) }, enabled = enabledWhenChecksPass)
                    }
                    standing == CheckState.FAILURE || info.blockers.isNotEmpty() ->
                        SoftDangerButton(stringResource(if (isMerging) R.string.merge_merging else R.string.merge_anyway), onClick = { onMerge(now) }, enabled = enabled)
                    else -> SoftButton(stringResource(if (isMerging) R.string.merge_merging else R.string.merge_confirm), onClick = { onMerge(now) }, enabled = enabled)
                }
            }
        }
    }
}

private val MergeBlocker.label: Int
    get() = when (this) {
        MergeBlocker.CONFLICTS -> R.string.merge_blocker_conflicts
        MergeBlocker.CHECKS -> R.string.merge_blocker_checks
        MergeBlocker.REVIEWS -> R.string.merge_blocker_reviews
        MergeBlocker.CHANGES_REQUESTED -> R.string.merge_blocker_changes_requested
        MergeBlocker.THREADS -> R.string.merge_blocker_threads
        MergeBlocker.BEHIND -> R.string.merge_blocker_behind
        MergeBlocker.OTHER -> R.string.merge_blocker_other
    }

private val MergeMethod.label: Int
    get() = when (this) {
        MergeMethod.MERGE -> R.string.merge_method_merge
        MergeMethod.SQUASH -> R.string.merge_method_squash
        MergeMethod.REBASE -> R.string.merge_method_rebase
    }

private val MergeMethod.summary: Int
    get() = when (this) {
        MergeMethod.MERGE -> R.string.merge_method_merge_summary
        MergeMethod.SQUASH -> R.string.merge_method_squash_summary
        MergeMethod.REBASE -> R.string.merge_method_rebase_summary
    }
