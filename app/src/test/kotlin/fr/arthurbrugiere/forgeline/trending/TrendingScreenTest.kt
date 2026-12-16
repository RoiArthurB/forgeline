package fr.arthurbrugiere.forgeline.trending

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.text.TextLayoutResult
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.PHONE
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.DescriptionLength
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.core.testing.trendingRepo
import fr.arthurbrugiere.forgeline.ui.assertEveryTargetIsAtLeast48dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class TrendingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val events = mutableListOf<String>()
    private val paperclip = trendingRepo("paperclipai/paperclip", stars = 85_955, periodStars = 2_109)

    private var userSettings = fr.arthurbrugiere.forgeline.core.model.UserSettings()

    private fun setContent(state: TrendingUiState) {
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(fr.arthurbrugiere.forgeline.ui.LocalUserSettings provides userSettings) {
                TrendingScreen(
                    state = state,
                    onPeriodChange = { events += "period:$it" },
                    onRefresh = { events += "refresh" },
                    onToggleStar = { events += "star:${it.fullName}" },
                    onOpenRepo = { events += "open:${it.fullName}" },
                    onErrorShown = { events += "errorShown" },
                    onStarFailureShown = { events += "starFailureShown" },
                    nowMillis = 10 * 60_000L,
                )
            }
        }
    }

    @Test
    fun shows_each_repo_with_its_stats() {
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, starred = null)), updatedAtMillis = 5 * 60_000L))

        composeRule.onNode(hasContentDescription("Rank 1"), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("paperclipai", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("paperclip", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Description of paperclipai/paperclip", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("85.9k stars", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNode(hasContentDescription("+2,109 today"), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Updated 5 minutes ago").assertIsDisplayed()
    }

    @Test
    fun the_gain_label_follows_the_period() {
        setContent(TrendingUiState(period = TrendingPeriod.WEEKLY, items = listOf(TrendingItem(paperclip, null))))

        composeRule.onNode(hasContentDescription("+2,109 this week"), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun selecting_a_period_reports_it() {
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, null))))

        composeRule.onNodeWithText("This month").performClick()

        assertThat(events).containsExactly("period:MONTHLY")
    }

    @Test
    fun the_star_button_toggles_and_describes_its_state() {
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, starred = true))))

        composeRule.onNode(hasContentDescription("Unstar paperclipai/paperclip")).performClick()

        assertThat(events).containsExactly("star:paperclipai/paperclip")
    }

    @Test
    fun tapping_a_row_opens_the_repo() {
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, null))))

        composeRule.onNodeWithText("paperclip", useUnmergedTree = true).performClick()

        assertThat(events).containsExactly("open:paperclipai/paperclip")
    }

    @Test
    fun without_a_cached_list_an_error_offers_a_retry() {
        setContent(TrendingUiState(error = ForgeError.Network))

        composeRule.onNodeWithText("Couldn't load Trending").assertIsDisplayed()
        composeRule.onNodeWithText("Check your connection and try again.").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performClick()

        assertThat(events).containsExactly("refresh")
    }

    @Test
    fun without_a_cached_list_and_no_error_it_is_loading() {
        setContent(TrendingUiState())

        composeRule.onNodeWithText("Retry").assertDoesNotExist()
        composeRule.onNode(hasContentDescription("Loading trending repositories")).assertIsDisplayed()
    }

    @Test
    fun a_failed_refresh_over_a_cached_list_shows_a_snackbar() {
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, null)), error = ForgeError.Network))

        composeRule.onNodeWithText("Couldn't refresh. Showing the last saved list.").assertIsDisplayed()
        composeRule.onNodeWithText("paperclip", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun a_failed_star_shows_a_snackbar() {
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, false)), starFailed = true))

        composeRule.onNodeWithText("Couldn't update the star. Try again.").assertIsDisplayed()
    }

    @Test
    fun a_fetched_but_empty_list_says_so_and_offers_a_refresh() {
        setContent(TrendingUiState(updatedAtMillis = 5 * 60_000L))

        composeRule.onNode(hasContentDescription("Loading trending repositories")).assertDoesNotExist()
        composeRule.onNodeWithText("Nothing trending here yet").assertIsDisplayed()
        composeRule.onNodeWithText("Refresh").performClick()

        assertThat(events).containsExactly("refresh")
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 2.0f)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun labels_and_stats_stay_whole_at_large_font_scales_on_a_small_phone() {
        val repo = paperclip.copy(language = "TypeScript", forks = 4_210)
        setContent(TrendingUiState(items = listOf(TrendingItem(repo, starred = true))))

        for (stat in listOf("TypeScript", "85.9k stars", "4.2k forks")) {
            composeRule.onNodeWithText(stat, useUnmergedTree = true).assertIsDisplayed()
        }
        val centres = listOf("Today", "This week", "This month").map { label ->
            composeRule.onNodeWithText(label, useUnmergedTree = true).getUnclippedBoundsInRoot().let { (it.top + it.bottom) / 2 }
        }
        centres.forEach { assertThat(it.value).isWithin(1f).of(centres.first().value) }
        for (label in listOf("Today", "This week", "This month")) {
            val node = composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
            val layout = layouts.single()
            assertWithMessage("$label wraps").that(layout.lineCount).isEqualTo(1)
            assertWithMessage("$label is cut at the bottom").that(layout.didOverflowHeight).isFalse()
        }
        val today = composeRule.onNodeWithText("Today", useUnmergedTree = true).assertIsDisplayed()
        val shown = today.getBoundsInRoot()
        val whole = today.getUnclippedBoundsInRoot()
        assertWithMessage("Today is cut off").that((shown.right - shown.left).value).isWithin(0.5f).of((whole.right - whole.left).value)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun descriptions_keep_a_comfortable_line_length_on_wide_screens() {
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip.copy(description = "word ".repeat(80)), null))))

        val bounds = composeRule.onNodeWithTag(DESCRIPTION_TAG, useUnmergedTree = true).getBoundsInRoot()
        assertThat((bounds.right - bounds.left).value).isAtMost(MaxMeasure.value)
    }

    @Test
    fun tapping_trending_again_brings_the_list_back_to_the_top() {
        val reselected = kotlinx.coroutines.flow.MutableSharedFlow<fr.arthurbrugiere.forgeline.navigation.TopLevelDestination>(extraBufferCapacity = 1)
        val items = (1..30).map { TrendingItem(trendingRepo("owner$it/repo$it", stars = 1_000, periodStars = 100 - it), null) }
        composeRule.setContent {
            androidx.compose.runtime.CompositionLocalProvider(fr.arthurbrugiere.forgeline.ui.LocalTabReselected provides reselected) {
                TrendingScreen(
                    state = TrendingUiState(items = items, updatedAtMillis = 0L),
                    onPeriodChange = {}, onRefresh = {}, onToggleStar = {}, onOpenRepo = {}, onErrorShown = {}, onStarFailureShown = {},
                    nowMillis = 0,
                )
            }
        }
        composeRule.onNode(androidx.compose.ui.test.hasScrollToIndexAction()).performScrollToIndex(25)
        composeRule.onNodeWithText("Today").assertDoesNotExist()

        reselected.tryEmit(fr.arthurbrugiere.forgeline.navigation.TopLevelDestination.FEED)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Today").assertDoesNotExist()

        reselected.tryEmit(fr.arthurbrugiere.forgeline.navigation.TopLevelDestination.TRENDING)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Today").assertIsDisplayed()
    }

    @Test
    fun a_language_is_picked_from_the_status_line() {
        val picked = mutableListOf<String?>()
        composeRule.setContent {
            TrendingScreen(
                state = TrendingUiState(items = listOf(TrendingItem(paperclip, null)), updatedAtMillis = 0L, languages = listOf("Go", "Rust")),
                onPeriodChange = {}, onRefresh = {}, onToggleStar = {}, onOpenRepo = {}, onErrorShown = {}, onStarFailureShown = {},
                nowMillis = 0,
                onSelectLanguage = { picked += it },
            )
        }

        composeRule.onNode(hasContentDescription("Language")).performClick()
        composeRule.onNodeWithText("Rust").performClick()

        assertThat(picked).containsExactly("Rust")
    }

    @Test
    @Config(qualifiers = "w360dp-h800dp-xhdpi", fontScale = 1.3f)
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun with_large_fonts_and_two_choices_the_update_time_keeps_to_one_line_above_them() {
        val zig = trendingRepo("ziglang/zig", forge = ForgeInstance.Codeberg)
        setContent(
            TrendingUiState(
                items = listOf(TrendingItem(paperclip, null), TrendingItem(zig, null)),
                updatedAtMillis = 0L,
                showForge = true,
                forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg),
                language = "TypeScript",
                languages = listOf("TypeScript"),
            ),
        )

        val node = composeRule.onNodeWithTag(STATUS_UPDATED_TAG, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertThat(layouts.single().lineCount).isEqualTo(1)
        val updated = composeRule.onNodeWithTag(STATUS_UPDATED_TAG, useUnmergedTree = true).getBoundsInRoot()
        val choice = composeRule.onNode(hasContentDescription("Language")).getBoundsInRoot()
        assertThat(choice.top.value).isAtLeast(updated.bottom.value - 1f)
    }

    @Test
    fun a_language_with_nothing_trending_offers_every_language_again() {
        val picked = mutableListOf<String?>()
        composeRule.setContent {
            TrendingScreen(
                state = TrendingUiState(updatedAtMillis = 0L, language = "Nix", languages = listOf("Nix", "Rust")),
                onPeriodChange = {}, onRefresh = {}, onToggleStar = {}, onOpenRepo = {}, onErrorShown = {}, onStarFailureShown = {},
                nowMillis = 0,
                onSelectLanguage = { picked += it },
            )
        }

        composeRule.onNodeWithText("No Nix repositories trending").assertIsDisplayed()
        composeRule.onNode(androidx.compose.ui.test.hasText("All languages") and androidx.compose.ui.test.hasClickAction()).performClick()

        assertThat(picked).containsExactly(null)
    }

    @Test
    fun descriptions_keep_one_line_normally_and_all_of_their_text_when_fonts_are_enlarged() {
        assertThat(descriptionMaxLines(1f)).isEqualTo(1)
        assertThat(descriptionMaxLines(1.3f)).isEqualTo(Int.MAX_VALUE)
        assertThat(descriptionMaxLines(2f)).isEqualTo(Int.MAX_VALUE)
    }

    @Test
    fun descriptions_take_the_length_chosen_in_settings_and_never_less_than_all_of_it_when_fonts_are_enlarged() {
        assertThat(descriptionMaxLines(1f, DescriptionLength.TWO)).isEqualTo(2)
        assertThat(descriptionMaxLines(1f, DescriptionLength.FULL)).isEqualTo(Int.MAX_VALUE)
        assertThat(descriptionMaxLines(1.3f, DescriptionLength.ONE)).isEqualTo(Int.MAX_VALUE)
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun a_long_description_shows_whole_when_settings_ask_for_all_of_it() {
        val long = paperclip.copy(description = "An orchestration layer for many small agents that each do one job well, ".repeat(3).trim())
        setContent(TrendingUiState(items = listOf(TrendingItem(long, null)), descriptions = DescriptionLength.FULL))

        val node = composeRule.onNodeWithTag(DESCRIPTION_TAG, useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertThat(layouts.single().lineCount).isGreaterThan(2)
        assertThat(layouts.single().hasVisualOverflow).isFalse()
    }

    @Test
    fun a_page_mixing_forges_names_each_rows_forge() {
        val zig = trendingRepo("ziglang/zig", forge = ForgeInstance.Codeberg).copy(language = "Zig", languageColor = null)
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, null), TrendingItem(zig, null)), showForge = true))

        composeRule.onNodeWithContentDescription("Codeberg").assertExists()
        composeRule.onNodeWithContentDescription("GitHub").assertExists()
        composeRule.onNodeWithText("Codeberg").assertDoesNotExist()
    }

    @Test
    fun a_gitlab_row_names_gitlab_and_has_star_button() {
        val tool = trendingRepo("group/sub/tool", forge = ForgeInstance.GitLab)
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, null), TrendingItem(tool, null)), showForge = true))

        composeRule.onNodeWithContentDescription("GitLab").assertExists()
        composeRule.onNode(hasContentDescription("Star paperclipai/paperclip")).assertExists()
        composeRule.onNode(hasContentDescription("Star group/sub/tool")).assertExists()
    }

    @Test
    fun one_forge_alone_names_none() {
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, null))))

        composeRule.onNodeWithText("GitHub").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("GitHub").assertDoesNotExist()
    }

    @Test
    fun the_same_name_on_two_forges_is_two_rows() {
        val onCodeberg = paperclip.copy(id = paperclip.id.copy(forge = ForgeInstance.Codeberg))
        setContent(TrendingUiState(items = listOf(TrendingItem(paperclip, null), TrendingItem(onCodeberg, null)), showForge = true))

        composeRule.onNodeWithContentDescription("Codeberg").assertExists()
        composeRule.onNodeWithContentDescription("GitHub").assertExists()
    }

    @Test
    fun one_forge_can_be_picked_when_several_trend() {
        val picked = mutableListOf<ForgeInstance?>()
        composeRule.setContent {
            TrendingScreen(
                state = TrendingUiState(items = listOf(TrendingItem(paperclip, null)), forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg)),
                onPeriodChange = {}, onRefresh = {}, onToggleStar = {}, onOpenRepo = {}, onErrorShown = {}, onStarFailureShown = {},
                onSelectForge = { picked += it },
            )
        }

        composeRule.onNode(hasContentDescription("Forge") and SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "All forges")).assertIsDisplayed()
        composeRule.onNodeWithText("GitHub").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Forge").performClick()
        composeRule.onNodeWithText("GitHub").assertIsDisplayed()
        composeRule.onNodeWithText("Codeberg").performClick()

        assertThat(picked).containsExactly(ForgeInstance.Codeberg)
    }

    @Test
    fun a_second_forge_does_not_push_the_list_down() {
        var forges by mutableStateOf(listOf(ForgeInstance.GitHub))
        composeRule.setContent {
            TrendingScreen(
                state = TrendingUiState(items = listOf(TrendingItem(paperclip, null)), updatedAtMillis = 0L, forges = forges),
                onPeriodChange = {}, onRefresh = {}, onToggleStar = {}, onOpenRepo = {}, onErrorShown = {}, onStarFailureShown = {},
                nowMillis = 60_000L,
            )
        }
        val rank = { composeRule.onNode(hasContentDescription("Rank 1"), useUnmergedTree = true).getBoundsInRoot().top }
        val alone = rank()

        forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg)
        composeRule.waitForIdle()

        assertThat(rank()).isEqualTo(alone)
    }

    @Test
    fun an_empty_list_names_the_forge_it_came_from() {
        setContent(TrendingUiState(updatedAtMillis = 0L, forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg), onlyForge = ForgeInstance.Codeberg))

        composeRule.onNodeWithText("Codeberg returned an empty list", substring = true).assertIsDisplayed()
    }

    @Test
    fun an_empty_mix_blames_no_single_forge() {
        setContent(TrendingUiState(updatedAtMillis = 0L, forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg)))

        composeRule.onNodeWithText("None of your forges", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("GitHub returned", substring = true).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h2400dp-xhdpi")
    fun every_target_is_48dp_at_least() {
        setContent(
            TrendingUiState(
                items = listOf(TrendingItem(paperclip, starred = true), TrendingItem(trendingRepo("octo/tools", stars = 900, periodStars = 40), starred = false)),
                updatedAtMillis = 5 * 60_000L,
            ),
        )
        composeRule.assertEveryTargetIsAtLeast48dp()
    }
}
