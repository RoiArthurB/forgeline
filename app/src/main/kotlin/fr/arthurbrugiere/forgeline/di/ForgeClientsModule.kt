package fr.arthurbrugiere.forgeline.di

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import fr.arthurbrugiere.forgeline.BuildConfig
import fr.arthurbrugiere.forgeline.core.forge.ActionsApi
import fr.arthurbrugiere.forgeline.core.forge.FeedApi
import fr.arthurbrugiere.forgeline.core.forge.ForgeApis
import fr.arthurbrugiere.forgeline.core.forge.ForgeAuthApi
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.IssueApi
import fr.arthurbrugiere.forgeline.core.forge.NotificationsApi
import fr.arthurbrugiere.forgeline.core.forge.PullRequestApi
import fr.arthurbrugiere.forgeline.core.forge.RepoApi
import fr.arthurbrugiere.forgeline.core.forge.RepoSettingsApi
import fr.arthurbrugiere.forgeline.core.forge.SearchApi
import fr.arthurbrugiere.forgeline.core.forge.StarApi
import fr.arthurbrugiere.forgeline.core.forge.TrendingApi
import fr.arthurbrugiere.forgeline.core.forge.TrendingMeter
import fr.arthurbrugiere.forgeline.core.forge.UserApi
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.forge.forgejo.ForgejoApis
import fr.arthurbrugiere.forgeline.forge.forgejo.ForgejoTrendingApi
import fr.arthurbrugiere.forgeline.forge.forgejo.forgejoHttpClient
import fr.arthurbrugiere.forgeline.forge.gitlab.GitLabApis
import fr.arthurbrugiere.forgeline.forge.gitlab.gitlabHttpClient
import fr.arthurbrugiere.forgeline.forge.gitlab.trending.GitLabTrendingMeter
import fr.arthurbrugiere.forgeline.forge.sourcehut.SourceHutApis
import fr.arthurbrugiere.forgeline.forge.tangled.TangledApis
import fr.arthurbrugiere.forgeline.signin.BrowserRedirects
import fr.arthurbrugiere.forgeline.signin.ForgeHosts
import fr.arthurbrugiere.forgeline.signin.ForgeProbe
import fr.arthurbrugiere.forgeline.signin.HttpForgeProbe
import fr.arthurbrugiere.forgeline.signin.LoopbackRedirects
import fr.arthurbrugiere.forgeline.signin.StoredForgeHosts
import io.ktor.client.HttpClient
import okhttp3.Cache
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

