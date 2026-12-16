package fr.arthurbrugiere.forgeline.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import fr.arthurbrugiere.forgeline.core.data.di.SettingsDataStore
import fr.arthurbrugiere.forgeline.core.data.search.RECENT_SEARCHES
import fr.arthurbrugiere.forgeline.core.data.search.REMEMBER_SEARCHES
import fr.arthurbrugiere.forgeline.core.model.FeedKind
import fr.arthurbrugiere.forgeline.core.model.FeedSource
import fr.arthurbrugiere.forgeline.core.model.Hint
import fr.arthurbrugiere.forgeline.core.model.InboxCheckInterval
import fr.arthurbrugiere.forgeline.core.model.NotificationButton
import fr.arthurbrugiere.forgeline.core.model.ThemeMode
import fr.arthurbrugiere.forgeline.core.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class DataStoreUserSettingsRepository @Inject constructor(
    @param:SettingsDataStore private val dataStore: DataStore<Preferences>,
) : UserSettingsRepository {
    override val settings: Flow<UserSettings> = dataStore.data.map { it.toSettings() }.distinctUntilChanged()

    private inline fun <reified T : Enum<T>> Preferences.choice(key: Preferences.Key<String>, default: T): T =
        this[key]?.let { stored -> enumValues<T>().firstOrNull { it.name == stored } } ?: default

    private fun Preferences.toSettings(): UserSettings {
        val prefs = this
        val defaults = UserSettings()
        return UserSettings(
            startTab = choice(START_TAB, defaults.startTab),
            trendingPeriod = choice(TRENDING_PERIOD, defaults.trendingPeriod),
            trendingDescriptions = choice(TRENDING_DESCRIPTIONS, defaults.trendingDescriptions),
            trendingLanguage = prefs[TRENDING_LANGUAGE]?.takeIf { it.isNotBlank() },
            inboxSwipeRight = choice(SWIPE_RIGHT, defaults.inboxSwipeRight),
            inboxSwipeLeft = choice(SWIPE_LEFT, defaults.inboxSwipeLeft),
            undoDelay = choice(UNDO_DELAY, defaults.undoDelay),
            notificationButtons = prefs[NOTIFICATION_BUTTONS]?.let { names -> NotificationButton.entries.filterTo(mutableSetOf()) { it.name in names } }
                ?: defaults.notificationButtons,
            shareTap = choice(SHARE_TAP, defaults.shareTap),
            headerStyle = choice(HEADER_STYLE, defaults.headerStyle),
            codeTheme = choice(CODE_THEME, defaults.codeTheme),
            loadConversationsAhead = prefs[LOAD_AHEAD] ?: defaults.loadConversationsAhead,
            readElsewhereIsDone = prefs[READ_ELSEWHERE] ?: defaults.readElsewhereIsDone,
            doubleTapReaction = prefs[DOUBLE_TAP] ?: defaults.doubleTapReaction,
            swipeToReply = prefs[SWIPE_REPLY] ?: defaults.swipeToReply,
            openAtUnread = prefs[OPEN_AT_UNREAD] ?: defaults.openAtUnread,
            rememberSearches = prefs[REMEMBER_SEARCHES] ?: defaults.rememberSearches,
            readingMarks = prefs[READING_MARKS] ?: defaults.readingMarks,
            otherSitesPictures = prefs[OTHER_SITES_PICTURES] ?: defaults.otherSitesPictures,
            feedPictures = prefs[FEED_PICTURES] ?: defaults.feedPictures,
            feedHideSettled = prefs[FEED_HIDE_SETTLED] ?: defaults.feedHideSettled,
            feedHidden = prefs[FEED_HIDDEN_SOURCES].orEmpty().mapNotNullTo(mutableSetOf()) { FeedSource.fromKey(it) },
            feedLoadInterval = choice(FEED_LOAD, defaults.feedLoadInterval),
            openFailedStep = prefs[OPEN_FAILED_STEP] ?: defaults.openFailedStep,
            showRunReports = prefs[SHOW_RUN_REPORTS] ?: defaults.showRunReports,
            textSize = choice(TEXT_SIZE, defaults.textSize),
            systemFont = prefs[SYSTEM_FONT] ?: defaults.systemFont,
            roomyTargets = prefs[ROOMY_TARGETS] ?: defaults.roomyTargets,
            hintsSeen = Hint.entries.filterTo(mutableSetOf()) { it.name in prefs[HINTS_SEEN].orEmpty() },
            welcomeSeen = prefs[WELCOME_SEEN] ?: defaults.welcomeSeen,
            themeMode = prefs[THEME_MODE]
                ?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
                ?: defaults.themeMode,
            amoledBlack = prefs[AMOLED_BLACK] ?: defaults.amoledBlack,
            separateInboxPerForge = prefs[SEPARATE_INBOX] ?: defaults.separateInboxPerForge,
            measuredTrending = prefs[MEASURED_TRENDING] ?: defaults.measuredTrending,
            inboxCheckInterval = prefs[INBOX_CHECK]
                ?.let { stored -> InboxCheckInterval.entries.firstOrNull { it.name == stored } }
                ?: defaults.inboxCheckInterval,
            feedKinds = FeedKind.entries.filterTo(mutableSetOf()) { kind ->
                when (kind.name) {
                    in prefs[FEED_SHOWN].orEmpty() -> true
                    in prefs[FEED_HIDDEN].orEmpty() -> false
                    else -> kind.shownByDefault
                }
            },
        )
    }

    override suspend fun update(change: (UserSettings) -> UserSettings) {
        dataStore.edit { prefs ->
            val wanted = change(prefs.toSettings())
            prefs[THEME_MODE] = wanted.themeMode.name
            prefs[AMOLED_BLACK] = wanted.amoledBlack
            prefs[HEADER_STYLE] = wanted.headerStyle.name
            prefs[CODE_THEME] = wanted.codeTheme.name
            prefs[SEPARATE_INBOX] = wanted.separateInboxPerForge
            prefs[INBOX_CHECK] = wanted.inboxCheckInterval.name
            prefs[START_TAB] = wanted.startTab.name
            prefs[TRENDING_PERIOD] = wanted.trendingPeriod.name
            prefs[TRENDING_DESCRIPTIONS] = wanted.trendingDescriptions.name
            wanted.trendingLanguage?.let { prefs[TRENDING_LANGUAGE] = it } ?: prefs.remove(TRENDING_LANGUAGE)
            prefs[SWIPE_RIGHT] = wanted.inboxSwipeRight.name
            prefs[SWIPE_LEFT] = wanted.inboxSwipeLeft.name
            prefs[UNDO_DELAY] = wanted.undoDelay.name
            prefs[NOTIFICATION_BUTTONS] = wanted.notificationButtons.mapTo(mutableSetOf()) { it.name }
            prefs[SHARE_TAP] = wanted.shareTap.name
            prefs[LOAD_AHEAD] = wanted.loadConversationsAhead
            prefs[READ_ELSEWHERE] = wanted.readElsewhereIsDone
            prefs[DOUBLE_TAP] = wanted.doubleTapReaction
            prefs[SWIPE_REPLY] = wanted.swipeToReply
            prefs[OPEN_AT_UNREAD] = wanted.openAtUnread
            prefs[REMEMBER_SEARCHES] = wanted.rememberSearches
            if (!wanted.rememberSearches) prefs.remove(RECENT_SEARCHES)
            prefs[READING_MARKS] = wanted.readingMarks
            prefs[OTHER_SITES_PICTURES] = wanted.otherSitesPictures
            prefs[FEED_PICTURES] = wanted.feedPictures
            prefs[FEED_HIDE_SETTLED] = wanted.feedHideSettled
            prefs[FEED_HIDDEN_SOURCES] = wanted.feedHidden.mapTo(mutableSetOf()) { it.key }
            prefs[FEED_LOAD] = wanted.feedLoadInterval.name
            prefs[OPEN_FAILED_STEP] = wanted.openFailedStep
            prefs[SHOW_RUN_REPORTS] = wanted.showRunReports
            prefs[TEXT_SIZE] = wanted.textSize.name
            prefs[SYSTEM_FONT] = wanted.systemFont
            prefs[ROOMY_TARGETS] = wanted.roomyTargets
            prefs[HINTS_SEEN] = prefs[HINTS_SEEN].orEmpty().filterTo(mutableSetOf()) { name -> Hint.entries.none { it.name == name } } +
                wanted.hintsSeen.map { it.name }
            prefs[WELCOME_SEEN] = wanted.welcomeSeen
        }
    }

    override suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[THEME_MODE] = mode.name }
    }

    override suspend fun setAmoledBlack(enabled: Boolean) {
        dataStore.edit { it[AMOLED_BLACK] = enabled }
    }

    override suspend fun setInboxCheckInterval(interval: InboxCheckInterval) {
        dataStore.edit { it[INBOX_CHECK] = interval.name }
    }

    override suspend fun setFeedKindShown(kind: FeedKind, shown: Boolean) {
        dataStore.edit { prefs ->
            prefs[FEED_SHOWN] = prefs[FEED_SHOWN].orEmpty() - kind.name + listOfNotNull(kind.name.takeIf { shown && !kind.shownByDefault })
            prefs[FEED_HIDDEN] = prefs[FEED_HIDDEN].orEmpty() - kind.name + listOfNotNull(kind.name.takeIf { !shown && kind.shownByDefault })
        }
    }

    override suspend fun setSeparateInboxPerForge(enabled: Boolean) {
        dataStore.edit { it[SEPARATE_INBOX] = enabled }
    }

    override suspend fun setTrendingMeasured(host: String, measured: Boolean) {
        dataStore.edit { prefs ->
            val hosts = prefs[MEASURED_TRENDING].orEmpty()
            prefs[MEASURED_TRENDING] = if (measured) hosts + host else hosts - host
        }
    }

    private companion object {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val AMOLED_BLACK = booleanPreferencesKey("amoled_black")
        val HEADER_STYLE = stringPreferencesKey("header_style")
        val CODE_THEME = stringPreferencesKey("code_theme")
        val SEPARATE_INBOX = booleanPreferencesKey("separate_inbox_per_forge")
        val MEASURED_TRENDING = stringSetPreferencesKey("measured_trending_hosts")
        val INBOX_CHECK = stringPreferencesKey("inbox_check_interval")
        val FEED_SHOWN = stringSetPreferencesKey("feed_kinds_shown")
        val FEED_HIDDEN = stringSetPreferencesKey("feed_kinds_hidden")
        val FEED_HIDDEN_SOURCES = stringSetPreferencesKey("feed_hidden_sources")
        val START_TAB = stringPreferencesKey("start_tab")
        val TRENDING_PERIOD = stringPreferencesKey("trending_period")
        val TRENDING_DESCRIPTIONS = stringPreferencesKey("trending_descriptions")
        val TRENDING_LANGUAGE = stringPreferencesKey("trending_language")
        val SWIPE_RIGHT = stringPreferencesKey("inbox_swipe_right")
        val SWIPE_LEFT = stringPreferencesKey("inbox_swipe_left")
        val UNDO_DELAY = stringPreferencesKey("undo_delay")
        val NOTIFICATION_BUTTONS = stringSetPreferencesKey("notification_buttons")
        val SHARE_TAP = stringPreferencesKey("share_tap")
        val LOAD_AHEAD = booleanPreferencesKey("load_conversations_ahead")
        val READ_ELSEWHERE = booleanPreferencesKey("read_elsewhere_is_done")
        val DOUBLE_TAP = booleanPreferencesKey("double_tap_reaction")
        val SWIPE_REPLY = booleanPreferencesKey("swipe_to_reply")
        val OPEN_AT_UNREAD = booleanPreferencesKey("open_at_unread")
        val READING_MARKS = booleanPreferencesKey("reading_marks")
        val OTHER_SITES_PICTURES = booleanPreferencesKey("other_sites_pictures")
        val FEED_PICTURES = booleanPreferencesKey("feed_pictures")
        val FEED_HIDE_SETTLED = booleanPreferencesKey("feed_hide_settled")
        val FEED_LOAD = stringPreferencesKey("feed_load_interval")
        val OPEN_FAILED_STEP = booleanPreferencesKey("open_failed_step")
        val SHOW_RUN_REPORTS = booleanPreferencesKey("show_run_reports")
        val TEXT_SIZE = stringPreferencesKey("text_size")
        val SYSTEM_FONT = booleanPreferencesKey("system_font")
        val ROOMY_TARGETS = booleanPreferencesKey("roomy_targets")
        val WELCOME_SEEN = booleanPreferencesKey("welcome_seen")
        val HINTS_SEEN = stringSetPreferencesKey("hints_seen")
    }
}
