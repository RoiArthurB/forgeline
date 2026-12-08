package fr.arthurbrugiere.forgeline.file

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.markdown.CodeHighlighter
import fr.arthurbrugiere.forgeline.core.markdown.ForgelineMarkdown
import fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext
import fr.arthurbrugiere.forgeline.core.markdown.currentCodeColors
import fr.arthurbrugiere.forgeline.core.markdown.rememberReadmeState
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val NOTEBOOK_TAG = "notebook"

const val NOTEBOOK_PICTURE_TAG = "notebook-picture"

private const val MAX_OUTPUT_LINES = 400

@Composable
internal fun NotebookFile(notebook: Notebook, context: ReadmeContext, onLinkClick: (String) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().testTag(NOTEBOOK_TAG),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(top = 12.dp, bottom = listBottomPadding()),
    ) {
        itemsIndexed(notebook.cells) { _, cell ->
            Column(
                Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when (cell) {
                    is NotebookCell.Markdown -> NotebookMarkdown(cell.text, context, onLinkClick)
                    is NotebookCell.Code -> CodeCell(cell, notebook.language, context, onLinkClick)
                    is NotebookCell.Raw -> CodeBox(AnnotatedString(cell.text))
                }
            }
        }
    }
}

@Composable
private fun NotebookMarkdown(text: String, context: ReadmeContext, onLinkClick: (String) -> Unit) {
    val parsed = rememberReadmeState(text, context, Soft.colors.isDark)
    if (parsed == null) {
        Text(text, style = Soft.type.lead, color = Soft.colors.ink)
    } else {
        ForgelineMarkdown(parsed, onLinkClick, selectable = true)
    }
}

@Composable
private fun CodeCell(cell: NotebookCell.Code, language: String?, context: ReadmeContext, onLinkClick: (String) -> Unit) {
    val darkTheme = currentCodeColors.isDark
    val highlighted by produceState(AnnotatedString(cell.source), cell.source, language, darkTheme) {
        value = withContext(Dispatchers.Default) { CodeHighlighter.highlightFence(cell.source, language, darkTheme) }
    }
    Text(
        cell.executionCount?.let { stringResource(R.string.notebook_in, it) } ?: stringResource(R.string.notebook_in_not_run),
        style = Soft.type.meta,
        color = Soft.colors.inkMuted,
    )
    if (cell.source.isNotEmpty()) CodeBox(highlighted)
    cell.outputs.forEach { output ->
        when (output) {
            is NotebookOutput.Text -> OutputText(output)
            is NotebookOutput.Markdown -> NotebookMarkdown(output.text, context, onLinkClick)
            is NotebookOutput.Picture -> OutputPicture(output)
        }
    }
}

@Composable
private fun CodeBox(text: AnnotatedString) {
    val colors = currentCodeColors
    SelectionContainer {
        Box(Modifier.fillMaxWidth().background(colors.surface, RoundedCornerShape(8.dp)).horizontalScroll(rememberScrollState()).padding(12.dp)) {
            Text(text, style = Soft.type.code, color = colors.ink)
        }
    }
}

@Composable
private fun OutputText(output: NotebookOutput.Text) {
    val colors = Soft.colors
    val lines = remember(output.text) { output.text.trimEnd('\n').lines() }
    val shown = remember(lines) { lines.take(MAX_OUTPUT_LINES).joinToString("\n") }
    SelectionContainer {
        Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp)) {
            Text(shown, style = Soft.type.code, color = if (output.isError) MaterialTheme.colorScheme.error else colors.ink)
        }
    }
    if (lines.size > MAX_OUTPUT_LINES) {
        val more = lines.size - MAX_OUTPUT_LINES
        Text(pluralStringResource(R.plurals.notebook_more_lines, more, more), style = Soft.type.meta, color = colors.inkMuted, modifier = Modifier.padding(horizontal = 12.dp))
    }
}

@Composable
private fun OutputPicture(output: NotebookOutput.Picture) {
    val bytes = output.bytes ?: return
    AsyncImage(
        model = bytes,
        contentDescription = stringResource(R.string.notebook_output_picture),
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).testTag(NOTEBOOK_PICTURE_TAG),
    )
}
