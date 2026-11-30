package fr.arthurbrugiere.forgeline.di

import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [PublishedTrendingModule::class])
object NoPublishedTrendingModule {
    @Provides
    @CodebergTrendingUrl
    fun provideCodebergTrendingUrl(): String = ""

    @Provides
    @GitLabTrendingUrl
    fun provideGitLabTrendingUrl(): String = ""

    @Provides
    @GiteaTrendingUrl
    fun provideGiteaTrendingUrl(): String = ""
}
