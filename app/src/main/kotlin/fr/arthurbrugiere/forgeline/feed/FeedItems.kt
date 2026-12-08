package fr.arthurbrugiere.forgeline.feed

import fr.arthurbrugiere.forgeline.core.forge.FeedDetailKey
import fr.arthurbrugiere.forgeline.core.model.FeedAction
import fr.arthurbrugiere.forgeline.core.model.FeedEvent
import fr.arthurbrugiere.forgeline.core.model.FeedKind
import fr.arthurbrugiere.forgeline.core.model.FeedSource
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueAction
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.PullRequestAction
import fr.arthurbrugiere.forgeline.core.model.ReleaseRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.isHiddenBy
import java.time.Instant

data class FeedItem(
    val key: String,
    val actors: List<ForgeUser>,
    val repo: RepoId,
    val action: FeedAction,
    val createdAt: Instant,
)

fun feedItems(events: List<FeedEvent>, shown: Set<FeedKind>, hideSettled: Boolean = false, hidden: Set<FeedSource> = emptySet()): List<FeedItem> {
    val visible = events.filter { it.action.kind in shown && !it.isHiddenBy(hidden) }
    val settledAt = if (!hideSettled) emptyMap() else buildMap<Conversation, Instant> {
        visible.forEach { event -> event.settles()?.let { merge(it, event.createdAt, ::maxOf) } }
    }
    val items = LinkedHashMap<Pair<RepoId, FeedAction>, FeedItem>()
    visible.sortedByDescending { it.createdAt }.forEach { event ->
        val settled = event.opens()?.let(settledAt::get)
        if (settled != null && event.createdAt <= settled) return@forEach
        items.merge(event.repo to event.action, FeedItem(event.id, listOf(event.actor), event.repo, event.action, event.createdAt)) { first, later ->
            if (first.actors.any { it.login == event.actor.login }) first else first.copy(actors = first.actors + later.actors)
        }
    }
    return items.values.toList()
}

private data class Conversation(val repo: RepoId, val number: Int, val isPullRequest: Boolean)

private fun FeedEvent.opens(): Conversation? = when (val a = action) {
    is FeedAction.PullRequest -> Conversation(repo, a.number, true).takeIf { a.action == PullRequestAction.OPENED || a.action == PullRequestAction.REOPENED }
    is FeedAction.Issue -> Conversation(repo, a.number, false).takeIf { a.action != IssueAction.CLOSED }
    else -> null
}

private fun FeedEvent.settles(): Conversation? = when (val a = action) {
    is FeedAction.PullRequest -> Conversation(repo, a.number, true).takeIf { a.action == PullRequestAction.MERGED || a.action == PullRequestAction.CLOSED }
    is FeedAction.Issue -> Conversation(repo, a.number, false).takeIf { a.action == IssueAction.CLOSED }
    else -> null
}

val FeedItem.details: List<FeedDetailKey>
    get() = when (val a = action) {
        FeedAction.Starred, FeedAction.MadePublic, is FeedAction.Forked, is FeedAction.CreatedRepo -> listOf(FeedDetailKey.Repo(repo))
        is FeedAction.Released -> listOf(FeedDetailKey.Release(ReleaseRef(repo, a.tag)))
        is FeedAction.Issue -> listOf(FeedDetailKey.Conversation(IssueRef(repo, a.number, isPullRequest = false)))
        is FeedAction.PullRequest -> listOf(FeedDetailKey.Conversation(IssueRef(repo, a.number, isPullRequest = true)))
        is FeedAction.Reviewed -> listOf(FeedDetailKey.Conversation(IssueRef(repo, a.number, isPullRequest = true)))
        is FeedAction.Commented -> if (a.title == null) listOf(FeedDetailKey.Conversation(IssueRef(repo, a.number, a.isPullRequest))) else emptyList()
        else -> emptyList()
    }

val FeedItem.conversation: IssueRef?
    get() = (details.firstOrNull() as? FeedDetailKey.Conversation)?.ref

val FeedItem.release: ReleaseRef?
    get() = (action as? FeedAction.Released)?.let { ReleaseRef(repo, it.tag) }
