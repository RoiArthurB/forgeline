package fr.arthurbrugiere.forgeline.issue

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.SavedReply
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSendButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.Markdown
import fr.arthurbrugiere.forgeline.ui.conversationContext
import fr.arthurbrugiere.forgeline.ui.label
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.relative
import fr.arthurbrugiere.forgeline.ui.staysAboveKeyboard

val LocalCommentingAs = staticCompositionLocalOf<String?> { null }

@Composable
internal fun Composer(
    state: IssueUiState,
    canComment: Boolean,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onToggleOpen: () -> Unit,
    onSignIn: () -> Unit,
    onCancelEdit: () -> Unit = {},
    onPickPicture: () -> Unit = {},
    inPlace: Boolean = false,
    suggestions: ReferenceOffer = ReferenceOffer(),
    onReferenceTyped: (TypedReference?) -> Unit = {},
    decisions: @Composable () -> Unit = {},
    onToggleSubscribed: () -> Unit = {},
    onSavedReplies: () -> Unit = {},
    onUseSavedReply: (SavedReply) -> Unit = {},
) {
    val colors = Soft.colors
    val forge = state.ref.repo.forge.displayName
    var pickingReply by rememberSaveable { mutableStateOf(false) }
    if (pickingReply) {
        SavedRepliesSheet(state.savedReplies, forge, onRetry = onSavedReplies, onPick = { reply ->
            pickingReply = false
            onUseSavedReply(reply)
        }, onDismiss = { pickingReply = false })
    }
    val isEditing = state.editing != null
    val focus = remember { FocusRequester() }
    if (inPlace) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(
        (if (inPlace) Modifier.fillMaxWidth() else Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp))
            .staysAboveKeyboard(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!canComment) {
            Text(stringResource(R.string.issue_comment_sign_in, forge), style = Soft.type.body, color = colors.inkMuted)
            SoftTonalButton(stringResource(R.string.sign_in), onSignIn)
            return@Column
        }
        if (state.issue?.isLocked == true && state.access < RepoAccess.WRITE) {
            Text(stringResource(R.string.issue_comment_locked), style = Soft.type.body, color = colors.inkMuted)
            return@Column
        }
        if (isEditing) {
            Text(stringResource(R.string.issue_comment_editing), style = Soft.type.secondary, color = colors.inkMuted, modifier = Modifier.semantics { heading() })
        }
        var field by remember { mutableStateOf(TextFieldValue(state.draft, TextRange(state.draft.length))) }
        LaunchedEffect(state.draftPlaced) {
            if (field.text != state.draft) field = TextFieldValue(state.draft, TextRange(state.draft.length))
        }
        val marks = state.ref.repo.referenceMarks
        var previewing by rememberSaveable { mutableStateOf(false) }
        val showPreview = previewing && state.draft.isNotBlank()
        if (showPreview) {
            WritingPreview(state.draft, state.ref.repo)
            state.commentError?.let { error ->
                Text(
                    commentErrorText(error, forge),
                    style = Soft.type.secondary,
                    color = colors.accent,
                    modifier = Modifier.padding(start = 20.dp),
                )
            }
        } else SoftTextField(
            value = if (field.text == state.draft) field else field.copy(text = state.draft),
            onValueChange = { written ->
                val changed = written.text != state.draft
                field = written
                if (changed) onDraftChange(written.text)
                onReferenceTyped(written.typedReference(marks))
            },
            placeholder = LocalCommentingAs.current?.let { stringResource(R.string.issue_comment_placeholder_as, fr.arthurbrugiere.forgeline.ui.handleOf(it)) }
                ?: stringResource(R.string.issue_comment_placeholder),
            error = state.commentError?.let { error ->
                commentErrorText(error, forge)
            },
            singleLine = false,
            minLines = 2,
            maxLines = 12,
            readOnly = state.isCommenting,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            background = colors.raised,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
        )
        if (!showPreview) {
            ReferenceSuggestionList(suggestions.takeIf { it.field.isEmpty() } ?: ReferenceOffer()) { picked ->
                val typed = field.typedReference(marks) ?: return@ReferenceSuggestionList
                field = field.withReference(typed, picked.number)
                onDraftChange(field.text)
                onReferenceTyped(null)
            }
            val people = remember(state.issue, state.items, state.me) { conversationPeople(state.issue, state.items, state.me) }
            val mention = field.typedMention()
            MentionSuggestionList(remember(mention, people) { mention?.let { people.mentionable(it.words) }.orEmpty() }) { picked ->
                val typed = field.typedMention() ?: return@MentionSuggestionList
                field = field.withMention(typed, picked.login)
                onDraftChange(field.text)
            }
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val issue = state.issue
            if (state.canAttach) {
                WritingAction(
                    Icons.Outlined.Image,
                    stringResource(if (state.isAttaching) R.string.issue_attaching else R.string.issue_attach),
                    busy = state.isAttaching,
                    onClick = onPickPicture,
                )
            }
            if (state.offersSavedReplies && canComment) {
                WritingAction(Icons.Outlined.BookmarkBorder, stringResource(R.string.issue_saved_replies), busy = false) {
                    onSavedReplies()
                    pickingReply = true
                }
            }
            if (state.draft.isNotBlank()) PreviewToggle(showPreview) { previewing = !showPreview }
            if (isEditing) SoftTonalButton(stringResource(R.string.cancel), onCancelEdit, enabled = !state.isCommenting)
            if (!isEditing) decisions()
            if (!isEditing && state.canChangeState && issue != null && issue.state != IssueState.MERGED) {
                val isOpen = issue.state == IssueState.OPEN
                val isPullRequest = issue.pullRequest != null
                SoftTonalButton(
                    stringResource(
                        when {
                            state.isChangingState -> if (isOpen) R.string.issue_closing else R.string.issue_reopening
                            isOpen -> if (isPullRequest) R.string.issue_close_pull else R.string.issue_close
                            else -> if (isPullRequest) R.string.issue_reopen_pull else R.string.issue_reopen
                        },
                    ),
                    onToggleOpen,
                    enabled = !state.isChangingState,
                )
            }
            if (isEditing) {
                SoftButton(
                    stringResource(if (state.isCommenting) R.string.issue_comment_saving else R.string.issue_comment_save),
                    onSend,
                    enabled = state.draft.isNotBlank() && !state.isCommenting,
                )
            } else {
                SoftSendButton(
                    onClick = onSend,
                    description = stringResource(if (state.isCommenting) R.string.issue_comment_sending else R.string.issue_comment_send),
                    enabled = state.draft.isNotBlank() && !state.isCommenting,
                    busy = state.isCommenting,
                )
            }
        }
        state.stateError?.let { error ->
            Text(
                when {
                    error == ForgeError.Unauthorized -> stringResource(R.string.issue_state_error_expired, forge)
                    error is ForgeError.Http && (error.status == 403 || error.status == 404) -> stringResource(R.string.issue_state_error_refused)
                    error == ForgeError.Network -> stringResource(R.string.issue_state_error_offline)
                    else -> stringResource(R.string.issue_state_error)
                },
                style = Soft.type.secondary,
                color = colors.accent,
            )
        }
        val subscribed = state.subscribed
        if (subscribed != null && !isEditing) Subscription(subscribed, state.isSubscribing, state.subscriptionError, onToggleSubscribed)
    }
}

