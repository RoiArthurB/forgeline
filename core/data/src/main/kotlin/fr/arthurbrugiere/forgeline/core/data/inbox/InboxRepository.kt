package fr.arthurbrugiere.forgeline.core.data.inbox

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.di.BackgroundScope
import fr.arthurbrugiere.forgeline.core.data.di.Computation
import fr.arthurbrugiere.forgeline.core.data.issue.IssueRepository
import fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository
import fr.arthurbrugiere.forgeline.core.data.settings.UserSettingsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.InboxAction
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.NotificationThread
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.SubjectState
import fr.arthurbrugiere.forgeline.core.model.SubjectType
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.time.Clock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class InboxSnapshot(val threads: List<NotificationThread>, val syncedAtMillis: Long?)

sealed interface SyncResult {
    data class Updated(val threads: List<NotificationThread>) : SyncResult

    data object NotModified : SyncResult

    data object SignedOut : SyncResult

    data class Failed(val error: ForgeError) : SyncResult
}

interface InboxRepository {
    fun observe(): Flow<InboxSnapshot>

    suspend fun sync(force: Boolean = false, waitForFollowUps: Boolean = false, onlyIfNew: Boolean = false): SyncResult

    suspend fun markRead(accountId: String, threadId: String): ForgeResult<Unit>

    suspend fun markUnread(accountId: String, threadId: String): ForgeResult<Unit>

    suspend fun markDone(accountId: String, threadId: String): ForgeResult<Unit>

    suspend fun unsubscribe(accountId: String, threadId: String): ForgeResult<Unit>

    suspend fun hold(keys: List<String>, action: InboxAction)

    suspend fun release(keys: List<String>)

