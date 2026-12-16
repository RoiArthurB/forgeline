package fr.arthurbrugiere.forgeline.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.FeedKind
import fr.arthurbrugiere.forgeline.core.model.InboxCheckInterval
import fr.arthurbrugiere.forgeline.core.model.ThemeMode
import fr.arthurbrugiere.forgeline.core.model.UserSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DataStoreUserSettingsRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun TestScope.dataStore(): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = backgroundScope) {
            tmp.newFile("settings.preferences_pb").also { it.delete() }
        }

    @Test
    fun emits_defaults_when_nothing_is_stored() = runTest {
        val repository = DataStoreUserSettingsRepository(dataStore())

        assertThat(repository.settings.first()).isEqualTo(UserSettings())
    }

    @Test
    fun persists_every_setting() = runTest {
        val repository = DataStoreUserSettingsRepository(dataStore())

        repository.setThemeMode(ThemeMode.DARK)
        repository.setAmoledBlack(true)
        repository.setInboxCheckInterval(InboxCheckInterval.MIN_15)

        assertThat(repository.settings.first()).isEqualTo(
            UserSettings(themeMode = ThemeMode.DARK, amoledBlack = true, inboxCheckInterval = InboxCheckInterval.MIN_15),
        )
    }

    @Test
    fun unknown_theme_value_falls_back_to_system() = runTest {
        val store = dataStore()
        store.edit { it[stringPreferencesKey("theme_mode")] = "SEPIA" }

        val repository = DataStoreUserSettingsRepository(store)

        assertThat(repository.settings.first().themeMode).isEqualTo(ThemeMode.SYSTEM)
    }

    @Test
    fun emits_updates_as_they_happen() = runTest {
        val repository = DataStoreUserSettingsRepository(dataStore())

        repository.settings.test {
            assertThat(awaitItem().amoledBlack).isFalse()
            repository.setAmoledBlack(true)
            assertThat(awaitItem().amoledBlack).isTrue()
        }
    }

    @Test
    fun feed_kinds_start_from_the_curated_defaults() = runTest {
        val repository = DataStoreUserSettingsRepository(dataStore())

        repository.setFeedKindShown(FeedKind.STARS, false)
        repository.setFeedKindShown(FeedKind.PUSHES, true)

        assertThat(repository.settings.first().feedKinds).isEqualTo(FeedKind.defaults - FeedKind.STARS + FeedKind.PUSHES)
    }

    @Test
    fun feed_choices_are_stored_as_differences_so_new_kinds_get_their_default() = runTest {
        val store = dataStore()
        store.edit {
            it[stringSetPreferencesKey("feed_kinds_hidden")] = setOf("STARS", "SOME_FUTURE_KIND")
            it[stringSetPreferencesKey("feed_kinds_shown")] = setOf("COMMENTS")
        }

        val kinds = DataStoreUserSettingsRepository(store).settings.first().feedKinds

        assertThat(kinds).isEqualTo(FeedKind.defaults - FeedKind.STARS + FeedKind.COMMENTS)
    }

    private val changed = UserSettings(
        themeMode = ThemeMode.DARK,
        amoledBlack = true,
        headerStyle = fr.arthurbrugiere.forgeline.core.model.HeaderStyle.WHITE,
        codeTheme = fr.arthurbrugiere.forgeline.core.model.CodeTheme.DARK,
        inboxCheckInterval = InboxCheckInterval.HOUR_6,
        separateInboxPerForge = true,
        startTab = fr.arthurbrugiere.forgeline.core.model.StartTab.FEED,
        trendingPeriod = fr.arthurbrugiere.forgeline.core.model.TrendingPeriod.MONTHLY,
        trendingDescriptions = fr.arthurbrugiere.forgeline.core.model.DescriptionLength.FULL,
        trendingLanguage = "Rust",
        inboxSwipeRight = fr.arthurbrugiere.forgeline.core.model.SwipeAction.DONE,
        inboxSwipeLeft = fr.arthurbrugiere.forgeline.core.model.SwipeAction.NONE,
        undoDelay = fr.arthurbrugiere.forgeline.core.model.UndoDelay.SEC_10,
        notificationButtons = setOf(fr.arthurbrugiere.forgeline.core.model.NotificationButton.UNSUBSCRIBE),
        loadConversationsAhead = false,
        readElsewhereIsDone = false,
        doubleTapReaction = false,
        swipeToReply = false,
        shareTap = fr.arthurbrugiere.forgeline.core.model.ShareTap.COPY,
        openAtUnread = false,
        rememberSearches = false,
        readingMarks = false,
        otherSitesPictures = false,
        feedPictures = false,
        feedHideSettled = false,
        feedHidden = setOf(
            fr.arthurbrugiere.forgeline.core.model.FeedSource.Repo(fr.arthurbrugiere.forgeline.core.model.RepoId("me", "dotfiles", fr.arthurbrugiere.forgeline.core.model.ForgeInstance.Codeberg)),
            fr.arthurbrugiere.forgeline.core.model.FeedSource.Person(fr.arthurbrugiere.forgeline.core.model.ForgeInstance.GitHub, "dependabot[bot]"),
        ),
        feedLoadInterval = InboxCheckInterval.HOUR_3,
        openFailedStep = true,
        showRunReports = false,
        textSize = fr.arthurbrugiere.forgeline.core.model.TextSize.LARGEST,
        systemFont = true,
        roomyTargets = true,
        hintsSeen = setOf(fr.arthurbrugiere.forgeline.core.model.Hint.INBOX_SWIPES, fr.arthurbrugiere.forgeline.core.model.Hint.INBOX_YOURS),
        welcomeSeen = true,
    )

    @Test
    fun going_back_to_every_language_forgets_the_one_picked() = runTest {
        val store = dataStore()
        DataStoreUserSettingsRepository(store).update { it.copy(trendingLanguage = "Rust") }

        DataStoreUserSettingsRepository(store).update { it.copy(trendingLanguage = null) }

        assertThat(DataStoreUserSettingsRepository(store).settings.first().trendingLanguage).isNull()
    }

    @Test
    fun every_simple_choice_is_kept_and_read_back_by_a_new_repository() = runTest {
        val store = dataStore()

        DataStoreUserSettingsRepository(store).update { changed }

        assertThat(DataStoreUserSettingsRepository(store).settings.first()).isEqualTo(changed)
    }

    @Test
    fun no_choice_shares_its_default_with_what_the_test_changes() {
        val defaults = UserSettings()
        assertThat(changed.startTab).isNotEqualTo(defaults.startTab)
        assertThat(changed.trendingPeriod).isNotEqualTo(defaults.trendingPeriod)
        assertThat(changed.trendingDescriptions).isNotEqualTo(defaults.trendingDescriptions)
        assertThat(changed.trendingLanguage).isNotEqualTo(defaults.trendingLanguage)
        assertThat(changed.inboxSwipeRight).isNotEqualTo(defaults.inboxSwipeRight)
        assertThat(changed.inboxSwipeLeft).isNotEqualTo(defaults.inboxSwipeLeft)
        assertThat(changed.undoDelay).isNotEqualTo(defaults.undoDelay)
        assertThat(changed.notificationButtons).isNotEqualTo(defaults.notificationButtons)
        assertThat(changed.loadConversationsAhead).isNotEqualTo(defaults.loadConversationsAhead)
        assertThat(changed.readElsewhereIsDone).isNotEqualTo(defaults.readElsewhereIsDone)
        assertThat(changed.doubleTapReaction).isNotEqualTo(defaults.doubleTapReaction)
        assertThat(changed.swipeToReply).isNotEqualTo(defaults.swipeToReply)
        assertThat(changed.shareTap).isNotEqualTo(defaults.shareTap)
        assertThat(changed.openAtUnread).isNotEqualTo(defaults.openAtUnread)
        assertThat(changed.rememberSearches).isNotEqualTo(defaults.rememberSearches)
        assertThat(changed.readingMarks).isNotEqualTo(defaults.readingMarks)
        assertThat(changed.otherSitesPictures).isNotEqualTo(defaults.otherSitesPictures)
        assertThat(changed.feedPictures).isNotEqualTo(defaults.feedPictures)
        assertThat(changed.feedHideSettled).isNotEqualTo(defaults.feedHideSettled)
        assertThat(changed.feedHidden).isNotEqualTo(defaults.feedHidden)
        assertThat(changed.feedLoadInterval).isNotEqualTo(defaults.feedLoadInterval)
        assertThat(changed.openFailedStep).isNotEqualTo(defaults.openFailedStep)
        assertThat(changed.showRunReports).isNotEqualTo(defaults.showRunReports)
        assertThat(changed.headerStyle).isNotEqualTo(defaults.headerStyle)
        assertThat(changed.codeTheme).isNotEqualTo(defaults.codeTheme)
        assertThat(changed.hintsSeen).isNotEqualTo(defaults.hintsSeen)
        assertThat(changed.textSize).isNotEqualTo(defaults.textSize)
        assertThat(changed.systemFont).isNotEqualTo(defaults.systemFont)
        assertThat(changed.roomyTargets).isNotEqualTo(defaults.roomyTargets)
        assertThat(changed.welcomeSeen).isNotEqualTo(defaults.welcomeSeen)
    }

    @Test
    fun changing_one_choice_leaves_the_others_and_the_feed_s_kinds_alone() = runTest {
        val repository = DataStoreUserSettingsRepository(dataStore())
        repository.setFeedKindShown(FeedKind.entries.first { !it.shownByDefault }, true)
        repository.setTrendingMeasured("git.example.org", true)
        val before = repository.settings.first()

        repository.update { it.copy(swipeToReply = false) }

        assertThat(repository.settings.first()).isEqualTo(before.copy(swipeToReply = false))
    }

    @Test
    fun the_defaults_are_how_forgeline_behaved_before_the_choices_existed() {
        val defaults = UserSettings()

        assertThat(defaults.startTab).isEqualTo(fr.arthurbrugiere.forgeline.core.model.StartTab.AUTOMATIC)
        assertThat(defaults.trendingPeriod).isEqualTo(fr.arthurbrugiere.forgeline.core.model.TrendingPeriod.DAILY)
        assertThat(defaults.trendingDescriptions).isEqualTo(fr.arthurbrugiere.forgeline.core.model.DescriptionLength.ONE)
        assertThat(defaults.trendingLanguage).isNull()
        assertThat(defaults.inboxSwipeRight).isEqualTo(fr.arthurbrugiere.forgeline.core.model.SwipeAction.MARK_READ)
        assertThat(defaults.inboxSwipeLeft).isEqualTo(fr.arthurbrugiere.forgeline.core.model.SwipeAction.DONE)
        assertThat(defaults.undoDelay.millis).isEqualTo(5_000)
        assertThat(defaults.notificationButtons).containsExactly(fr.arthurbrugiere.forgeline.core.model.NotificationButton.MARK_READ, fr.arthurbrugiere.forgeline.core.model.NotificationButton.DONE)
        assertThat(defaults.shareTap).isEqualTo(fr.arthurbrugiere.forgeline.core.model.ShareTap.SHARE)
        assertThat(defaults.headerStyle).isEqualTo(fr.arthurbrugiere.forgeline.core.model.HeaderStyle.INK)
        assertThat(defaults.codeTheme).isEqualTo(fr.arthurbrugiere.forgeline.core.model.CodeTheme.APP)
        assertThat(listOf(defaults.loadConversationsAhead, defaults.readElsewhereIsDone, defaults.doubleTapReaction, defaults.swipeToReply, defaults.openAtUnread, defaults.readingMarks, defaults.feedPictures, defaults.otherSitesPictures)).doesNotContain(false)
        assertThat(defaults.feedHideSettled).isTrue()
        assertThat(defaults.openFailedStep).isFalse()
        assertThat(defaults.showRunReports).isTrue()
        assertThat(defaults.textSize.scale).isEqualTo(1f)
        assertThat(defaults.systemFont).isFalse()
        assertThat(defaults.roomyTargets).isFalse()
    }

    @Test
    fun a_choice_stored_under_a_name_this_version_does_not_know_reads_as_the_default() = runTest {
        val store = dataStore()
        store.edit {
            it[stringPreferencesKey("start_tab")] = "DASHBOARD"
            it[stringPreferencesKey("undo_delay")] = "SEC_60"
            it[stringPreferencesKey("header_style")] = "RAINBOW"
            it[stringPreferencesKey("code_theme")] = "SOLARIZED"
        }

        val settings = DataStoreUserSettingsRepository(store).settings.first()

        assertThat(settings.startTab).isEqualTo(fr.arthurbrugiere.forgeline.core.model.StartTab.AUTOMATIC)
        assertThat(settings.undoDelay).isEqualTo(fr.arthurbrugiere.forgeline.core.model.UndoDelay.SEC_5)
        assertThat(settings.headerStyle).isEqualTo(fr.arthurbrugiere.forgeline.core.model.HeaderStyle.INK)
        assertThat(settings.codeTheme).isEqualTo(fr.arthurbrugiere.forgeline.core.model.CodeTheme.APP)
    }

    @Test
    fun a_hint_this_version_does_not_know_is_skipped_but_kept_for_the_version_that_does() = runTest {
        val store = dataStore()
        store.edit { it[stringSetPreferencesKey("hints_seen")] = setOf("INBOX_SWIPES", "SOME_FUTURE_HINT") }
        val repository = DataStoreUserSettingsRepository(store)

        assertThat(repository.settings.first().hintsSeen).containsExactly(fr.arthurbrugiere.forgeline.core.model.Hint.INBOX_SWIPES)

        repository.update { it.copy(hintsSeen = it.hintsSeen + fr.arthurbrugiere.forgeline.core.model.Hint.INBOX_YOURS) }

        assertThat(store.data.first()[stringSetPreferencesKey("hints_seen")]).containsExactly("INBOX_SWIPES", "INBOX_YOURS", "SOME_FUTURE_HINT")
    }

    @Test
    fun every_notification_button_taken_away_stays_away() = runTest {
        val store = dataStore()

        DataStoreUserSettingsRepository(store).update { it.copy(notificationButtons = emptySet()) }

        assertThat(DataStoreUserSettingsRepository(store).settings.first().notificationButtons).isEmpty()
    }
}
