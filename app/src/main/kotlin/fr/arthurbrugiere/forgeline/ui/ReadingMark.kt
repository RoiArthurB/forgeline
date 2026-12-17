package fr.arthurbrugiere.forgeline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import kotlinx.coroutines.delay

const val READ_DWELL_MILLIS = 800L

private const val READ_TICK_MILLIS = 200L

@Composable
fun ReportReading(listState: LazyListState, resetKey: Any?, positionOf: (key: Any) -> Long?, onRead: (key: Any) -> Unit) {
    val position by rememberUpdatedState(positionOf)
    val report by rememberUpdatedState(onRead)
    LaunchedEffect(listState, resetKey) {
        val onScreen = mutableMapOf<Any, Long>()
        var furthest = Long.MIN_VALUE
        while (true) {
            delay(READ_TICK_MILLIS)
            val layout = listState.layoutInfo
            val visible = layout.visibleItemsInfo
                .filter { it.offset >= layout.viewportStartOffset && it.offset + it.size <= layout.viewportEndOffset }
                .map { it.key }
                .toSet()
            onScreen.keys.retainAll(visible)
            visible.forEach { onScreen[it] = (onScreen[it] ?: 0L) + READ_TICK_MILLIS }
            val read = onScreen.filterValues { it >= READ_DWELL_MILLIS }.keys
                .mapNotNull { key -> position(key)?.let { key to it } }
                .maxByOrNull { it.second }
                ?: continue
            if (read.second > furthest) {
                furthest = read.second
                report(read.first)
            }
        }
    }
}

@Composable
fun LeftOffMark(modifier: Modifier = Modifier) {
    val colors = Soft.colors
    Row(
        modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(SoftTokens.ControlCorner).background(colors.fields[0]).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).background(colors.thumb, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.reading_left_off), style = Soft.type.label, color = colors.ink)
        }
    }
}
