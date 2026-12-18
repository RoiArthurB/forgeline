package fr.arthurbrugiere.forgeline.trending

import android.os.SystemClock
import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.DescriptionLength
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.core.model.withEmoji
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeIcon
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeMark
import fr.arthurbrugiere.forgeline.core.ui.format.compactCount
import fr.arthurbrugiere.forgeline.core.ui.format.iconRes
import fr.arthurbrugiere.forgeline.core.ui.format.languageColor
import fr.arthurbrugiere.forgeline.core.ui.format.parseHexColor
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoicePill
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconToggleButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSwitch
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTile
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.animationsEnabled
import fr.arthurbrugiere.forgeline.core.ui.soft.rowHairline
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.navigation.TopLevelDestination
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.session.signedInOn
import fr.arthurbrugiere.forgeline.ui.Avatar
import fr.arthurbrugiere.forgeline.ui.LocalOpenSearch
import fr.arthurbrugiere.forgeline.ui.ScrollToTopOnReselect
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.overBottomBarOrKeyboard
import fr.arthurbrugiere.forgeline.ui.rememberCustomTabOpener
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import kotlinx.coroutines.delay
import java.text.NumberFormat

@Composable
fun TrendingRoute(
    session: SessionState,
    onSignIn: (ForgeInstance, then: () -> Unit) -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    viewModel: TrendingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val openUrl = rememberCustomTabOpener()
    TrendingScreen(
        state = state,
        onPeriodChange = viewModel::selectPeriod,
        onRefresh = viewModel::refresh,
        onToggleStar = { repo -> if (session.signedInOn(repo.forge)) viewModel.toggleStar(repo) else onSignIn(repo.forge) { viewModel.star(repo) } },
        onOpenRepo = { repo -> if (repo.forge.isBrowsable) onOpenRepo(repo) else openUrl(repo.webUrl) },
        onErrorShown = viewModel::errorShown,
        onStarFailureShown = viewModel::starFailureShown,
        onSelectForge = viewModel::selectForge,
        onSelectLanguage = viewModel::selectLanguage,
    )
}

internal val MaxMeasure = SoftTokens.MaxMeasure
internal const val DESCRIPTION_TAG = "trending_description"

