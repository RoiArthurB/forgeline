package fr.arthurbrugiere.forgeline.notifications

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import fr.arthurbrugiere.forgeline.core.data.inbox.InboxRepository
import fr.arthurbrugiere.forgeline.core.data.inbox.SyncResult
import fr.arthurbrugiere.forgeline.core.data.settings.UserSettingsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import kotlinx.coroutines.flow.first

class InboxSyncWorker(
    context: Context,
    params: WorkerParameters,
    private val inbox: InboxRepository,
    private val notifier: InboxNotifier,
    private val settings: UserSettingsRepository,
) : CoroutineWorker(context, params) {
    @Suppress("unused")
    constructor(context: Context, params: WorkerParameters) : this(
        context,
        params,
        EntryPointAccessors.fromApplication<Dependencies>(context).inbox(),
        EntryPointAccessors.fromApplication<Dependencies>(context).notifier(),
        EntryPointAccessors.fromApplication<Dependencies>(context).settings(),
    )

    override suspend fun doWork(): Result = when (val result = inbox.sync(waitForFollowUps = true, onlyIfNew = true)) {
        is SyncResult.Failed -> if (result.error is ForgeError.Network) Result.retry() else Result.success()
        SyncResult.SignedOut -> Result.success()
        else -> {
            notifier.show(inbox.takeThreadsToNotify(), settings.settings.first().notificationButtons)
            Result.success()
        }
    }

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun inbox(): InboxRepository

        fun notifier(): InboxNotifier

        fun settings(): UserSettingsRepository
    }
}
