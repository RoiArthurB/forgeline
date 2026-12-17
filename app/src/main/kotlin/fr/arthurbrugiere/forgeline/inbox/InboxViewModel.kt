package fr.arthurbrugiere.forgeline.inbox

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.di.BackgroundScope
import fr.arthurbrugiere.forgeline.core.data.inbox.InboxRepository
import fr.arthurbrugiere.forgeline.core.data.inbox.SyncResult
import fr.arthurbrugiere.forgeline.core.data.settings.UserSettingsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.Hint
import fr.arthurbrugiere.forgeline.core.model.InboxAction
import fr.arthurbrugiere.forgeline.core.model.InboxCheckInterval
import fr.arthurbrugiere.forgeline.core.model.NotificationThread
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.SubjectState
import fr.arthurbrugiere.forgeline.core.model.SwipeAction
import fr.arthurbrugiere.forgeline.core.model.UndoDelay
import fr.arthurbrugiere.forgeline.core.model.UserSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class InboxFilter { UNREAD, PARTICIPATING, ALL, YOURS }

enum class InboxSection { NEEDS_YOU, OTHERS }

internal class StableOrder<K> {
    private val known = mutableListOf<K>()

    fun arrange(natural: List<K>): List<K> {
        natural.forEachIndexed { index, key ->
            if (key in known) return@forEachIndexed
            val next = natural.subList(index + 1, natural.size).firstOrNull { it in known }
            if (next == null) known += key else known.add(known.indexOf(next), key)
        }
        val present = natural.toSet()
        return known.filter { it in present }
    }
}

data class SectionGroup(val section: InboxSection, val threads: List<NotificationThread>)

data class FailedActions(val actions: Map<String, InboxAction>, val title: String?) {
    val count: Int get() = actions.size
}

data class PendingUndo(val key: String, val action: InboxAction, val serial: Long, val others: List<String> = emptyList()) {
    val keys: List<String> get() = listOf(key) + others
}

data class InboxUiState(
    val filter: InboxFilter = InboxFilter.UNREAD,
    val groups: List<SectionGroup> = emptyList(),
    val syncedAtMillis: Long? = null,
    val isRefreshing: Boolean = false,
    val error: ForgeError? = null,
    val actionFailed: FailedActions? = null,
    val backgroundChecks: Boolean = false,
    val undo: PendingUndo? = null,
    val accountTabs: List<Account> = emptyList(),
    val selectedAccountId: String? = null,
    val showForge: Boolean = false,
    val silentForges: List<ForgeInstance> = emptyList(),
    val selected: Set<String> = emptySet(),
    val hint: Hint? = null,
) {
    val threads: List<NotificationThread> get() = groups.flatMap { it.threads }

    val selectedThreads: List<NotificationThread> get() = if (selected.isEmpty()) emptyList() else threads.filter { it.key in selected }

    val finished: List<NotificationThread> get() = threads.filter { it.state in FINISHED }
}

private val FINISHED = setOf(SubjectState.MERGED, SubjectState.CLOSED, SubjectState.NOT_PLANNED)

