package fr.arthurbrugiere.forgeline.core.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.elements.MarkdownTableBasicText
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

const val MARKDOWN_TABLE_TAG = "markdown-table"

internal val TableColumnCap = 280.dp

internal fun tableColumnWidths(widest: IntArray, narrowest: IntArray, cap: Int, available: Int): IntArray {
    val widths = IntArray(widest.size) { column -> minOf(widest[column], maxOf(cap, narrowest[column])) }
    val total = widths.sum()
    if (total >= available || total == 0) return widths
    val wanted = IntArray(widths.size) { widest[it] - widths[it] }
    val stillWanted = wanted.sum()
    if (stillWanted >= available - total) {
        spread(widths, available - total, wanted)
    } else {
        for (column in widths.indices) widths[column] = widest[column]
        spread(widths, available - widths.sum(), widths.copyOf())
    }
    return widths
}

private fun spread(widths: IntArray, room: Int, weights: IntArray) {
    val weight = weights.sum().toLong()
    if (room <= 0 || weight == 0L) return
    var given = 0
    val last = weights.indexOfLast { it > 0 }
    for (column in widths.indices) {
        if (weights[column] == 0) continue
        val share = if (column == last) room - given else (room * weights[column] / weight).toInt()
        widths[column] += share
        given += share
    }
}

private fun ASTNode.cells(): List<ASTNode> = children.filter { it.type == GFMTokenTypes.CELL }

@Composable
internal fun ForgelineTable(content: String, node: ASTNode, style: TextStyle) {
    val rows = remember(node) { node.children.filter { it.type == GFMElementTypes.HEADER || it.type == GFMElementTypes.ROW }.map { it.cells() } }
    val columns = remember(rows) { rows.firstOrNull()?.size ?: 0 }
    if (rows.isEmpty() || columns == 0) return
    val dimens = LocalMarkdownDimens.current
    val colors = LocalMarkdownColors.current
    val padding = dimens.tableCellPadding
    val divider = colors.dividerColor
    BoxWithConstraints(
        Modifier
            .background(colors.tableBackground, RoundedCornerShape(dimens.tableCornerSize))
            .testTag(MARKDOWN_TABLE_TAG)
            .semantics { collectionInfo = CollectionInfo(rowCount = rows.size, columnCount = columns) },
    ) {
        val available = constraints.maxWidth
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            TableGrid(rows, columns, available, TableColumnCap, divider, padding) { rowIndex, cell ->
                MarkdownTableBasicText(
                    content = content,
                    cell = cell,
                    style = if (rowIndex == 0) style.copy(fontWeight = FontWeight.Bold) else style,
                    maxLines = Int.MAX_VALUE,
                    overflow = TextOverflow.Clip,
                )
            }
        }
    }
}

@Composable
private fun TableGrid(
    rows: List<List<ASTNode>>,
    columns: Int,
    available: Int,
    cap: Dp,
    divider: Color,
    padding: Dp,
    cell: @Composable (rowIndex: Int, cell: ASTNode) -> Unit,
) {
    Layout(
        content = {
            rows.forEachIndexed { rowIndex, row ->
                for (column in 0 until columns) {
                    Box(Modifier.padding(padding)) { row.getOrNull(column)?.let { cell(rowIndex, it) } }
                }
            }
            repeat(rows.size - 1) { Box(Modifier.background(divider)) }
        },
    ) { measurables, _ ->
        val cellCount = rows.size * columns
        val cells = measurables.take(cellCount)
        val lines = measurables.drop(cellCount)
        val widest = IntArray(columns)
        val narrowest = IntArray(columns)
        cells.forEachIndexed { index, measurable ->
            val column = index % columns
            widest[column] = maxOf(widest[column], measurable.maxIntrinsicWidth(Constraints.Infinity))
            narrowest[column] = maxOf(narrowest[column], measurable.minIntrinsicWidth(Constraints.Infinity))
        }
        val widths = tableColumnWidths(widest, narrowest, cap.roundToPx(), if (available == Constraints.Infinity) 0 else available)
        val width = widths.sum()
        val placed = cells.mapIndexed { index, measurable ->
            val column = index % columns
            measurable.measure(Constraints(minWidth = widths[column], maxWidth = widths[column]))
        }
        val heights = rows.indices.map { row -> (0 until columns).maxOf { placed[row * columns + it].height } }
        val line = 1.dp.roundToPx()
        val drawn = lines.map { it.measure(Constraints.fixed(width, line)) }
        val height = heights.sum() + drawn.size * line
        layout(width, height) {
            var y = 0
            heights.forEachIndexed { row, rowHeight ->
                var x = 0
                for (column in 0 until columns) {
                    placed[row * columns + column].placeRelative(x, y)
                    x += widths[column]
                }
                y += rowHeight
                drawn.getOrNull(row)?.let {
                    it.placeRelative(0, y)
                    y += line
                }
            }
        }
    }
}
