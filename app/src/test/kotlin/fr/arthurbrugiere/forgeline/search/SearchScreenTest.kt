package fr.arthurbrugiere.forgeline.search

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.data.search.SearchCursor
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueSearchResult
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.SearchScope
import fr.arthurbrugiere.forgeline.core.model.SearchSort
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.testing.issueSummary
import fr.arthurbrugiere.forgeline.core.testing.repoSummary
import fr.arthurbrugiere.forgeline.ui.assertEveryTargetIsAtLeast48dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class SearchScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()

    private fun setContent(state: SearchUiState) {
        composeRule.setContent {
            SearchScreen(
                state = state,
                onQueryChange = { events += "query:$it" },
                onSubmit = { events += "submit" },
                onSelectScope = { events += "scope:$it" },
                onLoadMore = { events += "more" },
                onRetry = { events += "retry" },
                onOpenRepo = { events += "repo:${it.fullName}" },
                onOpenIssue = { events += "issue:${it.repo.fullName}#${it.number}" + if (it.isPullRequest == true) " (pull request)" else "" },
                onOpenUser = { forge, login -> events += "user:${forge.host}/$login" },
                onBack = { events += "back" },
                nowMillis = java.time.Instant.parse("2026-09-27T10:00:00Z").toEpochMilli(),
                onOpenLink = { events += "link:$it" },
                onSignIn = { events += "sign-in" },
                onSelectSort = { events += "sort:$it" },
                onSearchAgain = { events += "again:$it" },
                onForgetRecent = { events += "forget:$it" },
                onClearRecent = { events += "clear" },
            )
        }
    }

    @Test
    fun recent_searches_show_under_an_empty_field_and_run_again() {
        setContent(SearchUiState(recent = listOf("rocket", "launch")))

        composeRule.onNodeWithText("Recent searches").assertIsDisplayed()
        composeRule.onNodeWithText("launch").performClick()
        composeRule.onNodeWithContentDescription("Remove rocket from recent searches").performClick()
        composeRule.onNodeWithText("Clear").performClick()

        assertThat(events).containsExactly("again:launch", "forget:rocket", "clear").inOrder()
        composeRule.onNodeWithText("Find anything on GitHub").assertDoesNotExist()
        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    @Test
    fun recent_searches_step_aside_while_typing() {
        setContent(SearchUiState(query = "ro", recent = listOf("rocket")))

        composeRule.onNodeWithText("Recent searches").assertDoesNotExist()
    }

    private fun loaded(vararg items: SearchResult, total: Int = items.size, more: Boolean = false, scope: SearchScope = SearchScope.REPOSITORIES) =
        SearchUiState("rocket", scope, ScopeResults("rocket", items.toList(), total, if (more) SearchCursor(mapOf(ForgeInstance.GitHub to 2)) else null))

    @Test
    fun typing_and_the_keyboard_search_key_submit() {
        setContent(SearchUiState())

        composeRule.onNode(hasSetTextAction()).performTextInput("rocket")
        composeRule.onNode(hasSetTextAction()).performImeAction()

        assertThat(events).containsExactly("query:rocket", "submit").inOrder()
    }

    @Test
    fun before_searching_it_explains_what_can_be_found() {
        setContent(SearchUiState())

        composeRule.onNodeWithText("Find anything on GitHub").assertIsDisplayed()
    }

    @Test
    fun scopes_are_tabs() {
        setContent(loaded(scope = SearchScope.ISSUES))

        composeRule.onNodeWithText("Issues & PRs").assertIsSelected()
        composeRule.onNodeWithText("People").performClick()

        assertThat(events).containsExactly("scope:USERS")
    }

    @Test
    fun results_open_what_they_are() {
        setContent(
            loaded(
                SearchResult.Repository(repoSummary("acme/rocket")),
                SearchResult.Issue(IssueSearchResult(RepoId("acme", "rocket"), issueSummary(42, "Launch fails"))),
                SearchResult.User(UserSummary("octocat", null, isOrganization = false)),
                total = 1_234,
            ),
        )

        composeRule.onNodeWithText("1.2k results").assertIsDisplayed()
        composeRule.onAllNodesWithText("acme/rocket")[0].performClick()
        composeRule.onNodeWithText("Launch fails").performClick()
        composeRule.onNodeWithText("octocat").performClick()

        assertThat(events).containsExactly("repo:acme/rocket", "issue:acme/rocket#42", "user:github.com/octocat").inOrder()
    }

    @Test
    fun organizations_are_labelled() {
        setContent(loaded(SearchResult.User(UserSummary("github", null, isOrganization = true)), scope = SearchScope.USERS))

        composeRule.onNodeWithText("Organization").assertIsDisplayed()
    }

    @Test
    fun reaching_the_end_loads_more() {
        setContent(loaded(SearchResult.Repository(repoSummary("acme/rocket")), total = 40, more = true))

        composeRule.waitForIdle()
        assertThat(events).contains("more")
    }

    @Test
    fun no_results_say_so() {
        setContent(loaded())

        composeRule.onNodeWithText("No results").assertIsDisplayed()
    }

    @Test
    fun a_failed_search_offers_a_retry() {
        setContent(SearchUiState("rocket", results = ScopeResults("rocket", error = ForgeError.RateLimited(null))))

        composeRule.onNodeWithText("Retry").performClick()
        assertThat(events).containsExactly("retry")
    }

    @Test
    fun the_query_can_be_cleared_and_back_leaves() {
        setContent(SearchUiState("rocket"))

        composeRule.onNode(hasContentDescription("Clear")).performClick()
        composeRule.onNode(hasContentDescription("Navigate up")).performClick()

        assertThat(events).containsExactly("query:", "back").inOrder()
    }

    @Test
    fun results_from_several_forges_name_theirs_and_open_there() {
        val zig = repoSummary("ziglang/zig", forge = ForgeInstance.Codeberg)
        val codebergUser = UserSummary("alice", null, isOrganization = false, forge = ForgeInstance.Codeberg)
        setContent(
            loaded(
                SearchResult.Repository(zig),
                SearchResult.Issue(IssueSearchResult(zig.id, issueSummary(7, "Crash on start"))),
                SearchResult.User(codebergUser),
                total = 3,
            ).let { it.copy(results = it.results.copy(forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg))) },
        )

        composeRule.onAllNodesWithContentDescription("Codeberg").assertCountEquals(2)
        composeRule.onAllNodesWithText("Codeberg").assertCountEquals(1)
        composeRule.onAllNodesWithText("ziglang/zig", substring = true).assertCountEquals(2)
        composeRule.onNodeWithText("alice").performClick()

        assertThat(events).containsExactly("user:codeberg.org/alice")
    }

    @Test
    fun one_forge_can_be_picked_among_several() {
        val picked = mutableListOf<ForgeInstance?>()
        composeRule.setContent {
            SearchScreen(
                state = SearchUiState(forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg)),
                onQueryChange = {}, onSubmit = {}, onSelectScope = {}, onLoadMore = {}, onRetry = {},
                onOpenRepo = {}, onOpenIssue = {}, onOpenUser = { _, _ -> }, onBack = {},
                onSelectForge = { picked += it },
            )
        }

        composeRule.onNodeWithContentDescription("Forge").performClick()
        composeRule.onNodeWithText("GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("Codeberg").performClick()
        composeRule.onNodeWithContentDescription("Forge").performClick()
        composeRule.onNodeWithText("All forges").performClick()

        assertThat(picked).containsExactly(ForgeInstance.Codeberg, null).inOrder()
    }

    @Test
    fun with_one_forge_there_is_nothing_to_pick() {
        setContent(SearchUiState(forges = listOf(ForgeInstance.GitHub)))

        composeRule.onNodeWithText("All forges").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Forge").assertDoesNotExist()
    }

    @Test
    fun before_searching_several_forges_it_says_so() {
        setContent(SearchUiState(forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg)))

        composeRule.onNodeWithText("Find anything on your forges").assertIsDisplayed()
        composeRule.onNodeWithText("Search your forges").assertExists()
    }

    @Test
    fun before_searching_one_chosen_forge_it_names_it() {
        setContent(SearchUiState(forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg), onlyForge = ForgeInstance.Codeberg))

        composeRule.onNodeWithText("Find anything on Codeberg").assertIsDisplayed()
    }

    @Test
    fun an_address_of_a_known_forge_is_offered_to_open_instead_of_searched() {
        setContent(SearchUiState(" https://codeberg.org/forgejo/forgejo/issues/14601 "))

        composeRule.onNodeWithText("Open this link").performClick()

        assertThat(events).containsExactly("link:" + fr.arthurbrugiere.forgeline.navigation.IssueRoute("codeberg.org", "forgejo", "forgejo", 14601))
        composeRule.onNode(hasText("Find anything", substring = true)).assertDoesNotExist()
    }

    @Test
    fun the_keyboard_s_search_key_opens_an_address_rather_than_searching_for_it() {
        setContent(SearchUiState("https://github.com/square/okhttp"))

        composeRule.onNode(hasSetTextAction()).performImeAction()

        assertThat(events).containsExactly("link:" + fr.arthurbrugiere.forgeline.navigation.RepoRoute("github.com", "square", "okhttp"))
    }

    @Test
    fun words_and_addresses_forgeline_cannot_show_are_searched_as_usual() {
        setContent(SearchUiState("https://example.com/article"))

        composeRule.onNodeWithText("Open this link").assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performImeAction()

        assertThat(events).containsExactly("submit")
    }

    @Test
    fun a_gitlab_address_is_read_as_gitlab_writes_them() {
        setContent(SearchUiState("https://gitlab.com/gitlab-org/gitlab-runner/-/merge_requests/100"))

        composeRule.onNodeWithText("Open this link").performClick()

        assertThat(events).containsExactly("link:" + fr.arthurbrugiere.forgeline.navigation.IssueRoute("gitlab.com", "gitlab-org", "gitlab-runner", 100, isPullRequest = true))
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp-xhdpi")
    fun every_target_is_48dp_at_least() {
        setContent(loaded(SearchResult.Repository(repoSummary("acme/rocket")), SearchResult.Repository(repoSummary("octo/tools")), total = 40, more = true))
        composeRule.assertEveryTargetIsAtLeast48dp()
    }

    @Test
    fun one_s_own_come_first_a_few_then_the_rest_when_asked() {
        val yours = listOf("me/rocket-site", "me/rocket-docs", "me/rocket-app", "me/rocket-old").map { repoSummary(it) }
        setContent(SearchUiState("rocket", yours = yours))

        composeRule.onNodeWithText("Yours").assertIsDisplayed()
        composeRule.onNodeWithText("me/rocket-old", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Everywhere").assertDoesNotExist()
        composeRule.onNodeWithText("1 more of yours").performClick()
        composeRule.onNodeWithText("me/rocket-old", substring = true).assertIsDisplayed()
    }

    @Test
    fun after_submit_the_forges_results_follow_one_s_own() {
        setContent(loaded(SearchResult.Repository(repoSummary("acme/rocket"))).copy(yours = listOf(repoSummary("me/rocket-site"))))

        composeRule.onNodeWithText("Yours").assertIsDisplayed()
        composeRule.onNodeWithText("Everywhere").assertIsDisplayed()
        composeRule.onNodeWithText("me/rocket-site", substring = true).performClick()
        assertThat(events).containsExactly("repo:me/rocket-site")
    }

    @Test
    fun a_forge_that_turned_the_search_away_says_an_account_finds_its_results() {
        val forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg, ForgeInstance.GitLab)
        setContent(
            SearchUiState(
                "rocket",
                results = ScopeResults("rocket", listOf(SearchResult.Repository(repoSummary("acme/rocket"))), 1, forges = forges, refused = listOf(ForgeInstance.Codeberg)),
            ),
        )

        composeRule.onNodeWithText("Sign in to search Codeberg").assertIsDisplayed()
        composeRule.onNodeWithText("Codeberg answers searches only from people signed in to it, so its results are missing here.").assertIsDisplayed()
        composeRule.onNodeWithText("acme/rocket", substring = true, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("Sign in").performClick()
        assertThat(events).containsExactly("sign-in")
    }

    @Test
    fun searched_alone_the_forge_that_turned_it_away_doesnt_also_say_nothing_matched() {
        setContent(
            SearchUiState(
                "rocket",
                results = ScopeResults("rocket", emptyList(), 0, forges = listOf(ForgeInstance.Codeberg), refused = listOf(ForgeInstance.Codeberg)),
            ),
        )

        composeRule.onNodeWithText("Sign in to search Codeberg").assertIsDisplayed()
        composeRule.onNodeWithText("No results").assertDoesNotExist()
    }

    @Test
    fun results_can_be_sorted_among_the_orders_offered() {
        setContent(loaded(SearchResult.Repository(repoSummary("acme/rocket"))).copy(sorts = SearchScope.REPOSITORIES.sorts))

        composeRule.onNodeWithContentDescription("Sort").performClick()
        composeRule.onNodeWithText("Recently updated").assertIsDisplayed()
        composeRule.onNodeWithText("Most stars").performClick()

        assertThat(events).containsExactly("sort:STARS")
    }

    @Test
    fun with_one_order_there_is_nothing_to_sort() {
        setContent(loaded(SearchResult.User(UserSummary("octocat", null, isOrganization = false)), scope = SearchScope.USERS))

        composeRule.onNodeWithContentDescription("Sort").assertDoesNotExist()
    }

    @Test
    fun a_forge_that_cant_sort_so_says_its_results_are_left_out_and_offers_best_match() {
        val forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg)
        setContent(
            SearchUiState(
                "rocket",
                results = ScopeResults("rocket", listOf(SearchResult.Repository(repoSummary("acme/rocket"))), 1, forges = forges, unsorted = listOf(ForgeInstance.Codeberg)),
                forges = forges,
                sort = SearchSort.STARS,
                sorts = SearchScope.REPOSITORIES.sorts,
            ),
        )

        composeRule.onNodeWithText("Codeberg can't sort this way").assertIsDisplayed()
        composeRule.onNodeWithText("Codeberg has no “Most stars” order, so its results are left out here. Best match shows them.").assertIsDisplayed()
        composeRule.onNodeWithText("Best match").performClick()
        assertThat(events).containsExactly("sort:BEST_MATCH")
    }
}
