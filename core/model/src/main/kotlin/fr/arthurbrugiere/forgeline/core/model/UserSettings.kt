package fr.arthurbrugiere.forgeline.core.model

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** The band at the top of every screen: ink (a step off the page in dark themes), true black, or white. */
enum class HeaderStyle { INK, BLACK, WHITE }

/** The colors code is shown in: the app's own theme, or always light or dark whatever the app's. */
enum class CodeTheme(val dark: Boolean?) { APP(null), LIGHT(false), DARK(true) }

/** How often something is done in the background: the Inbox checked for new notifications, the Feed loaded. */
enum class InboxCheckInterval(val minutes: Long?) { OFF(null), MIN_15(15), MIN_30(30), HOUR_1(60), HOUR_3(180), HOUR_6(360) }

/** The tab the app opens on. [AUTOMATIC] is the Inbox for someone signed in, and Trending for someone signed in nowhere. */
enum class StartTab { AUTOMATIC, INBOX, FEED, TRENDING, YOU }

/** What swiping a thread of the Inbox to one side does. */
enum class SwipeAction { MARK_READ, DONE, UNSUBSCRIBE, NONE }

/** The buttons a phone notification about a thread carries; Android shows three at most. */
enum class NotificationButton {
    /** Shown only while the thread is unread. */
    MARK_READ,
    DONE,
    UNSUBSCRIBE,
    ;

    companion object {
        val defaults: Set<NotificationButton> = setOf(MARK_READ, DONE)
    }
}

/** How long an Inbox action can be taken back before it reaches the forge; [OFF] sends it at once. */
enum class UndoDelay(val millis: Long) { OFF(0), SEC_3(3_000), SEC_5(5_000), SEC_10(10_000) }

/** What a tap on a share button does; a long press does the other. */
enum class ShareTap { SHARE, COPY }

/** How large the app's text is next to the size set on the phone, which it multiplies. */
enum class TextSize(val scale: Float) { SMALLER(0.9f), PHONE(1f), LARGER(1.15f), LARGEST(1.3f) }

/** A word of help shown the first time something is met, until it is put away. */
enum class Hint { INBOX_SWIPES, INBOX_PARTICIPATING, INBOX_YOURS }

/**
 * Every default is how Forgeline behaved before the choice was offered: someone who never opens Settings sees no change.
 */
data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val amoledBlack: Boolean = false,
    val headerStyle: HeaderStyle = HeaderStyle.INK,
    val codeTheme: CodeTheme = CodeTheme.APP,
    val inboxCheckInterval: InboxCheckInterval = InboxCheckInterval.HOUR_1,
    val feedKinds: Set<FeedKind> = FeedKind.defaults,
    /** One Inbox tab per signed-in account instead of one list; only offered with several accounts. */
    val separateInboxPerForge: Boolean = false,
    /**
     * Forges (by host) whose Trending the phone measures itself, once a day: self-hosted servers nobody publishes a
     * list for, or Codeberg instead of its shared list.
     */
    val measuredTrending: Set<String> = emptySet(),
    val startTab: StartTab = StartTab.AUTOMATIC,
    /** The period Trending opens on. */
    val trendingPeriod: TrendingPeriod = TrendingPeriod.DAILY,
    /** Toward the end of the line (right, in left-to-right), and toward its start. */
    val inboxSwipeRight: SwipeAction = SwipeAction.MARK_READ,
    val inboxSwipeLeft: SwipeAction = SwipeAction.DONE,
    val undoDelay: UndoDelay = UndoDelay.SEC_5,
    val notificationButtons: Set<NotificationButton> = NotificationButton.defaults,
    /** Whether each Inbox check also loads the conversations waiting on you, so they open at once. */
    val loadConversationsAhead: Boolean = true,
    /**
     * A thread read on the forge's own site leaves the Inbox, as one marked done there does: forges don't say which of
     * the two happened.
     */
    val readElsewhereIsDone: Boolean = true,
    /** A double tap on a comment gives it a thumbs up. */
    val doubleTapReaction: Boolean = true,
    /** Pulling a comment aside starts a reply quoting it. */
    val swipeToReply: Boolean = true,
    val shareTap: ShareTap = ShareTap.SHARE,
    /** An unread conversation opens at what is new instead of at its title. */
    val openAtUnread: Boolean = true,
    /** Trending and the Feed mark where the last visit's reading stopped. */
    val readingMarks: Boolean = true,
    /**
     * A README's or a comment's pictures load from wherever they are, telling each site who reads them; off, only the
     * forges' own load.
     */
    val otherSitesPictures: Boolean = true,
    /** Feed releases show their project's picture; off, they're text only and load no images. */
    val feedPictures: Boolean = true,
    /** How often the Feed is loaded in the background, so it opens on what is new. */
    val feedLoadInterval: InboxCheckInterval = InboxCheckInterval.HOUR_1,
    /** A pull request or issue since merged or closed shows in the Feed only as that, not also as opened. */
    val feedHideSettled: Boolean = true,
    /** A failed job opens on the step it failed at, unfolded, instead of on its folded steps. */
    val openFailedStep: Boolean = false,
    /** A run shows the Markdown reports it kept in its artifacts; off, they are only opened from them. */
    val showRunReports: Boolean = true,
    /** The app's text next to the phone's own size. */
    val textSize: TextSize = TextSize.PHONE,
    /** The phone's own font for reading and controls instead of Geist; code stays monospace. */
    val systemFont: Boolean = false,
    /**
     * Links that sit close together (a profile's, a repository's website and topics, a page's repository) each get a
     * finger's height of their own, so a near miss doesn't open the one next to it. Off, they keep their compact lines.
     */
    val roomyTargets: Boolean = false,
    /** The hints put away, never shown again. Not a choice offered in Settings: what has been read. */
    val hintsSeen: Set<Hint> = emptySet(),
    /** Whether the welcome, offered as the app opens signed in nowhere, was left once. Like [hintsSeen], what has been read. */
    val welcomeSeen: Boolean = false,
)
