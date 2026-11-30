package fr.arthurbrugiere.forgeline.core.data.feed

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.di.Computation
import fr.arthurbrugiere.forgeline.core.data.reading.ReadingMarkDao
import fr.arthurbrugiere.forgeline.core.data.reading.advance
import fr.arthurbrugiere.forgeline.core.forge.FeedPage
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.FeedAction
import fr.arthurbrugiere.forgeline.core.model.FeedEvent
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class FeedSnapshot(val events: List<FeedEvent>, val syncedAtMillis: Long?, val hasMore: Boolean)

interface FeedRepository {
    fun observe(): Flow<FeedSnapshot>

    suspend fun refresh(force: Boolean = false): ForgeResult<Unit>

    suspend fun loadMore(): ForgeResult<Unit>

    suspend fun readUpTo(): Instant?

    suspend fun markRead(itemKey: String, at: Instant)
}

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class DefaultFeedRepository @Inject constructor(
    private val dao: FeedDao,
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
    private val marks: ReadingMarkDao,
    private val clock: Clock,
    @param:Computation private val computation: CoroutineDispatcher,
) : FeedRepository {
    override suspend fun readUpTo(): Instant? = marks.get(MARK_LIST)?.position?.let(Instant::ofEpochMilli)

    override suspend fun markRead(itemKey: String, at: Instant) = marks.advance(MARK_LIST, itemKey, at.toEpochMilli(), clock.millis())

    private val locks = ConcurrentHashMap<String, Mutex>()

    private fun lockOf(account: Account) = locks.getOrPut(account.id) { Mutex() }

    private val pagingLock = Mutex()

    override fun observe(): Flow<FeedSnapshot> = accounts.accounts.flatMapLatest { signedIn ->
        if (signedIn.isEmpty()) {
            flowOf(FeedSnapshot(emptyList(), null, hasMore = false))
        } else {
            val ids = signedIn.map { it.id }.toSet()
            val starredIds = ids.map { STARRED + it }.toSet()
            combine(dao.observeAll(), dao.observeSyncs()) { events, syncs ->
                val mine = events.filter { it.accountId in ids }
                val starred = events.filter { it.accountId in starredIds }
                val states = syncs.filter { it.accountId in ids }
                val horizon = states.filter { it.nextPage != null }
                    .mapNotNull { state -> mine.filter { it.accountId == state.accountId }.minOfOrNull { it.createdAtMillis } }
                    .maxOrNull()
                val releases = HashSet<String>()
                val created = (mine + starred).filter { it.action == "created_repo" && !it.id.startsWith(NEW_REPO) }
                    .mapTo(HashSet()) { "${it.host}/${it.owner}/${it.name}".lowercase() }
                FeedSnapshot(
                    events = (mine + starred).filter { horizon == null || it.createdAtMillis >= horizon }
                        .sortedByDescending { it.createdAtMillis }
                        .mapNotNull { it.toModel() }
                        .filter { event -> (event.action as? FeedAction.Released)?.let { releases.add("${event.repo.key}#${it.tag}") } ?: true }
                        .filter { event -> !event.id.startsWith(NEW_REPO) || created.add(event.repo.key.lowercase()) },
                    syncedAtMillis = states.takeIf { it.size == ids.size }?.minOfOrNull { it.syncedAtMillis },
                    hasMore = states.any { it.nextPage != null },
                )
            }
        }
    }.flowOn(computation)

    private val refreshLock = Mutex()

    override suspend fun refresh(force: Boolean): ForgeResult<Unit> = refreshLock.withLock {
        val signedIn = accounts.accounts.first()
        if (signedIn.isEmpty()) return ForgeResult.Failure(ForgeError.Unauthorized)
        val reads = coroutineScope { signedIn.map { account -> async { read(account, force) } }.awaitAll() }
        val held = signedIn.sortedBy { it.id }.map(::lockOf).onEach { it.lock() }
        try {
            val replaced = mutableMapOf<String, List<FeedEventEntity>>()
            val added = mutableMapOf<String, List<FeedEventEntity>>()
            val syncs = mutableListOf<FeedSyncEntity>()
            reads.forEach { read -> read.into(replaced, added, syncs) }
            if (replaced.isNotEmpty() || added.isNotEmpty() || syncs.isNotEmpty()) {
                dao.commit(replaced, syncs, added, keepAfter = clock.millis() - KEEP_DAYS * DAY_MILLIS)
            }
        } finally {
            held.forEach { it.unlock() }
        }
        val results = reads.map { it.result }
        results.firstOrNull { it is ForgeResult.Success } ?: results.first()
    }

    private inner class AccountRead(
        val account: Account,
        val page: ForgeResult<FeedPage>?,
        val starred: List<FeedEventEntity>?,
        val starredAtMillis: Long,
        val joinsKept: Boolean = false,
    ) {
        val result: ForgeResult<Unit> = if (page is ForgeResult.Failure) page else ForgeResult.Success(Unit)

        suspend fun into(
            replaced: MutableMap<String, List<FeedEventEntity>>,
            added: MutableMap<String, List<FeedEventEntity>>,
            syncs: MutableList<FeedSyncEntity>,
        ) {
            (page as? ForgeResult.Success)?.value?.let { page ->
                page.events?.let { (if (joinsKept) added else replaced)[account.id] = it.map { event -> event.on(account).toEntity(account.id) } }
                val kept = dao.sync(account.id)?.nextPage
                syncs += FeedSyncEntity(
                    accountId = account.id,
                    lastModified = page.lastModified,
                    pollIntervalSeconds = page.pollIntervalSeconds,
                    syncedAtMillis = clock.millis(),
                    nextPage = when {
                        page.events == null -> kept
                        joinsKept -> kept?.let { maxOf(it, page.nextPage ?: it) }
                        else -> page.nextPage
                    },
                )
            }
            starred?.let {
                val key = STARRED + account.id
                replaced[key] = it
                syncs += FeedSyncEntity(key, lastModified = null, pollIntervalSeconds = null, syncedAtMillis = starredAtMillis, nextPage = null)
            }
        }
    }

    private suspend fun read(account: Account, force: Boolean): AccountRead = coroutineScope {
        val token = accounts.token(account.id) ?: return@coroutineScope AccountRead(account, ForgeResult.Failure(ForgeError.Unauthorized), null, 0)
        val state = dao.sync(account.id)
        val starredState = dao.sync(STARRED + account.id)
        val interval = (state?.pollIntervalSeconds ?: DEFAULT_POLL_SECONDS) * 1_000L
        val starred = async {
            if (!force && starredState != null && clock.millis() - starredState.syncedAtMillis < STARRED_INTERVAL_MILLIS) return@async null
            val since = clock.instant().minus(Duration.ofDays(STARRED_WINDOW_DAYS))
            (clients.feed(account.forge).starredActivity(token, since) as? ForgeResult.Success)?.value?.map { it.on(account).toEntity(STARRED + account.id) }
        }
        val first = if (!force && state != null && clock.millis() - state.syncedAtMillis < interval) {
            null
        } else {
            clients.feed(account.forge).receivedEvents(token, account.user.login, page = 1, ifModifiedSince = if (force) null else state?.lastModified)
        }
        if ((first as? ForgeResult.Failure)?.error == ForgeError.Unauthorized) accounts.markSignInEnded(account.id)
        val caughtUp = (first as? ForgeResult.Success)?.value?.takeIf { it.events != null }?.let { catchUp(account, token, it) }
        AccountRead(account, caughtUp?.first?.let { ForgeResult.Success(it) } ?: first, starred.await(), clock.millis(), caughtUp?.second == true)
    }

    private suspend fun catchUp(account: Account, token: String, first: FeedPage): Pair<FeedPage, Boolean> {
        val newest = dao.newest(account.id) ?: return first to false
        val events = first.events.orEmpty().toMutableList()
        var next = first.nextPage
        var read = 1
        while (events.none { it.createdAt.toEpochMilli() <= newest }) {
            val page = next ?: return first.copy(events = events, nextPage = null) to true
            if (read > CATCH_UP_PAGES) break
            val more = clients.feed(account.forge).receivedEvents(token, account.user.login, page = page)
            val value = (more as? ForgeResult.Success)?.value ?: break
            events += value.events.orEmpty()
            next = value.nextPage
            read++
        }
        val reached = events.any { it.createdAt.toEpochMilli() <= newest }
        return first.copy(events = events, nextPage = next) to reached
    }

    override suspend fun loadMore(): ForgeResult<Unit> = pagingLock.withLock {
        val signedIn = accounts.accounts.first()
        val behind = signedIn.mapNotNull { account ->
            val state = dao.sync(account.id)?.takeIf { it.nextPage != null } ?: return@mapNotNull null
            Triple(account, state, dao.oldest(account.id) ?: Long.MAX_VALUE)
        }.maxByOrNull { it.third } ?: return ForgeResult.Success(Unit)
        val (account, _, _) = behind
        lockOf(account).withLock {
            val state = dao.sync(account.id)?.takeIf { it.nextPage != null } ?: return ForgeResult.Success(Unit)
            val token = accounts.token(account.id) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
            when (val result = clients.feed(account.forge).receivedEvents(token, account.user.login, page = state.nextPage!!)) {
                is ForgeResult.Failure -> result
                is ForgeResult.Success -> {
                    dao.insert(result.value.events.orEmpty().map { it.on(account).toEntity(account.id) })
                    dao.upsertSync(state.copy(nextPage = result.value.nextPage))
                    ForgeResult.Success(Unit)
                }
            }
        }
    }

    private fun FeedEvent.on(account: Account) = copy(repo = repo.copy(forge = account.forge))

    private companion object {
        const val DEFAULT_POLL_SECONDS = 60

        const val STARRED = STARRED_PREFIX

        const val NEW_REPO = "new-repo:"
        const val STARRED_WINDOW_DAYS = 30L

        const val KEEP_DAYS = 30L
        const val DAY_MILLIS = 24 * 60 * 60_000L

        const val CATCH_UP_PAGES = 4
        const val STARRED_INTERVAL_MILLIS = 30 * 60_000L

        const val MARK_LIST = "feed"
    }
}
