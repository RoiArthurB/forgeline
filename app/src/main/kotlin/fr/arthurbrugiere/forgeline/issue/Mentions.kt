package fr.arthurbrugiere.forgeline.issue

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueDetails
import fr.arthurbrugiere.forgeline.core.model.TimelineItem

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
