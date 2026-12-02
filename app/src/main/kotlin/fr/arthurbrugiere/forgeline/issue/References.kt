package fr.arthurbrugiere.forgeline.issue

import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.RepoId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

val RepoId.referenceMarks: String get() = if (forge.type.numbersMergeRequestsApart) "#!" else "#"

data class TypedReference(
    val start: Int,
    val mark: Char,
    val words: String,
    val field: String = "",
)

private const val MAX_TYPED = 40

fun typedReference(text: String, cursor: Int, marks: String): TypedReference? {
    if (cursor !in 0..text.length) return null
    var at = cursor - 1
    while (at >= 0 && cursor - at <= MAX_TYPED) {
        val char = text[at]
        if (char in marks) {
            val startsWord = at == 0 || text[at - 1].isWhitespace() || text[at - 1] in "(["
            val words = text.substring(at + 1, cursor)
            return TypedReference(at, char, words).takeIf { startsWord && !words.startsWith(' ') && "  " !in words }
        }
        if (!(char.isLetterOrDigit() || char == '-' || char == '_' || char == ' ')) return null
        at--
    }
    return null
}

fun typedReferenceAlone(text: String, cursor: Int, marks: String): TypedReference? {
    typedReference(text, cursor, marks)?.let { return it }
    val words = text.take(cursor)
    if (words.isBlank() || words.startsWith(' ') || words.any { it in marks || it == '/' } || cursor != text.length) return null
    return TypedReference(0, marks.first(), "").takeIf { words.length <= MAX_TYPED }?.copy(words = words)
}

fun TextFieldValue.withReference(typed: TypedReference, number: Int): TextFieldValue {
    val end = selection.end.coerceIn(typed.start, text.length)
    val written = "${typed.mark}$number"
    val rest = text.substring(end)
    val space = if (rest.isEmpty() || rest[0].isLetterOrDigit()) " " else ""
    val after = typed.start + written.length + if (space.isNotEmpty() || rest.startsWith(' ')) 1 else 0
    return TextFieldValue(text.substring(0, typed.start) + written + space + rest, TextRange(after))
}

internal class ReferenceWriter(
    private val state: TextFieldState,
    private val typed: (String, TextRange) -> TypedReference?,
    private val onReferenceTyped: (TypedReference?) -> Unit,
) {
    private var seen: Pair<String, TextRange> = state.text.toString() to state.selection
    private var placed: Pair<String, TextRange>? = null

    val reporting: InputTransformation = InputTransformation { saw(asCharSequence().toString(), selection) }

    fun pick(number: Int, trimEnd: Boolean = false): Boolean {
        val reference = typed(state.text.toString(), state.selection) ?: return false
        val written = TextFieldValue(state.text.toString(), state.selection).withReference(reference, number)
        val text = if (trimEnd) written.text.trimEnd() else written.text
        val cursor = if (trimEnd) TextRange(text.length) else written.selection
        placed = text to cursor
        seen = text to cursor
        state.edit {
            replace(0, length, text)
            selection = cursor
        }
        return true
    }

    fun saw(text: String, selection: TextRange) {
        val now = text to selection
        if (now == seen) return
        seen = now
        if (now == placed) return
        placed = null
        onReferenceTyped(typed(text, selection))
    }

    suspend fun watch() {
        snapshotFlow { state.text.toString() to state.selection }.collect { (text, selection) ->
            if (text == state.text.toString() && selection == state.selection) saw(text, selection)
        }
    }
}

@Composable
internal fun rememberReferenceWriter(
    state: TextFieldState,
    typed: (String, TextRange) -> TypedReference?,
    onReferenceTyped: (TypedReference?) -> Unit,
): ReferenceWriter {
    val latestTyped by rememberUpdatedState(typed)
    val latestOnReferenceTyped by rememberUpdatedState(onReferenceTyped)
    val writer = remember(state) { ReferenceWriter(state, { text, selection -> latestTyped(text, selection) }, { latestOnReferenceTyped(it) }) }
    LaunchedEffect(writer) { writer.watch() }
    return writer
}

