package fr.arthurbrugiere.forgeline.settings

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.CodeTheme
import fr.arthurbrugiere.forgeline.core.model.FeedKind
import fr.arthurbrugiere.forgeline.core.model.FeedSource
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.InboxCheckInterval
import fr.arthurbrugiere.forgeline.core.model.TextSize
import fr.arthurbrugiere.forgeline.core.model.ThemeMode
import fr.arthurbrugiere.forgeline.core.model.UserSettings
import fr.arthurbrugiere.forgeline.notifications.BackgroundLimits
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.ui.assertEveryTargetIsAtLeast48dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class SettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var themeMode: ThemeMode? = null
    private var amoledBlack: Boolean? = null
    private var sourceCodeOpened = false
    private var creditsOpened = false
    private var backPressed = false

    private var signedOut = false
    private var signedOutOf: Account? = null
    private var interval: InboxCheckInterval? = null
    private val feedChanges = mutableListOf<Pair<FeedKind, Boolean>>()

    private var openedSection: SettingsSection? = null
    private var actingAs: Account? = null

    private var changed: UserSettings? = null
    private var language: AppLanguageChoice? = null
    private val languages = mutableListOf<String?>()

    private var backgroundLimitsLifted = false

    private val shownSection = androidx.compose.runtime.mutableStateOf<SettingsSection?>(null)

    private fun setContent(
        settings: UserSettings = UserSettings(),
        session: SessionState = SessionState.SignedOut,
        section: SettingsSection? = null,
        backgroundLimits: BackgroundLimits? = null,
    ) {
        composeRule.setContent {
            SettingsScreen(
                session = session,
                onSignIn = {},
                onSignOut = { signedOut = true; signedOutOf = it },
                settings = settings,
                versionName = "1.2.3",
                onThemeModeChange = { themeMode = it },
                onAmoledBlackChange = { amoledBlack = it },
                onOpenCredits = { creditsOpened = true },
                onInboxCheckIntervalChange = { interval = it },
                onFeedKindChange = { kind, shown -> feedChanges += kind to shown },
                onOpenSourceCode = { sourceCodeOpened = true },
                onBack = { backPressed = true },
                section = section ?: shownSection.value,
                onOpenSection = { openedSection = it },
                onChange = { change -> changed = change(changed ?: settings) },
                language = language,
                onLanguageChange = { languages += it },
                onActAs = { actingAs = it },
                backgroundLimits = backgroundLimits,
                onLiftBackgroundLimits = { backgroundLimitsLifted = true },
            )
        }
    }

    @Test
    fun every_account_is_listed_and_signs_out_on_its_own() {
        val github = Account(Account.idFor(ForgeInstance.GitHub, "octocat"), ForgeInstance.GitHub, ForgeUser("octocat", null, null))
        val codeberg = Account(Account.idFor(ForgeInstance.Codeberg, "alice"), ForgeInstance.Codeberg, ForgeUser("alice", null, null))
        setContent(session = SessionState.SignedIn(github, listOf(github, codeberg)), section = SettingsSection.ACCOUNTS)

        composeRule.onNodeWithText("@octocat").assertIsDisplayed()
        composeRule.onNodeWithText("@alice").assertIsDisplayed()
        composeRule.onNodeWithText("Codeberg").assertIsDisplayed()
        composeRule.onNodeWithText("GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("Add an account").assertIsDisplayed()

        composeRule.onAllNodesWithText("Sign out")[1].performClick()
        composeRule.onAllNodesWithText("Sign out").onLast().performClick()

        assertThat(signedOutOf).isEqualTo(codeberg)
    }

    @Test
    fun shows_current_settings() {
        setContent(UserSettings(themeMode = ThemeMode.DARK, amoledBlack = true), section = SettingsSection.APPEARANCE)

        composeRule.onAllNodesWithText("Dark").onFirst().assertIsSelected()
        composeRule.onNodeWithText("Pure black").assertIsOn()
    }

    @Test
    fun selecting_a_theme_reports_it() {
        setContent(section = SettingsSection.APPEARANCE)

        composeRule.onAllNodesWithText("Light").onFirst().performClick()

        assertThat(themeMode).isEqualTo(ThemeMode.LIGHT)
        assertThat(changed).isNull()
    }

    @Test
    fun code_follows_the_app_s_theme_until_one_is_chosen_for_it() {
        setContent(section = SettingsSection.APPEARANCE)
        reach("Code theme")

        composeRule.onNodeWithText("Same as app").assertIsSelected()
        composeRule.onAllNodesWithText("Dark").onLast().performClick()

        assertThat(changed).isEqualTo(UserSettings(codeTheme = CodeTheme.DARK))
        assertThat(themeMode).isNull()
    }

    @Test
    fun tapping_a_switch_row_toggles_it() {
        setContent(section = SettingsSection.APPEARANCE)

        composeRule.onNodeWithText("Pure black").performClick()

        assertThat(amoledBlack).isTrue()
    }

    @Test
    fun about_section_shows_version_and_opens_source_code() {
        setContent(section = SettingsSection.ABOUT)

        val list = composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText))
        list.performScrollToNode(hasText("1.2.3"))
        composeRule.onNodeWithText("1.2.3").assertIsDisplayed()
        list.performScrollToNode(hasText("Source code"))
        composeRule.onNodeWithText("Source code").performClick()

        assertThat(sourceCodeOpened).isTrue()
    }

    @Test
    fun credits_row_opens_credits() {
        setContent(section = SettingsSection.ABOUT)

        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Credits and licenses"))
        composeRule.onNodeWithText("Credits and licenses").performClick()

        assertThat(creditsOpened).isTrue()
    }

    @Test
    fun of_two_accounts_on_one_forge_the_one_acting_says_so_and_the_other_offers_to() {
        val work = Account(Account.idFor(ForgeInstance.GitHub, "work"), ForgeInstance.GitHub, ForgeUser("work", null, null))
        val me = Account(Account.idFor(ForgeInstance.GitHub, "me"), ForgeInstance.GitHub, ForgeUser("me", null, null))
        val codeberg = Account(Account.idFor(ForgeInstance.Codeberg, "alice"), ForgeInstance.Codeberg, ForgeUser("alice", null, null))
        setContent(session = SessionState.SignedIn(me, listOf(work, me, codeberg), acting = setOf(me.id)), section = SettingsSection.ACCOUNTS)

        composeRule.onNodeWithText("Acts on GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("GitHub, another account acts there").assertIsDisplayed()
        composeRule.onNodeWithText("Codeberg").assertIsDisplayed()
        composeRule.onAllNodesWithText("Use").assertCountEquals(1)

        composeRule.onNodeWithText("Use").performClick()

        assertThat(actingAs).isEqualTo(work)
    }

    @Test
    fun signing_out_asks_for_confirmation() {
        val account = Account("id", ForgeInstance.GitHub, ForgeUser("octocat", null, null))
        setContent(session = SessionState.SignedIn(account), section = SettingsSection.ACCOUNTS)

        composeRule.onNodeWithText("@octocat").assertIsDisplayed()
        composeRule.onNodeWithText("Sign out").performClick()
        composeRule.onNodeWithText("Sign out of @octocat?").assertIsDisplayed()
        assertThat(signedOut).isFalse()

        composeRule.onAllNodesWithText("Sign out")[1].performClick()

        assertThat(signedOut).isTrue()
    }

    @Test
    fun trending_descriptions_can_be_given_two_lines_or_all_of_their_text() {
        setContent(section = SettingsSection.TRENDING)

        composeRule.onNodeWithText("Trending descriptions").assertIsDisplayed()
        composeRule.onNodeWithText("One line").performClick()
        composeRule.onNodeWithText("Two lines").performClick()

        assertThat(changed?.trendingDescriptions).isEqualTo(fr.arthurbrugiere.forgeline.core.model.DescriptionLength.TWO)
    }

    @Test
    fun the_inbox_check_interval_is_chosen_from_a_dialog() {
        setContent(section = SettingsSection.INBOX)

        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Check for new notifications"))
        composeRule.onNodeWithText("Every hour").performClick()
        composeRule.onNodeWithText("Every 15 minutes").performClick()

        assertThat(interval).isEqualTo(InboxCheckInterval.MIN_15)
    }

    @Test
    fun a_battery_optimized_app_is_warned_its_checks_may_be_delayed_and_offered_a_way_out() {
        setContent(section = SettingsSection.INBOX, backgroundLimits = BackgroundLimits(batteryOptimized = true, restricted = false))

        reach("Checks may be delayed")
        composeRule.onNodeWithText("Tap to let Forgeline check in the background", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Checks may be delayed").performClick()

        assertThat(backgroundLimitsLifted).isTrue()
    }

    @Test
    fun a_restricted_app_is_told_to_set_its_battery_use_to_unrestricted() {
        setContent(section = SettingsSection.INBOX, backgroundLimits = BackgroundLimits(batteryOptimized = true, restricted = true))

        reach("Checks may be delayed")
        composeRule.onNodeWithText("set it to Unrestricted", substring = true).assertIsDisplayed()
    }

    @Test
    fun no_delay_warning_once_android_lets_the_app_check() {
        setContent(section = SettingsSection.INBOX, backgroundLimits = BackgroundLimits(batteryOptimized = false, restricted = false))
        reach("Check for new notifications")
        composeRule.onAllNodesWithText("Checks may be delayed").assertCountEquals(0)
    }

    @Test
    fun no_delay_warning_when_background_checks_are_off() {
        setContent(
            UserSettings(inboxCheckInterval = InboxCheckInterval.OFF),
            section = SettingsSection.INBOX,
            backgroundLimits = BackgroundLimits(batteryOptimized = true, restricted = false),
        )
        reach("Check for new notifications")
        composeRule.onAllNodesWithText("Checks may be delayed").assertCountEquals(0)
    }

    @Test
    fun feed_activity_kinds_are_toggled_from_a_checklist() {
        setContent(section = SettingsSection.FEED)

        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Feed activity"))
        composeRule.onNodeWithText("Showing 10 of 15").performClick()
        composeRule.onNodeWithText("Stars").assertIsOn()
        composeRule.onNodeWithText("Pushes").assertIsOff()
        composeRule.onNodeWithText("Stars").performClick()
        composeRule.onNodeWithText("Pushes").performClick()

        assertThat(feedChanges).containsExactly(FeedKind.STARS to false, FeedKind.PUSHES to true).inOrder()
    }

    @Test
    fun what_is_hidden_from_the_feed_shows_again_from_its_list() {
        val dotfiles = FeedSource.Repo(fr.arthurbrugiere.forgeline.core.model.RepoId("ada", "dotfiles", ForgeInstance.Codeberg))
        val bot = FeedSource.Person(ForgeInstance.GitHub, "renovate")
        setContent(UserSettings(feedHidden = setOf(bot, dotfiles)), section = SettingsSection.FEED)

        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Hidden from your Feed"))
        composeRule.onNodeWithText("2 hidden. Untick one to see its activity again.").performClick()
        composeRule.onNodeWithText("Activity on ada/dotfiles").assertIsOn()
        composeRule.onNodeWithText("Codeberg").assertIsDisplayed()
        composeRule.onNodeWithText("Activity from @renovate").assertIsOn()
        composeRule.onNodeWithText("Activity on ada/dotfiles").performClick()

        assertThat(changed!!.feedHidden).containsExactly(bot)
    }

    @Test
    fun with_nothing_hidden_the_feed_settings_say_how_to_hide() {
        setContent(section = SettingsSection.FEED)

        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Hidden from your Feed"))
        composeRule.onNodeWithText("A long press on a row of the Feed", substring = true).assertIsDisplayed()
    }

    @Test
    fun navigate_up_goes_back() {
        setContent()

        composeRule.onNode(hasContentDescription("Navigate up")).performClick()

        assertThat(backPressed).isTrue()
    }

    @Test
    fun the_main_list_names_each_page_with_what_it_holds_and_opens_it() {
        val account = Account("id", ForgeInstance.GitHub, ForgeUser("octocat", null, null))
        setContent(UserSettings(themeMode = ThemeMode.DARK), session = SessionState.SignedIn(account))

        composeRule.onNodeWithText("Accounts").assertIsDisplayed()
        composeRule.onNodeWithText("@octocat").assertIsDisplayed()
        composeRule.onNodeWithText("Dark").assertIsDisplayed()
        composeRule.onNodeWithText("Checks: Every hour").assertIsDisplayed()
        composeRule.onNodeWithText("Showing 10 of 15").assertIsDisplayed()
        composeRule.onNodeWithText("Pure black").assertDoesNotExist()

        composeRule.onNodeWithText("Appearance").performClick()

        assertThat(openedSection).isEqualTo(SettingsSection.APPEARANCE)
    }

    @Test
    fun a_page_is_titled_by_its_section() {
        setContent(section = SettingsSection.INBOX)

        composeRule.onNodeWithText("Inbox & notifications").assertIsDisplayed()
        composeRule.onNodeWithText("Appearance").assertDoesNotExist()
    }

    @Test
    fun each_forgejo_server_can_have_its_trending_measured_on_the_phone() {
        val home = ForgeInstance(ForgeType.FORGEJO, "git.example.org")
        val github = Account(Account.idFor(ForgeInstance.GitHub, "me"), ForgeInstance.GitHub, ForgeUser("me", null, null))
        val homeAccount = Account(Account.idFor(home, "me"), home, ForgeUser("me", null, null))
        val changes = mutableListOf<Pair<String, Boolean>>()
        composeRule.setContent {
            SettingsScreen(
                session = SessionState.SignedIn(github, listOf(github, homeAccount)),
                onSignIn = {}, onSignOut = {}, settings = UserSettings(), versionName = "1.2.3",
                onThemeModeChange = {}, onAmoledBlackChange = {}, onOpenCredits = {}, onOpenSourceCode = {}, onBack = {},
                section = SettingsSection.TRENDING,
                onTrendingMeasuredChange = { host, on -> changes += host to on },
            )
        }

        composeRule.onNodeWithText("Measure git.example.org here").performClick()
        composeRule.onNodeWithText("Measure GitHub here").assertDoesNotExist()

        assertThat(changes).containsExactly("git.example.org" to true)
    }

    @Test
    fun gitea_com_measured_here_replaces_its_published_list_and_a_gitea_server_has_none() {
        val home = ForgeInstance(ForgeType.GITEA, "gitea.example.org")
        val accounts = listOf(ForgeInstance.Gitea, home).map { Account(Account.idFor(it, "me"), it, ForgeUser("me", null, null)) }
        composeRule.setContent {
            SettingsScreen(
                session = SessionState.SignedIn(accounts[0], accounts),
                onSignIn = {}, onSignOut = {}, settings = UserSettings(), versionName = "1.2.3",
                onThemeModeChange = {}, onAmoledBlackChange = {}, onOpenCredits = {}, onOpenSourceCode = {}, onBack = {},
                section = SettingsSection.TRENDING,
            )
        }

        composeRule.onNodeWithText("Instead of the list published for everyone each day").assertIsDisplayed()
        composeRule.onNodeWithText("Measure gitea.example.org here").assertIsDisplayed()
        composeRule.onAllNodesWithText("Instead of the list published for everyone each day").assertCountEquals(1)
    }

    @Test
    fun a_forge_that_can_t_be_measured_is_not_offered() {
        val tangled = ForgeInstance(ForgeType.TANGLED, "tangled.org")
        val home = ForgeInstance(ForgeType.FORGEJO, "git.example.org")
        val accounts = listOf(tangled, home).map { Account(Account.idFor(it, "me"), it, ForgeUser("me", null, null)) }
        composeRule.setContent {
            SettingsScreen(
                session = SessionState.SignedIn(accounts[0], accounts),
                onSignIn = {}, onSignOut = {}, settings = UserSettings(), versionName = "1.2.3",
                onThemeModeChange = {}, onAmoledBlackChange = {}, onOpenCredits = {}, onOpenSourceCode = {}, onBack = {},
                section = SettingsSection.TRENDING,
                canMeasure = { it == home },
            )
        }

        composeRule.onNodeWithText("Measure git.example.org here").assertIsDisplayed()
        composeRule.onNodeWithText("Measure Tangled here").assertDoesNotExist()
    }

    @Test
    fun a_measured_server_says_when_it_was_last_measured() {
        val home = ForgeInstance(ForgeType.FORGEJO, "git.example.org")
        val account = Account(Account.idFor(home, "me"), home, ForgeUser("me", null, null))
        composeRule.setContent {
            SettingsScreen(
                session = SessionState.SignedIn(account),
                onSignIn = {}, onSignOut = {}, settings = UserSettings(measuredTrending = setOf(home.host)), versionName = "1.2.3",
                onThemeModeChange = {}, onAmoledBlackChange = {}, onOpenCredits = {}, onOpenSourceCode = {}, onBack = {},
                section = SettingsSection.TRENDING,
                measuredAt = mapOf(home.host to 0L),
                nowMillis = 3 * 3_600_000L,
            )
        }

        composeRule.onNodeWithText("Measured on this phone, last", substring = true).assertIsDisplayed()
    }

    @Test
    fun with_only_github_there_is_nothing_to_measure() {
        setContent(session = SessionState.SignedIn(Account("id", ForgeInstance.GitHub, ForgeUser("me", null, null))), section = SettingsSection.TRENDING)

        composeRule.onNodeWithText("Nothing to measure yet").assertIsDisplayed()
    }

    private fun reach(text: String) = composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText(text))

    private fun choose(row: String, current: String, wanted: String) {
        reach(row)
        composeRule.onNodeWithText(current).performClick()
        composeRule.onNodeWithText(wanted).performClick()
    }

    @Test
    fun the_main_list_offers_gestures_and_reading() {
        setContent()

        reach("Gestures")
        composeRule.onNodeWithText("Swipes, double tap and the share button").assertIsDisplayed()
        composeRule.onNodeWithText("Gestures").performClick()
        assertThat(openedSection).isEqualTo(SettingsSection.GESTURES)
        reach("Reading")
        composeRule.onNodeWithText("Reading").performClick()
        assertThat(openedSection).isEqualTo(SettingsSection.READING)
    }

    @Test
    fun untouched_every_choice_shows_how_forgeline_behaves_by_itself() {
        setContent(section = SettingsSection.GESTURES)

        composeRule.onNodeWithText("Swipe an Inbox thread right").assertIsDisplayed()
        composeRule.onNodeWithText("Mark as read, or unread again").assertIsDisplayed()
        composeRule.onNodeWithText("Done").assertIsDisplayed()
        reach("Share button")
        composeRule.onNodeWithText("A tap shares, a long press copies the link").assertIsDisplayed()
    }

    @Test
    fun each_inbox_swipe_is_chosen_from_a_dialog() {
        setContent(section = SettingsSection.GESTURES)

        choose("Swipe an Inbox thread right", current = "Mark as read, or unread again", wanted = "Nothing")
        assertThat(changed).isEqualTo(UserSettings(inboxSwipeRight = fr.arthurbrugiere.forgeline.core.model.SwipeAction.NONE))
    }

    @Test
    fun the_left_swipe_is_its_own_choice() {
        setContent(section = SettingsSection.GESTURES)

        choose("Swipe an Inbox thread left", current = "Done", wanted = "Nothing")
        assertThat(changed).isEqualTo(UserSettings(inboxSwipeLeft = fr.arthurbrugiere.forgeline.core.model.SwipeAction.NONE))
    }

    @Test
    fun comment_gestures_switch_off_one_by_one() {
        setContent(section = SettingsSection.GESTURES)

        reach("Double tap to react")
        composeRule.onNodeWithText("Double tap to react").performClick()
        assertThat(changed).isEqualTo(UserSettings(doubleTapReaction = false))
        reach("Swipe to reply")
        composeRule.onNodeWithText("Swipe to reply").performClick()
        assertThat(changed).isEqualTo(UserSettings(doubleTapReaction = false, swipeToReply = false))
    }

    @Test
    fun the_share_button_can_copy_on_a_tap() {
        setContent(section = SettingsSection.GESTURES)

        choose("Share button", current = "A tap shares, a long press copies the link", wanted = "A tap copies the link, a long press shares")
        assertThat(changed).isEqualTo(UserSettings(shareTap = fr.arthurbrugiere.forgeline.core.model.ShareTap.COPY))
    }

    @Test
    fun reading_choices_switch_off() {
        setContent(section = SettingsSection.READING)

        composeRule.onNodeWithText("Open at what is new").performClick()
        composeRule.onNodeWithText("Mark where you left off").performClick()
        composeRule.onNodeWithText("Pictures from other sites").performClick()

        assertThat(changed).isEqualTo(UserSettings(openAtUnread = false, readingMarks = false, otherSitesPictures = false))
    }

    @Test
    fun a_run_s_reports_can_be_left_among_its_artifacts() {
        setContent(section = SettingsSection.READING)

        composeRule.onNode(hasScrollAction() and !SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText)).performScrollToNode(hasText("Show a run’s reports"))
        composeRule.onNodeWithText("Show a run’s reports").performClick()

        assertThat(changed).isEqualTo(UserSettings(showRunReports = false))
    }

    @Test
    fun accessibility_has_a_page_of_its_own_on_the_main_list() {
        setContent()

        composeRule.onNodeWithText("Text size, font and room around links").assertExists()
        composeRule.onNodeWithText("Accessibility").performClick()

        assertThat(openedSection).isEqualTo(SettingsSection.ACCESSIBILITY)
    }

    @Test
    fun the_text_size_is_chosen_under_accessibility() {
        setContent(section = SettingsSection.ACCESSIBILITY)

        composeRule.onNodeWithText("As on the phone").assertExists()
        composeRule.onNodeWithText("Text size").performClick()
        composeRule.onNodeWithText("Larger").performClick()

        assertThat(changed).isEqualTo(UserSettings(textSize = TextSize.LARGER))
    }

    @Test
    fun the_phone_s_font_and_roomy_links_switch_on_under_accessibility() {
        setContent(section = SettingsSection.ACCESSIBILITY)

        composeRule.onNode(hasText("Phone's font", substring = true) and androidx.compose.ui.test.isToggleable()).assertIsOff()
        composeRule.onNode(hasText("Roomy links", substring = true) and androidx.compose.ui.test.isToggleable()).assertIsOff()
        composeRule.onNodeWithText("Phone's font").performClick()
        composeRule.onNodeWithText("Roomy links").performClick()

        assertThat(changed).isEqualTo(UserSettings(systemFont = true, roomyTargets = true))
    }

    @Test
    fun release_pictures_switch_off_in_the_feed_s_settings() {
        setContent(section = SettingsSection.FEED)

        composeRule.onNodeWithText("Release pictures").performClick()

        assertThat(changed).isEqualTo(UserSettings(feedPictures = false))
    }

    @Test
    fun how_often_the_feed_loads_in_the_background_is_picked_in_its_settings() {
        setContent(section = SettingsSection.FEED)

        composeRule.onNodeWithText("Load in the background").performClick()
        composeRule.onNodeWithText("Never").performClick()

        assertThat(changed).isEqualTo(UserSettings(feedLoadInterval = fr.arthurbrugiere.forgeline.core.model.InboxCheckInterval.OFF))
    }

    @Test
    fun notification_buttons_can_carry_unsubscribe() {
        setContent(section = SettingsSection.INBOX)

        composeRule.onNodeWithText("Notification buttons").performClick()
        composeRule.onNodeWithText("Unsubscribe").performClick()

        assertThat(changed).isEqualTo(UserSettings(notificationButtons = fr.arthurbrugiere.forgeline.core.model.NotificationButton.entries.toSet()))
    }

    @Test
    fun openings_since_merged_or_closed_can_show_again_from_the_feed_s_settings() {
        setContent(section = SettingsSection.FEED)

        composeRule.onNodeWithText("Hide opened once merged or closed").performClick()

        assertThat(changed).isEqualTo(UserSettings(feedHideSettled = false))
    }

    @Test
    fun a_choice_switched_off_shows_as_off() {
        setContent(UserSettings(openAtUnread = false), section = SettingsSection.READING)

        composeRule.onNode(hasText("Open at what is new", substring = true) and androidx.compose.ui.test.isToggleable()).assertIsOff()
        composeRule.onNode(hasText("Mark where you left off", substring = true) and androidx.compose.ui.test.isToggleable()).assertIsOn()
    }

    @Test
    fun the_tab_the_app_opens_on_is_chosen_under_appearance() {
        setContent(section = SettingsSection.APPEARANCE)

        choose("Open the app on", current = "Inbox when signed in, Trending otherwise", wanted = "Feed")
        assertThat(changed).isEqualTo(UserSettings(startTab = fr.arthurbrugiere.forgeline.core.model.StartTab.FEED))
    }

    @Test
    fun the_inbox_page_holds_the_time_to_undo_and_loading_ahead() {
        setContent(section = SettingsSection.INBOX)

        choose("Time to undo an Inbox action", current = "5 seconds", wanted = "None: send at once")
        reach("Load conversations ahead")
        composeRule.onNodeWithText("Load conversations ahead").performClick()

        assertThat(changed).isEqualTo(UserSettings(undoDelay = fr.arthurbrugiere.forgeline.core.model.UndoDelay.OFF, loadConversationsAhead = false))
    }

    @Test
    fun the_inbox_page_lets_threads_read_on_the_forges_site_stay() {
        setContent(section = SettingsSection.INBOX)

        reach("Follow what was done on the forge’s site")
        composeRule.onNodeWithText("Follow what was done on the forge’s site").performClick()

        assertThat(changed).isEqualTo(UserSettings(readElsewhereIsDone = false))
    }

    @Test
    fun trending_s_first_period_is_chosen_whoever_is_signed_in() {
        setContent(section = SettingsSection.TRENDING)

        choose("Open Trending on", current = "Today", wanted = "This month")
        assertThat(changed).isEqualTo(UserSettings(trendingPeriod = fr.arthurbrugiere.forgeline.core.model.TrendingPeriod.MONTHLY))
    }

    @Test
    fun where_android_lets_an_app_have_its_own_language_it_is_chosen_here() {
        language = AppLanguageChoice(null)
        setContent(section = SettingsSection.APPEARANCE)

        choose("Language", current = "The phone's language", wanted = "Français")
        assertThat(languages).containsExactly("fr")
    }

    @Test
    fun the_language_chosen_shows_and_can_be_handed_back_to_the_phone() {
        language = AppLanguageChoice("fr")
        setContent(section = SettingsSection.APPEARANCE)

        choose("Language", current = "Français", wanted = "The phone's language")
        assertThat(languages).containsExactly(null)
    }

    @Test
    fun where_android_does_not_no_language_is_offered() {
        setContent(section = SettingsSection.APPEARANCE)

        composeRule.onNodeWithText("Language").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp-xhdpi")
    fun every_target_is_48dp_at_least_on_every_page() {
        val github = Account(Account.idFor(ForgeInstance.GitHub, "octocat"), ForgeInstance.GitHub, ForgeUser("octocat", null, null))
        setContent(session = SessionState.SignedIn(github))
        composeRule.assertEveryTargetIsAtLeast48dp()
        for (page in SettingsSection.entries) {
            shownSection.value = page
            composeRule.waitForIdle()
            composeRule.assertEveryTargetIsAtLeast48dp()
        }
    }
}
