package fr.arthurbrugiere.forgeline.forge.sourcehut

import fr.arthurbrugiere.forgeline.core.forge.DeviceCode
import fr.arthurbrugiere.forgeline.core.forge.DeviceTokenPoll
import fr.arthurbrugiere.forgeline.core.forge.ForgeApis
import fr.arthurbrugiere.forgeline.core.forge.ForgeAuthApi
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.TrendingApi
import fr.arthurbrugiere.forgeline.core.forge.TrendingMeter
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.forge.common.UnsupportedFeedApi
import fr.arthurbrugiere.forgeline.forge.common.UnsupportedIssueApi
import fr.arthurbrugiere.forgeline.forge.common.UnsupportedNotificationsApi
import fr.arthurbrugiere.forgeline.forge.common.UnsupportedRepoSettingsApi
import fr.arthurbrugiere.forgeline.forge.common.UnsupportedSearchApi
import fr.arthurbrugiere.forgeline.forge.common.UnsupportedStarApi
import fr.arthurbrugiere.forgeline.forge.common.forgeCall
import fr.arthurbrugiere.forgeline.forge.sourcehut.graphql.MeQuery
import io.ktor.client.HttpClient

class SourceHutApis(http: HttpClient) : ForgeApis {
    private val patchsets = SourceHutPatchsets(http)
    override val issues = SourceHutIssueApi(http, patchsets = patchsets)
    override val actions = SourceHutActionsApi(http)
    override val repos = SourceHutRepoApi(http, tickets = issues, builds = actions, patchsets = patchsets)
    override val users = SourceHutUserApi(http)
    override val auth: ForgeAuthApi = SourceHutAuthApi(http)
    override val pulls = SourceHutPullRequestApi(http, patchsets)
    override val repoSettings = UnsupportedRepoSettingsApi()
    override val ownerSettings = SourceHutOwnerSettingsApi(http)
    override val stars = UnsupportedStarApi()
    override val search = UnsupportedSearchApi()
    override val feed = UnsupportedFeedApi()
    override val notifications = UnsupportedNotificationsApi()
    override val trending: TrendingApi? = null
    override val trendingMeter: TrendingMeter? = null
}

class SourceHutAuthApi(private val httpClient: HttpClient) : ForgeAuthApi {
    override val forge: ForgeInstance = ForgeInstance.SourceHut
    override val personalAccessTokenUrl: String = "https://meta.sr.ht/oauth2/personal-token"
    override val supportsDeviceFlow: Boolean = false

    override suspend fun requestDeviceCode(): ForgeResult<DeviceCode> = ForgeResult.Failure(ForgeError.Unsupported)

    override suspend fun pollDeviceToken(deviceCode: String): ForgeResult<DeviceTokenPoll> = ForgeResult.Failure(ForgeError.Unsupported)

    override suspend fun fetchAuthenticatedUser(token: String): ForgeResult<ForgeUser> = forgeCall {
        when (val result = httpClient.srht(token, MeQuery())) {
            is ForgeResult.Failure -> result
            is ForgeResult.Success -> ForgeResult.Success(ForgeUser(result.value.me.canonicalName, null, null))
        }
    }
}
