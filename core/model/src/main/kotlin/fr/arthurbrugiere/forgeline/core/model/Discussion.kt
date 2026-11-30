package fr.arthurbrugiere.forgeline.core.model

import java.time.Instant

data class DiscussionSummary(
    val number: Int,
    val title: String,
    val author: ForgeUser?,
    val createdAt: Instant?,
    val category: String?,
    val comments: Int,
    val upvotes: Int,
    val isAnswered: Boolean?,
)

data class DiscussionReactions(
    val counts: Map<Reaction, Int> = emptyMap(),
    val given: Set<Reaction> = emptySet(),
    val canReact: Boolean = false,
) {
    fun gives(reaction: Reaction): Boolean = reaction !in given
}

data class DiscussionCategory(val id: String, val name: String, val description: String?, val isAnswerable: Boolean)

data class DiscussionUpvotes(val count: Int, val given: Boolean = false, val canGive: Boolean = false)

data class DiscussionCommentPage(val items: List<DiscussionComment>, val next: String?)

data class DiscussionPage(val items: List<DiscussionSummary>, val next: String?)

data class DiscussionComment(
    val id: String,
    val author: ForgeUser?,
    val body: String,
    val createdAt: Instant?,
    val upvotes: Int,
    val isAnswer: Boolean,
    val replies: List<DiscussionComment> = emptyList(),
    val replyCount: Int = replies.size,
    val repliesAfter: String? = null,
    val canMarkAnswer: Boolean = false,
    val canUnmarkAnswer: Boolean = false,
    val reactions: DiscussionReactions = DiscussionReactions(),
    val upvoted: Boolean = false,
    val canUpvote: Boolean = false,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
) {
    val upvoteTally: DiscussionUpvotes get() = DiscussionUpvotes(upvotes, upvoted, canUpvote)
}

data class Discussion(
    val summary: DiscussionSummary,
    val body: String,
    val comments: List<DiscussionComment>,
    val id: String? = null,
    val commentsAfter: String? = null,
    val locked: Boolean = false,
    val reactions: DiscussionReactions = DiscussionReactions(),
    val upvoted: Boolean = false,
    val canUpvote: Boolean = false,
    val canEdit: Boolean = false,
    val canDelete: Boolean = false,
    val subscribed: Boolean? = null,
) {
    val upvoteTally: DiscussionUpvotes get() = DiscussionUpvotes(summary.upvotes, upvoted, canUpvote)

    fun commentOrReply(id: String): DiscussionComment? = comments.firstNotNullOfOrNull { comment -> if (comment.id == id) comment else comment.replies.firstOrNull { it.id == id } }

    fun upvotesOf(subjectId: String): DiscussionUpvotes? = when (subjectId) {
        id -> upvoteTally
        else -> comments.firstNotNullOfOrNull { comment -> if (comment.id == subjectId) comment.upvoteTally else comment.replies.firstOrNull { it.id == subjectId }?.upvoteTally }
    }

    fun withUpvotes(subjectId: String, upvotes: DiscussionUpvotes): Discussion = if (subjectId == id) {
        copy(summary = summary.copy(upvotes = upvotes.count), upvoted = upvotes.given, canUpvote = upvotes.canGive)
    } else {
        val change = { c: DiscussionComment -> if (c.id == subjectId) c.copy(upvotes = upvotes.count, upvoted = upvotes.given, canUpvote = upvotes.canGive) else c }
        copy(comments = comments.map { comment -> change(comment).copy(replies = comment.replies.map(change)) })
    }

    fun reactionsOf(subjectId: String): DiscussionReactions? = when (subjectId) {
        id -> reactions
        else -> comments.firstNotNullOfOrNull { comment -> if (comment.id == subjectId) comment.reactions else comment.replies.firstOrNull { it.id == subjectId }?.reactions }
    }

    fun withReactions(subjectId: String, reactions: DiscussionReactions): Discussion = if (subjectId == id) {
        copy(reactions = reactions)
    } else {
        copy(
            comments = comments.map { comment ->
                if (comment.id == subjectId) {
                    comment.copy(reactions = reactions)
                } else {
                    comment.copy(replies = comment.replies.map { if (it.id == subjectId) it.copy(reactions = reactions) else it })
                }
            },
        )
    }

    val isPartial: Boolean get() = comments.size < summary.comments || comments.any { it.replies.size < it.replyCount }
}
