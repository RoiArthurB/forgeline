package fr.arthurbrugiere.forgeline.file

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField

internal const val FIND_FIELD_TAG = "find-in-file"

internal const val FIND_COUNT_TAG = "find-count"

internal data class FindMatch(val line: Int, val range: IntRange)

internal fun findMatches(lines: List<CharSequence>, query: String): List<FindMatch> {
    if (query.isEmpty()) return emptyList()
    return lines.flatMapIndexed { index, line ->
        val text = line.toString()
        generateSequence(text.indexOf(query, ignoreCase = true).takeIf { it >= 0 }) { from ->
            text.indexOf(query, from + query.length, ignoreCase = true).takeIf { it >= 0 }
        }.map { FindMatch(index, it until it + query.length) }.toList()
    }
}

internal fun AnnotatedString.marking(matches: List<FindMatch>, current: FindMatch?, mark: Color, currentMark: Color): AnnotatedString {
    if (matches.isEmpty()) return this
    return buildAnnotatedString {
        append(this@marking)
        matches.forEach { match ->
            addStyle(SpanStyle(background = if (match == current) currentMark else mark), match.range.first, match.range.last + 1)
        }
    }
}

@Composable
internal fun FindBar(query: String, onQueryChange: (String) -> Unit, found: Int, current: Int, onStep: (Int) -> Unit, onClose: () -> Unit) {
    val colors = Soft.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        SoftTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = stringResource(R.string.file_find_hint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { onStep(1) },
            modifier = Modifier.weight(1f).focusRequester(focus).testTag(FIND_FIELD_TAG),
        )
        if (query.isNotEmpty()) {
            Text(
                if (found == 0) stringResource(R.string.file_find_none) else stringResource(R.string.file_find_count, current + 1, found),
                style = Soft.type.meta,
                color = colors.inkMuted,
                modifier = Modifier.padding(horizontal = 4.dp).testTag(FIND_COUNT_TAG),
            )
        }
        SoftIconButton(onClick = { onStep(-1) }, enabled = found > 1) {
            Icon(Icons.Outlined.KeyboardArrowUp, contentDescription = stringResource(R.string.file_find_previous), tint = colors.ink)
        }
        SoftIconButton(onClick = { onStep(1) }, enabled = found > 1) {
            Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = stringResource(R.string.file_find_next), tint = colors.ink)
        }
        SoftIconButton(onClick = onClose) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.file_find_close), tint = colors.ink)
        }
    }
}
