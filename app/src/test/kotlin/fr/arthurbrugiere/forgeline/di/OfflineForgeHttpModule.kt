package fr.arthurbrugiere.forgeline.di

import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import fr.arthurbrugiere.forgeline.forge.forgejo.forgejoHttpClient
import fr.arthurbrugiere.forgeline.forge.gitlab.gitlabHttpClient
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import javax.inject.Singleton

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [ForgeHttpModule::class])
object OfflineForgeHttpModule {
    @Provides
    @Singleton
    @Forgejo
    fun provideForgejoHttpClient(): HttpClient = forgejoHttpClient(down())

    @Provides
    @Singleton
    @GitLab
    fun provideGitLabHttpClient(): HttpClient = gitlabHttpClient(down())

    private fun down() = MockEngine { respondError(HttpStatusCode.ServiceUnavailable) }
}
