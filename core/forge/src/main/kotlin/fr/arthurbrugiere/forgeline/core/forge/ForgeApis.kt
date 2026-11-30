package fr.arthurbrugiere.forgeline.core.forge

interface ForgeApis {
    val repos: RepoApi
    val issues: IssueApi
    val pulls: PullRequestApi
    val repoSettings: RepoSettingsApi

    val ownerSettings: OwnerSettingsApi get() = NoOwnerSettingsApi
    val users: UserApi
    val stars: StarApi
    val search: SearchApi
    val feed: FeedApi
    val notifications: NotificationsApi
    val auth: ForgeAuthApi

    val actions: ActionsApi?

    val trending: TrendingApi?

    val trendingMeter: TrendingMeter?
}
