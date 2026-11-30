package fr.arthurbrugiere.forgeline.core.testing

import fr.arthurbrugiere.forgeline.core.data.inbox.InboxRepository
import fr.arthurbrugiere.forgeline.core.data.inbox.InboxSnapshot
import fr.arthurbrugiere.forgeline.core.data.inbox.SyncResult
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.InboxAction
import fr.arthurbrugiere.forgeline.core.model.NotificationThread
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

class FakeInboxRepository : InboxRepository {
    val snapshot = MutableStateFlow(InboxSnapshot(emptyList(), null))
    var nextSync: SyncResult = SyncResult.NotModified
    val syncs = mutableListOf<Boolean>()
    val actions = mutableListOf<String>()
    var actionFailure: ForgeError? = null
    var toNotify: List<NotificationThread> = emptyList()

    fun set(vararg threads: NotificationThread) {
        snapshot.value = InboxSnapshot(threads.toList(), 1_000)
    }

    override fun observe(): Flow<InboxSnapshot> = snapshot

    val waitedForFollowUps = mutableListOf<Boolean>()

    val onlyIfNew = mutableListOf<Boolean>()

    override suspend fun sync(force: Boolean, waitForFollowUps: Boolean, onlyIfNew: Boolean): SyncResult {
        syncs += force
        waitedForFollowUps += waitForFollowUps
        this.onlyIfNew += onlyIfNew
        return nextSync
    }

    private fun act(name: String, id: String, apply: (List<NotificationThread>) -> List<NotificationThread>): ForgeResult<Unit> {
        held.keys.removeIf { it.substringAfter('|') == id }
        actions += "$name:$id"
        actionFailure?.let { return ForgeResult.Failure(it) }
        snapshot.update { it.copy(threads = apply(it.threads)) }
        return ForgeResult.Success(Unit)
    }

    private fun NotificationThread.isThread(accountId: String, threadId: String) = id == threadId && this.accountId == accountId

    override suspend fun markRead(accountId: String, threadId: String) =
        act("read", threadId) { list -> list.map { if (it.isThread(accountId, threadId)) it.copy(unread = false) else it } }

    override suspend fun markUnread(accountId: String, threadId: String) =
        act("unread", threadId) { list -> list.map { if (it.isThread(accountId, threadId)) it.copy(unread = true) else it } }

    override suspend fun markDone(accountId: String, threadId: String) =
        act("done", threadId) { list -> list.filterNot { it.isThread(accountId, threadId) } }

    override suspend fun unsubscribe(accountId: String, threadId: String) =
        act("unsubscribe", threadId) { list -> list.filterNot { it.isThread(accountId, threadId) } }

    val held = java.util.concurrent.ConcurrentHashMap<String, InboxAction>()

    override suspend fun hold(keys: List<String>, action: InboxAction) {
        keys.forEach { held[it] = action }
    }

    override suspend fun release(keys: List<String>) {
        keys.forEach { held.remove(it) }
    }

    override suspend fun takeThreadsToNotify(): List<NotificationThread> = toNotify.also { toNotify = emptyList() }
}