@Composable
internal fun Subscription(subscribed: Boolean, busy: Boolean, error: ForgeError?, onToggle: () -> Unit) {
    val colors = Soft.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                if (subscribed) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsNone,
                contentDescription = null,
                tint = colors.inkMuted,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(if (subscribed) R.string.issue_subscribed else R.string.issue_not_subscribed),
                style = Soft.type.secondary,
                color = colors.inkMuted,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            SoftTonalButton(stringResource(if (subscribed) R.string.issue_unsubscribe else R.string.issue_subscribe), onToggle, enabled = !busy)
        }
        if (error != null) Text(stringResource(R.string.issue_subscription_failed), style = Soft.type.secondary, color = colors.accent)
    }
}

@Composable
private fun commentErrorText(error: ForgeError, forge: String): String = when {
    error == ForgeError.Unauthorized -> stringResource(R.string.issue_comment_error_expired, forge)
    error is ForgeError.Http && (error.status == 403 || error.status == 404) -> stringResource(R.string.issue_comment_error_refused)
    error == ForgeError.Network -> stringResource(R.string.issue_comment_error_offline)
    else -> stringResource(R.string.issue_comment_error)
}

@Composable
internal fun WritingPreview(text: String, repo: RepoId, modifier: Modifier = Modifier) {
    val context = remember(repo) { repo.conversationContext() }
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Soft.colors.surface)
            .padding(horizontal = 20.dp, vertical = 14.dp)
            .testTag(WRITING_PREVIEW_TAG),
    ) {
        Markdown(text, context, onLinkClick = {})
    }
}

const val WRITING_PREVIEW_TAG = "writing-preview"

internal fun TextFieldValue.typedReference(marks: String): TypedReference? =
    if (selection.collapsed) typedReference(text, selection.end, marks) else null

const val REFERENCE_SUGGESTIONS_TAG = "reference-suggestions"

@Composable
internal fun ReferenceField(
    key: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    marks: String,
    suggestions: ReferenceOffer,
    onReferenceTyped: (TypedReference?) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    readOnly: Boolean = false,
) {
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    fun typed(written: TextFieldValue) = if (written.selection.collapsed) typedReferenceAlone(written.text, written.selection.end, marks)?.copy(field = key) else null
    DisposableEffect(Unit) { onDispose { onReferenceTyped(null) } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftTextField(
            value = field,
            onValueChange = { written ->
                field = written
                if (written.text != value) onValueChange(written.text)
                onReferenceTyped(typed(written))
            },
            placeholder = placeholder,
            label = label,
            readOnly = readOnly,
            modifier = Modifier.fillMaxWidth(),
        )
        ReferenceSuggestionList(suggestions.takeIf { it.field == key } ?: ReferenceOffer()) { picked ->
            val typed = typed(field) ?: return@ReferenceSuggestionList
            field = field.withReference(typed, picked.number).let { it.copy(text = it.text.trimEnd(), selection = TextRange(it.text.trimEnd().length)) }
            onValueChange(field.text)
            onReferenceTyped(null)
        }
    }
}

