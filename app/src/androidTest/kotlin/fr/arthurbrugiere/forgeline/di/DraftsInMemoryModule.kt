package fr.arthurbrugiere.forgeline.di

import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import fr.arthurbrugiere.forgeline.core.data.di.DraftModule
import fr.arthurbrugiere.forgeline.core.data.draft.DraftStore
import fr.arthurbrugiere.forgeline.core.data.draft.InMemoryDraftStore
import javax.inject.Singleton

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DraftModule::class])
object DraftsInMemoryModule {
    @Provides
    @Singleton
    fun provideDraftStore(): DraftStore = InMemoryDraftStore()
}
