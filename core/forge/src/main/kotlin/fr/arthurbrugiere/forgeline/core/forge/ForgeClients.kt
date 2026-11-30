package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.ForgeInstance

interface ForgeClients {
    fun repos(forge: ForgeInstance): RepoApi

    fun issues(forge: ForgeInstance): IssueApi

    fun pulls(forge: ForgeInstance): PullRequestApi

    fun repoSettings(forge: ForgeInstance): RepoSettingsApi

    fun ownerSettings(forge: ForgeInstance): OwnerSettingsApi

    fun users(forge: ForgeInstance): UserApi

    fun stars(forge: ForgeInstance): StarApi

    fun search(forge: ForgeInstance): SearchApi

    fun feed(forge: ForgeInstance): FeedApi

    fun notifications(forge: ForgeInstance): NotificationsApi

    fun auth(forge: ForgeInstance): ForgeAuthApi

    fun actions(forge: ForgeInstance): ActionsApi?

    fun trending(forge: ForgeInstance): TrendingApi?

    fun trendingMeter(forge: ForgeInstance): TrendingMeter?
}
