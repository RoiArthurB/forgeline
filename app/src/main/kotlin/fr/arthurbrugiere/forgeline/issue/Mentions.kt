package fr.arthurbrugiere.forgeline.issue

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.core.data.issue.IssueRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Discussion
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueDetails
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.rememberHoistedText
import fr.arthurbrugiere.forgeline.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

data class TypedMention(val start: Int, val words: String)

private const val MAX_MENTION = 40
private const val MENTIONS_SHOWN = 5

fun typedMention(text: String, cursor: Int): TypedMention? {
    if (cursor !in 1..text.length) return null
    var at = cursor - 1
    while (at >= 0 && cursor - at <= MAX_MENTION) {
        val char = text[at]
        if (char == '@') {
            val startsWord = at == 0 || text[at - 1].isWhitespace() || text[at - 1] in "(["
            return TypedMention(at, text.substring(at + 1, cursor)).takeIf { startsWord }
        }
        if (!(char.isLetterOrDigit() || char == '-' || char == '_' || char == '.')) return null
        at--
    }
    return null
}

fun TextFieldValue.typedMention(): TypedMention? = if (selection.collapsed) typedMention(text, selection.end) else null

fun TextFieldState.typedMention(): TypedMention? = TextFieldValue(text.toString(), selection).typedMention()

fun TextFieldState.writeMention(login: String): Boolean {
    val current = TextFieldValue(text.toString(), selection)
    val typed = current.typedMention() ?: return false
    val written = current.withMention(typed, login)
    edit {
        replace(0, length, written.text)
        selection = written.selection
    }
    return true
}

fun conversationPeople(issue: IssueDetails?, items: List<TimelineItem>, me: String?): List<ForgeUser> {
    val latestFirst = items.asReversed().mapNotNull {
        when (it) {
            is TimelineItem.Comment -> it.author
            is TimelineItem.Review -> it.author
            else -> null
        }
    }
    val everyone = latestFirst + listOfNotNull(issue?.author) + issue?.assignees.orEmpty()
    return everyone
        .filterNot { me != null && it.login.equals(me, ignoreCase = true) }
        .distinctBy { it.login.lowercase() }
}

fun List<ForgeUser>.mentionable(words: String): List<ForgeUser> {
    if (words.isEmpty()) return take(MENTIONS_SHOWN)
    val starting = filter { it.login.removePrefix("~").startsWith(words, ignoreCase = true) }
    val containing = filter { it !in starting && (it.login.contains(words, ignoreCase = true) || it.name?.contains(words, ignoreCase = true) == true) }
    return (starting + containing).take(MENTIONS_SHOWN)
}

fun TextFieldValue.withMention(typed: TypedMention, login: String): TextFieldValue {
    val end = selection.end.coerceIn(typed.start, text.length)
    val written = if (login.startsWith('~')) login else "@$login"
    val rest = text.substring(end)
    val space = if (rest.isEmpty() || rest[0].isLetterOrDigit()) " " else ""
    val after = typed.start + written.length + if (space.isNotEmpty() || rest.startsWith(' ')) 1 else 0
    return TextFieldValue(text.substring(0, typed.start) + written + space + rest, TextRange(after))
}

fun SessionState.loginsOn(forge: ForgeInstance): Set<String> =
    (this as? SessionState.SignedIn)?.accounts.orEmpty().filter { it.forge == forge }.mapTo(mutableSetOf()) { it.user.login }

fun discussionPeople(discussion: Discussion?): List<ForgeUser> {
    if (discussion == null) return emptyList()
    val written = discussion.comments.flatMap { comment -> listOf(comment) + comment.replies }.asReversed().mapNotNull { it.author }
    return (written + listOfNotNull(discussion.summary.author)).distinctBy { it.login.lowercase() }
}

fun mentionCandidates(conversation: List<ForgeUser>, forge: List<ForgeUser>, mine: Set<String>): List<ForgeUser> =
    (conversation + forge)
        .filterNot { person -> mine.any { it.equals(person.login, ignoreCase = true) } }
        .distinctBy { it.login.lowercase() }

class MentionPeople(private val list: suspend (RepoId) -> ForgeResult<List<ForgeUser>>) {
    @Inject
    constructor(issues: IssueRepository) : this({ issues.assignable(it) })

    constructor() : this({ ForgeResult.Success(emptyList()) })

    private val known = ConcurrentHashMap<RepoId, List<ForgeUser>>()

    suspend fun of(repo: RepoId): List<ForgeUser> {
        known[repo]?.let { return it }
        val found = (list(repo) as? ForgeResult.Success)?.value ?: return emptyList()
        known[repo] = found
        return found
    }
}

class MentionTyping(private val scope: CoroutineScope, private val people: MentionPeople, private val repo: RepoId) {
    private val _forge = MutableStateFlow(emptyList<ForgeUser>())
    val forge: StateFlow<List<ForgeUser>> = _forge.asStateFlow()

    private var asked = false

    fun ask() {
        if (asked) return
        asked = true
        scope.launch { _forge.value = people.of(repo) }
    }
}

class MentionSource(val people: List<ForgeUser>, val ask: () -> Unit)

val LocalMentionSource = compositionLocalOf { MentionSource(emptyList()) {} }

@Composable
internal fun rememberMentionSource(typing: MentionTyping, conversation: List<ForgeUser>, mine: Set<String>): MentionSource {
    val forge by typing.forge.collectAsStateWithLifecycle()
    return remember(typing, conversation, forge, mine) { MentionSource(mentionCandidates(conversation, forge, mine), typing::ask) }
}

@Composable
internal fun rememberMentionSource(typing: MentionTyping, session: SessionState, forge: ForgeInstance, conversation: List<ForgeUser> = emptyList()): MentionSource {
    val mine = remember(session, forge) { session.loginsOn(forge) }
    return rememberMentionSource(typing, conversation, mine)
}

@Composable
internal fun MentionPicker(field: TextFieldState, conversation: List<ForgeUser> = emptyList()) {
    val source = LocalMentionSource.current
    val people = remember(conversation, source.people) { mentionCandidates(conversation, source.people, emptySet()) }
    val mention = field.typedMention()
    val typing = mention != null
    LaunchedEffect(typing) { if (typing) source.ask() }
    MentionSuggestionList(remember(mention, people) { mention?.let { people.mentionable(it.words) }.orEmpty() }) { picked ->
        field.writeMention(picked.login)
    }
}

@Composable
internal fun MentionableTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    minLines: Int = 1,
    maxLines: Int = Int.MAX_VALUE,
    readOnly: Boolean = false,
    label: String? = null,
) {
    val hoisted = rememberHoistedText(value, onValueChange)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftTextField(
            state = hoisted.state,
            inputTransformation = hoisted.reporting,
            placeholder = placeholder,
            singleLine = false,
            minLines = minLines,
            maxLines = maxLines,
            readOnly = readOnly,
            label = label,
            modifier = Modifier.fillMaxWidth(),
        )
        MentionPicker(hoisted.state)
    }
}