    suspend fun takeThreadsToNotify(): List<NotificationThread>
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class DefaultInboxRepository @Inject constructor(
    private val dao: InboxDao,
    private val doneDao: DoneDao,
    private val keptUnreadDao: KeptUnreadDao,
    private val baselineDao: BaselineDao,
    private val heldDao: HeldActionDao,
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
    private val conversations: IssueRepository,
    private val discussions: RepoRepository,
    private val clock: Clock,
    @param:BackgroundScope private val scope: CoroutineScope,
    @param:Computation private val computation: CoroutineDispatcher,
    private val settings: UserSettingsRepository,
) : InboxRepository {
    private val syncLocks = ConcurrentHashMap<String, Mutex>()

    private fun lockOf(account: Account) = syncLocks.getOrPut(account.id) { Mutex() }

    private val followUpLock = Mutex()

    private val handledHere = ConcurrentHashMap<String, Long>()

    override fun observe(): Flow<InboxSnapshot> = accounts.accounts.flatMapLatest { signedIn ->
        if (signedIn.isEmpty()) {
            flowOf(InboxSnapshot(emptyList(), null))
        } else {
            val ids = signedIn.map { it.id }.toSet()
            combine(dao.observeAll(), dao.observeSyncs(), dao.observeStates(), doneDao.observe(), heldDao.observe()) { threads, syncs, states, done, held ->
                val byRef = states.associateBy { it.ref() }
                val doneKeys = done.mapTo(HashSet()) { it.accountId to it.threadId }
                val heldActions = held.associate { (it.accountId to it.threadId) to InboxAction.entries.firstOrNull { action -> action.name == it.action } }
                InboxSnapshot(
                    threads.filter { it.accountId in ids }
                        .filterNot { entity -> !entity.unread && (entity.accountId to entity.id) in doneKeys }
                        .mapNotNull { entity ->
                            when (heldActions[entity.accountId to entity.id]) {
                                InboxAction.DONE, InboxAction.UNSUBSCRIBE -> return@mapNotNull null
                                InboxAction.READ -> entity.copy(unread = false)
                                InboxAction.UNREAD -> entity.copy(unread = true)
                                null -> entity
                            }
                        }
                        .map { entity ->
                            val thread = entity.toModel()
                            val state = thread.stateRef?.let { byRef[it] }?.state?.let { name -> SubjectState.entries.firstOrNull { it.name == name } }
                            thread.copy(state = state)
                        },
                    syncs.filter { it.accountId in ids }.takeIf { it.size == ids.size }?.minOfOrNull { it.syncedAtMillis },
                )
            }
        }
    }.flowOn(computation)

    override suspend fun sync(force: Boolean, waitForFollowUps: Boolean, onlyIfNew: Boolean): SyncResult {
        val signedIn = accounts.accounts.first()
        if (signedIn.isEmpty()) return SyncResult.SignedOut
        sendLeftOver()
        val results = coroutineScope { signedIn.map { account -> async { syncAccount(account, force, onlyIfNew) } }.awaitAll() }
        val synced = signedIn.zip(results).filter { (_, result) -> result is SyncResult.Updated || result is SyncResult.NotModified }.map { it.first }
        if (synced.isNotEmpty()) {
            if (waitForFollowUps) followUp(synced) else scope.launch { followUp(synced) }
        }
        val updated = results.filterIsInstance<SyncResult.Updated>()
        return when {
            updated.isNotEmpty() -> SyncResult.Updated(updated.flatMap { it.threads })
            results.any { it == SyncResult.NotModified } -> SyncResult.NotModified
            else -> results.firstOrNull { it is SyncResult.Failed } ?: SyncResult.SignedOut
        }
    }

    private suspend fun prefetchConversations(account: Account, permits: Semaphore) {
        val waiting = dao.all(account.id).asSequence()
            .map { it.toModel() }
            .filter { it.needsYou }
            .sortedByDescending { it.unread }
            .mapNotNull { thread -> thread.stateRef?.let { Triple(it, thread.updatedAt, thread.type == SubjectType.DISCUSSION) } }
            .take(PREFETCHED_CONVERSATIONS)
            .toList()
        coroutineScope {
            waiting.forEach { (ref, activityAt, isDiscussion) ->
                launch {
                    permits.withPermit {
                        if (isDiscussion) discussions.prefetchDiscussion(ref.repo, ref.number, activityAt) else conversations.prefetch(ref, activityAt)
                    }
                }
            }
        }
    }

    private suspend fun followUp(synced: List<Account>) = followUpLock.withLock {
        val permits = Semaphore(PREFETCH_CONCURRENCY)
        val ahead = settings.settings.first().loadConversationsAhead
        coroutineScope {
            synced.forEach { account ->
                launch { refreshStates(account) }
                if (ahead) launch { prefetchConversations(account, permits) }
            }
        }
    }

    private suspend fun refreshStates(account: Account) {
        val token = accounts.token(account.id) ?: return
        val now = clock.millis()
        dao.pruneStates(now - STATE_KEEP_MILLIS)
        val known = dao.states().associateBy { it.ref() }
        val threads = dao.all(account.id).map { it.toModel() }
        val discussions = threads.filter { it.type == SubjectType.DISCUSSION }.mapNotNullTo(HashSet()) { it.stateRef }
        val stale = threads.mapNotNull { thread ->
            val ref = thread.stateRef ?: return@mapNotNull null
            val state = known[ref]
            val fresh = state != null && state.threadUpdatedAtMillis >= thread.updatedAt.toEpochMilli() &&
                now - state.checkedAtMillis < STATE_MAX_AGE_MILLIS
            if (fresh) null else ref to thread.updatedAt.toEpochMilli()
        }.toMap()
        if (stale.isEmpty()) return
        val api = clients.notifications(account.forge)
        val (asDiscussions, asConversations) = stale.keys.partition { it in discussions }
        val states = listOfNotNull(
            asConversations.takeIf { it.isNotEmpty() }?.let { (api.subjectStates(token, it) as? ForgeResult.Success)?.value },
            asDiscussions.takeIf { it.isNotEmpty() }?.let { (api.discussionStates(token, it) as? ForgeResult.Success)?.value },
        ).fold(emptyMap<IssueRef, SubjectState>()) { all, some -> all + some }
        if (states.isEmpty()) return
        dao.upsertStates(
            states.map { (ref, state) ->
                SubjectStateEntity(ref.repo.forge.host, ref.repo.owner, ref.repo.name, ref.number, state.name, stale.getValue(ref), now, ref.storedKind)
            },
        )
    }

    private suspend fun syncAccount(account: Account, force: Boolean, onlyIfNew: Boolean): SyncResult = lockOf(account).withLock {
        val token = accounts.token(account.id) ?: return SyncResult.SignedOut
        val state = dao.sync(account.id)
        if (!account.forge.type.hasNotifications) return nothingToSync(account, state)
        val interval = (state?.pollIntervalSeconds ?: DEFAULT_POLL_SECONDS) * 1_000L
        if (!force && state != null && clock.millis() - state.syncedAtMillis < interval) return SyncResult.NotModified
        val askedAt = clock.millis()
        when (val result = clients.notifications(account.forge).threads(token, if (onlyIfNew && !force) state?.lastModified else null)) {
            is ForgeResult.Failure -> {
                if (result.error == ForgeError.Unauthorized) accounts.markSignInEnded(account.id)
                if (result.error == ForgeError.Unsupported) nothingToSync(account, state) else SyncResult.Failed(result.error)
            }
            is ForgeResult.Success -> {
                val sync = result.value
                val threads = sync.threads?.map { listed ->
                    val thread = listed.copy(accountId = account.id, repo = listed.repo.copy(forge = account.forge))
                    val handledAt = handledHere[thread.key]
                    when {
                        !thread.unread || handledAt == null -> thread
                        handledAt > askedAt -> thread.copy(unread = false)
                        else -> thread.also { handledHere.remove(thread.key) }
                    }
                }?.let { listed ->
                    val kept = keptUnreadDao.of(account.id).toSet()
                    keptUnreadDao.prune(account.id, listed.filter { !it.unread && it.id in kept }.map { it.id })
                    listed.map { if (it.id in kept) it.copy(unread = true) else it }
                }?.let { listed ->
                    val keptRead = keptUnreadDao.readOf(account.id).associate { it.threadId to it.updatedAtMillis }
                    if (keptRead.isEmpty()) return@let listed
                    val stillRead = listed.filter { thread -> keptRead[thread.id]?.let { thread.updatedAt.toEpochMilli() <= it } == true }.map { it.id }.toSet()
                    keptUnreadDao.pruneRead(account.id, stillRead.toList())
                    listed.map { if (it.id in stillRead) it.copy(unread = false) else it }
                }?.let { listed ->
                    val doneAt = doneDao.of(account.id).associate { it.threadId to it.updatedAtMillis }
                    listed.map { thread ->
                        val done = doneAt[thread.id]
                        if (thread.unread && done != null && thread.updatedAt.toEpochMilli() <= done) thread.copy(unread = false) else thread
                    }
                }
                if (threads != null) {
                    val before = dao.all(account.id).associateBy { it.id }
                    dao.replace(account.id, threads.map { it.toEntity(account.id) })
                    if (settings.settings.first().readElsewhereIsDone) {
                        val followed = baselineDao.count(account.id) > 0
                        val done = doneDao.of(account.id).mapTo(HashSet()) { it.threadId }
                        threads.filter { !it.unread && it.id !in done && (!followed || before[it.id]?.unread != false) && !handledHere.containsKey(it.key) }
                            .forEach { doneDao.upsert(DoneEntity(account.id, it.id, it.updatedAt.toEpochMilli())) }
                        if (!followed) baselineDao.upsert(BaselineEntity(account.id))
                    }
                    doneDao.prune(account.id, threads.filterNot { it.unread }.map { it.id })
                    val now = clock.millis()
                    val known = threads.mapNotNull { thread ->
                        val ref = thread.subject ?: return@mapNotNull null
                        val state = thread.state ?: return@mapNotNull null
                        SubjectStateEntity(ref.repo.forge.host, ref.repo.owner, ref.repo.name, ref.number, state.name, thread.updatedAt.toEpochMilli(), now, ref.storedKind)
                    }
                    if (known.isNotEmpty()) dao.upsertStates(known)
                }
                dao.upsertSync(
                    InboxSyncEntity(
                        accountId = account.id,
                        lastModified = sync.lastModified,
                        pollIntervalSeconds = sync.pollIntervalSeconds,
                        syncedAtMillis = clock.millis(),
                        notifiedUpToMillis = state?.notifiedUpToMillis ?: threads.newestMillis(),
                    ),
                )
                if (threads == null) SyncResult.NotModified else SyncResult.Updated(threads)
            }
        }
    }

    override suspend fun markRead(accountId: String, threadId: String): ForgeResult<Unit> {
        val (account, token) = session(accountId) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        val api = clients.notifications(account.forge)
        dao.setUnread(account.id, threadId, false)
        keptUnreadDao.delete(account.id, threadId)
        handledHere["${account.id}|$threadId"] = clock.millis()
        if (!api.marksRead) dao.get(account.id, threadId)?.let { keptUnreadDao.upsertRead(KeptReadEntity(account.id, threadId, it.updatedAtMillis)) }
        return api.markRead(token, threadId)
            .also { if (it is ForgeResult.Failure) dao.setUnread(account.id, threadId, true) }
            .also { answered(account.id, threadId) }
    }

    override suspend fun markUnread(accountId: String, threadId: String): ForgeResult<Unit> {
        val (account, token) = session(accountId) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        dao.setUnread(account.id, threadId, true)
        keptUnreadDao.upsert(KeptUnreadEntity(account.id, threadId))
        keptUnreadDao.deleteRead(account.id, threadId)
        handledHere.remove("${account.id}|$threadId")
        return clients.notifications(account.forge).markUnread(token, threadId).also {
            if (it is ForgeResult.Failure) {
                dao.setUnread(account.id, threadId, false)
                keptUnreadDao.delete(account.id, threadId)
            }
            answered(account.id, threadId)
        }
    }

    override suspend fun markDone(accountId: String, threadId: String): ForgeResult<Unit> {
        val (account, token) = session(accountId) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        val api = clients.notifications(account.forge)
        val removed = dao.get(account.id, threadId)
        handledHere["${account.id}|$threadId"] = clock.millis()
        if (removed != null) doneDao.upsert(DoneEntity(account.id, threadId, removed.updatedAtMillis))
        if (api.supportsDone) dao.delete(account.id, threadId)
        val result = api.markDone(token, threadId)
        if (result is ForgeResult.Failure) {
            if (api.supportsDone && removed != null) dao.insert(listOf(removed))
            if (removed != null) doneDao.delete(account.id, threadId)
            answered(account.id, threadId)
            return result
        }
        keptUnreadDao.delete(account.id, threadId)
        if (removed != null && !api.supportsDone) dao.setUnread(account.id, threadId, false)
        answered(account.id, threadId)
        return result
    }

    override suspend fun unsubscribe(accountId: String, threadId: String): ForgeResult<Unit> {
        val (account, token) = session(accountId) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return when (val result = clients.notifications(account.forge).unsubscribe(token, threadId)) {
            is ForgeResult.Failure -> result.also { answered(account.id, threadId) }
            is ForgeResult.Success -> markDone(accountId, threadId)
        }
    }

    private val heldHere: MutableSet<String> = ConcurrentHashMap.newKeySet()

    override suspend fun hold(keys: List<String>, action: InboxAction) {
        heldHere += keys
        val at = clock.millis()
        heldDao.upsert(keys.map { HeldActionEntity(it.substringBefore('|'), it.substringAfter('|'), action.name, at) })
    }

    override suspend fun release(keys: List<String>) {
        keys.forEach { key ->
            heldDao.delete(key.substringBefore('|'), key.substringAfter('|'))
            heldHere -= key
        }
    }

    private suspend fun answered(accountId: String, threadId: String) {
        heldDao.delete(accountId, threadId)
        heldHere -= "$accountId|$threadId"
    }

    private suspend fun sendLeftOver() = coroutineScope {
        heldDao.all().filter { heldHere.add(it.key) }.map { held ->
            async {
                val result = when (InboxAction.entries.firstOrNull { it.name == held.action }) {
                    InboxAction.READ -> markRead(held.accountId, held.threadId)
                    InboxAction.UNREAD -> markUnread(held.accountId, held.threadId)
                    InboxAction.DONE -> markDone(held.accountId, held.threadId)
                    InboxAction.UNSUBSCRIBE -> unsubscribe(held.accountId, held.threadId)
                    null -> null
                }
                if ((result as? ForgeResult.Failure)?.error == ForgeError.Network) {
                    heldDao.upsert(listOf(held))
                } else if (result == null || result is ForgeResult.Failure) {
                    heldDao.delete(held.accountId, held.threadId)
                }
                heldHere -= held.key
            }
        }.awaitAll()
    }

    override suspend fun takeThreadsToNotify(): List<NotificationThread> = accounts.accounts.first().flatMap { account ->
        val state = dao.sync(account.id) ?: return@flatMap emptyList()
        val since = state.notifiedUpToMillis ?: return@flatMap emptyList()
        val fresh = dao.all(account.id).filter { it.unread && it.updatedAtMillis > since }.map { it.toModel() }
        if (fresh.isNotEmpty()) dao.upsertSync(state.copy(notifiedUpToMillis = fresh.maxOf { it.updatedAt.toEpochMilli() }))
        fresh
    }

    private suspend fun session(accountId: String): Pair<Account, String>? {
        val account = accounts.accounts.first().firstOrNull { it.id == accountId } ?: return null
        val token = accounts.token(account.id) ?: return null
        return account to token
    }

    private fun SubjectStateEntity.ref() = IssueRef(RepoId(owner, name, ForgeInstance.of(host)), number, isPullRequest)

    private val IssueRef.storedKind: Boolean get() = repo.forge.type.numbersMergeRequestsApart && isPullRequest == true

    private suspend fun nothingToSync(account: Account, state: InboxSyncEntity?): SyncResult {
        if (state == null) {
            dao.replace(account.id, emptyList())
            dao.upsertSync(InboxSyncEntity(account.id, lastModified = null, pollIntervalSeconds = null, syncedAtMillis = clock.millis(), notifiedUpToMillis = 0L))
        } else {
            dao.upsertSync(state.copy(syncedAtMillis = clock.millis()))
        }
        return SyncResult.NotModified
    }

    private fun List<NotificationThread>?.newestMillis(): Long = this?.maxOfOrNull { it.updatedAt.toEpochMilli() } ?: 0L

    companion object {
        const val DEFAULT_POLL_SECONDS = 60

        const val STATE_MAX_AGE_MILLIS = 60 * 60 * 1_000L

        const val STATE_KEEP_MILLIS = 7 * 24 * 60 * 60 * 1_000L

        const val PREFETCHED_CONVERSATIONS = 10

        const val PREFETCH_CONCURRENCY = 6
    }
}