private val LocalShowForge = staticCompositionLocalOf { false }
private val LocalDescriptions = staticCompositionLocalOf { DescriptionLength.ONE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrendingScreen(
    state: TrendingUiState,
    onPeriodChange: (TrendingPeriod) -> Unit,
    onRefresh: () -> Unit,
    onToggleStar: (RepoId) -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onErrorShown: () -> Unit,
    onStarFailureShown: () -> Unit,
    modifier: Modifier = Modifier,
    nowMillis: Long = rememberNow(state.updatedAtMillis, state.items),
    onSelectForge: (ForgeInstance?) -> Unit = {},
    onSelectLanguage: (String?) -> Unit = {},
) = CompositionLocalProvider(LocalShowForge provides state.showForge, LocalDescriptions provides state.descriptions) {
    val snackbar = remember { SnackbarHostState() }
    val refreshFailed = stringResource(R.string.trending_refresh_failed)
    val starFailed = stringResource(R.string.trending_star_failed)
    val hasItems = state.items.isNotEmpty()

    LaunchedEffect(state.error, hasItems) {
        if (state.error != null && hasItems) {
            snackbar.showSnackbar(refreshFailed)
            onErrorShown()
        }
    }
    LaunchedEffect(state.starFailed) {
        if (state.starFailed) {
            snackbar.showSnackbar(starFailed)
            onStarFailureShown()
        }
    }

    val colors = Soft.colors

    run {
        val listState = rememberLazyListState()
        ScrollToTopOnReselect(listState, TopLevelDestination.TRENDING)
        val animations = animationsEnabled()

        var shownPeriod by rememberSaveable { mutableStateOf(state.period) }
        var changedAt by remember { mutableLongStateOf(0L) }
        val periodJustChanged = state.period != shownPeriod
        LaunchedEffect(state.period) {
            if (state.period != shownPeriod) {
                shownPeriod = state.period
                changedAt = SystemClock.uptimeMillis()
                if (listState.firstVisibleItemIndex > 1) listState.scrollToItem(0)
            }
        }
        var shownLanguage by rememberSaveable { mutableStateOf(state.language) }
        LaunchedEffect(state.language) {
            if (state.language != shownLanguage) {
                shownLanguage = state.language
                if (listState.firstVisibleItemIndex > 1) listState.scrollToItem(0)
            }
        }

        Box(modifier.fillMaxSize().background(colors.ground)) {
            val pullState = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = state.isRefreshing && hasItems,
                onRefresh = onRefresh,
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = state.isRefreshing && hasItems,
                        modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars),
                        containerColor = colors.surface,
                        color = colors.accent,
                    )
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                LazyColumn(
                    state = listState,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    contentPadding = PaddingValues(bottom = listBottomPadding()),
                    modifier = Modifier
                        .fillMaxSize()
                        .sideSafeArea(),
                ) {
                    item(key = "header", contentType = "header") {
                        val openSearch = LocalOpenSearch.current
                        SoftHeader(
                            title = stringResource(R.string.tab_trending),
                            actions = {
                                if (openSearch != null) {
                                    SoftIconButton(onClick = openSearch) {
                                        Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.search), tint = Soft.colors.ink)
                                    }
                                }
                            },
                        ) {
                            SoftSwitch(
                                options = TrendingPeriod.entries.map { stringResource(it.label) },
                                selected = state.period.ordinal,
                                onSelect = { onPeriodChange(TrendingPeriod.entries[it]) },
                            )
                        }
                    }
                    if (hasItems || state.forges.size > 1 || state.language != null) {
                        item(key = "status", contentType = "status") {
                            StatusLine(
                                updatedAtMillis = state.updatedAtMillis,
                                nowMillis = nowMillis,
                                languagePicker = {
                                    SoftChoicePill(
                                        name = stringResource(R.string.trending_language_choice),
                                        options = listOf(stringResource(R.string.trending_all_languages)) + state.languages,
                                        selected = state.language?.let { chosen -> state.languages.indexOfFirst { it.equals(chosen, ignoreCase = true) } + 1 } ?: 0,
                                        onSelect = { onSelectLanguage(state.languages.getOrNull(it - 1)) },
                                        leading = { index, _ ->
                                            state.languages.getOrNull(index - 1)?.let(::languageColor)?.let { dot -> Box(Modifier.size(8.dp).background(dot, CircleShape)) }
                                        },
                                    )
                                },
                                forgePicker = if (state.forges.size > 1) {
                                    {
                                        SoftChoicePill(
                                            name = stringResource(R.string.choice_forge),
                                            options = listOf(stringResource(R.string.search_all_forges)) + state.forges.map { it.displayName },
                                            selected = state.forges.indexOf(state.onlyForge) + 1,
                                            onSelect = { onSelectForge(state.forges.getOrNull(it - 1)) },
                                            leading = { index, color -> state.forges.getOrNull(index - 1)?.let { ForgeIcon(it, size = 18.dp, tint = color, contentDescription = null) } },
                                        )
                                    }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    when {
                        !hasItems && state.error != null -> item(key = "error") {
                            SoftNotice(
                                stringResource(R.string.trending_error_title),
                                stringResource(state.error.message),
                                action = stringResource(R.string.retry),
                                onAction = onRefresh,
                            )
                        }
                        !hasItems && state.updatedAtMillis != null && !state.isRefreshing && state.language != null -> item(key = "empty") {
                            SoftNotice(
                                stringResource(R.string.trending_empty_language_title, state.language),
                                stringResource(R.string.trending_empty_language_body),
                                action = stringResource(R.string.trending_all_languages),
                                onAction = { onSelectLanguage(null) },
                            )
                        }
                        !hasItems && state.updatedAtMillis != null && !state.isRefreshing -> item(key = "empty") {
                            SoftNotice(
                                stringResource(R.string.trending_empty_title),
                                (state.onlyForge ?: state.forges.singleOrNull() ?: ForgeInstance.GitHub.takeIf { state.forges.isEmpty() })
                                    ?.let { stringResource(R.string.trending_empty_body, it.displayName) }
                                    ?: stringResource(R.string.trending_empty_body_mixed),
                                action = stringResource(R.string.trending_refresh),
                                onAction = onRefresh,
                            )
                        }
                        !hasItems -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.trending_loading)) }
                        else -> itemsIndexed(
                            state.items,
                            key = { _, item -> item.repo.id.key },
                            contentType = { _, _ -> "row" },
                        ) { index, item ->
                            val rise = animations && index < 8 &&
                                (periodJustChanged || SystemClock.uptimeMillis() - changedAt < 600)
                            Column(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().riseIn(item.repo.id, state.period, index, rise)) {
                                RepoRow(
                                    rank = index + 1,
                                    item = item,
                                    period = state.period,
                                    onToggleStar = { onToggleStar(item.repo.id) },
                                    onOpen = { onOpenRepo(item.repo.id) },
                                )
                            }
                        }
                    }
                }
            }
            val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
            SoftStatusBarScrim(scrolled)
            SoftSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).overBottomBarOrKeyboard())
        }
    }
}

@Composable
private fun Modifier.riseIn(id: RepoId, period: TrendingPeriod, index: Int, enabled: Boolean): Modifier {
    if (!enabled) return this
    val progress = remember(id, period) { Animatable(0f) }
    LaunchedEffect(progress) {
        if (progress.value < 1f) {
            delay(index * 35L)
            progress.animateTo(1f, SoftTokens.spring())
        }
    }
    val rise = with(LocalDensity.current) { 16.dp.toPx() }
    return graphicsLayer {
        val currentProgress = progress.value
        alpha = 0.35f + 0.65f * currentProgress
        translationY = (1f - currentProgress) * rise
    }
}

