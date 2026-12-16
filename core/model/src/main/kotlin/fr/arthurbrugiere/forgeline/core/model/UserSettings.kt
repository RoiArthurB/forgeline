package fr.arthurbrugiere.forgeline.core.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class HeaderStyle { INK, BLACK, WHITE }

enum class CodeTheme(val dark: Boolean?) { APP(null), LIGHT(false), DARK(true) }

enum class InboxCheckInterval(val minutes: Long?) { OFF(null), MIN_15(15), MIN_30(30), HOUR_1(60), HOUR_3(180), HOUR_6(360) }

enum class StartTab { AUTOMATIC, INBOX, FEED, TRENDING, YOU }

enum class SwipeAction { MARK_READ, DONE, UNSUBSCRIBE, NONE }

enum class NotificationButton {
    MARK_READ,
    DONE,
    UNSUBSCRIBE,
    ;

    companion object {
        val defaults: Set<NotificationButton> = setOf(MARK_READ, DONE)
    }
}

enum class UndoDelay(val millis: Long) { OFF(0), SEC_3(3_000), SEC_5(5_000), SEC_10(10_000) }

enum class ShareTap { SHARE, COPY }

enum class TextSize(val scale: Float) { SMALLER(0.9f), PHONE(1f), LARGER(1.15f), LARGEST(1.3f) }

enum class DescriptionLength(val lines: Int) { ONE(1), TWO(2), FULL(Int.MAX_VALUE) }

enum class Hint { INBOX_SWIPES, INBOX_PARTICIPATING, INBOX_YOURS }

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledBlack: Boolean = false,
    val headerStyle: HeaderStyle = HeaderStyle.INK,
    val codeTheme: CodeTheme = CodeTheme.APP,
    val inboxCheckInterval: InboxCheckInterval = InboxCheckInterval.HOUR_1,
    val feedKinds: Set<FeedKind> = FeedKind.defaults,
    val separateInboxPerForge: Boolean = false,
    val measuredTrending: Set<String> = emptySet(),
    val startTab: StartTab = StartTab.AUTOMATIC,
    val trendingPeriod: TrendingPeriod = TrendingPeriod.DAILY,
    val trendingDescriptions: DescriptionLength = DescriptionLength.ONE,
    val trendingLanguage: String? = null,
    val inboxSwipeRight: SwipeAction = SwipeAction.MARK_READ,
    val inboxSwipeLeft: SwipeAction = SwipeAction.DONE,
    val undoDelay: UndoDelay = UndoDelay.SEC_5,
    val notificationButtons: Set<NotificationButton> = NotificationButton.defaults,
    val loadConversationsAhead: Boolean = true,
    val readElsewhereIsDone: Boolean = true,
    val doubleTapReaction: Boolean = true,
    val swipeToReply: Boolean = true,
    val shareTap: ShareTap = ShareTap.SHARE,
    val openAtUnread: Boolean = true,
    val rememberSearches: Boolean = true,
    val readingMarks: Boolean = true,
    val otherSitesPictures: Boolean = true,
    val feedPictures: Boolean = true,
    val feedLoadInterval: InboxCheckInterval = InboxCheckInterval.HOUR_1,
    val feedHideSettled: Boolean = true,
    val feedHidden: Set<FeedSource> = emptySet(),
    val openFailedStep: Boolean = false,
    val showRunReports: Boolean = true,
    val textSize: TextSize = TextSize.PHONE,
    val systemFont: Boolean = false,
    val roomyTargets: Boolean = false,
    val hintsSeen: Set<Hint> = emptySet(),
    val welcomeSeen: Boolean = false,
)
