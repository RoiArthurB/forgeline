package fr.arthurbrugiere.forgeline.navigation

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.navigation3.runtime.NavKey
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import org.junit.Test

class AppNavigatorTest {
    private fun navigator(settled: Boolean = true): AppNavigator = AppNavigator(
        stacks = TopLevelDestination.entries.associateWith { mutableStateListOf<NavKey>(it.root) },
        currentTabState = mutableStateOf(AppNavigator.SIGNED_IN_HOME),
        settledState = mutableStateOf(settled),
    )

    @Test
    fun starts_on_the_inbox() {
        val navigator = navigator()

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.INBOX)
        assertThat(navigator.visibleBackStacks()).containsExactly(TopLevelDestination.INBOX)
    }

    @Test
    fun signed_in_settles_on_the_inbox() {
        val navigator = navigator(settled = false)

        navigator.settle(signedIn = true)

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.INBOX)
        assertThat(navigator.home).isEqualTo(TopLevelDestination.INBOX)
    }

    @Test
    fun signed_in_nowhere_settles_on_trending_and_back_returns_there() {
        val navigator = navigator(settled = false)

        navigator.settle(signedIn = false)

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.TRENDING)
        assertThat(navigator.visibleBackStacks()).containsExactly(TopLevelDestination.TRENDING)
        navigator.selectTab(TopLevelDestination.FEED)
        navigator.goBack()
        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.TRENDING)
    }

    @Test
    fun the_home_is_decided_once_so_signing_in_later_does_not_move_the_visitor() {
        val navigator = navigator(settled = false)
        navigator.settle(signedIn = false)

        navigator.settle(signedIn = true)

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.TRENDING)
        assertThat(navigator.home).isEqualTo(TopLevelDestination.TRENDING)
    }

    @Test
    fun a_link_opened_before_settling_stays_open() {
        val navigator = navigator(settled = false)
        val issue = IssueRoute("github.com", "acme", "rocket", 42)
        navigator.openLink(issue)

        navigator.settle(signedIn = false)

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.INBOX)
        assertThat(navigator.backStackOf(TopLevelDestination.INBOX)).containsExactly(InboxRoute, issue).inOrder()
    }

    @Test
    fun selecting_another_tab_keeps_the_inbox_underneath() {
        val navigator = navigator()

        navigator.selectTab(TopLevelDestination.TRENDING)

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.TRENDING)
        assertThat(navigator.visibleBackStacks())
            .containsExactly(TopLevelDestination.INBOX, TopLevelDestination.TRENDING).inOrder()
    }

    @Test
    fun navigate_pushes_onto_the_current_tab_only() {
        val navigator = navigator()
        navigator.selectTab(TopLevelDestination.YOU)

        navigator.navigate(SettingsRoute)

        assertThat(navigator.backStackOf(TopLevelDestination.YOU)).containsExactly(YouRoute, SettingsRoute).inOrder()
        assertThat(navigator.backStackOf(TopLevelDestination.INBOX)).containsExactly(InboxRoute)
    }

    @Test
    fun back_pops_within_the_tab_first() {
        val navigator = navigator()
        navigator.selectTab(TopLevelDestination.YOU)
        navigator.navigate(SettingsRoute)

        navigator.goBack()

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.YOU)
        assertThat(navigator.backStackOf(TopLevelDestination.YOU)).containsExactly(YouRoute)
    }

    @Test
    fun back_from_a_tab_root_returns_to_the_inbox() {
        val navigator = navigator()
        navigator.selectTab(TopLevelDestination.FEED)

        navigator.goBack()

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.INBOX)
    }

    @Test
    fun switching_tabs_preserves_each_tab_history() {
        val navigator = navigator()
        navigator.selectTab(TopLevelDestination.YOU)
        navigator.navigate(SettingsRoute)

        navigator.selectTab(TopLevelDestination.TRENDING)
        navigator.selectTab(TopLevelDestination.YOU)

        assertThat(navigator.backStackOf(TopLevelDestination.YOU)).containsExactly(YouRoute, SettingsRoute).inOrder()
    }

    @Test
    fun reselecting_the_current_tab_pops_it_to_its_root() {
        val navigator = navigator()
        navigator.selectTab(TopLevelDestination.YOU)
        navigator.navigate(SettingsRoute)
        navigator.navigate(CreditsRoute)

        navigator.selectTab(TopLevelDestination.YOU)

        assertThat(navigator.backStackOf(TopLevelDestination.YOU)).containsExactly(YouRoute)
    }

    @Test
    fun reselecting_a_tab_already_at_its_root_asks_its_list_back_to_the_top() = kotlinx.coroutines.test.runTest {
        val navigator = navigator()
        val asked = mutableListOf<TopLevelDestination>()
        backgroundScope.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) { navigator.reselected.toList(asked) }
        navigator.selectTab(TopLevelDestination.TRENDING)

        navigator.selectTab(TopLevelDestination.TRENDING)

        assertThat(asked).containsExactly(TopLevelDestination.TRENDING)
    }

    @Test
    fun reselecting_a_tab_with_screens_opened_only_pops_them() = kotlinx.coroutines.test.runTest {
        val navigator = navigator()
        val asked = mutableListOf<TopLevelDestination>()
        backgroundScope.launch(kotlinx.coroutines.test.UnconfinedTestDispatcher(testScheduler)) { navigator.reselected.toList(asked) }
        navigator.selectTab(TopLevelDestination.YOU)
        navigator.navigate(SettingsRoute)

        navigator.selectTab(TopLevelDestination.YOU)

        assertThat(asked).isEmpty()
        assertThat(navigator.backStackOf(TopLevelDestination.YOU)).containsExactly(YouRoute)
    }

    @Test
    fun an_opened_link_lands_on_the_inbox_so_back_returns_to_it() {
        val navigator = navigator()
        navigator.selectTab(TopLevelDestination.TRENDING)
        val issue = IssueRoute("github.com", "acme", "rocket", 42)

        navigator.openLink(issue)

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.INBOX)
        assertThat(navigator.backStackOf(TopLevelDestination.INBOX)).containsExactly(InboxRoute, issue).inOrder()
        navigator.goBack()
        assertThat(navigator.backStackOf(TopLevelDestination.INBOX)).containsExactly(InboxRoute)
    }

    @Test
    fun replacing_the_current_screen_leaves_back_pointing_past_it() {
        val navigator = navigator()
        navigator.selectTab(TopLevelDestination.YOU)
        navigator.navigate(SettingsRoute)
        navigator.navigate(CreditsRoute)

        navigator.replaceCurrent(SignInRoute())

        assertThat(navigator.backStackOf(TopLevelDestination.YOU)).containsExactly(YouRoute, SettingsRoute, SignInRoute()).inOrder()
    }

    @Test
    fun replacing_never_removes_a_tab_s_root() {
        val navigator = navigator()
        navigator.selectTab(TopLevelDestination.YOU)

        navigator.replaceCurrent(SettingsRoute)

        assertThat(navigator.backStackOf(TopLevelDestination.YOU)).containsExactly(YouRoute, SettingsRoute).inOrder()
    }

    @Test
    fun a_start_tab_chosen_in_settings_is_where_the_app_opens_and_where_back_returns() {
        val navigator = navigator(settled = false)

        navigator.settle(signedIn = true, startTab = fr.arthurbrugiere.forgeline.core.model.StartTab.FEED)

        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.FEED)
        assertThat(navigator.home).isEqualTo(TopLevelDestination.FEED)
        navigator.selectTab(TopLevelDestination.INBOX)
        navigator.goBack()
        assertThat(navigator.currentTab).isEqualTo(TopLevelDestination.FEED)
    }

    @Test
    fun every_start_tab_names_its_own_tab_signed_in_or_not() {
        val wanted = mapOf(
            fr.arthurbrugiere.forgeline.core.model.StartTab.INBOX to TopLevelDestination.INBOX,
            fr.arthurbrugiere.forgeline.core.model.StartTab.FEED to TopLevelDestination.FEED,
            fr.arthurbrugiere.forgeline.core.model.StartTab.TRENDING to TopLevelDestination.TRENDING,
            fr.arthurbrugiere.forgeline.core.model.StartTab.YOU to TopLevelDestination.YOU,
        )
        for ((choice, tab) in wanted) for (signedIn in listOf(true, false)) {
            val navigator = navigator(settled = false)
            navigator.settle(signedIn, choice)
            assertThat(navigator.currentTab).isEqualTo(tab)
        }
    }

    @Test
    fun left_to_forgeline_the_start_tab_follows_whether_someone_is_signed_in() {
        val signedIn = navigator(settled = false).also { it.settle(signedIn = true, startTab = fr.arthurbrugiere.forgeline.core.model.StartTab.AUTOMATIC) }
        val signedOut = navigator(settled = false).also { it.settle(signedIn = false, startTab = fr.arthurbrugiere.forgeline.core.model.StartTab.AUTOMATIC) }

        assertThat(signedIn.currentTab).isEqualTo(TopLevelDestination.INBOX)
        assertThat(signedOut.currentTab).isEqualTo(TopLevelDestination.TRENDING)
    }

    @Test
    fun a_signed_out_tap_opens_sign_in_on_its_forge_and_is_done_once_signed_in_there() {
        val navigator = navigator()
        navigator.selectTab(TopLevelDestination.TRENDING)
        var starred = 0

        navigator.signIn(ForgeInstance.Codeberg) { starred++ }
        assertThat(navigator.backStackOf(TopLevelDestination.TRENDING)).containsExactly(TrendingRoute, SignInRoute("codeberg.org")).inOrder()
        navigator.signedIn(ForgeInstance.Codeberg)

        assertThat(navigator.backStackOf(TopLevelDestination.TRENDING)).containsExactly(TrendingRoute)
        assertThat(starred).isEqualTo(1)
    }

    @Test
    fun signing_in_on_another_forge_than_the_one_asked_about_does_nothing_there() {
        val navigator = navigator()
        var starred = 0

        navigator.signIn(ForgeInstance.Codeberg) { starred++ }
        navigator.signedIn(ForgeInstance.GitHub)

        assertThat(starred).isEqualTo(0)
    }

    @Test
    fun a_sign_in_left_without_signing_in_drops_what_it_was_for() {
        val navigator = navigator()
        var starred = 0
        navigator.signIn(ForgeInstance.Codeberg) { starred++ }
        navigator.goBack()

        navigator.navigate(SignInRoute())
        navigator.signedIn(ForgeInstance.Codeberg)

        assertThat(starred).isEqualTo(0)
    }

    @Test
    fun nothing_is_opened_until_a_screen_is_on_some_tab() {
        val navigator = navigator()
        assertThat(navigator.nothingOpened).isTrue()

        navigator.selectTab(TopLevelDestination.YOU)
        assertThat(navigator.nothingOpened).isTrue()

        navigator.openLink(SettingsRoute)
        assertThat(navigator.nothingOpened).isFalse()
    }
}
