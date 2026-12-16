package fr.arthurbrugiere.forgeline.settings

import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Accessibility
import androidx.compose.material.icons.outlined.DynamicFeed
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.BuildConfig
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.CodeTheme
import fr.arthurbrugiere.forgeline.core.model.DescriptionLength
import fr.arthurbrugiere.forgeline.core.model.FeedKind
import fr.arthurbrugiere.forgeline.core.model.FeedSource
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.HeaderStyle
import fr.arthurbrugiere.forgeline.core.model.InboxCheckInterval
import fr.arthurbrugiere.forgeline.core.model.NotificationButton
import fr.arthurbrugiere.forgeline.core.model.ShareTap
import fr.arthurbrugiere.forgeline.core.model.StartTab
import fr.arthurbrugiere.forgeline.core.model.SwipeAction
import fr.arthurbrugiere.forgeline.core.model.TextSize
import fr.arthurbrugiere.forgeline.core.model.ThemeMode
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.core.model.UndoDelay
import fr.arthurbrugiere.forgeline.core.model.UserSettings
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeIcon
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftCheck
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftCheckRow
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoiceSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftConfirmSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSwitch
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.notifications.BackgroundLimits
import fr.arthurbrugiere.forgeline.notifications.liftBackgroundLimitsIntent
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.session.actingOn
import fr.arthurbrugiere.forgeline.ui.Avatar
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.relative
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import fr.arthurbrugiere.forgeline.you.NavigationRow
import java.time.Instant

const val SOURCE_CODE_URL = "https://github.com/RoiArthurB/forgeline"

enum class SettingsSection(@StringRes val title: Int, val icon: ImageVector) {
    ACCOUNTS(R.string.settings_section_account, Icons.Outlined.Person),
    APPEARANCE(R.string.settings_section_appearance, Icons.Outlined.Palette),
    ACCESSIBILITY(R.string.settings_section_accessibility, Icons.Outlined.Accessibility),
    INBOX(R.string.settings_section_notifications, Icons.Outlined.Notifications),
    FEED(R.string.settings_section_feed, Icons.Outlined.DynamicFeed),
    TRENDING(R.string.settings_section_trending, Icons.AutoMirrored.Outlined.TrendingUp),
    GESTURES(R.string.settings_section_gestures, Icons.Outlined.TouchApp),
    READING(R.string.settings_section_reading, Icons.AutoMirrored.Outlined.MenuBook),
    ABOUT(R.string.settings_section_about, Icons.Outlined.Info),
}

