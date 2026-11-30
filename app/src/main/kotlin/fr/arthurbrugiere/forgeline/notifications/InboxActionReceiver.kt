package fr.arthurbrugiere.forgeline.notifications

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import fr.arthurbrugiere.forgeline.core.data.di.BackgroundScope
import fr.arthurbrugiere.forgeline.core.data.inbox.InboxRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.InboxAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

const val ACTION_MARK_READ = "fr.arthurbrugiere.forgeline.action.MARK_READ"
const val ACTION_MARK_DONE = "fr.arthurbrugiere.forgeline.action.MARK_DONE"
const val ACTION_UNSUBSCRIBE = "fr.arthurbrugiere.forgeline.action.UNSUBSCRIBE"
const val EXTRA_ACCOUNT_ID = "fr.arthurbrugiere.forgeline.ACCOUNT_ID"
const val EXTRA_THREAD_ID = "fr.arthurbrugiere.forgeline.THREAD_ID"

suspend fun InboxRepository.actOnNotification(action: InboxAction, accountId: String, threadId: String): ForgeResult<Unit>? {
    val run: suspend () -> ForgeResult<Unit> = when (action) {
        InboxAction.READ -> { { markRead(accountId, threadId) } }
        InboxAction.DONE -> { { markDone(accountId, threadId) } }
        InboxAction.UNSUBSCRIBE -> { { unsubscribe(accountId, threadId) } }
        InboxAction.UNREAD -> return null
    }
    hold(listOf("$accountId|$threadId"), action)
    return run()
}

fun Intent.unreadThreadOpened(context: Context): Pair<String, String>? {
    if (!getBooleanExtra(EXTRA_UNREAD, false) || !isForgelines(context)) return null
    val accountId = getStringExtra(EXTRA_ACCOUNT_ID)?.takeIf { it.isNotEmpty() } ?: return null
    val threadId = getStringExtra(EXTRA_THREAD_ID)?.takeIf { it.isNotEmpty() } ?: return null
    return accountId to threadId
}

class InboxActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = when (intent.action) {
            ACTION_MARK_READ -> InboxAction.READ
            ACTION_MARK_DONE -> InboxAction.DONE
            ACTION_UNSUBSCRIBE -> InboxAction.UNSUBSCRIBE
            else -> return
        }
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID) ?: return
        val threadId = intent.getStringExtra(EXTRA_THREAD_ID) ?: return
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_TAG, notificationId(accountId, threadId))
        val dependencies = EntryPointAccessors.fromApplication<Dependencies>(context)
        val pending = goAsync()
        dependencies.scope().launch {
            try {
                dependencies.inbox().actOnNotification(action, accountId, threadId)
            } finally {
                pending.finish()
            }
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun inbox(): InboxRepository

        @BackgroundScope
        fun scope(): CoroutineScope
    }
}