@HiltViewModel
class InboxViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val inbox: InboxRepository,
    private val settings: UserSettingsRepository,
    accounts: AccountRepository,
    @param:BackgroundScope private val appScope: CoroutineScope,
) : ViewModel() {
    private val filter = savedState.getStateFlow(FILTER_KEY, InboxFilter.UNREAD)
    private val selectedAccount = savedState.getStateFlow<String?>(ACCOUNT_KEY, null)

    private data class Split(val tabs: List<Account>, val selected: String?, val showForge: Boolean, val silent: List<ForgeInstance>)

    private val split = combine(accounts.accounts, settings.settings, selectedAccount) { signedIn, chosen, selected ->
        val tabs = if (chosen.separateInboxPerForge && signedIn.size > 1) signedIn else emptyList()
        val shown = selected?.takeIf { id -> tabs.any { it.id == id } }
        val silent = signedIn.filter { shown == null || it.id == shown }.map { it.forge }.distinct().takeIf { forges -> forges.none { it.type.hasNotifications } }.orEmpty()
        Split(tabs, shown, signedIn.map { it.forge }.distinct().size > 1, silent)
    }
    private val status = MutableStateFlow(Status())

    private data class Status(val isRefreshing: Boolean = false, val error: ForgeError? = null, val actionFailed: FailedActions? = null)

    private val pending = MutableStateFlow<Map<String, InboxAction>>(emptyMap())
    private val timers = mutableMapOf<String, Job>()

    private val holding = mutableMapOf<String, Job>()
    private val titles = mutableMapOf<String, String>()
    private val undo = MutableStateFlow<PendingUndo?>(null)
    private var serial = 0L

    private val undoDelay = settings.settings.map { it.undoDelay }.stateIn(viewModelScope, SharingStarted.Eagerly, UndoDelay.SEC_5)

    private val placed = mutableMapOf<Pair<InboxFilter, String?>, Pair<StableOrder<Pair<ForgeInstance, String>>, StableOrder<RepoId>>>()
    private val refreshes = MutableStateFlow(0)
    private val selected = MutableStateFlow<Set<String>>(emptySet())

    val state: StateFlow<InboxUiState> = combine(
        combine(inbox.observe(), pending, refreshes) { snapshot, pending, _ -> snapshot to pending },
        filter,
        status,
        combine(settings.settings, split) { chosen, split -> chosen to split },
        combine(undo, selected) { undo, selected -> undo to selected },
    ) { (snapshot, pending), filter, status, (chosen, split), (undo, selected) ->
        val groups = snapshot.threads.applying(pending)
            .filter { filter.matches(it) && (split.selected == null || it.accountId == split.selected) }
            .bySection(placed.getOrPut(filter to split.selected) { StableOrder<Pair<ForgeInstance, String>>() to StableOrder() })
        InboxUiState(
            hint = hintFor(filter, chosen, listed = groups.isNotEmpty()),
            backgroundChecks = chosen.inboxCheckInterval != InboxCheckInterval.OFF,
            filter = filter,
            groups = groups,
            selected = if (selected.isEmpty()) selected else groups.flatMapTo(HashSet()) { group -> group.threads.map { it.key } }.intersect(selected),
            accountTabs = split.tabs,
            selectedAccountId = split.selected,
            showForge = split.showForge,
            silentForges = split.silent,
            syncedAtMillis = snapshot.syncedAtMillis,
            isRefreshing = status.isRefreshing,
            error = status.error,
            actionFailed = status.actionFailed,
            undo = undo,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InboxUiState(filter = filter.value))

    init {
        sync(force = false)
    }

    fun hintSeen(hint: Hint) {
        appScope.launch { settings.update { it.copy(hintsSeen = it.hintsSeen + hint) } }
    }

    fun selectFilter(filter: InboxFilter) {
        clearSelection()
        savedState[FILTER_KEY] = filter
    }

    fun selectAccount(accountId: String?) {
        savedState[ACCOUNT_KEY] = accountId
    }

    fun refresh() {
        placed.clear()
        refreshes.update { it + 1 }
        sync(force = true)
    }

    fun shown() {
        viewModelScope.launch { inbox.sync(force = false) }
    }

    fun opened(thread: NotificationThread) {
        if (thread.unread) viewModelScope.launch { inbox.markRead(thread.accountId, thread.id) }
    }

    fun markRead(thread: NotificationThread) = hold(listOf(thread), InboxAction.READ)

    fun markUnread(thread: NotificationThread) = hold(listOf(thread), InboxAction.UNREAD)

    fun markDone(thread: NotificationThread) = hold(listOf(thread), InboxAction.DONE)

    fun markAllDone(threads: List<NotificationThread>) = hold(threads, InboxAction.DONE)

    fun markFinishedDone() = hold(state.value.finished, InboxAction.DONE)

    fun unsubscribe(thread: NotificationThread) = hold(listOf(thread), InboxAction.UNSUBSCRIBE)

    fun toggleSelected(thread: NotificationThread) = selected.update { if (thread.key in it) it - thread.key else it + thread.key }

    fun setSelected(keys: Set<String>) {
        selected.value = keys
    }

    fun selectAll() {
        selected.value = state.value.threads.mapTo(HashSet()) { it.key }
    }

    fun clearSelection() {
        selected.value = emptySet()
    }

    fun actOnSelected(action: InboxAction) {
        val picked = state.value.selectedThreads.filter {
            when (action) {
                InboxAction.READ -> it.unread
                InboxAction.UNREAD -> !it.unread
                InboxAction.DONE, InboxAction.UNSUBSCRIBE -> true
            }
        }
        clearSelection()
        hold(picked, action)
    }

    fun undo(undo: PendingUndo) {
        val held = undo.keys.filter { timers.remove(it)?.apply { cancel() } != null }
        if (held.isEmpty()) return
        pending.update { it - held.toSet() }
        held.forEach { titles.remove(it) }
        val kept = held.mapNotNull { holding.remove(it) }
        appScope.launch {
            kept.joinAll()
            inbox.release(held)
        }
        this.undo.update { if (it == undo) null else it }
    }

    override fun onCleared() {
        timers.keys.toList().forEach { id -> timers.remove(id)?.cancel(); pending.value[id]?.let { send(id, it) } }
    }

    fun errorShown() = status.update { it.copy(error = null) }

    fun actionFailureShown() = status.update { it.copy(actionFailed = null) }

    fun retryFailed() {
        val failed = status.value.actionFailed ?: return
        status.update { it.copy(actionFailed = null) }
        pending.update { it + failed.actions }
        failed.actions.forEach { (key, action) -> send(key, action) }
    }

    private fun sync(force: Boolean) {
        status.update { it.copy(isRefreshing = true, error = null) }
        viewModelScope.launch {
            val result = inbox.sync(force)
            status.update { it.copy(isRefreshing = false, error = (result as? SyncResult.Failed)?.error) }
        }
    }

    private fun hold(threads: List<NotificationThread>, action: InboxAction) {
        val keys = threads.map { it.key }.distinct()
        if (keys.isEmpty()) return
        threads.forEach { titles[it.key] = it.title }
        val kept = appScope.launch { inbox.hold(keys, action) }
        keys.forEach { holding[it] = kept }
        val wait = undoDelay.value.millis
        if (wait == 0L) {
            pending.update { it + keys.associateWith { action } }
            keys.forEach { key -> timers.remove(key)?.cancel(); send(key, action) }
            return
        }
        val next = PendingUndo(keys.first(), action, ++serial, keys.drop(1))
        pending.update { it + keys.associateWith { action } }
        undo.value = next
        keys.forEach { key ->
            timers.remove(key)?.cancel()
            timers[key] = viewModelScope.launch {
                delay(wait)
                timers.remove(key)
                undo.update { if (it == next) null else it }
                send(key, action)
            }
        }
    }

    private fun send(key: String, action: InboxAction) {
        val accountId = key.substringBefore('|')
        val threadId = key.substringAfter('|')
        val kept = holding.remove(key)
        appScope.launch {
            kept?.join()
            val result = when (action) {
                InboxAction.READ -> inbox.markRead(accountId, threadId)
                InboxAction.UNREAD -> inbox.markUnread(accountId, threadId)
                InboxAction.DONE -> inbox.markDone(accountId, threadId)
                InboxAction.UNSUBSCRIBE -> inbox.unsubscribe(accountId, threadId)
            }
            viewModelScope.launch {
                if (key !in timers) pending.update { it - key }
                val title = titles.remove(key)
                if (result is ForgeResult.Failure) {
                    status.update { current ->
                        val earlier = current.actionFailed
                        val actions = earlier?.actions.orEmpty() + (key to action)
                        val named = if (actions.size == 1) title else null
                        current.copy(actionFailed = FailedActions(actions, named))
                    }
                    if (title != null) titles[key] = title
                }
            }
        }
    }

    private fun List<NotificationThread>.applying(pending: Map<String, InboxAction>): List<NotificationThread> =
        if (pending.isEmpty()) this else mapNotNull { thread ->
            when (pending[thread.key]) {
                null -> thread
                InboxAction.READ -> thread.copy(unread = false)
                InboxAction.UNREAD -> thread.copy(unread = true)
                InboxAction.DONE, InboxAction.UNSUBSCRIBE -> null
            }
        }

    private fun hintFor(filter: InboxFilter, chosen: UserSettings, listed: Boolean): Hint? = when (filter) {
        InboxFilter.UNREAD, InboxFilter.ALL ->
            Hint.INBOX_SWIPES.takeIf { listed && (chosen.inboxSwipeRight != SwipeAction.NONE || chosen.inboxSwipeLeft != SwipeAction.NONE) }
        InboxFilter.PARTICIPATING -> Hint.INBOX_PARTICIPATING
        InboxFilter.YOURS -> Hint.INBOX_YOURS
    }?.takeIf { it !in chosen.hintsSeen }

    private fun InboxFilter.matches(thread: NotificationThread) = when (this) {
        InboxFilter.UNREAD -> thread.unread
        InboxFilter.PARTICIPATING -> thread.isParticipating
        InboxFilter.ALL -> true
        InboxFilter.YOURS -> false
    }

    private fun List<NotificationThread>.bySection(
        placed: Pair<StableOrder<Pair<ForgeInstance, String>>, StableOrder<RepoId>>,
    ): List<SectionGroup> =
        groupBy { if (it.needsYou) InboxSection.NEEDS_YOU else InboxSection.OTHERS }
            .toSortedMap()
            .map { (section, threads) ->
                SectionGroup(
                    section,
                    if (section == InboxSection.OTHERS) {
                        val owners = threads.groupBy { it.repo.forge to it.repo.owner.lowercase() }
                        val repos = threads.groupBy { it.repo }
                        val repoOrder = placed.second.arrange(repos.keys.toList())
                        placed.first.arrange(owners.keys.toList()).flatMap { owner ->
                            repoOrder.filter { it.forge to it.owner.lowercase() == owner }.flatMap(repos::getValue)
                        }
                    } else {
                        threads
                    },
                )
            }

    companion object {
        const val UNDO_MILLIS = 5_000L
        private const val FILTER_KEY = "filter"
        private const val ACCOUNT_KEY = "account"
    }
}
