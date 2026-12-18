package fr.arthurbrugiere.forgeline

import android.app.Application
import androidx.work.Configuration
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import fr.arthurbrugiere.forgeline.core.data.account.AccountDataCleaner
import fr.arthurbrugiere.forgeline.core.data.collections.CollectionsBackup
import fr.arthurbrugiere.forgeline.core.data.di.BackgroundScope
import fr.arthurbrugiere.forgeline.core.model.Emoji
import fr.arthurbrugiere.forgeline.core.model.KnownForges
import fr.arthurbrugiere.forgeline.di.PictureAccess
import fr.arthurbrugiere.forgeline.di.forgeImageLoader
import fr.arthurbrugiere.forgeline.di.pictureAccessOrder
import fr.arthurbrugiere.forgeline.notifications.InboxSyncScheduler
import fr.arthurbrugiere.forgeline.signin.ForgeHosts
import fr.arthurbrugiere.forgeline.trending.TrendingMeasureScheduler
import fr.arthurbrugiere.forgeline.widget.InboxWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class ForgelineApplication : Application(), Configuration.Provider, SingletonImageLoader.Factory {
    override fun newImageLoader(context: PlatformContext): ImageLoader = forgeImageLoader(context) {
        val repository = accounts.get()
        pictureAccessOrder(repository.accounts.first(), repository.activeAccount.first(), repository.acting.first())
            .mapNotNull { account -> repository.token(account.id)?.let { PictureAccess(account.forge, it) } }
    }

    @Inject
    lateinit var accounts: Lazy<fr.arthurbrugiere.forgeline.core.data.account.AccountRepository>

    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    @Inject
    lateinit var inboxSyncScheduler: InboxSyncScheduler

    @Inject
    lateinit var forgeHosts: ForgeHosts

    @Inject
    lateinit var inboxWidget: InboxWidgetUpdater

    @Inject
    lateinit var trendingMeasureScheduler: TrendingMeasureScheduler

    @Inject
    lateinit var feedSyncScheduler: fr.arthurbrugiere.forgeline.feed.FeedSyncScheduler

    @Inject
    @BackgroundScope
    lateinit var background: CoroutineScope

    @Inject
    lateinit var accountDataCleaner: Lazy<AccountDataCleaner>

    @Inject
    lateinit var collectionsBackup: CollectionsBackup

    override fun onCreate() {
        super.onCreate()
        forgeHosts.load()
        startupWarmUps.forEach { warm -> background.launch { warm() } }
        inboxSyncScheduler.start(background)
        trendingMeasureScheduler.start(background)
        feedSyncScheduler.start(background)
        background.launch { inboxWidget.refresh() }
        background.launch { accountDataCleaner.get().sweep() }
        collectionsBackup.start(background)
    }
}

internal val startupWarmUps: List<() -> Any?> = listOf(KnownForges::readKept, Emoji::warm)
