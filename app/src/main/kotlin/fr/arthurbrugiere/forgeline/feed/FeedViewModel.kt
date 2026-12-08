package fr.arthurbrugiere.forgeline.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.di.Computation
import fr.arthurbrugiere.forgeline.core.data.feed.FeedPreviewRepository
import fr.arthurbrugiere.forgeline.core.data.feed.FeedRepository
import fr.arthurbrugiere.forgeline.core.data.feed.FeedSnapshot
import fr.arthurbrugiere.forgeline.core.data.settings.UserSettingsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.FeedKind
import fr.arthurbrugiere.forgeline.core.model.FeedPreviews
import fr.arthurbrugiere.forgeline.core.model.FeedSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import javax.inject.Inject

data class FeedUiState(
    val items: List<FeedItem> = emptyList(),
    val syncedAtMillis: Long? = null,
    val hasMore: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: ForgeError? = null,
    val previews: FeedPreviews = FeedPreviews(),
    val leftOffBefore: String? = null,
    val showForge: Boolean = false,
)

@HiltViewModel
class FeedViewModel @Inject constructor(
    private val feed: FeedRepository,
    private val previews: FeedPreviewRepository,
    private val settings: UserSettingsRepository,
    accounts: AccountRepository,
    @param:Computation private val computation: CoroutineDispatcher,
) : ViewModel() {
    private data class Status(val isRefreshing: Boolean = false, val isLoadingMore: Boolean = false, val error: ForgeError? = null)

    private val status = MutableStateFlow(Status())

    private val readUpTo = MutableStateFlow<Instant?>(null)

    private data class Rows(val snapshot: FeedSnapshot, val items: List<FeedItem>)

    private data class Shown(val kinds: Set<FeedKind>, val hideSettled: Boolean, val hidden: Set<FeedSource>)

    private val rows = combine(feed.observe(), settings.settings.map { Shown(it.feedKinds, it.feedHideSettled, it.feedHidden) }.distinctUntilChanged()) { snapshot, shown ->
        Rows(snapshot, feedItems(snapshot.events, shown.kinds, shown.hideSettled, shown.hidden))
    }.flowOn(computation)

    val state: StateFlow<FeedUiState> = combine(
        combine(rows, readUpTo, accounts.accounts) { rows, readUpTo, signedIn -> Triple(rows, readUpTo, signedIn.map { it.forge }.distinct().size > 1) },
        status,
        previews.observe(),
    ) { (rows, readUpTo, showForge), status, previews ->
        val (snapshot, items) = rows
        FeedUiState(
            showForge = showForge,
            items = items,
            leftOffBefore = readUpTo?.let { mark -> items.indexOfFirst { it.createdAt <= mark } }?.takeIf { it > 0 }?.let { items[it].key },
            syncedAtMillis = snapshot.syncedAtMillis,
            hasMore = snapshot.hasMore,
            isRefreshing = status.isRefreshing,
            isLoadingMore = status.isLoadingMore,
            error = status.error,
            previews = previews,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FeedUiState())

    init {
        viewModelScope.launch { readUpTo.value = feed.readUpTo() }
        load(force = false)
    }

    fun readThrough(item: FeedItem) {
        viewModelScope.launch { feed.markRead(item.key, item.createdAt) }
    }

    fun refresh() = load(force = true)

    fun loadMore() {
        if (status.value.isLoadingMore) return
        status.value = status.value.copy(isLoadingMore = true, error = null)
        viewModelScope.launch {
            val shown = rows.first().items.size
            val result = feed.loadMore().takeIf { it is ForgeResult.Failure } ?: pageWhileHidden(shown)
            status.value = status.value.copy(isLoadingMore = false, error = (result as? ForgeResult.Failure)?.error)
        }
    }

    private suspend fun pageWhileHidden(shown: Int): ForgeResult<Unit> {
        repeat(MAX_HIDDEN_PAGES) {
            val (snapshot, items) = rows.first()
            if (items.size > shown || !snapshot.hasMore) return ForgeResult.Success(Unit)
            val result = feed.loadMore()
            if (result is ForgeResult.Failure) return result
        }
        return ForgeResult.Success(Unit)
    }

    fun onVisible(items: List<FeedItem>) {
        val keys = items.flatMap { it.details }.toSet()
        if (keys.isEmpty()) return
        viewModelScope.launch { previews.ensure(keys) }
    }

    fun hide(source: FeedSource) {
        viewModelScope.launch { settings.update { it.copy(feedHidden = it.feedHidden + source) } }
    }

    fun showAgain(source: FeedSource) {
        viewModelScope.launch { settings.update { it.copy(feedHidden = it.feedHidden - source) } }
    }

    fun errorShown() {
        status.value = status.value.copy(error = null)
    }

    private fun load(force: Boolean) {
        status.value = status.value.copy(isRefreshing = true, error = null)
        viewModelScope.launch {
            val result = feed.refresh(force)
            if (result is ForgeResult.Success && rows.first().let { it.items.isEmpty() && it.snapshot.hasMore }) {
                status.update { it.copy(isRefreshing = false, isLoadingMore = true) }
                val more = pageWhileHidden(0)
                status.update { it.copy(isLoadingMore = false, error = (more as? ForgeResult.Failure)?.error) }
            } else {
                status.update { it.copy(isRefreshing = false, error = (result as? ForgeResult.Failure)?.error) }
            }
        }
    }

    private companion object {
        const val MAX_HIDDEN_PAGES = 5
    }
}