@Composable
private fun StatusLine(
    updatedAtMillis: Long?,
    nowMillis: Long,
    languagePicker: (@Composable () -> Unit)? = null,
    forgePicker: (@Composable () -> Unit)? = null,
) {
    val colors = Soft.colors
    val density = LocalDensity.current
    val gap = with(density) { 4.dp.roundToPx() }
    val pillInset = with(density) { 8.dp.roundToPx() }
    val stackedTop = with(density) { 10.dp.roundToPx() }
    val minHeight = with(density) { 48.dp.roundToPx() }
    val updated: @Composable () -> Unit = {
        Text(
            updatedAtMillis?.let {
                stringResource(R.string.trending_updated, DateUtils.getRelativeTimeSpanString(it, nowMillis, DateUtils.MINUTE_IN_MILLIS).toString())
            }.orEmpty(),
            style = Soft.type.meta,
            color = colors.inkMuted,
            modifier = Modifier.testTag(STATUS_UPDATED_TAG),
        )
    }
    val pickers: @Composable () -> Unit = {
        FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            languagePicker?.invoke()
            forgePicker?.invoke()
        }
    }
    Layout(
        contents = listOf(updated, pickers),
        modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 16.dp, end = 4.dp),
    ) { (updatedM, pickersM), constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val room = (width - pickersM.first().maxIntrinsicWidth(Constraints.Infinity) - gap).coerceAtLeast(0)
        val oneLine = updatedM.first().maxIntrinsicWidth(Constraints.Infinity) <= room
        if (oneLine) {
            val pickersPlaced = pickersM.first().measure(loose)
            val text = updatedM.first().measure(loose.copy(maxWidth = room))
            val height = maxOf(minHeight, text.height, pickersPlaced.height)
            layout(width, height) {
                text.placeRelative(0, (height - text.height) / 2)
                pickersPlaced.placeRelative(width - pickersPlaced.width, (height - pickersPlaced.height) / 2)
            }
        } else {
            val pickersPlaced = pickersM.first().measure(loose.copy(maxWidth = width + pillInset))
            val text = updatedM.first().measure(loose)
            val height = stackedTop + text.height + pickersPlaced.height
            layout(width, height) {
                text.placeRelative(0, stackedTop)
                pickersPlaced.placeRelative(-pillInset, stackedTop + text.height)
            }
        }
    }
}

internal const val STATUS_UPDATED_TAG = "trending_updated"

@Composable
private fun RepoRow(rank: Int, item: TrendingItem, period: TrendingPeriod, onToggleStar: () -> Unit, onOpen: () -> Unit) {
    val colors = Soft.colors
    val type = Soft.type
    val repo = item.repo
    val gained = NumberFormat.getIntegerInstance().format(repo.periodStars)
    val rankDescription = stringResource(R.string.trending_rank, rank)
    val gainedDescription = stringResource(period.gainedLabel, gained)
    val forge = repo.id.forge.takeIf { LocalShowForge.current }
    Row(
        Modifier
            .fillMaxWidth()
            .softPressable(onClick = onOpen)
            .rowHairline(start = RowTextStart)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        SoftTile(badge = forge?.let { painterResource(it.iconRes) }, badgeDescription = forge?.displayName, modifier = Modifier.padding(top = 2.dp)) {
            Avatar(
                repo.ownerAvatarUrl,
                repo.id.owner,
                size = SoftTokens.Tile,
                shape = SoftTokens.TileCorner,
                placeholderColor = colors.surface,
                placeholderContentColor = colors.inkMuted,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 12.dp)) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        repo.id.owner,
                        style = type.meta,
                        color = colors.inkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        " · #$rank",
                        style = type.meta,
                        color = colors.inkMuted,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.clearAndSetSemantics { contentDescription = rankDescription },
                    )
                }
                Text(
                    "+$gained",
                    style = type.figure,
                    color = colors.accent,
                    modifier = Modifier
                        .padding(start = 8.dp)
                        .clip(SoftTokens.TagCorner)
                        .background(colors.accentSoft)
                        .padding(horizontal = 5.dp)
                        .clearAndSetSemantics { contentDescription = gainedDescription },
                )
            }
            Text(repo.id.name, style = type.name, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 1.dp))
            repo.description?.let {
                Text(
                    remember(it) { it.withEmoji() },
                    style = type.secondary,
                    color = colors.ink,
                    maxLines = descriptionMaxLines(LocalDensity.current.fontScale, LocalDescriptions.current),
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = MaxMeasure).fillMaxWidth().padding(top = 2.dp, end = 12.dp).testTag(DESCRIPTION_TAG),
                )
            }
            MetaLine(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                stats = {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        repo.language?.let { language ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                (parseHexColor(repo.languageColor) ?: languageColor(language))?.let { dot ->
                                    Box(Modifier.size(8.dp).background(dot, CircleShape))
                                    Spacer(Modifier.width(5.dp))
                                }
                                MetaText(language)
                            }
                        }
                        MetaText(stringResource(R.string.trending_stars, compactCount(repo.stars)))
                        MetaText(stringResource(R.string.trending_forks, compactCount(repo.forks)))
                    }
                },
                builders = {
                    if (repo.builtBy.isNotEmpty()) {
                        val builders = repo.builtBy.take(3)
                        val description = stringResource(R.string.trending_built_by_names, builders.joinToString { it.login })
                        Row(
                            Modifier.clearAndSetSemantics { contentDescription = description },
                            horizontalArrangement = Arrangement.spacedBy((-6).dp),
                        ) {
                            builders.forEach {
                                Avatar(
                                    it.avatarUrl,
                                    it.login,
                                    size = 20.dp,
                                    modifier = Modifier.border(2.dp, colors.ground, CircleShape),
                                    placeholderColor = colors.surface,
                                    placeholderContentColor = colors.inkMuted,
                                )
                            }
                        }
                    }
                },
                toggle = { if (repo.id.forge.isBrowsable) StarToggle(item.starred == true, repo.id.fullName, onToggleStar) else Spacer(Modifier) },
            )
        }
    }
}