fun typedReferenceAt(text: String, selection: TextRange, marks: String): TypedReference? =
    if (selection.collapsed) typedReference(text, selection.end, marks) else null

class ReferenceSuggestions(private val list: suspend (RepoId, pullRequests: Boolean, IssueQuery) -> ForgeResult<List<IssueSummary>>) {
    @Inject
    constructor(repos: RepoRepository) : this({ repo, pullRequests, query -> if (pullRequests) repos.pullRequests(repo, query) else repos.issues(repo, query) })

    constructor() : this({ _, _, _ -> ForgeResult.Success(emptyList()) })

    private val recent = java.util.concurrent.ConcurrentHashMap<Pair<RepoId, Char>, List<IssueSummary>>()

    private suspend fun both(repo: RepoId, mark: Char, query: IssueQuery): List<IssueSummary>? = coroutineScope {
        val apart = repo.forge.type.numbersMergeRequestsApart
        val issues = if (!apart || mark == '#') async { list(repo, false, query) } else null
        val pulls = if (!apart || mark == '!') async { list(repo, true, query) } else null
        val answers = listOfNotNull(issues?.await(), pulls?.await()).filterIsInstance<ForgeResult.Success<List<IssueSummary>>>()
        if (answers.isEmpty()) null else answers.flatMap { it.value }
    }

    private fun List<IssueSummary>.best() = distinctBy { it.isPullRequest to it.number }.sortedByDescending { it.number }.take(LIMIT)

    private fun List<IssueSummary>.matching(words: String) = when {
        words.isEmpty() -> this
        words.all(Char::isDigit) -> filter { it.number.toString().startsWith(words) }
        else -> filter { it.title.contains(words, ignoreCase = true) }
    }

    fun asksForge(repo: RepoId, typed: TypedReference): Boolean {
        val words = typed.words.trim()
        return recent[repo to typed.mark] == null || !(words.isEmpty() || words.all(Char::isDigit))
    }

    fun known(repo: RepoId, typed: TypedReference): List<IssueSummary> = recent[repo to typed.mark].orEmpty().matching(typed.words.trim()).best()

    suspend fun suggest(repo: RepoId, typed: TypedReference): List<IssueSummary> {
        val words = typed.words.trim()
        val listed = recent[repo to typed.mark] ?: both(repo, typed.mark, IssueQuery())?.also { recent[repo to typed.mark] = it }.orEmpty()
        if (words.isEmpty() || words.all(Char::isDigit)) return listed.matching(words).best()
        return (both(repo, typed.mark, IssueQuery(text = words)).orEmpty() + listed.matching(words)).best()
    }

    companion object {
        const val LIMIT = 5
    }
}

data class ReferenceOffer(
    val suggestions: List<IssueSummary> = emptyList(),
    val isLoading: Boolean = false,
    val field: String = "",
)

class ReferenceTyping(private val scope: CoroutineScope, private val suggestions: ReferenceSuggestions, private val repo: RepoId) {
    private val _offer = MutableStateFlow(ReferenceOffer())
    val offer: StateFlow<ReferenceOffer> = _offer.asStateFlow()

    private var asking: Job? = null
    private var typed: TypedReference? = null

    fun typed(reference: TypedReference?) {
        if (reference == typed) return
        typed = reference
        asking?.cancel()
        if (reference == null) {
            _offer.value = ReferenceOffer()
            return
        }
        val asks = suggestions.asksForge(repo, reference)
        _offer.value = ReferenceOffer(suggestions.known(repo, reference), isLoading = asks, field = reference.field)
        if (!asks) return
        asking = scope.launch {
            if (reference.words.isNotBlank()) delay(PAUSE_MILLIS)
            _offer.value = ReferenceOffer(suggestions.suggest(repo, reference), field = reference.field)
        }
    }

    companion object {
        const val PAUSE_MILLIS = 250L
    }
}
