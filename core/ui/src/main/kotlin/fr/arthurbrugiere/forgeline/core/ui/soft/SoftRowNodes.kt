package fr.arthurbrugiere.forgeline.core.ui.soft

import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch

internal data object RowPress : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = RowPressNode(interactionSource)
}

private class RowPressNode(private val source: InteractionSource) :
    Modifier.Node(),
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {
    private var pressed = 0
    private var focused = 0

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressed++
                    is PressInteraction.Release, is PressInteraction.Cancel -> pressed = (pressed - 1).coerceAtLeast(0)
                    is FocusInteraction.Focus -> focused++
                    is FocusInteraction.Unfocus -> focused = (focused - 1).coerceAtLeast(0)
                }
                invalidateDraw()
            }
        }
    }

    override fun ContentDrawScope.draw() {
        if (pressed > 0 || focused > 0) drawRect(currentValueOf(LocalSoftColors).surface)
        drawContent()
    }
}

internal data class RowHairlineElement(val start: Dp) : ModifierNodeElement<RowHairlineNode>() {
    override fun create() = RowHairlineNode(start)

    override fun update(node: RowHairlineNode) {
        node.start = start
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "rowHairline"
        properties["start"] = start
    }
}

internal class RowHairlineNode(var start: Dp) :
    Modifier.Node(),
    DrawModifierNode,
    CompositionLocalConsumerModifierNode {
    override fun ContentDrawScope.draw() {
        val inset = start.toPx()
        val y = size.height - 0.5f
        val (from, to) = if (layoutDirection == LayoutDirection.Ltr) inset to size.width else 0f to size.width - inset
        drawLine(currentValueOf(LocalSoftColors).hairline, Offset(from, y), Offset(to, y), strokeWidth = 1f)
        drawContent()
    }
}
