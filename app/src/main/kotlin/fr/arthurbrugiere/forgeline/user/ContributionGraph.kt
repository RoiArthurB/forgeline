package fr.arthurbrugiere.forgeline.user

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.Contributions
import fr.arthurbrugiere.forgeline.core.ui.format.compactCount
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters

private const val WEEKS = 53

private val Cell = 11.dp
private val Gap = 3.dp

@Composable
internal fun ContributionGraph(contributions: Contributions, today: LocalDate, modifier: Modifier = Modifier) {
    val colors = Soft.colors
    val locale = LocalConfiguration.current.locales[0]
    val lastWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val firstWeek = lastWeek.minusWeeks(WEEKS - 1L)
    val levels = remember(contributions) { Levels.of(contributions.days.values) }
    val shades = listOf(colors.surface) + listOf(0.3f, 0.52f, 0.76f, 1f).map { colors.thumb.copy(alpha = it).compositeOver(colors.surface) }
    val measurer = rememberTextMeasurer()
    val monthStyle = Soft.type.meta.copy(color = colors.inkMuted)
    val scroll = rememberScrollState()
    LaunchedEffect(scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }

    val total = contributions.total
    val summary = pluralStringResource(R.plurals.user_contributions, total, compactCount(total))
    val busiest = contributions.busiest?.let { (day, count) ->
        stringResource(R.string.user_contributions_busiest, day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)), count)
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .widthIn(max = SoftTokens.MaxReadingWidth)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .clearAndSetSemantics { contentDescription = listOfNotNull(summary, busiest).joinToString(". ") },
    ) {
        Text(summary, style = Soft.type.section, color = colors.ink)
        val density = LocalDensity.current
        val monthRow = remember(monthStyle, density) { with(density) { measurer.measure("Ag", monthStyle).size.height.toDp() } + 4.dp }
        Canvas(
            Modifier
                .horizontalScroll(scroll)
                .testTag(CONTRIBUTION_GRAPH_TAG)
                .size(width = Cell * WEEKS + Gap * (WEEKS - 1), height = monthRow + Cell * 7 + Gap * 6),
        ) {
            val cell = Cell.toPx()
            val step = cell + Gap.toPx()
            val top = monthRow.toPx()
            var lastMonth = -1
            var labelEnd = Float.NEGATIVE_INFINITY
            for (week in 0 until WEEKS) {
                val monday = firstWeek.plusWeeks(week.toLong())
                if (monday.monthValue != lastMonth) {
                    if (lastMonth != -1 || monday.dayOfMonth <= 7) {
                        val name = measurer.measure(monday.month.getDisplayName(TextStyle.SHORT, locale), monthStyle)
                        monthLabelX(week * step, name.size.width.toFloat(), size.width, labelEnd, Gap.toPx())?.let { x ->
                            drawText(name, topLeft = Offset(x, 0f))
                            labelEnd = x + name.size.width
                        }
                    }
                    lastMonth = monday.monthValue
                }
                for (day in 0 until 7) {
                    val date = monday.plusDays(day.toLong())
                    if (date.isAfter(today)) continue
                    drawRoundRect(
                        color = shades[levels.of(contributions.days[date] ?: 0)],
                        topLeft = Offset(week * step, top + day * step),
                        size = Size(cell, cell),
                        cornerRadius = CornerRadius(cell * 0.22f),
                    )
                }
            }
        }
    }
}

const val CONTRIBUTION_GRAPH_TAG = "contribution-graph"

internal fun monthLabelX(at: Float, width: Float, end: Float, previousEnd: Float, gap: Float): Float? {
    val x = minOf(at, end - width).coerceAtLeast(0f)
    return x.takeIf { it >= previousEnd + gap }
}

internal class Levels private constructor(private val bounds: List<Int>) {
    fun of(count: Int): Int = if (count <= 0) 0 else 1 + bounds.count { count > it }.coerceAtMost(3)

    companion object {
        fun of(counts: Collection<Int>): Levels {
            val busy = counts.filter { it > 0 }.sorted()
            if (busy.isEmpty()) return Levels(emptyList())
            return Levels(listOf(0.25, 0.5, 0.75).map { busy[((busy.size - 1) * it).toInt()] })
        }
    }
}