@Composable
internal fun ReferenceSuggestionList(offer: ReferenceOffer, onPick: (IssueSummary) -> Unit) {
    if (offer.suggestions.isEmpty() && !offer.isLoading) return
    val colors = Soft.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.surface).testTag(REFERENCE_SUGGESTIONS_TAG)) {
        if (offer.isLoading) {
            val looking = stringResource(R.string.reference_looking)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 8.dp).semantics(mergeDescendants = true) { contentDescription = looking },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), color = colors.accent, trackColor = colors.track, strokeWidth = 2.dp)
                Text(looking, style = Soft.type.secondary, color = colors.inkMuted, modifier = Modifier.clearAndSetSemantics { })
            }
        }
        offer.suggestions.forEach { suggestion ->
            val mark = if (suggestion.isPullRequest) stringResource(R.string.reference_pull_request) else stringResource(R.string.reference_issue)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onPick(suggestion) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "$mark #${suggestion.number}, ${suggestion.title}" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    if (suggestion.isPullRequest) Icons.AutoMirrored.Outlined.CallMerge else Icons.Outlined.Adjust,
                    contentDescription = null,
                    tint = colors.inkMuted,
                    modifier = Modifier.size(18.dp),
                )
                Text("#${suggestion.number}", style = Soft.type.control, color = colors.ink, modifier = Modifier.clearAndSetSemantics { })
                Text(suggestion.title, style = Soft.type.secondary, color = colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).clearAndSetSemantics { })
            }
        }
    }
}

@Composable
internal fun MentionSuggestionList(people: List<ForgeUser>, onPick: (ForgeUser) -> Unit) {
    if (people.isEmpty()) return
    val colors = Soft.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(colors.surface).testTag(MENTION_SUGGESTIONS_TAG)) {
        people.forEach { person ->
            val handle = fr.arthurbrugiere.forgeline.ui.handleOf(person.login)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { onPick(person) }
                    .heightIn(min = 48.dp)
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .semantics(mergeDescendants = true) { contentDescription = listOfNotNull(handle, person.name).joinToString(", ") },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                fr.arthurbrugiere.forgeline.ui.Avatar(person.avatarUrl, person.login, size = 24.dp, placeholderColor = colors.ground, placeholderContentColor = colors.inkMuted)
                Text(handle, style = Soft.type.control, color = colors.ink, modifier = Modifier.clearAndSetSemantics { })
                person.name?.takeIf { it.isNotBlank() && !it.equals(person.login, ignoreCase = true) }?.let { name ->
                    Text(name, style = Soft.type.secondary, color = colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).clearAndSetSemantics { })
                }
            }
        }
    }
}

const val MENTION_SUGGESTIONS_TAG = "mention-suggestions"

@Composable
internal fun PreviewToggle(previewing: Boolean, onToggle: () -> Unit) {
    WritingAction(
        if (previewing) Icons.Outlined.Edit else Icons.Outlined.Visibility,
        stringResource(if (previewing) R.string.write_preview_back else R.string.write_preview),
        onClick = onToggle,
    )
}

@Composable
internal fun WritingAction(icon: ImageVector, label: String, busy: Boolean = false, onClick: () -> Unit) {
    val colors = Soft.colors
    Box(
        Modifier
            .size(48.dp)
            .clip(SoftTokens.TileCorner)
            .background(colors.surface)
            .softPressable(role = Role.Button) { if (!busy) onClick() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(20.dp), color = colors.accent, trackColor = colors.ground, strokeWidth = 2.5.dp)
        } else {
            Icon(icon, contentDescription = null, tint = colors.ink, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
internal fun SavedRepliesSheet(replies: Loadable<List<SavedReply>>, forge: String, onRetry: () -> Unit, onPick: (SavedReply) -> Unit, onDismiss: () -> Unit) {
    val colors = Soft.colors
    SoftSheet(stringResource(R.string.issue_saved_replies), onDismiss) {
        when (replies) {
            Loadable.Idle, Loadable.Loading -> SoftLoadingRows(stringResource(R.string.manage_loading), rows = 2, leadingDot = false)
            is Loadable.Failed -> SoftNotice(stringResource(R.string.manage_load_failed), stringResource(replies.error.message), action = stringResource(R.string.retry), onAction = onRetry)
            is Loadable.Loaded -> if (replies.value.isEmpty()) {
                Text(stringResource(R.string.issue_saved_replies_none, forge), style = Soft.type.body, color = colors.inkMuted, modifier = Modifier.padding(vertical = 12.dp))
            } else {
                replies.value.forEach { reply ->
                    Column(Modifier.fillMaxWidth().softPressable { onPick(reply) }.padding(vertical = 10.dp)) {
                        Text(reply.title, style = Soft.type.body, color = colors.ink)
                        Text(reply.body.lineSequence().firstOrNull().orEmpty(), style = Soft.type.meta, color = colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