@Singleton
class DefaultForgeClients @Inject constructor(
    @Forgejo private val forgejoHttp: HttpClient,
    @GitLab private val gitlabHttp: HttpClient,
    @CodebergClientId private val codebergClientId: String,
    @GitLabClientId private val gitlabClientId: String,
    @GiteaClientId private val giteaClientId: String,
    private val hosts: ForgeHosts,
    @CodebergTrendingUrl private val codebergTrendingUrl: String,
    @GitLabTrendingUrl private val gitlabTrendingUrl: String,
    @GiteaTrendingUrl private val giteaTrendingUrl: String,
    repos: RepoApi,
    issues: IssueApi,
    pulls: PullRequestApi,
    repoSettings: RepoSettingsApi,
    ownerSettings: fr.arthurbrugiere.forgeline.core.forge.OwnerSettingsApi,
    users: UserApi,
    stars: StarApi,
    search: SearchApi,
    feed: FeedApi,
    notifications: NotificationsApi,
    auth: ForgeAuthApi,
    actions: ActionsApi,
    trending: TrendingApi,
) : ForgeClients {
    private val gitHub = object : ForgeApis {
        override val repos = repos
        override val issues = issues
        override val pulls = pulls
        override val repoSettings = repoSettings
        override val ownerSettings = ownerSettings
        override val users = users
        override val stars = stars
        override val search = search
        override val feed = feed
        override val notifications = notifications
        override val auth = auth
        override val actions = actions
        override val trending = trending
        override val trendingMeter: TrendingMeter? = null
    }

    private val instances = ConcurrentHashMap<ForgeInstance, ForgeApis>()

    private val gitlabTrendingMeter = GitLabTrendingMeter(gitlabHttp)

    private fun apis(forge: ForgeInstance): ForgeApis = when (forge.type) {
        ForgeType.GITHUB -> gitHub
        ForgeType.TANGLED -> instances.getOrPut(forge) { TangledApis(forgejoHttp) }
        ForgeType.SOURCEHUT -> instances.getOrPut(forge) { SourceHutApis(forgejoHttp) }
        ForgeType.FORGEJO, ForgeType.GITEA -> instances.getOrPut(forge) {
            ForgejoApis(
                forgejoHttp, forge,
                clientId = when (forge) {
                    ForgeInstance.Codeberg -> codebergClientId
                    ForgeInstance.Gitea -> giteaClientId
                    else -> ""
                },
                trending = when (forge) {
                    ForgeInstance.Codeberg -> codebergTrendingUrl
                    ForgeInstance.Gitea -> giteaTrendingUrl
                    else -> ""
                }.takeIf { it.isNotBlank() }?.let { ForgejoTrendingApi(forgejoHttp, forge, it) },
            )
        }
        ForgeType.GITLAB -> instances.getOrPut(forge) {
            val gitlabCom = forge == ForgeInstance.GitLab
            GitLabApis(
                gitlabHttp, forge,
                clientId = { if (gitlabCom) gitlabClientId else hosts.oauthClientId(forge.host) },
                trending = gitlabTrendingUrl.takeIf { gitlabCom && it.isNotBlank() }?.let { ForgejoTrendingApi(gitlabHttp, forge, it) },
                trendingMeter = gitlabTrendingMeter.takeIf { gitlabCom },
            )
        }
    }

    override fun repos(forge: ForgeInstance) = apis(forge).repos

    override fun issues(forge: ForgeInstance) = apis(forge).issues

    override fun pulls(forge: ForgeInstance) = apis(forge).pulls

    override fun repoSettings(forge: ForgeInstance) = apis(forge).repoSettings

    override fun ownerSettings(forge: ForgeInstance) = apis(forge).ownerSettings

    override fun users(forge: ForgeInstance) = apis(forge).users

    override fun stars(forge: ForgeInstance) = apis(forge).stars

    override fun search(forge: ForgeInstance) = apis(forge).search

    override fun feed(forge: ForgeInstance) = apis(forge).feed

    override fun notifications(forge: ForgeInstance) = apis(forge).notifications

    override fun auth(forge: ForgeInstance) = apis(forge).auth

    override fun actions(forge: ForgeInstance) = apis(forge).actions

    override fun trending(forge: ForgeInstance) = apis(forge).trending

    override fun trendingMeter(forge: ForgeInstance) = apis(forge).trendingMeter
}

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CodebergClientId

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GitLabClientId

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GiteaClientId

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CodebergTrendingUrl

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GitLabTrendingUrl

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GiteaTrendingUrl

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GitHub

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class Forgejo

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GitLab

@Module
@InstallIn(SingletonComponent::class)
abstract class ForgeClientsModule {
    @Binds
    abstract fun bindForgeClients(impl: DefaultForgeClients): ForgeClients

    @Binds
    abstract fun bindBrowserRedirects(impl: LoopbackRedirects): BrowserRedirects

    @Binds
    abstract fun bindForgeHosts(impl: StoredForgeHosts): ForgeHosts

    companion object {
        @Provides
        fun provideForgeProbe(@Forgejo http: HttpClient): ForgeProbe = HttpForgeProbe(http)

        @Provides
        @CodebergClientId
        fun provideCodebergClientId(): String = BuildConfig.CODEBERG_CLIENT_ID

        @Provides
        @GitLabClientId
        fun provideGitLabClientId(): String = BuildConfig.GITLAB_CLIENT_ID

        @Provides
        @GiteaClientId
        fun provideGiteaClientId(): String = BuildConfig.GITEA_CLIENT_ID
    }
}

@Module
@InstallIn(SingletonComponent::class)
object ForgeHttpModule {
    @Provides
    @Singleton
    @Forgejo
    fun provideForgejoHttpClient(cache: Cache): HttpClient = forgejoHttpClient(forgeEngine(cache))

    @Provides
    @Singleton
    @GitLab
    fun provideGitLabHttpClient(cache: Cache): HttpClient = gitlabHttpClient(forgeEngine(cache))
}

@Module
@InstallIn(SingletonComponent::class)
object PublishedTrendingModule {
    @Provides
    @CodebergTrendingUrl
    fun provideCodebergTrendingUrl(): String = BuildConfig.CODEBERG_TRENDING_URL

    @Provides
    @GitLabTrendingUrl
    fun provideGitLabTrendingUrl(): String = BuildConfig.GITLAB_TRENDING_URL

    @Provides
    @GiteaTrendingUrl
    fun provideGiteaTrendingUrl(): String = BuildConfig.GITEA_TRENDING_URL
}
