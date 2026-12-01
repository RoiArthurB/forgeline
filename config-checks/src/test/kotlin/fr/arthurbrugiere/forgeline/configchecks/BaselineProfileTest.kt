package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class BaselineProfileTest {
    private val dir = "app/src/release/generated/baselineProfiles"

    @Test
    fun the_baseline_profile_covers_the_daily_journeys() {
        val profile = Repo.text("$dir/baseline-prof.txt")
        for (screen in listOf("inbox/InboxScreen", "feed/FeedScreen", "trending/Trending", "repo/RepoScreen", "search/SearchScreen")) {
            assertWithMessage(screen).that(profile).contains("fr/arthurbrugiere/forgeline/$screen")
        }
    }

    @Test
    fun the_baseline_profile_covers_the_design_system_every_screen_is_built_from() {
        val profile = Repo.text("$dir/baseline-prof.txt")
        for (part in listOf("core/ui/soft/SoftComponents", "ui/SoftNavigation", "you/YouScreen")) {
            assertWithMessage(part).that(profile).contains("fr/arthurbrugiere/forgeline/$part")
        }
    }

    @Test
    fun the_startup_profile_only_holds_launch_code() {
        val startup = Repo.text("$dir/startup-prof.txt")
        assertThat(startup).contains("fr/arthurbrugiere/forgeline/MainActivity")
        assertThat(startup).doesNotContain("fr/arthurbrugiere/forgeline/search/SearchScreen")
        assertThat(startup).doesNotContain("fr/arthurbrugiere/forgeline/welcome/")
        assertThat(startup.length).isLessThan(Repo.text("$dir/baseline-prof.txt").length)
    }
}
