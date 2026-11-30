package fr.arthurbrugiere.forgeline.core.data.account

import fr.arthurbrugiere.forgeline.core.data.draft.DraftStore
import fr.arthurbrugiere.forgeline.core.data.feed.FeedDao
import fr.arthurbrugiere.forgeline.core.data.feed.FeedPreviewDao
import fr.arthurbrugiere.forgeline.core.data.feed.STARRED_PREFIX
import fr.arthurbrugiere.forgeline.core.data.inbox.BaselineDao
import fr.arthurbrugiere.forgeline.core.data.inbox.DoneDao
import fr.arthurbrugiere.forgeline.core.data.inbox.InboxDao
import fr.arthurbrugiere.forgeline.core.data.inbox.KeptUnreadDao
import fr.arthurbrugiere.forgeline.core.data.issue.IssueRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoDao
import fr.arthurbrugiere.forgeline.core.data.user.UserRepository
import fr.arthurbrugiere.forgeline.core.model.Account
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

fun interface SignedOutData {
    suspend fun forget(account: Account)
}

fun interface ResponseCache {
    suspend fun clear()
}

@Singleton
class AccountDataCleaner @Inject constructor(
    private val accounts: AccountRepository,
    private val inbox: InboxDao,
    private val done: DoneDao,
    private val keptUnread: KeptUnreadDao,
    private val baselines: BaselineDao,
    private val feed: FeedDao,
    private val repos: RepoDao,
    private val previews: FeedPreviewDao,
    private val conversations: IssueRepository,
    private val users: UserRepository,
    private val drafts: DraftStore,
    private val yourRepos: fr.arthurbrugiere.forgeline.core.data.yours.YourReposDao,
    private val firstIssues: fr.arthurbrugiere.forgeline.core.data.firstissues.FirstIssuesDao,
    private val responses: ResponseCache = ResponseCache {},
) : SignedOutData {
    override suspend fun forget(account: Account) {
        sweep()
        val host = account.forge.host
        inbox.clearStates(host)
        repos.clear(host)
        previews.clear(host)
        conversations.forget(account.forge)
        users.forget(account.forge)
        if (accounts.accounts.first().none { it.forge == account.forge }) drafts.forget(account.forge)
        firstIssues.clear()
        responses.clear()
    }

    suspend fun sweep() {
        val ids = accounts.accounts.first().map { it.id }
        inbox.keepOnly(ids)
        done.keepOnly(ids)
        keptUnread.keepOnly(ids)
        keptUnread.keepReadOnly(ids)
        baselines.keepOnly(ids)
        feed.keepOnly(ids + ids.map { STARRED_PREFIX + it })
        yourRepos.keepOnly(ids)
    }
}