@Composable
fun SettingsRoute(
    session: SessionState,
    onSignIn: () -> Unit,
    onSignOut: (Account) -> Unit,
    onBack: () -> Unit,
    onOpenCredits: () -> Unit,
    section: SettingsSection? = null,
    onOpenSection: (SettingsSection) -> Unit = {},
    onActAs: (Account) -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val measuredAt by viewModel.measuredAt.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    var backgroundLimits by remember { mutableStateOf(BackgroundLimits.of(context)) }
    LifecycleResumeEffect(Unit) {
        backgroundLimits = BackgroundLimits.of(context)
        onPauseOrDispose {}
    }
    SettingsScreen(
        session = session,
        onSignIn = onSignIn,
        onSignOut = onSignOut,
        onActAs = onActAs,
        settings = settings,
        versionName = BuildConfig.VERSION_NAME,
        onThemeModeChange = viewModel::setThemeMode,
        onAmoledBlackChange = viewModel::setAmoledBlack,
        onInboxCheckIntervalChange = viewModel::setInboxCheckInterval,
        onFeedKindChange = viewModel::setFeedKindShown,
        onSeparateInboxChange = viewModel::setSeparateInboxPerForge,
        onChange = viewModel::change,
        language = context.takeIf { AppLanguage.canBeChosen }?.let { AppLanguageChoice(AppLanguage.chosen(it)) },
        onLanguageChange = { AppLanguage.choose(context, it) },
        onOpenCredits = onOpenCredits,
        onOpenSourceCode = { uriHandler.openUri(SOURCE_CODE_URL) },
        onBack = onBack,
        section = section,
        onOpenSection = onOpenSection,
        measuredAt = measuredAt,
        onTrendingMeasuredChange = viewModel::setTrendingMeasured,
        canMeasure = viewModel::canMeasure,
        backgroundLimits = backgroundLimits,
        onLiftBackgroundLimits = {
            liftBackgroundLimitsIntent(context, backgroundLimits)?.let { intent ->
                runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    session: SessionState,
    onSignIn: () -> Unit,
    onSignOut: (Account) -> Unit,
    settings: UserSettings,
    versionName: String,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAmoledBlackChange: (Boolean) -> Unit,
    onOpenCredits: () -> Unit,
    onOpenSourceCode: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onInboxCheckIntervalChange: (InboxCheckInterval) -> Unit = {},
    onFeedKindChange: (FeedKind, Boolean) -> Unit = { _, _ -> },
    onSeparateInboxChange: (Boolean) -> Unit = {},
    section: SettingsSection? = null,
    onOpenSection: (SettingsSection) -> Unit = {},
    measuredAt: Map<String, Long> = emptyMap(),
    onTrendingMeasuredChange: (host: String, measured: Boolean) -> Unit = { _, _ -> },
    canMeasure: (ForgeInstance) -> Boolean = { it.type != ForgeType.GITHUB },
    nowMillis: Long = rememberNow(measuredAt),
    onChange: ((UserSettings) -> UserSettings) -> Unit = {},
    language: AppLanguageChoice? = null,
    onLanguageChange: (String?) -> Unit = {},
    onActAs: (Account) -> Unit = {},
    backgroundLimits: BackgroundLimits? = null,
    onLiftBackgroundLimits: () -> Unit = {},
) {
    val colors = Soft.colors
    val listState = rememberLazyListState()
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = listBottomPadding()),
            modifier = Modifier.fillMaxSize().sideSafeArea(),
        ) {
            item {
                SoftHeader(
                    title = stringResource(section?.title ?: R.string.settings_title),
                    onBack = onBack,
                    backDescription = stringResource(R.string.navigate_up),
                )
            }
            if (section == null) {
                item { Spacer(Modifier.height(8.dp)) }
                items(SettingsSection.entries, key = { it.name }) { page ->
                    NavigationRow(page.icon, stringResource(page.title), onClick = { onOpenSection(page) }, summary = page.summary(session, settings, versionName))
                }
            }
            if (section == SettingsSection.ACCOUNTS && session != SessionState.Loading) {
                when (session) {
                    is SessionState.SignedIn -> {
                        items(session.accounts, key = { "account-${it.id}" }) { account ->
                            val acting = session.actingOn(account.forge)?.let { it.id == account.id }
                            AccountItem(account, onSignOut, acting = acting, onActAs = { onActAs(account) })
                        }
                        item(key = "add-account") {
                            SettingRow(stringResource(R.string.settings_add_account), stringResource(R.string.settings_add_account_summary), onClick = onSignIn)
                        }
                    }
                    else -> item { SettingRow(stringResource(R.string.sign_in), stringResource(R.string.settings_signed_out_summary), onClick = onSignIn) }
                }
            }
            if (section == SettingsSection.APPEARANCE) item {
                Column(SettingModifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(stringResource(R.string.settings_theme), style = Soft.type.body, color = colors.ink)
                    SoftSwitch(
                        options = ThemeMode.entries.map { stringResource(it.label) },
                        selected = settings.themeMode.ordinal,
                        onSelect = { onThemeModeChange(ThemeMode.entries[it]) },
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
            if (section == SettingsSection.APPEARANCE) item {
                Column(SettingModifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(stringResource(R.string.settings_header), style = Soft.type.body, color = colors.ink)
                    SoftSwitch(
                        options = HeaderStyle.entries.map { stringResource(it.label) },
                        selected = settings.headerStyle.ordinal,
                        onSelect = { picked -> onChange { it.copy(headerStyle = HeaderStyle.entries[picked]) } },
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
            if (section == SettingsSection.APPEARANCE) item {
                Column(SettingModifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Text(stringResource(R.string.settings_code_theme), style = Soft.type.body, color = colors.ink)
                    SoftSwitch(
                        options = CodeTheme.entries.map { stringResource(it.label) },
                        selected = settings.codeTheme.ordinal,
                        onSelect = { picked -> onChange { it.copy(codeTheme = CodeTheme.entries[picked]) } },
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
            if (section == SettingsSection.APPEARANCE) item {
                SwitchItem(
                    title = stringResource(R.string.settings_amoled),
                    summary = stringResource(R.string.settings_amoled_summary),
                    checked = settings.amoledBlack,
                    onCheckedChange = onAmoledBlackChange,
                )
            }
            if (section == SettingsSection.APPEARANCE) item {
                ChoiceItem(
                    title = stringResource(R.string.settings_start_tab),
                    options = StartTab.entries.map { stringResource(it.label) },
                    selected = settings.startTab.ordinal,
                    onSelect = { picked -> onChange { it.copy(startTab = StartTab.entries[picked]) } },
                )
            }
            if (section == SettingsSection.APPEARANCE && language != null) item {
                ChoiceItem(
                    title = stringResource(R.string.settings_language),
                    options = listOf(stringResource(R.string.settings_language_system)) + AppLanguage.tags.map(AppLanguage::name),
                    selected = AppLanguage.tags.indexOf(language.tag) + 1,
                    onSelect = { picked -> onLanguageChange(AppLanguage.tags.getOrNull(picked - 1)) },
                )
            }
            if (section == SettingsSection.INBOX) item { InboxCheckItem(settings.inboxCheckInterval, onInboxCheckIntervalChange) }
            if (section == SettingsSection.INBOX && settings.inboxCheckInterval != InboxCheckInterval.OFF && backgroundLimits?.delaysChecks == true) item {
                SettingRow(
                    title = stringResource(R.string.settings_background_limited),
                    summary = stringResource(
                        if (backgroundLimits.restricted) R.string.settings_background_restricted_summary else R.string.settings_background_optimized_summary,
                    ),
                    onClick = onLiftBackgroundLimits,
                )
            }
            if (section == SettingsSection.INBOX) item {
                NotificationButtonsItem(settings.notificationButtons) { button, on ->
                    onChange { it.copy(notificationButtons = if (on) it.notificationButtons + button else it.notificationButtons - button) }
                }
            }
            if (section == SettingsSection.INBOX) item {
                ChoiceItem(
                    title = stringResource(R.string.settings_undo_delay),
                    options = UndoDelay.entries.map { stringResource(it.label) },
                    selected = settings.undoDelay.ordinal,
                    onSelect = { picked -> onChange { it.copy(undoDelay = UndoDelay.entries[picked]) } },
                )
            }
            if (section == SettingsSection.INBOX) item {
                SwitchItem(
                    title = stringResource(R.string.settings_load_ahead),
                    summary = stringResource(R.string.settings_load_ahead_summary),
                    checked = settings.loadConversationsAhead,
                    onCheckedChange = { on -> onChange { it.copy(loadConversationsAhead = on) } },
                )
            }
            if (section == SettingsSection.INBOX) item {
                SwitchItem(
                    title = stringResource(R.string.settings_read_elsewhere),
                    summary = stringResource(R.string.settings_read_elsewhere_summary),
                    checked = settings.readElsewhereIsDone,
                    onCheckedChange = { on -> onChange { it.copy(readElsewhereIsDone = on) } },
                )
            }
            if (section == SettingsSection.GESTURES) {
                item {
                    ChoiceItem(
                        title = stringResource(R.string.settings_swipe_right),
                        options = SwipeAction.entries.map { stringResource(it.label) },
                        selected = settings.inboxSwipeRight.ordinal,
                        onSelect = { picked -> onChange { it.copy(inboxSwipeRight = SwipeAction.entries[picked]) } },
                    )
                }
                item {
                    ChoiceItem(
                        title = stringResource(R.string.settings_swipe_left),
                        options = SwipeAction.entries.map { stringResource(it.label) },
                        selected = settings.inboxSwipeLeft.ordinal,
                        onSelect = { picked -> onChange { it.copy(inboxSwipeLeft = SwipeAction.entries[picked]) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_double_tap),
                        summary = stringResource(R.string.settings_double_tap_summary),
                        checked = settings.doubleTapReaction,
                        onCheckedChange = { on -> onChange { it.copy(doubleTapReaction = on) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_swipe_reply),
                        summary = stringResource(R.string.settings_swipe_reply_summary),
                        checked = settings.swipeToReply,
                        onCheckedChange = { on -> onChange { it.copy(swipeToReply = on) } },
                    )
                }
                item {
                    ChoiceItem(
                        title = stringResource(R.string.settings_share_tap),
                        options = ShareTap.entries.map { stringResource(it.label) },
                        selected = settings.shareTap.ordinal,
                        onSelect = { picked -> onChange { it.copy(shareTap = ShareTap.entries[picked]) } },
                    )
                }
            }
            if (section == SettingsSection.READING) {
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_open_at_unread),
                        summary = stringResource(R.string.settings_open_at_unread_summary),
                        checked = settings.openAtUnread,
                        onCheckedChange = { on -> onChange { it.copy(openAtUnread = on) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_remember_searches),
                        summary = stringResource(R.string.settings_remember_searches_summary),
                        checked = settings.rememberSearches,
                        onCheckedChange = { on -> onChange { it.copy(rememberSearches = on) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_reading_marks),
                        summary = stringResource(R.string.settings_reading_marks_summary),
                        checked = settings.readingMarks,
                        onCheckedChange = { on -> onChange { it.copy(readingMarks = on) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_other_sites_pictures),
                        summary = stringResource(R.string.settings_other_sites_pictures_summary),
                        checked = settings.otherSitesPictures,
                        onCheckedChange = { on -> onChange { it.copy(otherSitesPictures = on) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_open_failed_step),
                        summary = stringResource(R.string.settings_open_failed_step_summary),
                        checked = settings.openFailedStep,
                        onCheckedChange = { on -> onChange { it.copy(openFailedStep = on) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_show_run_reports),
                        summary = stringResource(R.string.settings_show_run_reports_summary),
                        checked = settings.showRunReports,
                        onCheckedChange = { on -> onChange { it.copy(showRunReports = on) } },
                    )
                }
            }
            if (section == SettingsSection.ACCESSIBILITY) {
                item {
                    ChoiceItem(
                        title = stringResource(R.string.settings_text_size),
                        options = TextSize.entries.map { stringResource(it.label) },
                        selected = settings.textSize.ordinal,
                        onSelect = { picked -> onChange { it.copy(textSize = TextSize.entries[picked]) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_system_font),
                        summary = stringResource(R.string.settings_system_font_summary),
                        checked = settings.systemFont,
                        onCheckedChange = { on -> onChange { it.copy(systemFont = on) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_roomy_targets),
                        summary = stringResource(R.string.settings_roomy_targets_summary),
                        checked = settings.roomyTargets,
                        onCheckedChange = { on -> onChange { it.copy(roomyTargets = on) } },
                    )
                }
            }
            if (section == SettingsSection.TRENDING) {
                item {
                    ChoiceItem(
                        title = stringResource(R.string.settings_trending_period),
                        options = TrendingPeriod.entries.map { stringResource(it.settingLabel) },
                        selected = settings.trendingPeriod.ordinal,
                        onSelect = { picked -> onChange { it.copy(trendingPeriod = TrendingPeriod.entries[picked]) } },
                    )
                }
                item {
                    ChoiceItem(
                        title = stringResource(R.string.settings_trending_descriptions),
                        options = DescriptionLength.entries.map { stringResource(it.label) },
                        selected = settings.trendingDescriptions.ordinal,
                        onSelect = { picked -> onChange { it.copy(trendingDescriptions = DescriptionLength.entries[picked]) } },
                    )
                }
            }
            if (section == SettingsSection.INBOX && (session as? SessionState.SignedIn)?.accounts.orEmpty().size > 1) {
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_separate_inbox),
                        summary = stringResource(R.string.settings_separate_inbox_summary),
                        checked = settings.separateInboxPerForge,
                        onCheckedChange = onSeparateInboxChange,
                    )
                }
            }
            if (section == SettingsSection.FEED) {
                item {
                    ChoiceItem(
                        title = stringResource(R.string.settings_feed_load),
                        options = InboxCheckInterval.entries.map { stringResource(it.label) },
                        selected = settings.feedLoadInterval.ordinal,
                        onSelect = { picked -> onChange { it.copy(feedLoadInterval = InboxCheckInterval.entries[picked]) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_feed_pictures),
                        summary = stringResource(R.string.settings_feed_pictures_summary),
                        checked = settings.feedPictures,
                        onCheckedChange = { on -> onChange { it.copy(feedPictures = on) } },
                    )
                }
                item {
                    SwitchItem(
                        title = stringResource(R.string.settings_feed_hide_settled),
                        summary = stringResource(R.string.settings_feed_hide_settled_summary),
                        checked = settings.feedHideSettled,
                        onCheckedChange = { on -> onChange { it.copy(feedHideSettled = on) } },
                    )
                }
                item { FeedKindsItem(settings.feedKinds, onFeedKindChange) }
                item { FeedHiddenItem(settings.feedHidden) { source, hidden -> onChange { it.copy(feedHidden = if (hidden) it.feedHidden + source else it.feedHidden - source) } } }
            }
            if (section == SettingsSection.TRENDING) {
                val forges = (session as? SessionState.SignedIn)?.accounts.orEmpty().map { it.forge }.distinct().filter(canMeasure)
                if (forges.isEmpty()) {
                    item { SoftNotice(stringResource(R.string.settings_trending_none_title), stringResource(R.string.settings_trending_none_body)) }
                }
                items(forges, key = { "measure-${it.host}" }) { forge ->
                    val measured = forge.host in settings.measuredTrending
                    val last = measuredAt[forge.host]?.takeIf { measured }?.let { relative(Instant.ofEpochMilli(it), nowMillis) }
                    SwitchItem(
                        title = stringResource(R.string.settings_trending_measure, forge.displayName),
                        summary = when {
                            last != null -> stringResource(R.string.settings_trending_measured_at, last)
                            forge == ForgeInstance.Codeberg || forge == ForgeInstance.GitLab || forge == ForgeInstance.Gitea ->
                                stringResource(R.string.settings_trending_measure_codeberg)
                            else -> stringResource(R.string.settings_trending_measure_server)
                        },
                        checked = measured,
                        onCheckedChange = { onTrendingMeasuredChange(forge.host, it) },
                        leading = { ForgeIcon(forge, size = 24.dp, tint = colors.ink) },
                    )
                }
                if (forges.isNotEmpty()) {
                    item {
                        Text(
                            stringResource(R.string.settings_trending_how),
                            style = Soft.type.secondary,
                            color = colors.inkMuted,
                            modifier = SettingModifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        )
                    }
                }
            }
            if (section == SettingsSection.ABOUT) {
                item { SettingRow(stringResource(R.string.settings_credits), stringResource(R.string.settings_credits_summary), onClick = onOpenCredits) }
                item { SettingRow(stringResource(R.string.settings_source_code), SOURCE_CODE_URL.removePrefix("https://"), onClick = onOpenSourceCode) }
                item { SettingRow(stringResource(R.string.settings_version), versionName) }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
    }
}

@Composable
private fun SettingsSection.summary(session: SessionState, settings: UserSettings, versionName: String): String? = when (this) {
    SettingsSection.ACCOUNTS -> when (session) {
        is SessionState.SignedIn -> session.accounts.joinToString { fr.arthurbrugiere.forgeline.ui.handleOf(it.user.login) }
        SessionState.SignedOut -> stringResource(R.string.settings_signed_out_summary)
        SessionState.Loading -> null
    }
    SettingsSection.APPEARANCE -> stringResource(settings.themeMode.label)
    SettingsSection.ACCESSIBILITY -> stringResource(R.string.settings_accessibility_summary)
    SettingsSection.INBOX -> stringResource(R.string.settings_inbox_check_summary, stringResource(settings.inboxCheckInterval.label))
    SettingsSection.FEED -> stringResource(R.string.settings_feed_kinds_summary, settings.feedKinds.size, FeedKind.entries.size)
    SettingsSection.TRENDING -> settings.measuredTrending.takeIf { it.isNotEmpty() }
        ?.let { stringResource(R.string.settings_trending_summary_measured, it.sorted().joinToString()) }
        ?: stringResource(R.string.settings_trending_summary)
    SettingsSection.GESTURES -> stringResource(R.string.settings_gestures_summary)
    SettingsSection.READING -> stringResource(R.string.settings_reading_summary)
    SettingsSection.ABOUT -> stringResource(R.string.settings_version_summary, versionName)
}

data class AppLanguageChoice(val tag: String?)

private val TextSize.label: Int
    get() = when (this) {
        TextSize.SMALLER -> R.string.text_size_smaller
        TextSize.PHONE -> R.string.text_size_phone
        TextSize.LARGER -> R.string.text_size_larger
        TextSize.LARGEST -> R.string.text_size_largest
    }

private val StartTab.label: Int
    get() = when (this) {
        StartTab.AUTOMATIC -> R.string.settings_start_tab_automatic
        StartTab.INBOX -> R.string.tab_inbox
        StartTab.FEED -> R.string.tab_feed
        StartTab.TRENDING -> R.string.tab_trending
        StartTab.YOU -> R.string.tab_you
    }

private val UndoDelay.label: Int
    get() = when (this) {
        UndoDelay.OFF -> R.string.undo_off
        UndoDelay.SEC_3 -> R.string.undo_3s
        UndoDelay.SEC_5 -> R.string.undo_5s
        UndoDelay.SEC_10 -> R.string.undo_10s
    }

private val SwipeAction.label: Int
    get() = when (this) {
        SwipeAction.MARK_READ -> R.string.settings_swipe_read_or_unread
        SwipeAction.DONE -> R.string.inbox_mark_done
        SwipeAction.UNSUBSCRIBE -> R.string.inbox_unsubscribe
        SwipeAction.NONE -> R.string.swipe_nothing
    }

private val ShareTap.label: Int
    get() = when (this) {
        ShareTap.SHARE -> R.string.share_tap_shares
        ShareTap.COPY -> R.string.share_tap_copies
    }

private val DescriptionLength.label: Int
    get() = when (this) {
        DescriptionLength.ONE -> R.string.settings_trending_descriptions_one
        DescriptionLength.TWO -> R.string.settings_trending_descriptions_two
        DescriptionLength.FULL -> R.string.settings_trending_descriptions_full
    }

private val TrendingPeriod.settingLabel: Int
    get() = when (this) {
        TrendingPeriod.DAILY -> R.string.trending_period_daily
        TrendingPeriod.WEEKLY -> R.string.trending_period_weekly
        TrendingPeriod.MONTHLY -> R.string.trending_period_monthly
    }

internal val SettingModifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)

@Composable
internal fun SettingRow(
    title: String,
    summary: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = Soft.colors
    Row(
        SettingModifier
            .then(if (onClick != null) Modifier.softPressable(onClick = onClick) else Modifier)
            .then(modifier)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Soft.type.body, color = colors.ink)
            summary?.let { Text(it, style = Soft.type.secondary, color = colors.inkMuted) }
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

@Composable
private fun AccountItem(account: Account, onSignOut: (Account) -> Unit, acting: Boolean? = null, onActAs: () -> Unit = {}) {
    val colors = Soft.colors
    var confirming by rememberSaveable(account.id) { mutableStateOf(false) }
    val login = account.user.login
    SettingRow(
        title = fr.arthurbrugiere.forgeline.ui.handleOf(login),
        summary = when (acting) {
            true -> stringResource(R.string.settings_account_acting, account.forge.displayName)
            false -> stringResource(R.string.settings_account_not_acting, account.forge.displayName)
            null -> account.forge.displayName
        },
        leading = {
            Box {
                Avatar(account.user.avatarUrl, login, size = 40.dp, placeholderColor = colors.surface, placeholderContentColor = colors.inkMuted)
                ForgeIcon(
                    account.forge,
                    size = 14.dp,
                    tint = colors.ink,
                    contentDescription = null,
                    modifier = Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp)
                        .background(colors.raised, CircleShape).padding(3.dp),
                )
            }
        },
        trailing = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (acting == false) SoftTonalButton(stringResource(R.string.settings_account_act_as), onClick = onActAs)
                SoftTonalButton(stringResource(R.string.sign_out), onClick = { confirming = true })
            }
        },
    )
    if (confirming) {
        SoftConfirmSheet(
            title = stringResource(R.string.sign_out_confirm_title, fr.arthurbrugiere.forgeline.ui.handleOf(login)),
            body = stringResource(R.string.sign_out_confirm_body),
            confirm = stringResource(R.string.sign_out),
            cancel = stringResource(R.string.cancel),
            onConfirm = {
                confirming = false
                onSignOut(account)
            },
            onDismiss = { confirming = false },
        )
    }
}

@Composable
private fun InboxCheckItem(current: InboxCheckInterval, onChange: (InboxCheckInterval) -> Unit) {
    ChoiceItem(
        title = stringResource(R.string.settings_inbox_check),
        options = InboxCheckInterval.entries.map { stringResource(it.label) },
        selected = current.ordinal,
        onSelect = { onChange(InboxCheckInterval.entries[it]) },
    )
}

@Composable
internal fun ChoiceItem(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingRow(title, options.getOrNull(selected), onClick = { choosing = true })
    if (choosing) SoftChoiceSheet(title, options, selected, onSelect = onSelect, onDismiss = { choosing = false })
}

@Composable
private fun NotificationButtonsItem(shown: Set<NotificationButton>, onChange: (NotificationButton, Boolean) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.settings_notification_buttons)
    val names = NotificationButton.entries.filter { it in shown }.map { stringResource(it.label) }
    SettingRow(title, names.joinToString(", ").ifEmpty { stringResource(R.string.swipe_nothing) }, onClick = { choosing = true })
    if (choosing) {
        SoftSheet(title, onDismiss = { choosing = false }) {
            Column {
                NotificationButton.entries.forEach { button -> SoftCheckRow(stringResource(button.label), button in shown, { onChange(button, it) }) }
            }
        }
    }
}

private val NotificationButton.label: Int
    get() = when (this) {
        NotificationButton.MARK_READ -> R.string.inbox_mark_read
        NotificationButton.DONE -> R.string.inbox_mark_done
        NotificationButton.UNSUBSCRIBE -> R.string.inbox_unsubscribe
    }

@Composable
private fun FeedKindsItem(shown: Set<FeedKind>, onChange: (FeedKind, Boolean) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingRow(
        stringResource(R.string.settings_feed_kinds),
        stringResource(R.string.settings_feed_kinds_summary, shown.size, FeedKind.entries.size),
        onClick = { choosing = true },
    )
    if (choosing) {
        SoftSheet(stringResource(R.string.settings_feed_kinds), onDismiss = { choosing = false }) {
            Column {
                FeedKind.entries.forEach { kind -> SoftCheckRow(stringResource(kind.label), kind in shown, { onChange(kind, it) }) }
            }
        }
    }
}

@Composable
private fun FeedHiddenItem(hidden: Set<FeedSource>, onChange: (FeedSource, Boolean) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    SettingRow(
        stringResource(R.string.settings_feed_hidden),
        if (hidden.isEmpty()) stringResource(R.string.settings_feed_hidden_none) else stringResource(R.string.settings_feed_hidden_summary, hidden.size),
        onClick = { if (hidden.isNotEmpty()) choosing = true },
    )
    if (choosing) {
        val listed = remember { hidden.sortedWith(compareBy({ it is FeedSource.Person }, { it.key.lowercase() })) }
        SoftSheet(stringResource(R.string.settings_feed_hidden), onDismiss = { choosing = false }) {
            Column {
                listed.forEach { source ->
                    val (title, forge) = when (source) {
                        is FeedSource.Repo -> stringResource(R.string.feed_hide_repo, source.repo.fullName) to source.repo.forge
                        is FeedSource.Person -> stringResource(R.string.feed_hide_person, fr.arthurbrugiere.forgeline.ui.handleOf(source.login)) to source.forge
                    }
                    SoftCheckRow(title, source in hidden, { onChange(source, it) }, summary = forge.displayName)
                }
            }
        }
    }
}

private val FeedKind.label: Int
    get() = when (this) {
        FeedKind.STARS -> R.string.feed_kind_stars
        FeedKind.FORKS -> R.string.feed_kind_forks
        FeedKind.NEW_REPOS -> R.string.feed_kind_new_repos
        FeedKind.RELEASES -> R.string.feed_kind_releases
        FeedKind.PRERELEASES -> R.string.feed_kind_prereleases
        FeedKind.ANNOUNCEMENTS -> R.string.feed_kind_announcements
        FeedKind.ISSUES_OPENED -> R.string.feed_kind_issues_opened
        FeedKind.ISSUES_CLOSED -> R.string.feed_kind_issues_closed
        FeedKind.PRS_OPENED -> R.string.feed_kind_prs_opened
        FeedKind.PRS_CLOSED -> R.string.feed_kind_prs_closed
        FeedKind.COMMENTS -> R.string.feed_kind_comments
        FeedKind.REVIEWS -> R.string.feed_kind_reviews
        FeedKind.PUSHES -> R.string.feed_kind_pushes
        FeedKind.BRANCHES -> R.string.feed_kind_branches
        FeedKind.MEMBERS -> R.string.feed_kind_members
    }

private val InboxCheckInterval.label: Int
    get() = when (this) {
        InboxCheckInterval.OFF -> R.string.interval_off
        InboxCheckInterval.MIN_15 -> R.string.interval_15m
        InboxCheckInterval.MIN_30 -> R.string.interval_30m
        InboxCheckInterval.HOUR_1 -> R.string.interval_1h
        InboxCheckInterval.HOUR_3 -> R.string.interval_3h
        InboxCheckInterval.HOUR_6 -> R.string.interval_6h
    }

@Composable
internal fun SwitchItem(
    title: String,
    summary: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = Soft.colors
    SettingRow(
        title = title,
        summary = summary,
        leading = leading,
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        trailing = { SoftCheck(checked) },
    )
}

private val ThemeMode.label: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }

private val CodeTheme.label: Int
    get() = when (this) {
        CodeTheme.APP -> R.string.settings_code_theme_app
        CodeTheme.LIGHT -> R.string.theme_light
        CodeTheme.DARK -> R.string.theme_dark
    }

private val HeaderStyle.label: Int
    get() = when (this) {
        HeaderStyle.INK -> R.string.settings_header_ink
        HeaderStyle.BLACK -> R.string.settings_header_black
        HeaderStyle.WHITE -> R.string.settings_header_white
    }
