package fr.arthurbrugiere.forgeline.di

import com.google.common.truth.Truth.assertThat
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.feed.FeedPreviewRepository
import fr.arthurbrugiere.forgeline.core.data.trending.TrendingRepository
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.inject.Inject

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class)
class SingleInstanceTest {
    @get:Rule
    val hiltRule = HiltAndroidRule(this)

    @Inject lateinit var accounts: AccountRepository

    @Inject lateinit var accountsAgain: AccountRepository

    @Inject lateinit var previews: FeedPreviewRepository

    @Inject lateinit var previewsAgain: FeedPreviewRepository

    @Inject lateinit var trending: TrendingRepository

    @Inject lateinit var trendingAgain: TrendingRepository

    @Inject lateinit var repos: fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository

    @Inject lateinit var reposAgain: fr.arthurbrugiere.forgeline.core.data.repo.RepoRepository

    @Before
    fun inject() = hiltRule.inject()

    @Test
    fun the_account_repository_and_its_refresh_lock_are_shared() {
        assertThat(accountsAgain).isSameInstanceAs(accounts)
    }

    @Test
    fun the_feed_previews_remember_what_is_being_fetched_across_screens() {
        assertThat(previewsAgain).isSameInstanceAs(previews)
    }

    @Test
    fun the_releases_a_repository_listed_are_there_for_the_release_page() {
        assertThat(reposAgain).isSameInstanceAs(repos)
    }

    @Test
    fun trending_refreshes_share_one_lock() {
        assertThat(trendingAgain).isSameInstanceAs(trending)
    }
}
