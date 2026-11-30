package fr.arthurbrugiere.forgeline.screenshots

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import coil3.asImage
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.mikepenz.aboutlibraries.util.withJson
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.actions.DispatchContent
import fr.arthurbrugiere.forgeline.actions.DispatchUiState
import fr.arthurbrugiere.forgeline.actions.JobLogScreen
import fr.arthurbrugiere.forgeline.actions.JobLogUiState
import fr.arthurbrugiere.forgeline.actions.RunScreen
import fr.arthurbrugiere.forgeline.actions.RunUiState
import fr.arthurbrugiere.forgeline.actions.StepRead
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.DispatchInput
import fr.arthurbrugiere.forgeline.core.model.DispatchInputType
import fr.arthurbrugiere.forgeline.core.model.FeedAction
import fr.arthurbrugiere.forgeline.core.model.FeedKind
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.GitRefs
import fr.arthurbrugiere.forgeline.core.model.InboxAction
import fr.arthurbrugiere.forgeline.core.model.IssueAction
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueSearchResult
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.model.LogEntry
import fr.arthurbrugiere.forgeline.core.model.LogLineKind
import fr.arthurbrugiere.forgeline.core.model.LogStep
import fr.arthurbrugiere.forgeline.core.model.NotificationReason
import fr.arthurbrugiere.forgeline.core.model.PullRequestAction
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.model.Readme
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.RunConclusion
import fr.arthurbrugiere.forgeline.core.model.RunJob
import fr.arthurbrugiere.forgeline.core.model.RunStatus
import fr.arthurbrugiere.forgeline.core.model.RunStep
import fr.arthurbrugiere.forgeline.core.model.SearchScope
import fr.arthurbrugiere.forgeline.core.model.StateChange
import fr.arthurbrugiere.forgeline.core.model.SubjectType
import fr.arthurbrugiere.forgeline.core.model.ThemeMode
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.core.model.UserSettings
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.model.Workflow
import fr.arthurbrugiere.forgeline.core.model.matches
import fr.arthurbrugiere.forgeline.core.testing.comment
import fr.arthurbrugiere.forgeline.core.testing.commit
import fr.arthurbrugiere.forgeline.core.testing.feedEvent
import fr.arthurbrugiere.forgeline.core.testing.issueDetails
import fr.arthurbrugiere.forgeline.core.testing.issueSummary
import fr.arthurbrugiere.forgeline.core.testing.notificationThread
import fr.arthurbrugiere.forgeline.core.testing.repoDetails
import fr.arthurbrugiere.forgeline.core.testing.repoSummary
import fr.arthurbrugiere.forgeline.core.testing.trendingRepo
import fr.arthurbrugiere.forgeline.core.testing.userProfile
import fr.arthurbrugiere.forgeline.core.testing.workflowRun
import fr.arthurbrugiere.forgeline.core.ui.theme.ForgelineTheme
import fr.arthurbrugiere.forgeline.feed.FeedScreen
import fr.arthurbrugiere.forgeline.feed.FeedUiState
import fr.arthurbrugiere.forgeline.feed.feedItems
import fr.arthurbrugiere.forgeline.file.CODE_HIGHLIGHTED_TAG
import fr.arthurbrugiere.forgeline.file.FileContent
import fr.arthurbrugiere.forgeline.file.FileScreen
import fr.arthurbrugiere.forgeline.file.FileTarget
import fr.arthurbrugiere.forgeline.file.FileUiState
import fr.arthurbrugiere.forgeline.inbox.InboxFilter
import fr.arthurbrugiere.forgeline.inbox.InboxScreen
import fr.arthurbrugiere.forgeline.inbox.InboxSection
import fr.arthurbrugiere.forgeline.inbox.InboxUiState
import fr.arthurbrugiere.forgeline.inbox.NotificationPrompt
import fr.arthurbrugiere.forgeline.inbox.PendingUndo
import fr.arthurbrugiere.forgeline.inbox.SectionGroup
import fr.arthurbrugiere.forgeline.issue.IssueManageContent
import fr.arthurbrugiere.forgeline.issue.IssueScreen
import fr.arthurbrugiere.forgeline.issue.IssueUiState
import fr.arthurbrugiere.forgeline.issue.ManageActions
import fr.arthurbrugiere.forgeline.issue.ManagePage
import fr.arthurbrugiere.forgeline.issue.ManageUiState
import fr.arthurbrugiere.forgeline.issue.NewIssueScreen
import fr.arthurbrugiere.forgeline.issue.NewIssueUiState
import fr.arthurbrugiere.forgeline.navigation.TopLevelDestination
import fr.arthurbrugiere.forgeline.navigation.rememberAppNavigator
import fr.arthurbrugiere.forgeline.pull.BlameBlock
import fr.arthurbrugiere.forgeline.pull.BlameScreen
import fr.arthurbrugiere.forgeline.repo.CodeState
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.repo.RepoScreen
import fr.arthurbrugiere.forgeline.repo.RepoTab
import fr.arthurbrugiere.forgeline.repo.RepoUiState
import fr.arthurbrugiere.forgeline.search.ScopeResults
import fr.arthurbrugiere.forgeline.search.SearchResult
import fr.arthurbrugiere.forgeline.search.SearchScreen
import fr.arthurbrugiere.forgeline.search.SearchUiState
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.settings.SettingsScreen
import fr.arthurbrugiere.forgeline.settings.SettingsSection
import fr.arthurbrugiere.forgeline.signin.SignInScreen
import fr.arthurbrugiere.forgeline.signin.SignInStep
import fr.arthurbrugiere.forgeline.signin.SignInUiState
import fr.arthurbrugiere.forgeline.trending.TrendingItem
import fr.arthurbrugiere.forgeline.trending.TrendingScreen
import fr.arthurbrugiere.forgeline.trending.TrendingUiState
import fr.arthurbrugiere.forgeline.ui.ForgelineApp
import fr.arthurbrugiere.forgeline.ui.LocalOpenSearch
import fr.arthurbrugiere.forgeline.ui.MARKDOWN_PENDING_TAG
import fr.arthurbrugiere.forgeline.ui.SoftNavigation
import fr.arthurbrugiere.forgeline.user.UserScreen
import fr.arthurbrugiere.forgeline.user.UserTab
import fr.arthurbrugiere.forgeline.user.UserUiState
import fr.arthurbrugiere.forgeline.welcome.TourScreen
import fr.arthurbrugiere.forgeline.welcome.TourStep
import fr.arthurbrugiere.forgeline.you.YouReposState
import fr.arthurbrugiere.forgeline.you.YouScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = PHONE)
@OptIn(ExperimentalRoborazziApi::class)
class ScreenshotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun awaitHighlighted(code: String) {
        composeRule.waitUntil(10_000) {
            composeRule.onAllNodes(hasText(code, substring = true), useUnmergedTree = true).fetchSemanticsNodes().any { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.spanStyles.isNotEmpty() }
            }
        }
    }

    private fun defaultTabFor(name: String): TopLevelDestination? = when {
        name.startsWith("app_shell_") ||
            // The welcome stands before the app's shell: no navigation under it.
            name.startsWith("welcome_") ||
            name.startsWith("dispatch_form_") ||
            name.startsWith("issue_manage_") ||
            name.startsWith("merge_") -> null
        name.startsWith("inbox_") -> TopLevelDestination.INBOX
        name.startsWith("feed_") -> TopLevelDestination.FEED
        name.startsWith("you_") ||
            name.startsWith("settings_") ||
            name.startsWith("credits_") ||
            name.startsWith("sign_in_") -> TopLevelDestination.YOU
        else -> TopLevelDestination.TRENDING
    }

    private fun snapshot(
        name: String,
        darkTheme: Boolean,
        amoledBlack: Boolean = false,
        awaitText: String? = null,
        awaitTag: String? = null,
        awaitGoneTag: String? = null,
        beforeCapture: () -> Unit = {},
        // Sheets and dialogs live in their own window, which only a whole-screen capture includes.
        wholeScreen: Boolean = false,
        tab: TopLevelDestination? = defaultTabFor(name),
        content: @Composable () -> Unit,
    ) {
        composeRule.setContent {
            // Top-level screens get their search action and bottom navigation bar as they do inside the app shell.
            CompositionLocalProvider(LocalOpenSearch provides {}) {
                ForgelineTheme(darkTheme = darkTheme, amoledBlack = amoledBlack) {
                    if (tab != null) {
                        SoftNavigation(selected = tab, onSelect = {}, content = content)
                    } else {
                        content()
                    }
                }
            }
        }
        // Content parsed off the main thread (READMEs) must be on screen before capturing.
        awaitText?.let { text ->
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        }
        awaitTag?.let { tag ->
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
        }
        awaitGoneTag?.let { tag ->
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
        }
        beforeCapture()
        if (wholeScreen) {
            composeRule.waitForIdle()
            captureScreenRoboImage("src/test/screenshots/$name.png")
        } else {
            composeRule.onRoot().captureRoboImage("src/test/screenshots/$name.png")
        }
    }

    @Test
    fun app_shell_light() = snapshot("app_shell_light", darkTheme = false) { ForgelineApp(session = SessionState.SignedOut, onSignOut = {}, navigator = rememberAppNavigator(settled = true)) }

    @Test
    fun app_shell_dark() = snapshot("app_shell_dark", darkTheme = true) { ForgelineApp(session = SessionState.SignedOut, onSignOut = {}, navigator = rememberAppNavigator(settled = true)) }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun app_shell_font_2_0_light() = snapshot("app_shell_font_2_0_light", darkTheme = false) { ForgelineApp(session = SessionState.SignedOut, onSignOut = {}, navigator = rememberAppNavigator(settled = true)) }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun app_shell_tablet() = snapshot("app_shell_tablet", darkTheme = false) { ForgelineApp(session = SessionState.SignedOut, onSignOut = {}, navigator = rememberAppNavigator(settled = true)) }

    @Composable
    private fun Tour(step: TourStep) = TourScreen(
        trending = mixedTrendingState.copy(updatedAtMillis = java.time.Instant.parse("2026-09-27T09:48:00Z").toEpochMilli()), onTrendingPeriod = {}, onTrendingForge = {}, onBrowse = {}, onOpenRepo = {}, onSignIn = {},
        startAt = step, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
    )

    @Test
    fun welcome_tour_trending_light() = snapshot("welcome_tour_trending_light", darkTheme = false) { Tour(TourStep.TRENDING) }

    @Test
    fun welcome_tour_inbox_light() = snapshot("welcome_tour_inbox_light", darkTheme = false) { Tour(TourStep.INBOX) }

    @Test
    fun welcome_tour_feed_light() = snapshot("welcome_tour_feed_light", darkTheme = false) { Tour(TourStep.FEED) }

    @Test
    fun welcome_tour_sign_in_light() = snapshot("welcome_tour_sign_in_light", darkTheme = false) { Tour(TourStep.SIGN_IN) }

    @Test
    fun welcome_tour_inbox_dark() = snapshot("welcome_tour_inbox_dark", darkTheme = true) { Tour(TourStep.INBOX) }

    @Test
    fun welcome_tour_trending_dark_amoled() = snapshot("welcome_tour_trending_dark_amoled", darkTheme = true, amoledBlack = true) { Tour(TourStep.TRENDING) }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun welcome_tour_inbox_font_2_0_light() = snapshot("welcome_tour_inbox_font_2_0_light", darkTheme = false) { Tour(TourStep.INBOX) }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    fun welcome_tour_trending_landscape_phone_light() = snapshot("welcome_tour_trending_landscape_phone_light", darkTheme = false) { Tour(TourStep.TRENDING) }

    @Test
    fun settings_light() = snapshot("settings_light", darkTheme = false) { SettingsPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun settings_font_2_0_light() = snapshot("settings_font_2_0_light", darkTheme = false) { SettingsPreview() }

    @Test
    fun settings_dark_amoled() = snapshot("settings_dark_amoled", darkTheme = true, amoledBlack = true) {
        SettingsPreview(UserSettings(themeMode = ThemeMode.DARK, amoledBlack = true), section = SettingsSection.APPEARANCE)
    }

    @Test
    fun settings_start_choice_light() = snapshot(
        "settings_start_choice_light", darkTheme = false, wholeScreen = true,
        beforeCapture = { composeRule.onNodeWithText("Open the app on").performClick() },
    ) { SettingsPreview(section = SettingsSection.APPEARANCE) }

    @Test
    fun settings_feed_kinds_dark() = snapshot(
        "settings_feed_kinds_dark", darkTheme = true, wholeScreen = true,
        beforeCapture = { composeRule.onNodeWithText("Feed activity").performClick() },
    ) { SettingsPreview(section = SettingsSection.FEED) }

    @Test
    fun settings_gestures_light() = snapshot("settings_gestures_light", darkTheme = false) {
        SettingsPreview(section = SettingsSection.GESTURES)
    }

    @Test
    fun settings_accessibility_light() = snapshot("settings_accessibility_light", darkTheme = false) {
        SettingsPreview(UserSettings(textSize = fr.arthurbrugiere.forgeline.core.model.TextSize.LARGER), section = SettingsSection.ACCESSIBILITY)
    }

    @Test
    fun settings_reading_dark() = snapshot("settings_reading_dark", darkTheme = true) {
        SettingsPreview(UserSettings(readingMarks = false), section = SettingsSection.READING)
    }

    @Test
    fun sign_in_light() = snapshot("sign_in_light", darkTheme = false) { SignInShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun sign_in_font_2_0_light() = snapshot("sign_in_font_2_0_light", darkTheme = false) { SignInShot() }

    @Test
    fun sign_in_forges_light() = snapshot("sign_in_forges_light", darkTheme = false) { SignInShot(choosingForge = true) }

    @Test
    fun sign_in_forges_dark() = snapshot("sign_in_forges_dark", darkTheme = true) { SignInShot(choosingForge = true) }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun sign_in_forges_font_2_0_light() = snapshot("sign_in_forges_font_2_0_light", darkTheme = false) { SignInShot(choosingForge = true) }

    @Composable
    private fun SignInShot(choosingForge: Boolean = false) {
        SignInScreen(
            state = SignInUiState(true, "https://github.com/settings/tokens/new", choosingForge = choosingForge),
            onStartDeviceFlow = {}, onContinueOnGitHub = { _, _ -> }, onSubmitToken = {}, onOpenUrl = {},
            onCancel = {}, onDismissError = {}, onBack = {},
        )
    }

    @Test
    fun sign_in_own_gitlab_light() = snapshot("sign_in_own_gitlab_light", darkTheme = false) {
        SignInScreen(
            state = SignInUiState(
                deviceFlowAvailable = false, personalAccessTokenUrl = "https://gitlab.example.org/-/user_settings/personal_access_tokens",
                forge = fr.arthurbrugiere.forgeline.signin.SignInForge.GITLAB, gitlabOwnServer = true, host = "gitlab.example.org", forgeName = "gitlab.example.org",
                otherType = fr.arthurbrugiere.forgeline.core.model.ForgeType.GITLAB, oauthClientId = "a1b2c3d4e5f6", browserSignInAvailable = true,
            ),
            onStartDeviceFlow = {}, onContinueOnGitHub = { _, _ -> }, onSubmitToken = {}, onOpenUrl = {},
            onCancel = {}, onDismissError = {}, onBack = {},
        )
    }

    @Test
    fun sign_in_device_code_dark() = snapshot("sign_in_device_code_dark", darkTheme = true) {
        SignInScreen(
            state = SignInUiState(true, "", SignInStep.AwaitingAuthorization("WDJB-MJHT", "https://github.com/login/device")),
            onStartDeviceFlow = {}, onContinueOnGitHub = { _, _ -> }, onSubmitToken = {}, onOpenUrl = {},
            onCancel = {}, onDismissError = {}, onBack = {},
        )
    }

    /** Repositories one reaches, shaped like the owner's own (public ones, 2026-10-16), and whose they are. */
    private fun yourRepos(forge: ForgeInstance = ForgeInstance.GitHub, codeberg: Boolean = false): fr.arthurbrugiere.forgeline.core.model.YourRepos {
        fun repo(full: String, language: String?, pushed: String, private: Boolean = false, on: ForgeInstance = forge): RepoSummary {
            val (owner, name) = full.split('/')
            return RepoSummary(RepoId(owner, name, on), null, language, 0, 0, false, null, isPrivate = private, pushedAt = java.time.Instant.parse(pushed))
        }
        val repos = listOf(
            repo("octocat/forgeline", "Kotlin", "2026-09-27T09:58:00Z"),
            repo("project-SIMPLE/adb-auto-enable", "Java", "2026-09-27T09:35:00Z"),
            repo("gama-platform/gama", "Java", "2026-09-27T06:59:00Z"),
            repo("ACROSS-Lab/EVEIL.Plus", "C#", "2026-09-27T06:52:00Z"),
            repo("ACROSS-Lab/GamaWebPlayer", null, "2026-09-27T06:04:00Z"),
            repo("ACROSS-Lab/an-internal-tool", "Python", "2026-09-26T08:00:00Z", private = true),
            repo("gama-platform/gama.docker", "Dockerfile", "2026-09-12T03:13:00Z"),
            repo("benoitgaudou/V_fusion_zada_app", "GAML", "2026-09-20T08:00:00Z"),
        ).map {
            // As GitHub says: organisations own most, a person shared one. projet-tango isn't in the forge's list of
            // organisations (no read:org): its repository says it is one.
            it.copy(ownerIsOrganization = it.id.owner != "octocat" && it.id.owner != "benoitgaudou")
        } + listOf(repo("projet-tango/gama-models", "GAML", "2026-09-10T07:03:00Z").copy(ownerIsOrganization = true)) + if (codeberg) listOf(repo("octocat/dotfiles", "Shell", "2026-09-27T08:00:00Z", on = ForgeInstance.Codeberg)) else emptyList()
        val orgs = listOf("ACROSS-Lab", "project-SIMPLE", "gama-platform").map { fr.arthurbrugiere.forgeline.core.model.UserSummary(it, null, true, forge) }
        val accounts = listOf(ForgeUser("octocat", "The Octocat", null) to forge) + if (codeberg) listOf(ForgeUser("octocat", "The Octocat", null) to ForgeInstance.Codeberg) else emptyList()
        return fr.arthurbrugiere.forgeline.core.model.YourRepos.of(accounts, repos, orgs, 1L)
    }

    private fun youRepos(query: String = "", owner: String? = null, codeberg: Boolean = false): YouReposState {
        val all = yourRepos(codeberg = codeberg)
        val filter = all.owners.firstOrNull { it.login == owner }?.let { fr.arthurbrugiere.forgeline.core.model.RepoFilter.Of(it) } ?: fr.arthurbrugiere.forgeline.core.model.RepoFilter.All
        return YouReposState(all, query, filter, all.repos.filter { all.shows(it, filter) && it.matches(query) })
    }

    @Test
    fun you_signed_in_light() = snapshot("you_signed_in_light", darkTheme = false) {
        YouScreen(SessionState.SignedIn(octocat), onSignIn = {}, onOpenSettings = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(), repos = youRepos())
    }

    @Test
    fun you_repos_found_dark() = snapshot("you_repos_found_dark", darkTheme = true) {
        YouScreen(SessionState.SignedIn(octocat), onSignIn = {}, onOpenSettings = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(), repos = youRepos(query = "gama", owner = "ACROSS-Lab"))
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun you_signed_in_font_2_0_light() = snapshot("you_signed_in_font_2_0_light", darkTheme = false) {
        YouScreen(SessionState.SignedIn(octocat), onSignIn = {}, onOpenSettings = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(), repos = youRepos())
    }

    @Test
    fun you_limited_sign_in_dark() = snapshot("you_limited_sign_in_dark", darkTheme = true) {
        YouScreen(SessionState.SignedIn(octocat, limited = setOf(octocat.id)), onSignIn = {}, onOpenSettings = {})
    }

    @Test
    fun you_sign_in_ended_light() = snapshot("you_sign_in_ended_light", darkTheme = false) {
        val codeberg = Account(Account.idFor(ForgeInstance.Codeberg, "octocat"), ForgeInstance.Codeberg, ForgeUser("octocat", "The Octocat", null))
        YouScreen(SessionState.SignedIn(codeberg, listOf(octocat, codeberg), ended = setOf(codeberg.id)), onSignIn = {}, onOpenSettings = {})
    }

    @Test
    fun you_several_forges_light() = snapshot("you_several_forges_light", darkTheme = false) {
        val codeberg = Account(Account.idFor(ForgeInstance.Codeberg, "octocat"), ForgeInstance.Codeberg, ForgeUser("octocat", "The Octocat", null))
        val selfHosted = ForgeInstance(ForgeType.FORGEJO, "git.example.org")
        val home = Account(Account.idFor(selfHosted, "octo"), selfHosted, ForgeUser("octo", null, null))
        YouScreen(SessionState.SignedIn(octocat, listOf(octocat, codeberg, home)), onSignIn = {}, onOpenSettings = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(), repos = youRepos(codeberg = true))
    }

    // Synthetic list: plausible names, languages and counts, not real GitHub data.
    private val trendingState = TrendingUiState(
        items = listOf(
            TrendingItem(
                trendingRepo("zed-industries/zed", stars = 58_420, periodStars = 1_420)
                    .copy(
                        description = "High-performance, multiplayer code editor from the creators of Atom and Tree-sitter.",
                        language = "Rust", languageColor = "#dea584", forks = 4_120,
                        builtBy = listOf("nathansobo", "as-cii", "maxbrunsfeld").map { ForgeUser(it, null, null) },
                    ),
                starred = true,
            ),
            TrendingItem(
                trendingRepo("forgejo/forgejo", stars = 14_280, periodStars = 684)
                    .copy(description = "Beyond coding. We forge. Community-driven self-hosted software forge.", language = "Go", languageColor = "#00ADD8", forks = 1_340),
                starred = false,
            ),
            TrendingItem(
                trendingRepo("immich-app/immich", stars = 64_810, periodStars = 512)
                    .copy(description = "High performance self-hosted photo and video management solution.", language = "TypeScript", languageColor = "#3178c6", forks = 3_540),
                starred = true,
            ),
            TrendingItem(
                trendingRepo("tokio-rs/tokio-console", stars = 3_812, periodStars = 208)
                    .copy(description = "A debugger for async Rust programs.", language = "Rust", languageColor = "#dea584", forks = 164),
                starred = false,
            ),
            TrendingItem(
                trendingRepo("mitchellh/ghostty-themes", stars = 1_204, periodStars = 97)
                    .copy(description = "Color themes for Ghostty, generated from their iTerm2 originals.", language = "Zig", languageColor = "#ec915c", forks = 58),
                starred = false,
            ),
        ),
        updatedAtMillis = 0L,
    )

    private val mixedTrendingState by lazy {
        val forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg, ForgeInstance.GitLab, ForgeInstance.Tangled)
        val items = trendingState.items.mapIndexed { index, item ->
            when (index) {
                1 -> item.copy(repo = item.repo.copy(id = item.repo.id.copy(forge = ForgeInstance.Codeberg)))
                3 -> item.copy(repo = item.repo.copy(id = item.repo.id.copy(forge = ForgeInstance.GitLab)))
                // Tangled's own pick, under its owner's handle as Tangled names repositories.
                4 -> item.copy(
                    repo = trendingRepo("tangled.org/core", stars = 640, periodStars = 38, forge = ForgeInstance.Tangled)
                        .copy(description = "Tangled's own code: the app view, knots and spindles.", language = "Go", languageColor = "#00ADD8", forks = 92),
                )
                else -> item
            }
        }
        trendingState.copy(items = items, showForge = true, forges = forges)
    }

    @Test
    fun trending_light() = snapshot("trending_light", darkTheme = false) { TrendingPreview() }

    @Test
    fun trending_dark() = snapshot("trending_dark", darkTheme = true) { TrendingPreview() }

    @Test
    fun trending_dark_amoled() = snapshot("trending_dark_amoled", darkTheme = true, amoledBlack = true) { TrendingPreview(mixedTrendingState) }

    private fun pressHindsight() {
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("forgejo").performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(300)
    }

    @Test
    fun trending_row_pressed_light() = snapshot("trending_row_pressed_light", darkTheme = false, beforeCapture = ::pressHindsight) { TrendingPreview() }

    @Test
    fun trending_row_pressed_dark() = snapshot("trending_row_pressed_dark", darkTheme = true, beforeCapture = ::pressHindsight) { TrendingPreview() }

    @Test
    fun trending_mixed_forges_light() = snapshot("trending_mixed_forges_light", darkTheme = false) {
        // GitHub, Codeberg, gitlab.com and Tangled on one page: every row wears its forge's logo, and one forge can be picked.
        TrendingPreview(mixedTrendingState)
    }

    @Test
    fun topic_mixed_forges_light() = snapshot("topic_mixed_forges_light", darkTheme = false) {
        // A topic's page: the most starred of each forge, mixed, each row naming its own.
        fun repo(fullName: String, stars: Int, description: String, language: String, forge: ForgeInstance) =
            fr.arthurbrugiere.forgeline.core.testing.repoSummary(fullName, stars, description, forge).copy(language = language)
        fr.arthurbrugiere.forgeline.topic.TopicScreen(
            state = fr.arthurbrugiere.forgeline.topic.TopicUiState(
                "selfhosted",
                repos = listOf(
                    repo("immich-app/immich", 64_810, "High performance self-hosted photo and video management solution.", "TypeScript", ForgeInstance.GitHub),
                    repo("jellyfin/jellyfin", 41_250, "The free software media system.", "C#", ForgeInstance.GitHub),
                    repo("forgejo/forgejo", 14_280, "Beyond coding. We forge. Community-driven self-hosted software forge.", "Go", ForgeInstance.Codeberg),
                    repo("gitlab-org/gitlab-runner", 2_480, "GitLab Runner runs the jobs of your own CI/CD pipelines.", "Go", ForgeInstance.GitLab),
                    repo("Codeberg/pages-server", 312, "Static websites hosted from your repositories.", "Go", ForgeInstance.Codeberg),
                ),
                totalCount = 21_640,
                isLoading = false,
                forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg, ForgeInstance.GitLab),
            ),
            onBack = {}, onOpenRepo = {}, onSelectForge = {}, onLoadMore = {}, onRetry = {},
        )
    }

    @Test
    fun first_issues_light() = snapshot("first_issues_light", darkTheme = false) {
        // Issues marked for a first contribution, from your stars and today's Trending, on every forge.
        val now = java.time.Instant.parse("2026-11-17T10:00:00Z")
        fun first(repo: RepoId, number: Int, title: String, label: Label, hoursAgo: Long, comments: Int, source: fr.arthurbrugiere.forgeline.core.model.FirstIssueSource) =
            fr.arthurbrugiere.forgeline.core.model.FirstIssue(
                repo,
                issueSummary(number, title).copy(createdAt = now.minusSeconds(hoursAgo * 3_600), labels = listOf(label), comments = comments),
                source,
            )
        val good = Label("good first issue", "7057ff")
        val starred = fr.arthurbrugiere.forgeline.core.model.FirstIssueSource.STARRED
        val trending = fr.arthurbrugiere.forgeline.core.model.FirstIssueSource.TRENDING
        fr.arthurbrugiere.forgeline.firstissues.FirstIssuesScreen(
            state = fr.arthurbrugiere.forgeline.firstissues.FirstIssuesUiState(
                all = listOf(
                    first(RepoId("forgejo", "forgejo", ForgeInstance.Codeberg), 9_871, "Say which scope a migration token lacks", Label("Kind/Good First Issue", "84b6eb"), 3, 1, starred),
                    first(RepoId("zed-industries", "zed"), 41_202, "Keep the cursor in view after folding a block", good, 7, 4, trending),
                    first(RepoId("fdroid", "fdroidclient", ForgeInstance.GitLab), 3_102, "Show the app's size before installing it", Label("easy-fix", "5cb85c"), 20, 2, starred),
                    first(RepoId("immich-app", "immich"), 18_457, "Add a tooltip to the album sort button", good, 30, 0, trending),
                ),
                fetchedAtMillis = now.toEpochMilli(),
            ),
            onBack = {}, onOpenIssue = {}, onSelectSource = {}, onRefresh = {}, onErrorShown = {},
            nowMillis = now.toEpochMilli(),
        )
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun trending_two_digit_ranks_font_2_0_light() = snapshot(
        "trending_two_digit_ranks_font_2_0_light",
        darkTheme = false,
        // Rank 10 and beyond, where a fixed-width rank column used to wrap its digits.
        beforeCapture = { composeRule.onNode(hasScrollToIndexAction()).performScrollToIndex(11) },
    ) {
        val items = (1..25).map { TrendingItem(trendingRepo("owner$it/project$it", stars = 1_000 * it, periodStars = 300 - it), null) }
        TrendingPreview(TrendingUiState(items = items, updatedAtMillis = 0L))
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun repo_issues_font_2_0_light() = snapshot("repo_issues_font_2_0_light", darkTheme = false) {
        RepoPreview(
            repoState.copy(
                tab = RepoTab.ISSUES,
                issues = Loadable.Loaded(listOf(issueSummary(14127, "Heartbeat recovery escalates too early"), issueSummary(14121, "Wake-queue reopen activity record names"))),
            ),
        )
    }

    @Test
    fun repo_issues_pinned_light() = snapshot("repo_issues_pinned_light", darkTheme = false, beforeCapture = { composeRule.onAllNodes(hasScrollAction())[0].performScrollToIndex(1) }) {
        RepoPreview(
            repoState.copy(
                tab = RepoTab.ISSUES,
                pinned = listOf(issueSummary(12000, "Read this before reporting a bug")),
                issues = Loadable.Loaded(listOf(issueSummary(14127, "Heartbeat recovery escalates too early"), issueSummary(14121, "Wake-queue reopen activity record names"))),
            ),
        )
    }

    @Test
    fun repo_issues_closed_search_dark() = snapshot("repo_issues_closed_search_dark", darkTheme = true, beforeCapture = { composeRule.onAllNodes(hasScrollAction())[0].performScrollToIndex(1) }) {
        RepoPreview(
            repoState.copy(
                tab = RepoTab.ISSUES,
                issueQuery = fr.arthurbrugiere.forgeline.core.model.IssueQuery(open = false, text = "proxy"),
                issues = Loadable.Loaded(listOf(issueSummary(13990, "Installer ignores the proxy setting", state = fr.arthurbrugiere.forgeline.core.model.IssueState.CLOSED))),
            ),
        )
    }

    @Test
    fun repo_pulls_closed_light() = snapshot("repo_pulls_closed_light", darkTheme = false, beforeCapture = { composeRule.onAllNodes(hasScrollAction())[0].performScrollToIndex(1) }) {
        RepoPreview(
            repoState.copy(
                tab = RepoTab.PULLS,
                pullQuery = fr.arthurbrugiere.forgeline.core.model.IssueQuery(open = false),
                pulls = Loadable.Loaded(
                    listOf(
                        issueSummary(14129, "Keep install flags on retry", isPullRequest = true, state = fr.arthurbrugiere.forgeline.core.model.IssueState.MERGED),
                        issueSummary(14101, "Try a faster heartbeat", isPullRequest = true, state = fr.arthurbrugiere.forgeline.core.model.IssueState.CLOSED),
                    ),
                ),
            ),
        )
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun repo_issues_tablet_light() = snapshot("repo_issues_tablet_light", darkTheme = false) {
        RepoPreview(
            repoState.copy(
                tab = RepoTab.ISSUES,
                issues = Loadable.Loaded(listOf(issueSummary(14127, "Heartbeat recovery escalates too early"), issueSummary(14121, "Wake-queue reopen activity record names"))),
            ),
        )
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    fun app_shell_landscape_phone_light() = snapshot("app_shell_landscape_phone_light", darkTheme = false) {
        ForgelineApp(session = SessionState.SignedOut, onSignOut = {}, navigator = rememberAppNavigator(settled = true))
    }

    @Test
    fun trending_empty_light() = snapshot("trending_empty_light", darkTheme = false) { TrendingPreview(TrendingUiState(updatedAtMillis = 0L)) }

    // Large font scales on a small phone: labels grow or shrink to fit, nothing is cut off.
    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 1.3f)
    fun trending_font_1_3_light() = snapshot("trending_font_1_3_light", darkTheme = false) { TrendingPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 1.3f)
    fun trending_font_1_3_dark() = snapshot("trending_font_1_3_dark", darkTheme = true) { TrendingPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun trending_font_2_0_light() = snapshot("trending_font_2_0_light", darkTheme = false) { TrendingPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun trending_font_2_0_dark() = snapshot("trending_font_2_0_dark", darkTheme = true) { TrendingPreview() }

    @Test
    fun trending_loading_light() = snapshot("trending_loading_light", darkTheme = false) { TrendingPreview(TrendingUiState()) }

    @Test
    fun trending_error_dark() = snapshot("trending_error_dark", darkTheme = true) {
        TrendingPreview(TrendingUiState(error = ForgeError.Network))
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun trending_tablet_light() = snapshot("trending_tablet_light", darkTheme = false) { TrendingPreview() }

    @Test
    fun trending_period_change_mid_light() {
        val period = mutableStateOf(TrendingPeriod.DAILY)
        snapshot(
            "trending_period_change_mid_light",
            darkTheme = false,
            beforeCapture = {
                composeRule.mainClock.autoAdvance = false
                period.value = TrendingPeriod.WEEKLY
                Snapshot.sendApplyNotifications()
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.mainClock.advanceTimeBy(120)
            },
        ) { TrendingPreview(mixedTrendingState.copy(period = period.value)) }
    }

    @Composable
    private fun TrendingPreview(state: TrendingUiState = mixedTrendingState) {
        TrendingScreen(
            state = state, onPeriodChange = {}, onRefresh = {}, onToggleStar = {}, onOpenRepo = {},
            onErrorShown = {}, onStarFailureShown = {}, nowMillis = 12 * 60_000L,
        )
    }

    private val repoState = RepoUiState(
        requested = RepoId("paperclipai", "paperclip"),
        details = repoDetails("paperclipai/paperclip", defaultBranch = "master", stars = 85_955)
            .copy(description = "The open-source app everyone uses to manage agents at work", topics = listOf("agents", "orchestration", "typescript")),
        readme = Readme("README.md", "# Paperclip\n\nOpen-source orchestration for **teams of AI agents**.\n\n```bash\nnpx paperclip init\n```"),
        readmeContext = ReadmeContext("https://raw.example/", "https://blob.example/"),
        starred = true,
        // paperclipai/paperclip's own split, rounded, with a language Linguist doesn't colour among the rest.
        languages = listOf(
            fr.arthurbrugiere.forgeline.core.model.RepoLanguage("TypeScript", 0.812),
            fr.arthurbrugiere.forgeline.core.model.RepoLanguage("Python", 0.091),
            fr.arthurbrugiere.forgeline.core.model.RepoLanguage("Shell", 0.041),
            fr.arthurbrugiere.forgeline.core.model.RepoLanguage("Dockerfile", 0.03),
            fr.arthurbrugiere.forgeline.core.model.RepoLanguage("CSS", 0.021),
            fr.arthurbrugiere.forgeline.core.model.RepoLanguage("Uncoloured", 0.005),
        ),
    )

    @Test
    fun repo_readme_light() = snapshot(
        "repo_readme_light",
        darkTheme = false,
        awaitText = "teams of AI agents",
        // Code blocks are highlighted off the main thread: wait until the code carries its colors.
        beforeCapture = { awaitHighlighted("npx paperclip init") },
    ) {
        RepoPreview(repoState.copy(watching = true))
    }

    @Test
    fun repo_many_topics_light() = snapshot("repo_many_topics_light", darkTheme = false, awaitText = "teams of AI agents") {
        // Topics on one line that scrolls sideways past the edge, under a finger-tall website line.
        val details = repoState.details!!.copy(
            homepage = "https://paperclip.ing",
            topics = listOf("agents", "orchestration", "typescript", "ai", "llm", "automation", "workflow", "agent-framework", "cli", "developer-tools"),
        )
        androidx.compose.runtime.CompositionLocalProvider(fr.arthurbrugiere.forgeline.ui.LocalOpenTopic provides {}) { RepoPreview(repoState.copy(details = details)) }
    }

    @Test
    fun repo_ref_sheet_dark() = snapshot(
        "repo_ref_sheet_dark",
        darkTheme = true,
        wholeScreen = true,
        beforeCapture = {
            composeRule.onNode(hasContentDescription("Browsing master. Switch branch or tag")).performClick()
            composeRule.mainClock.advanceTimeBy(1_000)
        },
    ) {
        RepoPreview(
            repoState.copy(
                tab = RepoTab.CODE,
                code = CodeState("", Loadable.Loaded(emptyList())),
                refs = Loadable.Loaded(
                    GitRefs(
                        branches = listOf("LOOA-700-recovery-tightloop", "master", "PAP-10015-per-use-join-leave-projects-and-agents", "release/2026.9"),
                        tags = listOf("v2026.916.1", "v2026.916.0"),
                    ),
                ),
            ),
        )
    }

    private val runStart = java.time.Instant.parse("2026-09-29T07:57:44Z")

    @Test
    fun run_failed_light() = snapshot("run_failed_light", darkTheme = false) { RunFailedShot() }

    @Test
    fun run_failed_dark() = snapshot("run_failed_dark", darkTheme = true) { RunFailedShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun run_failed_font_2_0_light() = snapshot("run_failed_font_2_0_light", darkTheme = false) { RunFailedShot() }

    @Composable
    private fun RunFailedShot() {
        RunScreen(
            state = RunUiState(
                repo = RepoId("gama-platform", "gama"),
                runId = 36539745670,
                run = workflowRun(36539745670, title = "Fix headless socket binding on container startup", conclusion = RunConclusion.FAILURE)
                    .copy(workflowName = "Build & Test", branch = "fix/headless-socket-bind", event = "pull_request", runNumber = 3988, attempt = 2),
                jobs = listOf(
                    RunJob(1, "build / Compile GAMA Core", RunStatus.COMPLETED, RunConclusion.SUCCESS, runStart, runStart.plusSeconds(142), emptyList()),
                    RunJob(
                        2, "test / Verify GAMA Headless (1/2)", RunStatus.COMPLETED, RunConclusion.FAILURE, runStart, runStart.plusSeconds(361),
                        listOf(RunStep(10, "Run headless model test suite", RunStatus.COMPLETED, RunConclusion.FAILURE)),
                    ),
                    RunJob(3, "test / Verify GAMA Headless (2/2)", RunStatus.IN_PROGRESS, null, runStart, null, emptyList()),
                    RunJob(4, "package / Build JDK Product", RunStatus.QUEUED, null, null, null, emptyList()),
                ),
            ),
            signedIn = true, onBack = {}, onRefresh = {}, onPerform = {}, onOpenJob = {}, onOpenUser = {}, onOpenInBrowser = {},
            onResultShown = {}, onErrorShown = {}, nowMillis = runStart.plusSeconds(400).toEpochMilli(),
        )
    }

    @Test
    fun dispatch_form_light() = snapshot("dispatch_form_light", darkTheme = false) { DispatchFormShot() }

    @Test
    fun dispatch_form_dark() = snapshot("dispatch_form_dark", darkTheme = true) { DispatchFormShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun dispatch_form_font_2_0_light() = snapshot("dispatch_form_font_2_0_light", darkTheme = false) { DispatchFormShot() }

    @Composable
    private fun DispatchFormShot() {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.background(fr.arthurbrugiere.forgeline.core.ui.soft.Soft.colors.ground)) {
            DispatchContent(
                state = DispatchUiState(
                    selected = Workflow(1, "Release", ".github/workflows/release.yml"),
                    ref = "master",
                    inputs = Loadable.Loaded(
                        listOf(
                            DispatchInput("channel", "Release channel to publish", DispatchInputType.CHOICE, true, "stable", listOf("stable", "beta", "nightly", "preview")),
                            DispatchInput("source_ref", "Stable source ref, or full immutable SHA for a preview build", DispatchInputType.STRING, true, "master", emptyList()),
                            DispatchInput("dry_run", "Build everything but publish nothing", DispatchInputType.BOOLEAN, false, "false", emptyList()),
                        ),
                    ),
                    values = mapOf("channel" to "beta", "source_ref" to "master", "dry_run" to "true"),
                ),
                onSelect = {}, onRefChange = {}, onRefDone = {}, onValueChange = { _, _ -> }, onStart = {}, onRetry = {},
            )
        }
    }

    @Test
    fun job_log_dark() = snapshot("job_log_dark", darkTheme = true) { JobLogShot() }

    @Test
    fun job_log_light() = snapshot("job_log_light", darkTheme = false) { JobLogShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun job_log_font_2_0_light() = snapshot("job_log_font_2_0_light", darkTheme = false) { JobLogShot() }

    @Composable
    private fun JobLogShot() {
        val start = java.time.Instant.parse("2026-09-29T07:57:44Z")
        fun step(number: Int, name: String, from: Long, to: Long, conclusion: RunConclusion = RunConclusion.SUCCESS) =
            RunStep(number, name, RunStatus.COMPLETED, conclusion, start.plusSeconds(from), start.plusSeconds(to))
        val vitest = "Run pnpm --filter @paperclipai/paperclip-runner test:typescript:vitest --shard=1/2"
        JobLogScreen(
            state = JobLogUiState(
                repo = RepoId("paperclipai", "paperclip"),
                jobId = 2,
                jobName = "ci / Verify Paperclip Runner (vitest 1/2)",
                job = RunJob(
                    2, "ci / Verify Paperclip Runner (vitest 1/2)", RunStatus.COMPLETED, RunConclusion.FAILURE, start, start.plusSeconds(361),
                    listOf(
                        step(1, "Set up job", 0, 3),
                        step(2, "Run actions/checkout@v7", 3, 5),
                        step(3, "Run pnpm/action-setup@v4", 5, 20),
                        step(4, vitest, 20, 358, RunConclusion.FAILURE),
                        step(5, "Post Run actions/checkout@v7", 358, 359),
                        step(6, "Complete job", 359, 361),
                    ),
                ),
                steps = Loadable.Loaded(
                    listOf(
                        LogStep("Set up job", 0, 4_000, RunConclusion.SUCCESS),
                        LogStep("Run actions/checkout@v7", 4_000, 9_000, RunConclusion.SUCCESS),
                        LogStep("Run pnpm/action-setup@v4", 9_000, 20_000, RunConclusion.SUCCESS),
                        LogStep(vitest, 20_000, 5_040_000, RunConclusion.FAILURE),
                        LogStep("Post Run actions/checkout@v7", 5_040_000, 5_042_000, RunConclusion.SUCCESS),
                        LogStep("Complete job", 5_042_000, 5_042_100, RunConclusion.SUCCESS),
                    ),
                ),
                opened = setOf(3),
                read = mapOf(
                    3 to StepRead(
                        Loadable.Loaded(
                            listOf(
                                LogEntry.Line("\u001B[32m ✓\u001B[39m src/live/runnerd-session.test.ts \u001B[2m(42 tests)\u001B[22m"),
                                LogEntry.Line("\u001B[31m ✗\u001B[39m src/live/runnerd-codex-transport.test.ts \u001B[2m(1 failed)\u001B[22m"),
                                LogEntry.Line("\u001B[2m Test Files \u001B[22m \u001B[1m\u001B[31m1 failed\u001B[39m\u001B[22m\u001B[2m | \u001B[22m\u001B[1m\u001B[32m76 passed\u001B[39m\u001B[22m\u001B[2m | \u001B[22m\u001B[33m1 skipped\u001B[39m"),
                                LogEntry.Line("\u001B[2m   Duration \u001B[22m 191.00s"),
                                LogEntry.Line("NativeSessionCloseUnrecoverableError: provider_transport_failed: runner did not durably suspend before checkpoint", LogLineKind.ERROR),
                                LogEntry.Line(" ❯ DurablePrpCodexTransport.#closeOnce src/live/runnerd-codex-transport.ts:4314:13", LogLineKind.ERROR),
                                LogEntry.Line("Process completed with exit code 1.", LogLineKind.ERROR),
                            ),
                        ),
                        start = 5_020_000,
                        lines = 300,
                    ),
                ),
            ),
            onBack = {}, onRetry = {}, onToggleStep = {}, onOpenFailed = { null }, onRetryStep = {}, onLoadEarlier = {},
            onToggleGroup = { _, _ -> }, onSignIn = {}, onOpenInBrowser = {},
        )
    }

    @Test
    fun repo_issues_dark() = snapshot("repo_issues_dark", darkTheme = true) {
        RepoPreview(
            repoState.copy(
                tab = RepoTab.ISSUES,
                issues = Loadable.Loaded(listOf(issueSummary(14127, "Heartbeat recovery escalates too early"), issueSummary(14121, "Wake-queue reopen activity record names"))),
            ),
        )
    }

    @Test
    fun file_code_dark() = snapshot("file_code_dark", darkTheme = true, awaitTag = CODE_HIGHLIGHTED_TAG) { FileCodeShot() }

    @Test
    fun file_code_light() = snapshot("file_code_light", darkTheme = false, awaitTag = CODE_HIGHLIGHTED_TAG) { FileCodeShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun file_code_font_2_0_light() = snapshot("file_code_font_2_0_light", darkTheme = false, awaitTag = CODE_HIGHLIGHTED_TAG) { FileCodeShot() }

    @Composable
    private fun FileCodeShot() {
        FileScreen(
            state = FileUiState(
                target = FileTarget(RepoId("octo", "repo"), "src/Main.kt", "main"),
                content = Loadable.Loaded(
                    FileContent.Text("package demo\n\n// Entry point\nfun main() {\n    val answer = 42\n    println(\"Answer: \$answer\")\n}\n"),
                ),
                webUrl = "https://github.com/octo/repo/blob/main/src/Main.kt",
                readmeContext = ReadmeContext("https://raw.example/", "https://blob.example/"),
            ),
            onBack = {}, onRetry = {}, onOpenInBrowser = {}, onLinkClick = {}, onCopy = {},
        )
    }

    @Test
    fun issue_light() = snapshot("issue_light", darkTheme = false, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        val ref = IssueRef(RepoId("paperclipai", "paperclip"), 14127)
        val at = java.time.Instant.parse("2026-09-26T08:00:00Z")
        IssueScreen(
            state = IssueUiState(
                ref = ref,
                issue = issueDetails(ref, "Heartbeat recovery escalates too early")
                    .copy(labels = listOf(Label("bug", "d73a4a")), reactions = mapOf(Reaction.THUMBS_UP to 4)),
                items = listOf(
                    comment(1, "Same here on 2026.9, it happens after every restart.", login = "hubot"),
                    TimelineItem.StateChanged(StateChange.CLOSED, ForgeUser("maintainer", null, null), "completed", at),
                ),
            ),
            canComment = true, onDraftChange = {}, onSendComment = {}, onToggleOpen = {}, onSignIn = {}, onCommentNoticeShown = {},
            onBack = {}, onRefresh = {}, onLoadMore = {}, onOpenIssue = {}, onOpenRepo = {}, onOpenUser = {}, onOpenInBrowser = {},
            onLinkClick = {}, onErrorShown = {}, nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    /** Where the long conversation below is sent once it is on screen. */
    private val jump = androidx.compose.runtime.mutableStateOf<fr.arthurbrugiere.forgeline.issue.ScrollTarget?>(null)

    /** In the middle of a long conversation: both ends are one tap away. */
    @Composable
    private fun LongIssue() {
        val ref = IssueRef(RepoId("paperclipai", "paperclip"), 14127)
        IssueScreen(
            state = IssueUiState(
                ref = ref,
                issue = issueDetails(ref, "Heartbeat recovery escalates too early"),
                items = (1..30L).map { comment(it, "Remark $it: it happens after every restart.", login = "hubot") },
                scrollTo = jump.value,
            ),
            canComment = true, onDraftChange = {}, onSendComment = {}, onToggleOpen = {}, onSignIn = {}, onCommentNoticeShown = {},
            onBack = {}, onRefresh = {}, onLoadMore = {}, onOpenIssue = {}, onOpenRepo = {}, onOpenUser = {}, onOpenInBrowser = {},
            onLinkClick = {}, onErrorShown = {}, nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    /**
     * Sends the conversation to its 15th remark and lets the list settle there. Time passes frame by frame and no
     * faster than a real clock, the main thread taking what other threads have finished in between, as on a device:
     * a test clock that runs ahead is done holding the list in place before the comments have been laid out.
     */
    private fun jumpAndSettle() {
        composeRule.mainClock.autoAdvance = false
        jump.value = fr.arthurbrugiere.forgeline.issue.ScrollTarget.Item(14)
        repeat(125) {
            composeRule.mainClock.advanceTimeByFrame()
            Thread.sleep(16)
            composeRule.waitForIdle()
        }
    }

    @Test
    fun issue_jump_light() = snapshot("issue_jump_light", darkTheme = false, awaitText = "Remark 1:", awaitGoneTag = MARKDOWN_PENDING_TAG, beforeCapture = ::jumpAndSettle) { LongIssue() }

    @Test
    fun issue_jump_dark() = snapshot("issue_jump_dark", darkTheme = true, awaitText = "Remark 1:", awaitGoneTag = MARKDOWN_PENDING_TAG, beforeCapture = ::jumpAndSettle) { LongIssue() }

    /** A short conversation, so the comment box that closes it is on screen. */
    @Composable
    private fun IssueWithComposer(state: (IssueUiState) -> IssueUiState, canComment: Boolean = true, suggestions: fr.arthurbrugiere.forgeline.issue.ReferenceOffer = fr.arthurbrugiere.forgeline.issue.ReferenceOffer()) {
        val ref = IssueRef(RepoId("paperclipai", "paperclip"), 14127)
        IssueScreen(
            state = state(
                IssueUiState(
                    ref = ref,
                    issue = issueDetails(ref, "Heartbeat recovery escalates too early").copy(body = "It pages after one missed beat."),
                    items = listOf(comment(1, "Same here on 2026.9.", login = "hubot")),
                ),
            ),
            canComment = canComment, onDraftChange = {}, onSendComment = {}, onToggleOpen = {}, onSignIn = {}, onCommentNoticeShown = {},
            onBack = {}, onRefresh = {}, onLoadMore = {}, onOpenIssue = {}, onOpenRepo = {}, onOpenUser = {}, onOpenInBrowser = {},
            onLinkClick = {}, onErrorShown = {}, nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
            suggestions = suggestions,
        )
    }

    @Test
    fun issue_reference_suggestions_light() = snapshot("issue_reference_suggestions_light", darkTheme = false, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        IssueWithComposer(
            { it.copy(items = listOf(comment(1, "Same here on 2026.9, like #14120.", login = "hubot")), draft = "Fixed by #inst") },
            // The recent ones that match show while the forge is searched.
            suggestions = fr.arthurbrugiere.forgeline.issue.ReferenceOffer(
                listOf(issueSummary(14129, "Keep install flags on retry", isPullRequest = true), issueSummary(13990, "Installer ignores the proxy setting")),
                isLoading = true,
            ),
        )
    }

    @Test
    fun issue_comment_empty_light() = snapshot("issue_comment_empty_light", darkTheme = false, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        IssueWithComposer({ it })
    }

    @Test
    fun issue_comment_written_dark() = snapshot("issue_comment_written_dark", darkTheme = true, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        IssueWithComposer({ it.copy(draft = "Confirmed on 2026.10 too. The threshold in `heartbeat.yml` is read as seconds, not beats.") })
    }

    @Test
    fun issue_comment_refused_light() = snapshot("issue_comment_refused_light", darkTheme = false, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        IssueWithComposer({ it.copy(draft = "Confirmed on 2026.10 too.", commentError = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(403, "locked")) })
    }

    @Test
    fun issue_comment_rewrite_light() = snapshot("issue_comment_rewrite_light", darkTheme = false, awaitText = "Rewriting your comment", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        IssueWithComposer({ it.copy(me = "hubot", editing = 1, draft = "Same here on 2026.10, it happens after every restart.", canChangeState = true) })
    }

    @Test
    fun issue_comment_preview_dark() = snapshot(
        "issue_comment_preview_dark", darkTheme = true, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG,
        beforeCapture = {
            composeRule.onNodeWithContentDescription("Preview").performClick()
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(hasText("not minutes", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            composeRule.waitUntil(10_000) { composeRule.onAllNodes(hasTestTag(MARKDOWN_PENDING_TAG), useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
        },
    ) {
        IssueWithComposer({ it.copy(draft = "Confirmed on **2026.10** too. The threshold in `heartbeat.yml` is read as seconds:\n\n- not beats\n- not minutes") })
    }

    @Test
    fun issue_comment_menu_light() = snapshot(
        "issue_comment_menu_light", darkTheme = false, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG, wholeScreen = true,
        beforeCapture = { composeRule.onAllNodesWithContentDescription("Comment options")[1].performClick() },
    ) {
        IssueWithComposer({ it.copy(me = "hubot") })
    }

    @Test
    fun issue_close_light() = snapshot("issue_close_light", darkTheme = false, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        IssueWithComposer({ it.copy(canChangeState = true, draft = "Fixed in 2026.10.") })
    }

    @Test
    fun issue_reopen_refused_dark() = snapshot("issue_reopen_refused_dark", darkTheme = true, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        IssueWithComposer({
            it.copy(
                issue = it.issue?.copy(state = fr.arthurbrugiere.forgeline.core.model.IssueState.CLOSED),
                canChangeState = true,
                stateError = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(403, "no"),
            )
        })
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun issue_close_font_2_0_light() = snapshot(
        "issue_close_font_2_0_light", darkTheme = false, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG,
        // The actions at the foot of the composer, where the close button and the send tile sit at large text.
        beforeCapture = {
            composeRule.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(hasContentDescription("Comment"))
        },
    ) {
        IssueWithComposer({ it.copy(canChangeState = true) })
    }

    @Test
    fun issue_locked_light() = snapshot("issue_locked_light", darkTheme = false, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        val maintainer = ForgeUser("maintainer", null, null)
        val at = java.time.Instant.parse("2026-09-26T09:30:00Z")
        IssueWithComposer({
            it.copy(
                issue = it.issue?.copy(
                    state = fr.arthurbrugiere.forgeline.core.model.IssueState.CLOSED, isLocked = true,
                    assignees = listOf(maintainer), milestone = fr.arthurbrugiere.forgeline.core.model.Milestone(4, "2026.10"),
                ),
                items = it.items + listOf(
                    TimelineItem.Event(fr.arthurbrugiere.forgeline.core.model.ConversationEvent.ASSIGNED, maintainer, "maintainer", at),
                    TimelineItem.Event(fr.arthurbrugiere.forgeline.core.model.ConversationEvent.LOCKED, maintainer, null, at),
                    TimelineItem.Event(fr.arthurbrugiere.forgeline.core.model.ConversationEvent.CONVERTED_TO_DISCUSSION, maintainer, null, at),
                ),
            )
        })
    }

    @Composable
    private fun ManageSheetPreview(page: ManagePage, change: (IssueUiState) -> IssueUiState = { it }) {
        val ref = IssueRef(RepoId("paperclipai", "paperclip"), 14127)
        val labels = listOf(Label("bug", "d73a4a"), Label("enhancement", "a2eeef"), Label("needs triage", "fbca04"), Label("question", "d876e3"))
        val people = listOf(ForgeUser("cryppadotta", null, null), ForgeUser("devinfoley", null, null))
        val milestone = fr.arthurbrugiere.forgeline.core.model.Milestone(4, "2026.10")
        val state = IssueUiState(
            ref,
            issueDetails(ref, "Heartbeat recovery escalates too early").copy(labels = labels.take(1), assignees = people.take(1), milestone = milestone),
            access = fr.arthurbrugiere.forgeline.core.model.RepoAccess.ADMIN, canChangeState = true,
            supported = fr.arthurbrugiere.forgeline.core.model.ConversationAction.entries.toSet(),
            manage = ManageUiState(Loadable.Loaded(labels), Loadable.Loaded(people), Loadable.Loaded(listOf(milestone)), pinned = false),
        )
        // The sheet's own ground, without the sheet: its content is what is drawn here.
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().background(fr.arthurbrugiere.forgeline.core.ui.soft.Soft.colors.ground).padding(top = androidx.compose.ui.unit.Dp(24f)),
        ) {
            IssueManageContent(change(state), ManageActions(), onDismiss = {}, startPage = page, nowMillis = java.time.Instant.parse("2026-10-02T10:00:00Z").toEpochMilli())
        }
    }

    // The calendar rings today's date: a month far from now keeps these pictures the same from one day to the next.
    private val farDueDate = java.time.LocalDate.parse("2031-03-14")

    @Test
    fun issue_manage_due_date_light() = snapshot("issue_manage_due_date_light", darkTheme = false) {
        ManageSheetPreview(ManagePage.DUE_DATE) { it.copy(issue = it.issue?.copy(dueDate = farDueDate)) }
    }

    @Test
    fun issue_manage_due_date_dark() = snapshot("issue_manage_due_date_dark", darkTheme = true) {
        ManageSheetPreview(ManagePage.DUE_DATE) { it.copy(issue = it.issue?.copy(dueDate = farDueDate)) }
    }

    @Test
    fun issue_manage_time_light() = snapshot("issue_manage_time_light", darkTheme = false) {
        ManageSheetPreview(ManagePage.TIME) {
            it.copy(
                manage = it.manage.copy(
                    tracking = Loadable.Loaded(fr.arthurbrugiere.forgeline.core.model.TimeTracking(9_000, java.time.Instant.parse("2026-10-02T09:20:00Z"))),
                ),
            )
        }
    }

    @Test
    fun issue_manage_dependencies_dark() = snapshot("issue_manage_dependencies_dark", darkTheme = true) {
        ManageSheetPreview(ManagePage.DEPENDENCIES) {
            val repo = it.ref.repo
            it.copy(
                manage = it.manage.copy(
                    dependencies = Loadable.Loaded(
                        listOf(
                            fr.arthurbrugiere.forgeline.core.model.LinkedIssue(IssueRef(repo, 13990), "Installer ignores the proxy setting", fr.arthurbrugiere.forgeline.core.model.IssueState.CLOSED),
                            fr.arthurbrugiere.forgeline.core.model.LinkedIssue(IssueRef(RepoId("paperclipai", "docs"), 212), "Document the heartbeat thresholds", fr.arthurbrugiere.forgeline.core.model.IssueState.OPEN),
                        ),
                    ),
                ),
            )
        }
    }

    @Test
    fun issue_manage_menu_light() = snapshot("issue_manage_menu_light", darkTheme = false) { ManageSheetPreview(ManagePage.MENU) }

    @Test
    fun issue_manage_menu_dark() = snapshot("issue_manage_menu_dark", darkTheme = true) { ManageSheetPreview(ManagePage.MENU) }

    @Test
    fun issue_manage_labels_dark() = snapshot("issue_manage_labels_dark", darkTheme = true) { ManageSheetPreview(ManagePage.LABELS) }

    @Test
    fun issue_manage_assignees_light() = snapshot("issue_manage_assignees_light", darkTheme = false) { ManageSheetPreview(ManagePage.ASSIGNEES) }

    @Test
    fun issue_manage_delete_refused_light() = snapshot("issue_manage_delete_refused_light", darkTheme = false) {
        ManageSheetPreview(ManagePage.DELETE) { it.copy(manage = it.manage.copy(error = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(403, "no"))) }
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun issue_manage_menu_font_2_0_light() = snapshot("issue_manage_menu_font_2_0_light", darkTheme = false) { ManageSheetPreview(ManagePage.MENU) }

    @Test
    fun issue_comment_signed_out_light() = snapshot("issue_comment_signed_out_light", darkTheme = false, awaitText = "Same here on 2026.9", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        IssueWithComposer({ it }, canComment = false)
    }

    @Composable
    private fun NewIssue(state: (NewIssueUiState) -> NewIssueUiState, signedIn: Boolean = true) {
        NewIssueScreen(
            state = state(NewIssueUiState(RepoId("paperclipai", "paperclip"))), signedIn = signedIn,
            onTitleChange = {}, onBodyChange = {}, onSend = {}, onSignIn = {}, onBack = {},
        )
    }

    @Test
    fun new_issue_empty_light() = snapshot("new_issue_empty_light", darkTheme = false) { NewIssue({ it }) }

    @Test
    fun new_issue_written_dark() = snapshot("new_issue_written_dark", darkTheme = true) { NewIssueWrittenShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun new_issue_written_font_2_0_light() = snapshot("new_issue_written_font_2_0_light", darkTheme = false) { NewIssueWrittenShot() }

    @Composable
    private fun NewIssueWrittenShot() {
        NewIssue({
            it.copy(
                title = "Heartbeat recovery escalates too early",
                body = "It pages after one missed beat.\n\nSteps:\n1. Stop the runner\n2. Wait 30 seconds\n\nExpected: three missed beats before paging.",
            )
        })
    }

    @Test
    fun new_issue_refused_light() = snapshot("new_issue_refused_light", darkTheme = false) {
        NewIssue({ it.copy(title = "Heartbeat recovery escalates too early", body = "It pages after one missed beat.", error = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(410, "disabled")) })
    }

    @Test
    fun new_issue_signed_out_light() = snapshot("new_issue_signed_out_light", darkTheme = false) { NewIssue({ it }, signedIn = false) }

    private val shownRelease = fr.arthurbrugiere.forgeline.core.model.Release(
        tag = "v2026.916.1",
        name = "September: heartbeats that recover on their own",
        body = "## What's new\n\n- Heartbeat recovery waits three beats before paging\n- The installer honours the proxy setting\n\nSee the [upgrade guide](docs/UPGRADE.md).",
        // The same time of day as the "now" these pictures are taken at: "4 days ago" counts calendar days, which a
        // release published late in the evening would make 4 in one time zone and 5 in another.
        publishedAt = java.time.Instant.parse("2026-09-22T10:00:00Z"),
        isPrerelease = false,
        author = ForgeUser("cryppadotta", null, null),
        assets = listOf(
            fr.arthurbrugiere.forgeline.core.model.ReleaseAsset("paperclip-2026.916.1-linux-amd64.tar.gz", 122_204_040, 4_321, "https://example.org/a"),
            fr.arthurbrugiere.forgeline.core.model.ReleaseAsset("paperclip-2026.916.1.apk", 6_081_740, 1_532, "https://example.org/b"),
            fr.arthurbrugiere.forgeline.core.model.ReleaseAsset("checksums.txt", 512, 87, "https://example.org/c"),
        ),
        zipUrl = "https://example.org/zip", tarUrl = "https://example.org/tar",
        reactions = mapOf(Reaction.HOORAY to 12, Reaction.ROCKET to 3),
        isLatest = true,
    )

    @Composable
    private fun ReleasePreview(release: fr.arthurbrugiere.forgeline.core.model.Release = shownRelease) {
        fr.arthurbrugiere.forgeline.release.ReleaseScreen(
            state = fr.arthurbrugiere.forgeline.release.ReleaseUiState(RepoId("paperclipai", "paperclip"), release.tag, release),
            onBack = {}, onRefresh = {}, onOpenRepo = {}, onOpenUser = {}, onDownload = {}, onOpenInBrowser = {}, onLinkClick = {}, onErrorShown = {},
            nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    private val shownSettings = fr.arthurbrugiere.forgeline.core.model.RepoSettings(
        description = "Open-source orchestration for zero-human companies",
        website = "https://paperclip.ing",
        topics = listOf("agents", "orchestration", "typescript"),
        defaultBranch = "master",
        switches = linkedMapOf(
            fr.arthurbrugiere.forgeline.core.model.RepoSwitch.ISSUES to true,
            fr.arthurbrugiere.forgeline.core.model.RepoSwitch.WIKI to false,
            fr.arthurbrugiere.forgeline.core.model.RepoSwitch.DISCUSSIONS to true,
            fr.arthurbrugiere.forgeline.core.model.RepoSwitch.PROJECTS to false,
            fr.arthurbrugiere.forgeline.core.model.RepoSwitch.MERGE_COMMIT to false,
            fr.arthurbrugiere.forgeline.core.model.RepoSwitch.SQUASH_MERGE to true,
            fr.arthurbrugiere.forgeline.core.model.RepoSwitch.DELETE_BRANCH_ON_MERGE to true,
        ),
    )

    @Composable
    private fun RepoSettingsPreview(
        settings: fr.arthurbrugiere.forgeline.core.model.RepoSettings? = shownSettings,
        repo: RepoId = RepoId("paperclipai", "paperclip"),
        error: fr.arthurbrugiere.forgeline.core.forge.ForgeError? = null,
    ) {
        fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsScreen(
            state = fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsUiState(repo, settings, error = error),
            onBack = {}, onRefresh = {}, onChange = {}, onLoadBranches = {}, onOpenUrl = {}, onRefusalShown = {}, onErrorShown = {},
        )
    }

    @Test
    fun repo_settings_light() = snapshot("repo_settings_light", darkTheme = false) { RepoSettingsPreview() }

    @Test
    fun repo_settings_dark() = snapshot("repo_settings_dark", darkTheme = true) { RepoSettingsPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun repo_settings_font_2_0_light() = snapshot("repo_settings_font_2_0_light", darkTheme = false) { RepoSettingsPreview() }

    // A chip off the edge of the strip at large text is scrolled to first, as a thumb would.
    private fun settingsTab(name: String): () -> Unit = { composeRule.onNodeWithText(name).performScrollTo().performClick() }

    @Test
    fun repo_settings_features_light() = snapshot("repo_settings_features_light", darkTheme = false, beforeCapture = settingsTab("Features")) { RepoSettingsPreview() }

    @Test
    fun repo_settings_merging_dark() = snapshot("repo_settings_merging_dark", darkTheme = true, beforeCapture = settingsTab("Merging")) { RepoSettingsPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun repo_settings_danger_font_2_0_light() = snapshot("repo_settings_danger_font_2_0_light", darkTheme = false, beforeCapture = settingsTab("Danger zone")) { RepoSettingsPreview() }

    @Test
    fun repo_settings_undo_light() = snapshot("repo_settings_undo_light", darkTheme = false, beforeCapture = settingsTab("Features"), awaitText = "Wiki switched on") {
        fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsScreen(
            state = fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsUiState(
                RepoId("paperclipai", "paperclip"), shownSettings,
                applied = fr.arthurbrugiere.forgeline.repo.settings.Applied(
                    1,
                    change = fr.arthurbrugiere.forgeline.core.model.RepoSettingsChange.Switch(fr.arthurbrugiere.forgeline.core.model.RepoSwitch.WIKI, true),
                    undo = fr.arthurbrugiere.forgeline.core.model.RepoSettingsChange.Switch(fr.arthurbrugiere.forgeline.core.model.RepoSwitch.WIKI, false),
                ),
            ),
            onBack = {}, onRefresh = {}, onChange = {}, onLoadBranches = {}, onOpenUrl = {}, onRefusalShown = {}, onErrorShown = {},
        )
    }

    @Test
    fun repo_settings_forgejo_merging_light() = snapshot("repo_settings_forgejo_merging_light", darkTheme = false, beforeCapture = settingsTab("Merging")) {
        RepoSettingsPreview(
            shownSettings.copy(
                defaultMerge = fr.arthurbrugiere.forgeline.core.model.MergeMethod.SQUASH,
                switches = shownSettings.switches + (fr.arthurbrugiere.forgeline.core.model.RepoSwitch.FAST_FORWARD_MERGE to true),
            ),
            RepoId("forgejo", "forgejo", ForgeInstance.Codeberg),
        )
    }

    @Test
    fun repo_settings_gitlab_light() = snapshot("repo_settings_gitlab_light", darkTheme = false) {
        RepoSettingsPreview(
            fr.arthurbrugiere.forgeline.core.model.RepoSettings(
                description = "", hasWebsite = false, defaultBranch = "main",
                switches = linkedMapOf(
                    fr.arthurbrugiere.forgeline.core.model.RepoSwitch.ISSUES to true,
                    fr.arthurbrugiere.forgeline.core.model.RepoSwitch.PULL_REQUESTS to true,
                    fr.arthurbrugiere.forgeline.core.model.RepoSwitch.CI to true,
                    fr.arthurbrugiere.forgeline.core.model.RepoSwitch.SQUASH_MERGE to true,
                    fr.arthurbrugiere.forgeline.core.model.RepoSwitch.REQUIRE_PIPELINE to false,
                ),
                membersOnly = setOf(fr.arthurbrugiere.forgeline.core.model.RepoSwitch.CI),
                mergeStyle = fr.arthurbrugiere.forgeline.core.model.MergeStyle.SEMI_LINEAR,
            ),
            RepoId("gitlab-org", "gitlab-runner", ForgeInstance.GitLab),
        )
    }

    @Test
    fun repo_settings_danger_light() = snapshot(
        "repo_settings_danger_light", darkTheme = false,
        beforeCapture = { composeRule.onNodeWithText("Danger zone").performClick() },
    ) { RepoSettingsPreview() }

    @Test
    fun repo_settings_danger_dark() = snapshot(
        "repo_settings_danger_dark", darkTheme = true,
        beforeCapture = { composeRule.onNodeWithText("Danger zone").performClick() },
    ) { RepoSettingsPreview() }

    @Test
    fun repo_settings_delete_refused_light() = snapshot(
        "repo_settings_delete_refused_light", darkTheme = false, wholeScreen = true,
        beforeCapture = {
            composeRule.onNodeWithText("Danger zone").performClick()
            composeRule.onNodeWithText("Delete this repository").performClick()
        },
    ) {
        fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsScreen(
            state = fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsUiState(RepoId("paperclipai", "paperclip"), shownSettings, refused = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unauthorized),
            onBack = {}, onRefresh = {}, onChange = {}, onLoadBranches = {}, onOpenUrl = {}, onRefusalShown = {}, onErrorShown = {},
        )
    }

    @Test
    fun repo_settings_pages_light() = snapshot(
        "repo_settings_pages_light", darkTheme = false,
        beforeCapture = { composeRule.onNodeWithText("Pages").performClick() },
    ) {
        fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsScreen(
            state = fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsUiState(
                RepoId("paperclipai", "paperclip"), shownSettings,
                pages = fr.arthurbrugiere.forgeline.core.model.PagesSite(
                    published = true, url = "https://paperclip.ing/", canPublish = true,
                    build = fr.arthurbrugiere.forgeline.core.model.PagesBuild.Branch("master", "/docs"), httpsEnforced = true, customDomain = "paperclip.ing",
                ),
            ),
            onBack = {}, onRefresh = {}, onChange = {}, onLoadBranches = {}, onOpenUrl = {}, onRefusalShown = {}, onErrorShown = {},
        )
    }

    @Test
    fun repo_settings_pages_source_light() = snapshot(
        "repo_settings_pages_source_light", darkTheme = false, wholeScreen = true,
        beforeCapture = {
            composeRule.onNodeWithText("Pages").performClick()
            composeRule.onNodeWithText("Publish a website").performClick()
            composeRule.onNodeWithText("A branch").performClick()
        },
    ) {
        fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsScreen(
            state = fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsUiState(
                RepoId("paperclipai", "paperclip"), shownSettings,
                pages = fr.arthurbrugiere.forgeline.core.model.PagesSite(published = false, canPublish = true),
                branches = fr.arthurbrugiere.forgeline.repo.Loadable.Loaded(listOf("master", "gh-pages")),
            ),
            onBack = {}, onRefresh = {}, onChange = {}, onLoadBranches = {}, onOpenUrl = {}, onRefusalShown = {}, onErrorShown = {},
        )
    }

    @Composable
    private fun RepoSettingsSheetPreview(mayDelete: Boolean? = true) {
        fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsScreen(
            state = fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsUiState(RepoId("paperclipai", "paperclip"), shownSettings, mayDelete = mayDelete),
            onBack = {}, onRefresh = {}, onChange = {}, onLoadBranches = {}, onOpenUrl = {}, onRefusalShown = {}, onErrorShown = {},
        )
    }

    private fun openRow(text: String): () -> Unit = {
        settingsTab("Danger zone")()
        // At large text the last of the danger zone is below the fold.
        composeRule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToNode(hasText(text))
        composeRule.onNodeWithText(text).performClick()
    }

    @Test
    fun repo_settings_delete_light() = snapshot("repo_settings_delete_light", darkTheme = false, wholeScreen = true, beforeCapture = openRow("Delete this repository")) { RepoSettingsSheetPreview() }

    @Test
    fun repo_settings_delete_dark() = snapshot("repo_settings_delete_dark", darkTheme = true, wholeScreen = true, beforeCapture = openRow("Delete this repository")) { RepoSettingsSheetPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun repo_settings_delete_font_2_0_light() =
        snapshot("repo_settings_delete_font_2_0_light", darkTheme = false, wholeScreen = true, beforeCapture = openRow("Delete this repository")) { RepoSettingsSheetPreview() }

    @Test
    fun repo_settings_delete_sign_in_light() =
        snapshot("repo_settings_delete_sign_in_light", darkTheme = false, wholeScreen = true, beforeCapture = openRow("Delete this repository")) { RepoSettingsSheetPreview(mayDelete = false) }

    @Test
    fun repo_settings_visibility_light() = snapshot("repo_settings_visibility_light", darkTheme = false, wholeScreen = true, beforeCapture = {
        openRow("Visibility")()
        composeRule.onNodeWithText("Private").performClick()
    }) { RepoSettingsSheetPreview() }

    @Test
    fun repo_settings_archive_dark() = snapshot("repo_settings_archive_dark", darkTheme = true, wholeScreen = true, beforeCapture = openRow("Archive")) { RepoSettingsSheetPreview() }

    @Test
    fun repo_settings_deleted_light() = snapshot("repo_settings_deleted_light", darkTheme = false) {
        fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsScreen(
            state = fr.arthurbrugiere.forgeline.repo.settings.RepoSettingsUiState(RepoId("paperclipai", "paperclip"), shownSettings, deleted = fr.arthurbrugiere.forgeline.core.model.RepoDeletion.SCHEDULED),
            onBack = {}, onRefresh = {}, onChange = {}, onLoadBranches = {}, onOpenUrl = {}, onRefusalShown = {}, onErrorShown = {},
        )
    }

    @Test
    fun repo_settings_error_light() = snapshot("repo_settings_error_light", darkTheme = false) {
        RepoSettingsPreview(settings = null, error = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network)
    }

    private val shownCheck = fr.arthurbrugiere.forgeline.core.model.CheckReport(
        name = "Code Health Review (main)",
        state = fr.arthurbrugiere.forgeline.core.model.CheckState.FAILURE,
        app = "Code Health",
        title = "PR Check",
        summary = "## Quality Gate Failed\n\n**Gates Failed**\n\n- New code is healthy `(4 new files below 9.00)`\n- Enforce critical rules `(7 files with Bumpy Road Ahead)`\n\n**Gates Passed**\n\n- 1 Quality Gate Passed",
        text = "### Declining Code Health\n\n* Complex Conditional **CameraHelper.java**: keyPressed\n* Complex Method **ZipBuilder.java**: zip",
        completedAt = java.time.Instant.parse("2026-09-22T10:00:00Z"),
        detailsUrl = "https://health.example/results/7",
        url = "https://github.com/paperclipai/paperclip/runs/4242",
    )

    @Composable
    private fun CheckPreview(report: fr.arthurbrugiere.forgeline.core.model.CheckReport? = shownCheck, error: fr.arthurbrugiere.forgeline.core.forge.ForgeError? = null) {
        fr.arthurbrugiere.forgeline.pull.CheckScreen(
            state = fr.arthurbrugiere.forgeline.pull.CheckUiState(RepoId("paperclipai", "paperclip"), 4242, "Code Health Review (main)", report, error = error),
            onBack = {}, onRefresh = {}, onOpenUrl = {}, onLinkClick = {}, onErrorShown = {},
            nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun check_light() = snapshot("check_light", darkTheme = false, awaitText = "Declining Code Health") { CheckPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun check_font_2_0_light() = snapshot("check_font_2_0_light", darkTheme = false, awaitText = "Declining Code Health") { CheckPreview() }

    @Test
    fun check_dark() = snapshot("check_dark", darkTheme = true, awaitText = "Declining Code Health") { CheckPreview() }

    @Test
    fun check_without_a_report_light() = snapshot("check_without_a_report_light", darkTheme = false) {
        CheckPreview(shownCheck.copy(state = fr.arthurbrugiere.forgeline.core.model.CheckState.SUCCESS, title = null, summary = null, text = null, detailsUrl = null))
    }

    @Test
    fun check_error_light() = snapshot("check_error_light", darkTheme = false) { CheckPreview(report = null, error = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Network) }

    @Test
    fun release_light() = snapshot("release_light", darkTheme = false, awaitText = "Heartbeat recovery waits") { ReleasePreview() }

    @Test
    fun release_dark() = snapshot("release_dark", darkTheme = true, awaitText = "Heartbeat recovery waits") { ReleasePreview() }

    @Test
    fun release_prerelease_bare_light() = snapshot("release_prerelease_bare_light", darkTheme = false) {
        ReleasePreview(fr.arthurbrugiere.forgeline.core.model.Release("v2026.1001.0-rc.1", null, null, java.time.Instant.parse("2026-09-25T10:00:00Z"), true, null))
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun release_font_2_0_light() = snapshot("release_font_2_0_light", darkTheme = false, awaitText = "Heartbeat recovery waits") { ReleasePreview() }

    @Test
    fun repo_releases_light() = snapshot("repo_releases_light", darkTheme = false, beforeCapture = { composeRule.onAllNodes(hasScrollAction())[0].performScrollToIndex(1) }) {
        RepoPreview(
            repoState.copy(
                tab = RepoTab.RELEASES,
                releases = Loadable.Loaded(
                    listOf(
                        fr.arthurbrugiere.forgeline.core.model.Release("v2026.1001.0-rc.1", null, null, java.time.Instant.parse("2026-09-25T10:00:00Z"), true, null),
                        shownRelease,
                        fr.arthurbrugiere.forgeline.core.model.Release("v2026.831.1", "August", null, java.time.Instant.parse("2026-08-31T10:00:00Z"), false, null),
                    ),
                ),
            ),
        )
    }

    @Test
    fun user_dark() = snapshot("user_dark", darkTheme = true) { UserShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun user_font_2_0_light() = snapshot("user_font_2_0_light", darkTheme = false) { UserShot() }

    @Composable
    private fun UserShot() {
        UserScreen(
            state = UserUiState(
                login = "octocat",
                profile = userProfile("octocat", name = "The Octocat").copy(
                    location = "San Francisco",
                    website = "https://github.blog",
                    links = listOfNotNull(
                        fr.arthurbrugiere.forgeline.core.model.ProfileLink.email("octocat@example.org"),
                        fr.arthurbrugiere.forgeline.core.model.ProfileLink.of("https://fosstodon.org/@octocat"),
                        fr.arthurbrugiere.forgeline.core.model.ProfileLink.of("https://matrix.to/#/@octocat:matrix.org"),
                        fr.arthurbrugiere.forgeline.core.model.ProfileLink.of("https://signal.me/#eu/abc"),
                        fr.arthurbrugiere.forgeline.core.model.ProfileLink.of("https://bsky.app/profile/octocat.bsky.social"),
                    ),
                ),
                repos = Loadable.Loaded(
                    listOf(
                        RepoSummary(RepoId("octocat", "Hello-World"), "My first repository on GitHub!", "Kotlin", 2_500, 10, false, null),
                        RepoSummary(RepoId("octocat", "dotfiles"), "What my machines start from.", "Shell", 0, 0, false, null, isPrivate = true),
                    ),
                ),
                following = false,
                contributions = shotContributions,
            ),
            signedIn = true, onBack = {}, onSelectTab = {}, onRetry = {}, onToggleFollow = {}, onSignIn = {}, onOpenRepo = {},
            onOpenUrl = {}, onFollowFailureShown = {},
        )
    }

    /** A year of weekdays busier than weekends, and a quiet August, the same at every run. */
    private val shotContributions = run {
        val random = java.util.Random(7)
        val today = java.time.LocalDate.now()
        fr.arthurbrugiere.forgeline.core.model.Contributions(
            (0L until 371L).associate { back ->
                val day = today.minusDays(back)
                val weekend = day.dayOfWeek.value >= 6
                val quiet = day.monthValue == 8
                day to if (quiet || random.nextInt(10) < (if (weekend) 7 else 2)) 0 else random.nextInt(if (weekend) 4 else 14)
            },
        )
    }

    @Test
    fun user_light() = snapshot("user_light", darkTheme = false) { UserShot() }

    @Test
    fun collections_light() = snapshot("collections_light", darkTheme = false) {
        fr.arthurbrugiere.forgeline.collections.CollectionsScreen(
            state = fr.arthurbrugiere.forgeline.collections.CollectionsUiState(
                collections = listOf(
                    fr.arthurbrugiere.forgeline.core.model.RepoCollection("c1", "⛓️ Matrix tools", 4),
                    fr.arthurbrugiere.forgeline.core.model.RepoCollection("c2", "📱 Used on my Android", 8),
                    fr.arthurbrugiere.forgeline.core.model.RepoCollection("c3", "Reading list", 0),
                ),
                importable = listOf(fr.arthurbrugiere.forgeline.core.model.Account("github:github.com:octocat", fr.arthurbrugiere.forgeline.core.model.ForgeInstance.GitHub, ForgeUser("octocat", null, null))),
            ),
            onBack = {}, onOpenCollection = {}, onCreate = {}, onImport = {}, onImportShown = {},
        )
    }

    @Test
    fun collection_dark() = snapshot("collection_dark", darkTheme = true) {
        fr.arthurbrugiere.forgeline.collections.CollectionScreen(
            state = fr.arthurbrugiere.forgeline.collections.CollectionUiState(
                "c1", "⛓️ Matrix tools",
                listOf(
                    RepoSummary(RepoId("matrix-org", "synapse"), "Synapse: Matrix homeserver written in Python", "Python", 12_000, 2_000, false, null),
                    RepoSummary(RepoId("forgejo", "forgejo", fr.arthurbrugiere.forgeline.core.model.ForgeInstance.Codeberg), "Beyond coding. We forge.", "Go", 4_100, 500, false, null),
                ),
            ),
            onBack = {}, onOpenRepo = {}, onRename = {}, onRemove = {}, onRestore = {}, onDelete = {},
        )
    }

    @Test
    fun user_readme_light() = snapshot("user_readme_light", darkTheme = false, awaitText = "Hi, I'm Mona") {
        UserScreen(
            state = UserUiState(
                login = "octocat",
                profile = userProfile("octocat", name = "The Octocat"),
                tab = UserTab.README,
                readme = fr.arthurbrugiere.forgeline.core.model.ProfileReadme(
                    RepoId("octocat", "octocat"),
                    fr.arthurbrugiere.forgeline.core.model.Readme(
                        "README.md",
                        "## Hi, I'm Mona 👋\n\nI build small tools for **people who ship** from their phones.\n\n" +
                            "- 🔭 Working on [Forgeline](https://github.com/RoiArthurB/forgeline)\n- 🌱 Learning Zig\n- 📫 Reach me on Matrix",
                    ),
                ),
                repos = Loadable.Loaded(emptyList()),
            ),
            signedIn = true, onBack = {}, onSelectTab = {}, onRetry = {}, onToggleFollow = {}, onSignIn = {}, onOpenRepo = {},
            onOpenUrl = {}, onFollowFailureShown = {},
        )
    }

    @Test
    fun user_starred_light() = snapshot("user_starred_light", darkTheme = false) {
        UserScreen(
            state = UserUiState(
                login = "octocat",
                profile = userProfile("octocat", name = "The Octocat"),
                tab = UserTab.STARRED,
                starred = Loadable.Loaded(
                    listOf(
                        RepoSummary(RepoId("paperclipai", "paperclip"), "Open-source orchestration for teams of AI agents.", "TypeScript", 85_900, 4_200, false, null),
                        RepoSummary(RepoId("tokio-rs", "tokio-console"), "A debugger for async Rust programs.", "Rust", 3_800, 164, false, null),
                        RepoSummary(RepoId("mitchellh", "ghostty-themes"), "Color themes for Ghostty.", "Go", 1_200, 40, false, null),
                    ),
                ),
                following = true,
            ),
            signedIn = true, onBack = {}, onSelectTab = {}, onRetry = {}, onToggleFollow = {}, onSignIn = {}, onOpenRepo = {},
            onOpenUrl = {}, onFollowFailureShown = {},
        )
    }

    private val inboxSections = listOf(
        SectionGroup(
            InboxSection.NEEDS_YOU,
            listOf(
                notificationThread(
                    "3988", repo = "gama-platform/gama", title = "Fix headless socket binding on container startup",
                    type = SubjectType.PULL_REQUEST, reason = NotificationReason.REVIEW_REQUESTED, updatedAt = "2026-09-27T09:45:00Z",
                ).copy(state = fr.arthurbrugiere.forgeline.core.model.SubjectState.OPEN),
                notificationThread(
                    "512", repo = "forgejo/forgejo", title = "Runner ignores the label filter on retry",
                    reason = NotificationReason.MENTION, updatedAt = "2026-09-27T09:20:00Z",
                ).let { it.copy(repo = it.repo.copy(forge = ForgeInstance.Codeberg), state = fr.arthurbrugiere.forgeline.core.model.SubjectState.OPEN) },
            ),
        ),
        SectionGroup(
            InboxSection.OTHERS,
            listOf(
                notificationThread(
                    "3984", repo = "gama-platform/gama", title = "Batch runner: flush stdout before exit",
                    type = SubjectType.PULL_REQUEST, reason = NotificationReason.COMMENT, updatedAt = "2026-09-27T08:00:00Z",
                ).copy(state = fr.arthurbrugiere.forgeline.core.model.SubjectState.MERGED),
                notificationThread(
                    "41", repo = "gama-platform/gama", title = "Verify GAMA Headless", type = SubjectType.CHECK_SUITE, number = null,
                    reason = NotificationReason.CI_ACTIVITY, unread = false, updatedAt = "2026-09-27T05:00:00Z",
                ),
                notificationThread(
                    "58", repo = "gama-platform/gama.docker", title = "Bump Eclipse Temurin JDK to 21.0.4",
                    type = SubjectType.PULL_REQUEST, reason = NotificationReason.SUBSCRIBED, unread = false, updatedAt = "2026-09-26T22:00:00Z",
                ).copy(state = fr.arthurbrugiere.forgeline.core.model.SubjectState.OPEN),
                notificationThread(
                    "9", repo = "zed-industries/zed", title = "v0.156.2 — Faster multibuffer search", type = SubjectType.RELEASE, number = null,
                    reason = NotificationReason.SUBSCRIBED, unread = false, updatedAt = "2026-09-26T18:00:00Z",
                ),
            ),
        ),
    )

    @Test
    fun inbox_light() = snapshot("inbox_light", darkTheme = false) {
        InboxScreen(
            state = InboxUiState(filter = InboxFilter.ALL, groups = inboxSections, showForge = true, syncedAtMillis = 1),
            onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
            onErrorShown = {}, onActionFailureShown = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun inbox_selection_light() = snapshot("inbox_selection_light", darkTheme = false) {
        InboxScreen(
            state = InboxUiState(
                filter = InboxFilter.ALL, groups = inboxSections, showForge = true, syncedAtMillis = 1,
                selected = inboxSections.flatMap { it.threads }.filter { it.id in setOf("3984", "58") }.mapTo(HashSet()) { it.key },
            ),
            onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
            onErrorShown = {}, onActionFailureShown = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun inbox_several_accounts_light() = snapshot("inbox_several_accounts_light", darkTheme = false) { InboxAccountsPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun inbox_several_accounts_font_2_0_light() = snapshot("inbox_several_accounts_font_2_0_light", darkTheme = false) { InboxAccountsPreview() }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun inbox_several_accounts_tablet_light() = snapshot("inbox_several_accounts_tablet_light", darkTheme = false) { InboxAccountsPreview() }

    @Composable
    private fun InboxAccountsPreview() {
        val octocatOnGitHub = Account(Account.idFor(ForgeInstance.GitHub, "octocat"), ForgeInstance.GitHub, ForgeUser("octocat", "The Octocat", null))
        val codeberg = Account(Account.idFor(ForgeInstance.Codeberg, "octocat"), ForgeInstance.Codeberg, ForgeUser("octocat", "The Octocat", null))
        val gitlab = Account(Account.idFor(ForgeInstance.GitLab, "octocat"), ForgeInstance.GitLab, ForgeUser("octocat", "The Octocat", null))
        val onGitHub = notificationThread(
            "3988", repo = "gama-platform/gama", title = "Fix headless socket binding on container startup",
            type = SubjectType.PULL_REQUEST, reason = NotificationReason.REVIEW_REQUESTED, updatedAt = "2026-09-27T09:45:00Z",
        ).copy(accountId = octocatOnGitHub.id, state = fr.arthurbrugiere.forgeline.core.model.SubjectState.OPEN)
        val onCodeberg = notificationThread(
            "512", repo = "forgejo/forgejo", title = "Runner ignores the label filter on retry",
            reason = NotificationReason.MENTION, updatedAt = "2026-09-27T09:20:00Z",
        ).let { it.copy(repo = it.repo.copy(forge = ForgeInstance.Codeberg), accountId = codeberg.id, state = fr.arthurbrugiere.forgeline.core.model.SubjectState.OPEN) }
        val onGitLab = notificationThread(
            "108", repo = "gitlab-org/gitlab-runner", title = "Honour custom CA bundle in Docker executor",
            type = SubjectType.PULL_REQUEST, reason = NotificationReason.ASSIGN, updatedAt = "2026-09-27T09:00:00Z",
        ).let { it.copy(repo = it.repo.copy(forge = ForgeInstance.GitLab), accountId = gitlab.id, state = fr.arthurbrugiere.forgeline.core.model.SubjectState.OPEN) }
        val others = inboxSections[1].threads
        InboxScreen(
            state = InboxUiState(
                filter = InboxFilter.ALL,
                groups = listOf(
                    SectionGroup(InboxSection.NEEDS_YOU, listOf(onGitHub, onCodeberg, onGitLab)),
                    SectionGroup(InboxSection.OTHERS, others),
                ),
                accountTabs = listOf(octocatOnGitHub, codeberg, gitlab),
                showForge = true,
                syncedAtMillis = 1,
            ),
            onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
            onErrorShown = {}, onActionFailureShown = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun inbox_everything_else_mixed_forges_light() = snapshot("inbox_everything_else_mixed_forges_light", darkTheme = false) {
        fun on(forge: ForgeInstance, id: String, repo: String, title: String) =
            notificationThread(id, repo = repo, title = title, reason = NotificationReason.SUBSCRIBED, updatedAt = "2026-09-27T09:3$id:00Z")
                .let { it.copy(repo = it.repo.copy(forge = forge)) }
        InboxScreen(
            state = InboxUiState(
                filter = InboxFilter.ALL,
                groups = listOf(
                    SectionGroup(
                        InboxSection.OTHERS,
                        listOf(
                            on(ForgeInstance.Codeberg, "1", "forgejo/forgejo", "Runner ignores the label filter"),
                            on(ForgeInstance.GitHub, "2", "acme/rocket", "Cold start docs are out of date"),
                            on(ForgeInstance.GitHub, "3", "acme/launchpad", "Retry the fuel pump"),
                        ),
                    ),
                ),
                showForge = true,
                syncedAtMillis = 1,
            ),
            onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
            onErrorShown = {}, onActionFailureShown = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun inbox_undo_dark() = snapshot("inbox_undo_dark", darkTheme = true, awaitText = "Undo") {
        InboxScreen(
            state = InboxUiState(
                filter = InboxFilter.ALL,
                groups = inboxSections,
                syncedAtMillis = 1,
                undo = PendingUndo(notificationThread("45").key, InboxAction.DONE, serial = 1),
            ),
            onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
            onErrorShown = {}, onActionFailureShown = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun inbox_notification_prompt_dark() = snapshot("inbox_notification_prompt_dark", darkTheme = true) {
        InboxScreen(
            state = InboxUiState(
                groups = listOf(SectionGroup(InboxSection.NEEDS_YOU, listOf(notificationThread("42", title = "Launch fails on cold start")))),
                syncedAtMillis = 1,
            ),
            notificationPrompt = NotificationPrompt.ASK,
            onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
            onErrorShown = {}, onActionFailureShown = {}, nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun feed_light() = withFeedPictures { snapshot("feed_light", darkTheme = false) { FeedPreview() } }

    @Test
    fun feed_dark() = withFeedPictures { snapshot("feed_dark", darkTheme = true) { FeedPreview() } }

    @Test
    fun feed_signed_out_light() = snapshot("feed_signed_out_light", darkTheme = false) {
        fr.arthurbrugiere.forgeline.feed.FeedRoute(
            session = SessionState.SignedOut, onSignIn = {}, onOpenRepo = {}, onOpenIssue = {}, onOpenUser = { _, _ -> },
        )
    }

    @Test
    fun feed_empty_dark() = snapshot("feed_empty_dark", darkTheme = true) {
        FeedScreen(
            state = FeedUiState(syncedAtMillis = 1),
            onRefresh = {}, onLoadMore = {}, onOpenRepo = {}, onOpenIssue = {}, onOpenUser = { _, _ -> }, onErrorShown = {},
        )
    }

    @Test
    fun you_signed_out_light() = snapshot("you_signed_out_light", darkTheme = false) {
        YouScreen(SessionState.SignedOut, onSignIn = {}, onOpenSettings = {})
    }

    @Test
    fun feed_releases_light() = withFeedPictures { snapshot("feed_releases_light", darkTheme = false) { FeedReleasesPreview() } }

    @Test
    fun feed_releases_dark() = withFeedPictures { snapshot("feed_releases_dark", darkTheme = true) { FeedReleasesPreview() } }

    @Test
    fun feed_releases_without_pictures_light() = withFeedPictures {
        snapshot("feed_releases_without_pictures_light", darkTheme = false) {
            CompositionLocalProvider(fr.arthurbrugiere.forgeline.ui.LocalUserSettings provides fr.arthurbrugiere.forgeline.core.model.UserSettings(feedPictures = false)) {
                FeedReleasesPreview()
            }
        }
    }

    /**
     * Pictures as the Feed would load them, drawn here: a project's card (a wide picture) and logos (squares, one
     * color per project). Screenshots never reach the network.
     */
    @OptIn(coil3.annotation.DelicateCoilApi::class)
    private fun withFeedPictures(block: () -> Unit) {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val answer = coil3.intercept.Interceptor { chain ->
            val url = chain.request.data.toString()
            // People's faces stay as their initials, as in every other screenshot.
            if ("example.org" !in url) return@Interceptor coil3.request.ErrorResult(null, chain.request, IllegalStateException("offline"))
            val bitmap = when {
                "card" in url -> standInCard()
                // Some projects draw a round logo on a transparent square (Sonarr): nothing should show behind it.
                "round" in url -> standInLogo(url.hashCode(), round = true)
                else -> standInLogo(url.hashCode())
            }
            coil3.request.SuccessResult(bitmap.asImage(), chain.request, coil3.decode.DataSource.MEMORY)
        }
        coil3.SingletonImageLoader.setUnsafe(coil3.ImageLoader.Builder(context).components { add(answer) }.build())
        try {
            block()
        } finally {
            coil3.SingletonImageLoader.reset()
        }
    }

    private fun standInCard(): android.graphics.Bitmap {
        val bitmap = android.graphics.Bitmap.createBitmap(640, 320, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(0xFFEEF0FB.toInt())
        paint.color = 0xFF4250AF.toInt()
        canvas.drawRoundRect(330f, 120f, 590f, 160f, 8f, 8f, paint)
        paint.color = 0xFF9AA2D8.toInt()
        canvas.drawRoundRect(330f, 182f, 540f, 198f, 6f, 6f, paint)
        canvas.drawRoundRect(330f, 210f, 500f, 226f, 6f, 6f, paint)
        listOf(0xFFFA2921, 0xFFFFB400, 0xFF18C249, 0xFF1E83F7).forEachIndexed { i, color ->
            paint.color = color.toInt()
            canvas.drawCircle(150f + (i % 2) * 44f, 130f + (i / 2) * 44f, 34f, paint)
        }
        return bitmap
    }

    private fun standInLogo(seed: Int, round: Boolean = false): android.graphics.Bitmap {
        val bitmap = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        val colors = listOf(0xFFF97316, 0xFF0EA5E9, 0xFF16181A, 0xFF7C3AED)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        paint.color = colors[Math.floorMod(seed, colors.size)].toInt()
        if (round) canvas.drawCircle(32f, 32f, 32f, paint) else canvas.drawRect(0f, 0f, 64f, 64f, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawCircle(32f, 32f, 14f, paint)
        return bitmap
    }

    /** Releases as they reach the Feed: with the project's picture, without one, a pre-release, and still loading. */
    @Composable
    private fun FeedReleasesPreview() {
        val immich = RepoId("immich-app", "immich")
        val netbird = RepoId("netbirdio", "netbird")
        val zed = RepoId("zed-industries", "zed")
        val events = listOf(
            feedEvent("r1", actor = "netbirdio", repo = "netbirdio/netbird", createdAt = "2026-09-27T08:00:00Z", action = FeedAction.Released("v0.81.1", null, prerelease = false)),
            feedEvent("r2", actor = "alextran", repo = "immich-app/immich", createdAt = "2026-09-26T08:00:00Z", action = FeedAction.Released("v3.3.3", null, prerelease = false)),
            feedEvent("r3", actor = "zed", repo = "zed-industries/zed", createdAt = "2026-09-25T08:00:00Z", action = FeedAction.Released("v1.25.0-pre", null, prerelease = true)),
            feedEvent("r4", actor = "octo", repo = "octo/tools", createdAt = "2026-09-24T08:00:00Z", action = FeedAction.Released("v2.0.0", "Tools 2.0", prerelease = false)),
        )
        FeedScreen(
            state = FeedUiState(
                items = feedItems(events, FeedKind.defaults),
                syncedAtMillis = 1,
                previews = fr.arthurbrugiere.forgeline.core.model.FeedPreviews(
                    releases = mapOf(
                        fr.arthurbrugiere.forgeline.core.model.ReleaseRef(netbird, "v0.81.1") to fr.arthurbrugiere.forgeline.core.model.ReleasePreview(
                            "[client] Keep interface discovery out of the bind open path", "v0.81.0", null, "https://example.org/logo/netbird",
                            mapOf(fr.arthurbrugiere.forgeline.core.model.Reaction.HEART to 4),
                        ),
                        fr.arthurbrugiere.forgeline.core.model.ReleaseRef(immich, "v3.3.3") to fr.arthurbrugiere.forgeline.core.model.ReleasePreview(
                            "Well, you know how it goes... Misclick once and a release is sacrificed. The second patch release v3.3.3 has some more bug " +
                                "fixes, notably a major performance improvement for the explore page.",
                            "v3.3.1", "https://example.org/card/immich", "https://example.org/logo/immich",
                            mapOf(
                                fr.arthurbrugiere.forgeline.core.model.Reaction.THUMBS_UP to 52, fr.arthurbrugiere.forgeline.core.model.Reaction.HEART to 29,
                                fr.arthurbrugiere.forgeline.core.model.Reaction.LAUGH to 21, fr.arthurbrugiere.forgeline.core.model.Reaction.HOORAY to 15,
                                fr.arthurbrugiere.forgeline.core.model.Reaction.EYES to 5,
                            ),
                        ),
                        fr.arthurbrugiere.forgeline.core.model.ReleaseRef(zed, "v1.25.0-pre") to fr.arthurbrugiere.forgeline.core.model.ReleasePreview(
                            "This week's release includes automatic unfolding of folded code when jumping to a location, and applying inlay hint edits with a double-click.",
                            "v1.24.2", null, "https://example.org/logo/round/zed",
                            mapOf(fr.arthurbrugiere.forgeline.core.model.Reaction.HOORAY to 8, fr.arthurbrugiere.forgeline.core.model.Reaction.THUMBS_UP to 7),
                        ),
                    ),
                ),
            ),
            onRefresh = {}, onLoadMore = {}, onOpenRepo = {}, onOpenIssue = {}, onOpenUser = { _, _ -> }, onErrorShown = {},
            nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
            zone = java.time.ZoneOffset.UTC,
        )
    }

    @Test
    fun feed_mixed_forges_light() = withFeedPictures { snapshot("feed_mixed_forges_light", darkTheme = false) { FeedMixedPreview() } }

    @Test
    fun feed_resume_light() = withFeedPictures { snapshot("feed_resume_light", darkTheme = false) { FeedMixedPreview(leftOffBefore = "19") } }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun feed_font_2_0_light() = withFeedPictures { snapshot("feed_font_2_0_light", darkTheme = false) { FeedPreview() } }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun feed_tablet_light() = withFeedPictures { snapshot("feed_tablet_light", darkTheme = false) { FeedPreview() } }

    @Test
    fun feed_starred_repositories_light() = snapshot("feed_starred_repositories_light", darkTheme = false) {
        // What starred repositories publish: a pre-release, a stable release with a name, and an announcement.
        val events = listOf(
            feedEvent("s1", actor = "alextran", repo = "immich-app/immich", createdAt = "2026-09-27T09:50:00Z", action = FeedAction.Released("v3.3.0-rc.1", null, prerelease = true)),
            feedEvent("s2", actor = "netbirdio", repo = "netbirdio/netbird", createdAt = "2026-09-27T09:30:00Z", action = FeedAction.Released("v0.80.0", "Faster peer sync", prerelease = false)),
            feedEvent("s3", actor = "alextran", repo = "immich-app/immich", createdAt = "2026-09-27T08:00:00Z", action = FeedAction.Announced(880, "Immich turns three")),
        )
        FeedScreen(
            state = FeedUiState(items = feedItems(events, FeedKind.defaults), syncedAtMillis = 1),
            onRefresh = {}, onLoadMore = {}, onOpenRepo = {}, onOpenIssue = {}, onOpenUser = { _, _ -> }, onErrorShown = {},
            nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
            zone = java.time.ZoneOffset.UTC,
        )
    }

    @Composable
    private fun FeedMixedPreview(leftOffBefore: String? = null) {
        val onGitHub = feedEvent("21", actor = "alice", repo = "gama-platform/gama", createdAt = "2026-09-27T09:50:00Z", action = FeedAction.PullRequest(PullRequestAction.MERGED, 43, "Runner: honour the label filter on retry"))
        val onCodeberg = feedEvent("20", actor = "bob", repo = "forgejo/forgejo", createdAt = "2026-09-27T09:45:00Z", action = FeedAction.Issue(IssueAction.CLOSED, 42, "Launch fails on cold start"))
            .let { it.copy(repo = it.repo.copy(forge = ForgeInstance.Codeberg)) }
        val onSelfHosted = feedEvent("19", actor = "carol", repo = "octo/tools", createdAt = "2026-09-27T09:40:00Z", action = FeedAction.Released("v2.0.0", "Tools 2.0: faster everything", prerelease = false))
            .let { it.copy(repo = it.repo.copy(forge = ForgeInstance(ForgeType.FORGEJO, "git.example.org"))) }
        // On gitlab.com, in a nested group as its projects often are, and what a real account's Feed is made of: a push.
        val onGitLab = feedEvent("18", actor = "dana", repo = "x/y", createdAt = "2026-09-27T09:35:00Z", action = FeedAction.Commented(7, "Keep install flags on retry", isPullRequest = true))
            .let { it.copy(repo = RepoId("gitlab-org/ci-cd", "runner-tools", ForgeInstance.GitLab)) }
        val pushedOnGitLab = feedEvent("17", actor = "dana", repo = "x/y", createdAt = "2026-09-27T09:30:00Z", action = FeedAction.Pushed("main"))
            .let { it.copy(repo = RepoId("gitlab-org/ci-cd/release-tooling/pipelines", "runner-tools-and-helpers", ForgeInstance.GitLab)) }
        // As seen on a phone: an owner and a name, long enough to take the line by themselves.
        val longOnGitLab = feedEvent("16", actor = "erin", repo = "x/y", createdAt = "2026-09-27T09:25:00Z", action = FeedAction.Issue(IssueAction.OPENED, 1, "Heartbeat recovery escalates too early"))
            .let { it.copy(repo = RepoId("RoiArthurB", "forgeline-scratch-deletion_scheduled-87209551", ForgeInstance.GitLab)) }
        val longOnGitHub = feedEvent("15", actor = "frank", repo = "gama-platform/gama.docker", createdAt = "2026-09-27T09:20:00Z", action = FeedAction.PullRequest(PullRequestAction.OPENED, 58, "Fix the headless container startup"))
        FeedScreen(
            state = FeedUiState(
                items = feedItems(listOf(onGitHub, onCodeberg, onSelfHosted, onGitLab, pushedOnGitLab, longOnGitLab, longOnGitHub), fr.arthurbrugiere.forgeline.core.model.FeedKind.entries.toSet()),
                showForge = true,
                syncedAtMillis = 1,
                leftOffBefore = leftOffBefore,
                previews = fr.arthurbrugiere.forgeline.core.model.FeedPreviews(
                    releases = mapOf(
                        fr.arthurbrugiere.forgeline.core.model.ReleaseRef(onSelfHosted.repo, "v2.0.0") to fr.arthurbrugiere.forgeline.core.model.ReleasePreview(
                            "Every command starts twice as fast, and the config file finally has a schema.",
                            "v1.9.2",
                            null,
                            "https://example.org/logo/octo",
                            mapOf(fr.arthurbrugiere.forgeline.core.model.Reaction.HOORAY to 31, fr.arthurbrugiere.forgeline.core.model.Reaction.ROCKET to 12),
                        ),
                    ),
                    conversations = mapOf(
                        fr.arthurbrugiere.forgeline.core.model.IssueRef(onGitHub.repo, 43, isPullRequest = true) to
                            fr.arthurbrugiere.forgeline.core.model.ConversationPreview("Runner: honour the label filter on retry", additions = 84, deletions = 19, changedFiles = 3),
                        fr.arthurbrugiere.forgeline.core.model.IssueRef(onCodeberg.repo, 42, isPullRequest = false) to
                            fr.arthurbrugiere.forgeline.core.model.ConversationPreview(
                                "Launch fails on cold start",
                                labels = listOf(fr.arthurbrugiere.forgeline.core.model.Label("bug", "d73a4a"), fr.arthurbrugiere.forgeline.core.model.Label("needs-triage", "fbca04")),
                                comments = 4,
                            ),
                        fr.arthurbrugiere.forgeline.core.model.IssueRef(longOnGitHub.repo, 58, isPullRequest = true) to
                            fr.arthurbrugiere.forgeline.core.model.ConversationPreview("Fix the headless container startup", additions = 36, deletions = 12, changedFiles = 2),
                    ),
                ),
            ),
            onRefresh = {}, onLoadMore = {}, onOpenRepo = {}, onOpenIssue = {}, onOpenUser = { _, _ -> }, onErrorShown = {},
            nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
            zone = java.time.ZoneOffset.UTC,
        )
    }

    @Composable
    private fun FeedPreview() {
        val events = listOf(
            feedEvent("9", actor = "alice", createdAt = "2026-09-27T09:50:00Z"),
            feedEvent("8", actor = "bob", repo = "gama-platform/gama", createdAt = "2026-09-27T09:45:00Z", action = FeedAction.PullRequest(PullRequestAction.MERGED, 43)),
            feedEvent("7", actor = "carol", createdAt = "2026-09-27T09:40:00Z", action = FeedAction.Issue(IssueAction.CLOSED, 42, "Launch fails on cold start")),
            feedEvent("6", actor = "bob", createdAt = "2026-09-27T09:30:00Z"),
            feedEvent("5", actor = "dave", createdAt = "2026-09-27T09:20:00Z"),
            feedEvent(
                "4", actor = "alice", repo = "octo/tools", createdAt = "2026-09-27T09:10:00Z",
                action = FeedAction.Released("v2.0.0", "Tools 2.0: faster everything", prerelease = false),
            ),
            feedEvent("3", actor = "carol", repo = "octo/tools", createdAt = "2026-09-27T08:20:00Z", action = FeedAction.Forked(RepoId("carol", "tools"))),
            feedEvent("2", actor = "alice", repo = "alice/new-idea", createdAt = "2026-09-26T18:00:00Z", action = FeedAction.CreatedRepo("A fresh idea for faster builds")),
        )
        FeedScreen(
            state = FeedUiState(
                items = feedItems(events, FeedKind.defaults),
                syncedAtMillis = 1,
                previews = fr.arthurbrugiere.forgeline.core.model.FeedPreviews(
                    repos = mapOf(
                        RepoId("acme", "rocket") to fr.arthurbrugiere.forgeline.core.model.RepoPreview(
                            "Launch orchestration for tiny satellites, in pure Rust.", "Rust", 12_400, java.time.Instant.parse("2026-09-27T09:40:00Z"),
                        ),
                    ),
                    releases = mapOf(
                        fr.arthurbrugiere.forgeline.core.model.ReleaseRef(RepoId("octo", "tools"), "v2.0.0") to fr.arthurbrugiere.forgeline.core.model.ReleasePreview(
                            "Every command starts twice as fast, and the config file finally has a schema.", "v1.9.2", "https://example.org/card/tools",
                            "https://example.org/logo/octo", mapOf(fr.arthurbrugiere.forgeline.core.model.Reaction.HOORAY to 31, fr.arthurbrugiere.forgeline.core.model.Reaction.ROCKET to 12),
                        ),
                    ),
                    conversations = mapOf(
                        fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("gama-platform", "gama"), 43, isPullRequest = true) to
                            fr.arthurbrugiere.forgeline.core.model.ConversationPreview("Retry the fuel pump handshake on cold start", additions = 212, deletions = 40, changedFiles = 7),
                        fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("acme", "rocket"), 42, isPullRequest = false) to
                            fr.arthurbrugiere.forgeline.core.model.ConversationPreview(
                                "Launch fails on cold start",
                                labels = listOf(fr.arthurbrugiere.forgeline.core.model.Label("bug", "d73a4a"), fr.arthurbrugiere.forgeline.core.model.Label("needs-triage", "fbca04")),
                                comments = 4,
                            ),
                    ),
                ),
            ),
            onRefresh = {}, onLoadMore = {}, onOpenRepo = {}, onOpenIssue = {}, onOpenUser = { _, _ -> }, onErrorShown = {},
            nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
            zone = java.time.ZoneOffset.UTC,
        )
    }

    @Test
    fun search_issues_dark() = snapshot("search_issues_dark", darkTheme = true) { SearchIssuesShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun search_issues_font_2_0_light() = snapshot("search_issues_font_2_0_light", darkTheme = false) { SearchIssuesShot() }

    @Composable
    private fun SearchIssuesShot() {
        SearchScreen(
            state = SearchUiState(
                query = "heartbeat",
                scope = SearchScope.ISSUES,
                results = ScopeResults(
                    query = "heartbeat",
                    items = listOf(
                        SearchResult.Issue(IssueSearchResult(RepoId("paperclipai", "paperclip"), issueSummary(12299, "Cancellation can overwrite a concurrently finalized heartbeat run"))),
                        SearchResult.Issue(IssueSearchResult(RepoId("paperclipai", "paperclip"), issueSummary(13973, "fix(heartbeat): claim task ownership with queued runs", isPullRequest = true))),
                        SearchResult.Issue(IssueSearchResult(RepoId("acme", "rocket"), issueSummary(42, "Heartbeat timer drifts after sleep"))),
                    ),
                    totalCount = 5_322,
                ),
            ),
            onQueryChange = {}, onSubmit = {}, onSelectScope = {}, onLoadMore = {}, onRetry = {},
            onOpenRepo = {}, onOpenIssue = {}, onOpenUser = { _, _ -> }, onBack = {},
            nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun search_mixed_forges_light() = snapshot("search_mixed_forges_light", darkTheme = false) { SearchMixedPreview() }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun search_mixed_forges_tablet_light() = snapshot("search_mixed_forges_tablet_light", darkTheme = false) { SearchMixedPreview() }

    @Composable
    private fun SearchMixedPreview() {
        // Several forges searched: every result wears its forge's logo; a self-hosted server adds its host.
        val codeberg = ForgeInstance.Codeberg
        val selfHosted = ForgeInstance(ForgeType.FORGEJO, "git.example.org")
        SearchScreen(
            state = SearchUiState(
                query = "zig",
                scope = SearchScope.REPOSITORIES,
                results = ScopeResults(
                    query = "zig",
                    items = listOf(
                        SearchResult.Repository(repoSummary("ziglang/zig", stars = 42_000, description = "General-purpose programming language")),
                        SearchResult.Repository(repoSummary("ziglang/zig", stars = 6_712, description = "General-purpose programming language", forge = codeberg)),
                        SearchResult.Repository(repoSummary("team/zig-tools", stars = 12, description = "Helpers for our Zig builds", forge = selfHosted)),
                        SearchResult.Issue(IssueSearchResult(RepoId("ziglang", "zig", codeberg), issueSummary(21, "Linker crash on arm64"))),
                        SearchResult.User(UserSummary("andrewrk", null, isOrganization = false, forge = codeberg)),
                    ),
                    totalCount = 5,
                    forges = listOf(ForgeInstance.GitHub, codeberg, selfHosted),
                ),
                forges = listOf(ForgeInstance.GitHub, codeberg, selfHosted),
            ),
            onQueryChange = {}, onSubmit = {}, onSelectScope = {}, onLoadMore = {}, onRetry = {},
            onOpenRepo = {}, onOpenIssue = {}, onOpenUser = { _, _ -> }, onBack = {},
            nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
        )
    }

    @Composable
    private fun RepoPreview(state: RepoUiState) {
        RepoScreen(
            state = state, signedIn = true, onBack = {}, onRefresh = {}, onSelectTab = {}, onRetryTab = {}, onToggleStar = {},
            onOpenDirectory = {}, onOpenParentDirectory = {}, onOpenFile = {}, onOpenIssue = { _, _ -> }, onNewIssue = {}, onOpenUser = {}, onLinkClick = {}, onOpenRun = {}, onOpenInBrowser = {}, onLoadRefs = {}, onSelectRef = {},
            onRunWorkflow = {}, onWorkflowStartShown = {},
            onErrorShown = {}, onStarFailureShown = {}, nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    private val octocat = Account("id", ForgeInstance.GitHub, ForgeUser("octocat", "The Octocat", null))

    @Composable
    private fun SettingsPreview(settings: UserSettings = UserSettings(), section: SettingsSection? = null) {
        SettingsScreen(
            session = SessionState.SignedIn(octocat),
            onSignIn = {},
            onSignOut = {},
            settings = settings,
            versionName = "0.1.0",
            onThemeModeChange = {},
            onAmoledBlackChange = {},
            onOpenCredits = {},
            onOpenSourceCode = {},
            onBack = {},
            section = section,
        )
    }

    @Test
    fun discussion_light() = snapshot("discussion_light", darkTheme = false, awaitText = "Use the cursor", awaitGoneTag = MARKDOWN_PENDING_TAG) { DiscussionShot() }

    @Test
    fun discussion_dark() = snapshot("discussion_dark", darkTheme = true, awaitText = "Use the cursor", awaitGoneTag = MARKDOWN_PENDING_TAG) { DiscussionShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun discussion_font_2_0_light() = snapshot("discussion_font_2_0_light", darkTheme = false, awaitText = "Use the cursor", awaitGoneTag = MARKDOWN_PENDING_TAG) { DiscussionShot() }

    @Composable
    private fun DiscussionShot() {
        val repo = RepoId("paperclipai", "paperclip")
        val summary = fr.arthurbrugiere.forgeline.core.testing.discussionSummary(412, "How do I page through runs?", category = "Q&A", comments = 2, isAnswered = true, upvotes = 3)
        fr.arthurbrugiere.forgeline.discussion.DiscussionScreen(
            state = fr.arthurbrugiere.forgeline.discussion.DiscussionUiState(
                repo, 412, summary,
                fr.arthurbrugiere.forgeline.core.model.Discussion(
                    summary, "The list stops at **30 runs** and I can't find how to get the rest.",
                    listOf(
                        fr.arthurbrugiere.forgeline.core.testing.discussionComment(
                            "c1", "Use the cursor the list gives back as `next`.", login = "hubot", isAnswer = true, upvotes = 5,
                            replies = listOf(fr.arthurbrugiere.forgeline.core.testing.discussionComment("r1", "Thanks, that was it.", login = "alice")),
                        ),
                        fr.arthurbrugiere.forgeline.core.testing.discussionComment("c2", "Same question here.", login = "carol"),
                    ),
                    // Read by its author: it can be commented on, and its answer taken back.
                    id = "D_412",
                ).let { it.copy(comments = listOf(it.comments[0].copy(canUnmarkAnswer = true), it.comments[1])) },
                isLoading = false,
            ),
            signedIn = true, onBack = {}, onRefresh = {}, onOpenRepo = {}, onOpenUser = {}, onOpenInBrowser = {}, onLinkClick = {}, onSignIn = {}, onErrorShown = {},
            nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun inbox_yours_light() = snapshot("inbox_yours_light", darkTheme = false, awaitText = "Assigned to you") {
        val gama = RepoId("gama-platform", "gama")
        val gamaDocker = RepoId("gama-platform", "gama.docker")
        val forgejo = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)
        val runner = RepoId("gitlab-org", "gitlab-runner", ForgeInstance.GitLab)
        val webPlayer = RepoId("ACROSS-Lab", "GamaWebPlayer")
        fun found(
            repo: RepoId,
            number: Int,
            title: String,
            author: String,
            createdAt: String,
            labels: List<Label>,
            comments: Int? = null,
            pull: Boolean = true,
            draft: Boolean = false,
        ) = fr.arthurbrugiere.forgeline.core.model.IssueSearchResult(
            repo,
            fr.arthurbrugiere.forgeline.core.testing.issueSummary(number, title, isPullRequest = pull).copy(
                author = ForgeUser(author, null, null),
                createdAt = java.time.Instant.parse(createdAt),
                labels = labels,
                comments = comments,
                isDraft = draft,
            ),
        )
        InboxScreen(
            state = InboxUiState(filter = InboxFilter.YOURS, syncedAtMillis = 1),
            onSelectFilter = {}, onRefresh = {}, onOpen = {}, onMarkRead = {}, onMarkDone = {}, onUnsubscribe = {},
            onErrorShown = {}, onActionFailureShown = {},
            work = fr.arthurbrugiere.forgeline.work.WorkUiState(
                fr.arthurbrugiere.forgeline.core.data.work.Work(
                    mapOf(
                        fr.arthurbrugiere.forgeline.core.model.WorkKind.REVIEW_REQUESTED to listOf(
                            found(
                                gama, 3988, "Fix headless socket binding on container startup",
                                author = "AlexisDrogoul", createdAt = "2026-09-26T09:25:00Z",
                                labels = listOf(Label("headless", "0e8a16"), Label("server", "1d76db")), comments = 4,
                            ),
                            found(
                                forgejo, 512, "Runner: honour the label filter on retry",
                                author = "earl-warren", createdAt = "2026-09-26T07:00:00Z",
                                labels = listOf(Label("actions", "5319e7")), comments = 2,
                            ),
                        ),
                        fr.arthurbrugiere.forgeline.core.model.WorkKind.OWN_PULL_REQUESTS to listOf(
                            found(
                                gamaDocker, 58, "Bump Eclipse Temurin JDK to 21.0.4",
                                author = "RoiArthurB", createdAt = "2026-09-25T16:00:00Z",
                                labels = listOf(Label("docker", "0075ca")), comments = 1,
                            ),
                            found(
                                runner, 108, "Honour custom CA bundle in Docker executor",
                                author = "RoiArthurB", createdAt = "2026-09-24T12:00:00Z",
                                labels = listOf(Label("security", "d93f0b")), draft = true,
                            ),
                        ),
                        fr.arthurbrugiere.forgeline.core.model.WorkKind.ASSIGNED to listOf(
                            found(
                                gama, 3971, "Wayland: OpenGL display flickers on resize",
                                author = "benoitgaudou", createdAt = "2026-09-23T10:00:00Z",
                                labels = listOf(Label("bug", "d73a4a"), Label("linux", "fbca04")), comments = 6, pull = false,
                            ),
                            found(
                                webPlayer, 19, "Reconnect WebSocket automatically after sleep",
                                author = "PatrickTaillandier", createdAt = "2026-09-21T10:00:00Z",
                                labels = listOf(Label("enhancement", "a2eeef")), comments = 3, pull = false,
                            ),
                        ),
                    ),
                    forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg, ForgeInstance.GitLab),
                ),
                isLoading = false,
            ),
            nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    private val changedFiles = listOf(
        fr.arthurbrugiere.forgeline.core.testing.changedFile(
            "gama.headless/src/gama/headless/server/GamaWebSocketServer.java",
            "@@ -48,6 +48,8 @@ public class GamaWebSocketServer extends WebSocketServer {\n     public void startServer(int port) {\n         setReuseAddr(true);\n-        start();\n+        if (!awaitSocketBind(port, 3)) {\n+            GAMA.reportError(\"Socket bind failed on port \" + port);\n+        }\n     }\n }",
        ),
        fr.arthurbrugiere.forgeline.core.testing.changedFile("gama.product/extraresources/headless/gama-headless.sh", "@@ -0,0 +1,2 @@\n+# Wait for socket readiness before launching batch jobs\n+export GAMA_HEADLESS_BIND_RETRIES=3", fr.arthurbrugiere.forgeline.core.model.FileChange.ADDED),
        fr.arthurbrugiere.forgeline.core.testing.changedFile("gama.ui.application/icons/gama.png", null),
    ).map { fr.arthurbrugiere.forgeline.pull.FileDiff(it, it.patch?.let { patch -> fr.arthurbrugiere.forgeline.core.model.parsePatch(patch) }.orEmpty()) }

    @Composable
    private fun ChangesPreview() {
        fr.arthurbrugiere.forgeline.pull.ChangesScreen(
            state = fr.arthurbrugiere.forgeline.pull.ChangesUiState(
                fr.arthurbrugiere.forgeline.pull.ChangesTarget.Pull(IssueRef(RepoId("gama-platform", "gama"), 3988, isPullRequest = true)),
                files = changedFiles, isLoading = false, canReview = true,
                comments = listOf(fr.arthurbrugiere.forgeline.core.model.LineComment("gama.headless/src/gama/headless/server/GamaWebSocketServer.java", oldLine = null, newLine = 50, body = "Should we read the retry count from GAMA_HEADLESS_BIND_RETRIES?")),
            ),
            onBack = {}, onRefresh = {}, onLoadMore = {}, onErrorShown = {}, onToggle = {},
            nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun changes_light() = snapshot("changes_light", darkTheme = false) { ChangesPreview() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun changes_font_2_0_light() = snapshot("changes_font_2_0_light", darkTheme = false) { ChangesPreview() }

    @Test
    fun changes_dark() = snapshot("changes_dark", darkTheme = true) { ChangesPreview() }

    @Test
    fun issue_pull_request_light() = snapshot("issue_pull_request_light", darkTheme = false, awaitText = "Body of #88", awaitGoneTag = MARKDOWN_PENDING_TAG) {
        val ref = IssueRef(RepoId("gama-platform", "gama"), 88, isPullRequest = true)
        IssueScreen(
            state = IssueUiState(
                ref = ref,
                issue = issueDetails(ref, "Retry uploads on slow links")
                    .copy(pullRequest = fr.arthurbrugiere.forgeline.core.model.PullRequestInfo(false, false, "main", "retry-uploads", 5, 1, 3, 2)),
            ),
            pull = fr.arthurbrugiere.forgeline.pull.PullRequestUiState(
                checks = listOf(
                    fr.arthurbrugiere.forgeline.core.model.Check("build", fr.arthurbrugiere.forgeline.core.model.CheckState.SUCCESS, null, null),
                    fr.arthurbrugiere.forgeline.core.model.Check("lint", fr.arthurbrugiere.forgeline.core.model.CheckState.FAILURE, null, null),
                ),
                mergeInfo = fr.arthurbrugiere.forgeline.core.model.MergeInfo(true, true, listOf(fr.arthurbrugiere.forgeline.core.model.MergeMethod.MERGE)),
                signedIn = true,
            ),
            canComment = true, onDraftChange = {}, onSendComment = {}, onToggleOpen = {}, onSignIn = {}, onCommentNoticeShown = {},
            onBack = {}, onRefresh = {}, onLoadMore = {}, onOpenIssue = {}, onOpenRepo = {}, onOpenUser = {}, onOpenInBrowser = {},
            onLinkClick = {}, onErrorShown = {}, nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    @Composable
    private fun PullPanelPreview(vararg states: fr.arthurbrugiere.forgeline.core.model.CheckState) {
        val ref = IssueRef(RepoId("gama-platform", "gama"), 88, isPullRequest = true)
        val issue = issueDetails(ref, "Retry uploads on slow links")
            .copy(pullRequest = fr.arthurbrugiere.forgeline.core.model.PullRequestInfo(false, false, "main", "retry-uploads", 5, 1, 3, 2))
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(fr.arthurbrugiere.forgeline.core.ui.soft.Soft.colors.ground).padding(androidx.compose.ui.unit.Dp(20f))) {
            // The decisions on the row of actions the reader's turn ends on.
            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(androidx.compose.ui.unit.Dp(12f))) {
                fr.arthurbrugiere.forgeline.pull.PullRequestDecisions(
                    issue,
                    fr.arthurbrugiere.forgeline.pull.PullRequestUiState(
                        checks = states.mapIndexed { index, state -> fr.arthurbrugiere.forgeline.core.model.Check("check $index", state, null, null) },
                        mergeInfo = fr.arthurbrugiere.forgeline.core.model.MergeInfo(
                            true, true, listOf(fr.arthurbrugiere.forgeline.core.model.MergeMethod.SQUASH, fr.arthurbrugiere.forgeline.core.model.MergeMethod.MERGE),
                        ),
                        signedIn = true,
                        verdicts = fr.arthurbrugiere.forgeline.core.model.ReviewVerdict.entries.toSet(),
                    ),
                    fr.arthurbrugiere.forgeline.pull.PullActions(),
                )
            }
        }
    }

    private val openMerge = { composeRule.onNodeWithText("Merge").performClick() }

    @Test
    fun merge_failed_checks_light() = snapshot("merge_failed_checks_light", darkTheme = false, wholeScreen = true, beforeCapture = { openMerge() }) {
        PullPanelPreview(fr.arthurbrugiere.forgeline.core.model.CheckState.SUCCESS, fr.arthurbrugiere.forgeline.core.model.CheckState.FAILURE)
    }

    @Test
    fun merge_failed_checks_dark() = snapshot("merge_failed_checks_dark", darkTheme = true, wholeScreen = true, beforeCapture = { openMerge() }) {
        PullPanelPreview(fr.arthurbrugiere.forgeline.core.model.CheckState.SUCCESS, fr.arthurbrugiere.forgeline.core.model.CheckState.FAILURE)
    }

    @Test
    fun merge_checks_passed_light() = snapshot("merge_checks_passed_light", darkTheme = false, wholeScreen = true, beforeCapture = { openMerge() }) {
        PullPanelPreview(fr.arthurbrugiere.forgeline.core.model.CheckState.SUCCESS, fr.arthurbrugiere.forgeline.core.model.CheckState.SUCCESS)
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun merge_failed_checks_font_2_0_light() = snapshot("merge_failed_checks_font_2_0_light", darkTheme = false, wholeScreen = true, beforeCapture = { openMerge() }) {
        PullPanelPreview(fr.arthurbrugiere.forgeline.core.model.CheckState.SUCCESS, fr.arthurbrugiere.forgeline.core.model.CheckState.FAILURE)
    }

    @Test
    fun commits_light() = snapshot("commits_light", darkTheme = false) { CommitsShot() }

    @Test
    fun commits_dark() = snapshot("commits_dark", darkTheme = true) { CommitsShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun commits_font_2_0_light() = snapshot("commits_font_2_0_light", darkTheme = false) { CommitsShot() }

    @Composable
    private fun CommitsShot() {
        fr.arthurbrugiere.forgeline.pull.CommitsScreen(
            fr.arthurbrugiere.forgeline.pull.CommitsUiState(
                fr.arthurbrugiere.forgeline.pull.CommitsTarget.History(RepoId("octo", "tools"), ref = "main", path = "src/main/kotlin/Upload.kt"),
                commits = listOf(
                    fr.arthurbrugiere.forgeline.core.testing.commit("1a2b3c4d5e", "Retry uploads on slow links\n\nThree times."),
                    fr.arthurbrugiere.forgeline.core.testing.commit("9f8e7d6c5b", "Fix a typo in the upload error", author = "hubot", date = "2026-09-20T08:00:00Z"),
                ),
                isLoading = false,
            ),
            onBack = {}, onRefresh = {}, onLoadMore = {}, onErrorShown = {}, onOpenCommit = {},
            nowMillis = java.time.Instant.parse("2026-09-26T10:00:00Z").toEpochMilli(),
        )
    }

    @Test
    fun blame_light() = snapshot("blame_light", darkTheme = false) { BlameShot() }

    @Test
    fun blame_dark() = snapshot("blame_dark", darkTheme = true) { BlameShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun blame_font_2_0_light() = snapshot("blame_font_2_0_light", darkTheme = false) { BlameShot() }

    @Composable
    private fun BlameShot() {
        val start = java.time.Instant.parse("2026-09-26T10:00:00Z")
        BlameScreen(
            fr.arthurbrugiere.forgeline.pull.BlameUiState(
                FileTarget(RepoId("octo", "tools"), "src/main/kotlin/Upload.kt", "main"),
                Loadable.Loaded(
                    listOf(
                        BlameBlock(commit("1a2b3c4d5e", "Start the project", date = "2026-03-02T09:00:00Z"), 1, listOf("package octo.tools", "", "import java.io.File")),
                        BlameBlock(
                            commit("9f8e7d6c5b", "Retry an upload a slow link dropped", author = "hubot", date = "2026-09-26T08:00:00Z"),
                            4,
                            listOf("class Upload(private val client: Client) {", "    fun send(file: File): Result {", "        val tries = 3", "        return retry(times = tries) { client.put(file) }", "    }"),
                        ),
                        BlameBlock(commit("1a2b3c4d5e", "Start the project", date = "2026-03-02T09:00:00Z"), 9, listOf("}")),
                    ),
                ),
            ),
            onBack = {}, onRetry = {}, onOpenCommit = {}, onSignIn = {},
            nowMillis = start.toEpochMilli(),
        )
    }

    @Test
    fun new_pull_request_light() = snapshot("new_pull_request_light", darkTheme = false) { NewPullRequestShot() }

    @Test
    fun new_pull_request_dark() = snapshot("new_pull_request_dark", darkTheme = true) { NewPullRequestShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun new_pull_request_font_2_0_light() = snapshot("new_pull_request_font_2_0_light", darkTheme = false) { NewPullRequestShot() }

    @Composable
    private fun NewPullRequestShot() {
        fr.arthurbrugiere.forgeline.pull.NewPullRequestScreen(
            fr.arthurbrugiere.forgeline.pull.NewPullRequestUiState(
                RepoId("gama-platform", "gama"),
                Loadable.Loaded(listOf("main", "fix/slow-uploads", "release")),
                base = "main",
                head = "fix/slow-uploads",
                title = "Retry uploads a slow link dropped",
                body = "A slow link drops the first try more often than not: an upload is now tried three times before it fails.",
            ),
            onBack = {}, onRetry = {}, onBaseChange = {}, onHeadChange = {}, onTitleChange = {}, onBodyChange = {}, onDraftChange = {}, onSend = {},
        )
    }

    @Test
    fun credits_light() = snapshot("credits_light", darkTheme = false) { CreditsShot() }

    @Test
    fun credits_dark() = snapshot("credits_dark", darkTheme = true) { CreditsShot() }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    fun credits_font_2_0_light() = snapshot("credits_font_2_0_light", darkTheme = false) { CreditsShot() }

    @Composable
    private fun CreditsShot() {
        val libraries = com.mikepenz.aboutlibraries.Libs.Builder().withJson(
            """
            {
              "libraries": [
                {"uniqueId": "androidx.compose.ui:ui", "artifactVersion": "1.10.0", "name": "Compose UI", "developers": [{"name": "The Android Open Source Project"}], "licenses": ["Apache-2.0"]},
                {"uniqueId": "com.squareup.okhttp3:okhttp", "artifactVersion": "5.1.0", "name": "OkHttp", "developers": [{"name": "Square, Inc."}], "licenses": ["Apache-2.0"]},
                {"uniqueId": "io.ktor:ktor-client-core", "artifactVersion": "3.2.0", "name": "Ktor", "developers": [{"name": "JetBrains"}], "licenses": ["Apache-2.0"]}
              ],
              "licenses": {
                "Apache-2.0": {"name": "Apache License 2.0", "url": "https://www.apache.org/licenses/LICENSE-2.0", "hash": "Apache-2.0"}
              }
            }
            """.trimIndent().toByteArray(),
        ).build()
        fr.arthurbrugiere.forgeline.credits.CreditsScreen(libraries = libraries, onOpenLicense = {}, onBack = {})
    }

    @Composable
    private fun RunReportShot() {
        // Forgeline's own Trending run 46354070255 (2026-11-30), its report as the job writes it.
        val artifact = fr.arthurbrugiere.forgeline.core.model.RunArtifact(2, "trending-report", 1_024, expired = false)
        val words = """
            # Trending

            Every forge was measured.

            | Forge | Data | Measured on | Repositories tracked | Days of history |
            |---|---|---|---|---|
            | Codeberg | Measured now | 2026-11-30 (today) | 1467 | 31 |
            | GitLab | Measured now | 2026-11-30 (today) | 5049 | 31 |
            | Gitea | Measured now | 2026-11-30 (today) | 230 | 9 |
        """.trimIndent()
        RunScreen(
            state = RunUiState(
                repo = RepoId("RoiArthurB", "forgeline"),
                runId = 46354070255,
                run = workflowRun(46354070255, title = "Trending", conclusion = RunConclusion.SUCCESS).copy(workflowName = "Trending", branch = "main", event = "workflow_dispatch"),
                jobs = listOf(RunJob(1, "measure", RunStatus.COMPLETED, RunConclusion.SUCCESS, runStart, runStart.plusSeconds(610), emptyList())),
                artifacts = listOf(fr.arthurbrugiere.forgeline.core.model.RunArtifact(1, "github-pages", 1_535_725, expired = false), artifact),
                reports = listOf(fr.arthurbrugiere.forgeline.core.model.RunReport(artifact, fr.arthurbrugiere.forgeline.core.model.ArtifactDocument("report.md", words))),
            ),
            signedIn = true, onBack = {}, onRefresh = {}, onPerform = {}, onOpenJob = {}, onOpenUser = {}, onOpenInBrowser = {},
            onResultShown = {}, onErrorShown = {}, nowMillis = runStart.plusSeconds(700).toEpochMilli(),
        )
    }

    @Test
    fun run_report_light() = snapshot("run_report_light", darkTheme = false, awaitText = "Every forge was measured.", awaitGoneTag = MARKDOWN_PENDING_TAG, tab = null) { RunReportShot() }

    @Composable
    private fun HtmlReportShot() {
        // Forgeline's own nightly live report, as Gradle writes it (2026-11-29).
        val html = """
            <h1>All Results</h1><ul class="tabLinks"><li><a href="#">Failed</a></li></ul><h2>Gradle Test Run :forge:github:liveTest</h2>
            <table><tr><td><div>37</div><p>tests</p></td><td><div>2</div><p>failures</p></td><td><div>28</div><p>skipped</p></td></tr></table>
            <h2>Failed</h2><table><thead><tr><th>Child</th><th>Tests</th><th>Failures</th></tr></thead><tbody><tr><td><a href="Contract/index.html">GitHubLiveContractTest</a></td><td>34</td><td>2</td></tr></tbody></table>
            <pre>java.io.IOException: HTTP 403&#10;    at Foo.&lt;init&gt;(Foo.kt:1)</pre>
        """.trimIndent()
        fr.arthurbrugiere.forgeline.actions.ArtifactScreen(
            state = fr.arthurbrugiere.forgeline.actions.ArtifactUiState(
                RepoId("RoiArthurB", "forgeline"), 46258688700, fr.arthurbrugiere.forgeline.core.model.RunArtifact(1, "live-test-report", 163_669, expired = false),
                listOf(fr.arthurbrugiere.forgeline.core.model.ArtifactDocument("github/liveTest/index.html", fr.arthurbrugiere.forgeline.core.forge.HtmlReport.markdownOf(html))),
                isLoading = false,
            ),
            onBack = {}, onRetry = {}, onSelect = {}, onSelectBack = {}, onSignIn = {}, onOpenInBrowser = {}, onLinkClick = {},
        )
    }

    @Test
    fun artifact_html_report_light() = snapshot("artifact_html_report_light", darkTheme = false, awaitText = "All Results", awaitGoneTag = MARKDOWN_PENDING_TAG, tab = null) { HtmlReportShot() }

    @Test
    fun picture_light() = snapshot("picture_light", darkTheme = false, awaitText = "Couldn't load the picture") { PictureShot() }

    @Test
    fun picture_dark() = snapshot("picture_dark", darkTheme = true, awaitText = "Couldn't load the picture") { PictureShot() }

    /** The picture comes off the network, which a capture has none of: what is drawn is what is said when it can't be loaded. */
    @Composable
    private fun PictureShot() {
        fr.arthurbrugiere.forgeline.ui.PictureScreen(
            fr.arthurbrugiere.forgeline.navigation.PictureRoute("https://example.com/shots/board.png?raw=true", "The board, with three cards"),
            onBack = {}, onOpenInBrowser = {},
        )
    }
}
