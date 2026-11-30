package fr.arthurbrugiere.forgeline.forge.tangled

import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.Reaction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

internal const val TICKET = "org.tangled.track.ticket"
internal const val COMMENT = "org.tangled.feed.comment"
internal const val REACTION = "org.tangled.feed.reaction"
internal const val LABEL_DEFINITION = "org.tangled.label.definition"
internal const val REVIEW_ROUND = "org.tangled.review.unspecced.round"

internal fun ticketUri(repoDid: String, number: Int): String = "at://$repoDid/$TICKET/$number"

@Serializable
internal data class TicketRecordJson(
    val title: TextJson? = null,
    val body: TextJson? = null,
    val state: String? = null,
    val tangledLabels: List<LabelTokenJson> = emptyList(),
    val assignees: List<String> = emptyList(),
    val targetBranch: String? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class TextJson(val text: String = "")

@Serializable
internal data class LabelTokenJson(val key: String = "")

@Serializable
internal data class LabelDefinitionJson(val name: String = "", val color: String? = null)

@Serializable
internal data class ReactionRecordJson(
    val reaction: String = "",
    @SerialName("x-tngl-editor") val editor: String? = null,
)

@Serializable
internal data class PatchRecordJson(
    val base: OidJson? = null,
    val head: OidJson? = null,
    val source: PatchSourceJson? = null,
    val createdAt: String? = null,
)

@Serializable
internal data class OidJson(val oid: String = "")

@Serializable
internal data class PatchSourceJson(val repo: String? = null, val branch: String? = null)

@Serializable
internal data class PatchListJson(val items: List<PatchItemJson> = emptyList())

@Serializable
internal data class PatchItemJson(val uri: String = "", val value: PatchRecordJson = PatchRecordJson())

internal fun ticketState(state: String?, isPullRequest: Boolean): IssueState = when (state) {
    "open", null -> IssueState.OPEN
    "merged" -> IssueState.MERGED
    "completed" -> if (isPullRequest) IssueState.MERGED else IssueState.CLOSED
    else -> IssueState.CLOSED
}

internal fun stateReason(state: String?): String? = when (state) {
    "completed" -> "completed"
    "closed" -> "not_planned"
    else -> null
}

internal val REACTION_EMOJI: Map<Reaction, String> = mapOf(
    Reaction.THUMBS_UP to "👍",
    Reaction.THUMBS_DOWN to "👎",
    Reaction.LAUGH to "😆",
    Reaction.HOORAY to "🎉",
    Reaction.CONFUSED to "🫤",
    Reaction.HEART to "❤️",
    Reaction.ROCKET to "🚀",
    Reaction.EYES to "👀",
)

internal fun reactionOf(emoji: String): Reaction? = REACTION_EMOJI.entries.firstOrNull { it.value == emoji || it.value.removeSuffix("️") == emoji }?.key

internal object Tid {
    private const val ALPHABET = "234567abcdefghijklmnopqrstuvwxyz"

    fun decode(tid: String): Long? {
        if (tid.length != 13) return null
        var value = 0L
        for (char in tid) {
            val digit = ALPHABET.indexOf(char)
            if (digit < 0) return null
            value = (value shl 5) or digit.toLong()
        }
        return value
    }

    fun encode(value: Long): String {
        val chars = CharArray(13)
        var rest = value
        for (index in 12 downTo 0) {
            chars[index] = ALPHABET[(rest and 31).toInt()]
            rest = rest ushr 5
        }
        return String(chars)
    }

    fun now(micros: Long, clockId: Int = 0): String = encode((micros shl 10) or (clockId.toLong() and 1023))
}

internal fun labelKey(name: String): String = name.trim().lowercase()
    .replace(Regex("[^a-z0-9._~-]+"), "-")
    .trim('-')
    .take(64)
