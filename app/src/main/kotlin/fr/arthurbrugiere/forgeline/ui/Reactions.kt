package fr.arthurbrugiere.forgeline.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddReaction
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.Reaction
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTag
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens

/** What a reaction is called, for whoever can't see its emoji. */
internal val Reaction.label: Int
    get() = when (this) {
        Reaction.THUMBS_UP -> R.string.reaction_thumbs_up
        Reaction.THUMBS_DOWN -> R.string.reaction_thumbs_down
        Reaction.LAUGH -> R.string.reaction_laugh
        Reaction.HOORAY -> R.string.reaction_hooray
        Reaction.CONFUSED -> R.string.reaction_confused
        Reaction.HEART -> R.string.reaction_heart
        Reaction.ROCKET -> R.string.reaction_rocket
        Reaction.EYES -> R.string.reaction_eyes
    }

val Reaction.emoji: String
    get() = when (this) {
        Reaction.THUMBS_UP -> "👍"
        Reaction.THUMBS_DOWN -> "👎"
        Reaction.LAUGH -> "😄"
        Reaction.HOORAY -> "🎉"
        Reaction.CONFUSED -> "😕"
        Reaction.HEART -> "❤️"
        Reaction.ROCKET -> "🚀"
        Reaction.EYES -> "👀"
    }

/**
 * The reactions a text was given, each with its count. With [onReact], tapping one gives it too, or takes back the
 * reader's own: each then has a finger's room around it. [end] closes the row (the button that adds one).
 */
@Composable
internal fun ReactionTags(
    reactions: Map<Reaction, Int>,
    modifier: Modifier = Modifier,
    onReact: ((Reaction) -> Unit)? = null,
    end: @Composable () -> Unit = {},
) {
    val gap = if (onReact == null) 6.dp else 0.dp
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        reactions.forEach { (reaction, count) ->
            if (onReact == null) {
                SoftTag("${reaction.emoji} $count")
            } else {
                val said = stringResource(R.string.issue_reaction_count, stringResource(reaction.label), count)
                Box(
                    Modifier
                        .clip(SoftTokens.Pill)
                        .clickable(role = Role.Button) { onReact(reaction) }
                        .minimumInteractiveComponentSize()
                        .clearAndSetSemantics { contentDescription = said },
                    contentAlignment = Alignment.Center,
                ) { SoftTag("${reaction.emoji} $count") }
            }
        }
        end()
    }
}

/** The reactions to pick from, [perRow] to a row, each a finger's room. */
@Composable
internal fun ReactionGrid(offered: List<Reaction>, onPick: (Reaction) -> Unit, modifier: Modifier = Modifier, perRow: Int = 4) {
    FlowRow(modifier, maxItemsInEachRow = perRow) {
        offered.forEach { reaction ->
            val name = stringResource(reaction.label)
            Box(
                Modifier
                    .size(48.dp)
                    .clip(SoftTokens.TileCorner)
                    .clickable(role = Role.Button) { onPick(reaction) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) { Text(reaction.emoji, fontSize = 22.sp) }
        }
    }
}

/** The quiet button at the end of a row of reactions, opening [offered] to pick one from. */
@Composable
internal fun AddReactionButton(offered: List<Reaction>, onReact: (Reaction) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .clip(SoftTokens.Pill)
                .clickable(role = Role.Button) { open = true }
                .minimumInteractiveComponentSize(),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.AddReaction,
                contentDescription = stringResource(R.string.reaction_add),
                tint = Soft.colors.inkMuted,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, shape = RoundedCornerShape(8.dp), containerColor = Soft.colors.raised) {
            // Six fit as two rows of three; eight as two of four.
            ReactionGrid(offered, { open = false; onReact(it) }, Modifier.padding(horizontal = 8.dp), perRow = if (offered.size % 3 == 0) 3 else 4)
        }
    }
}