@Composable
private fun MetaLine(
    stats: @Composable () -> Unit,
    builders: @Composable () -> Unit,
    toggle: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gap = with(LocalDensity.current) { 8.dp.roundToPx() }
    val glyph = with(LocalDensity.current) { 24.dp.roundToPx() }
    Layout(contents = listOf(stats, builders, toggle), modifier = modifier) { (statsM, buildersM, toggleM), constraints ->
        val width = constraints.maxWidth
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val togglePlaced = toggleM.first().measure(loose)
        val room = (width - togglePlaced.width - gap).coerceAtLeast(0)
        val statsOnOneLine = statsM.first().maxIntrinsicWidth(Constraints.Infinity)
        val statsPlaced = statsM.first().measure(loose.copy(maxWidth = room))
        val buildersPlaced = buildersM.firstOrNull()?.measure(loose)?.takeIf { statsOnOneLine + gap + it.width <= room }
        val height = maxOf(glyph, statsPlaced.height, buildersPlaced?.height ?: 0)
        layout(width, height) {
            statsPlaced.placeRelative(0, (height - statsPlaced.height) / 2)
            val toggleX = width - togglePlaced.width
            buildersPlaced?.let { it.placeRelative(toggleX - gap - it.width, (height - it.height) / 2) }
            togglePlaced.placeRelative(toggleX, (height - togglePlaced.height) / 2)
        }
    }
}

@Composable
private fun MetaText(text: String) {
    Text(text, style = Soft.type.meta, color = Soft.colors.inkMuted, maxLines = 1, softWrap = false)
}

@Composable
private fun StarToggle(starred: Boolean, fullName: String, onToggle: () -> Unit) {
    val colors = Soft.colors
    val label = stringResource(if (starred) R.string.trending_unstar else R.string.trending_star, fullName)
    SoftIconToggleButton(
        checked = starred,
        onCheckedChange = { onToggle() },
        modifier = Modifier.semantics { contentDescription = label },
    ) {
        Icon(
            if (starred) Icons.Filled.Star else Icons.Outlined.StarBorder,
            contentDescription = null,
            tint = if (starred) colors.accent else colors.inkMuted,
        )
    }
}

internal fun descriptionMaxLines(fontScale: Float, length: DescriptionLength = DescriptionLength.ONE): Int =
    if (fontScale > 1f) Int.MAX_VALUE else length.lines

private val RowTextStart = 60.dp

private val TrendingPeriod.label: Int
    get() = when (this) {
        TrendingPeriod.DAILY -> R.string.trending_period_daily
        TrendingPeriod.WEEKLY -> R.string.trending_period_weekly
        TrendingPeriod.MONTHLY -> R.string.trending_period_monthly
    }

private val TrendingPeriod.gainedLabel: Int
    get() = when (this) {
        TrendingPeriod.DAILY -> R.string.trending_gained_daily
        TrendingPeriod.WEEKLY -> R.string.trending_gained_weekly
        TrendingPeriod.MONTHLY -> R.string.trending_gained_monthly
    }

private val ForgeError.message: Int
    get() = when (this) {
        ForgeError.Network -> R.string.trending_error_offline
        is ForgeError.RateLimited -> R.string.trending_error_rate_limited
        else -> R.string.trending_error_unknown
    }
