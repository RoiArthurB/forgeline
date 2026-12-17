package fr.arthurbrugiere.forgeline.core.ui.soft

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberFullHeightSheetState(): SheetState =
    rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

@Composable
fun SoftDangerButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val colors = Soft.colors
    Box(
        modifier
            .minimumInteractiveComponentSize()
            .clip(SoftTokens.ControlCorner)
            .background(if (enabled) colors.ink else colors.surface)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = Soft.type.control, color = if (enabled) colors.ground else colors.inkMuted)
    }
}

@Composable
fun SoftChoiceRow(title: String, selected: Boolean, onSelect: () -> Unit, modifier: Modifier = Modifier, summary: String? = null) {
    val colors = Soft.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(SoftTokens.RowCorner)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (selected) Icons.Outlined.RadioButtonChecked else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) colors.accent else colors.inkMuted,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = Soft.type.control, color = colors.ink)
            summary?.let { Text(it, style = Soft.type.meta, color = colors.inkMuted) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SoftConfirmSheet(
    title: String,
    confirm: String,
    cancel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    body: String? = null,
    danger: Boolean = false,
    confirmEnabled: Boolean = true,
    content: (@Composable () -> Unit)? = null,
) {
    val colors = Soft.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFullHeightSheetState(),
        containerColor = colors.ground,
        contentColor = colors.ink,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = Soft.type.name, color = colors.ink, modifier = Modifier.semantics { heading() })
            body?.let { Text(it, style = Soft.type.body, color = colors.inkMuted) }
            content?.invoke()
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SoftTonalButton(cancel, onDismiss)
                if (danger) SoftDangerButton(confirm, onConfirm, enabled = confirmEnabled) else SoftButton(confirm, onConfirm, enabled = confirmEnabled)
            }
        }
    }
}

@Composable
fun SoftCheckRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, summary: String? = null) {
    val colors = Soft.colors
    Row(
        modifier
            .fillMaxWidth()
            .clip(SoftTokens.RowCorner)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SoftCheck(checked)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = Soft.type.control, color = colors.ink)
            summary?.let { Text(it, style = Soft.type.meta, color = colors.inkMuted) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoftSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val colors = Soft.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberFullHeightSheetState(),
        containerColor = colors.ground,
        contentColor = colors.ink,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().imePadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = Soft.type.name, color = colors.ink, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
fun SoftChoiceSheet(title: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    SoftSheet(title, onDismiss) {
        Column(Modifier.selectableGroup()) {
            options.forEachIndexed { index, option ->
                SoftChoiceRow(option, index == selected, {
                    onDismiss()
                    onSelect(index)
                })
            }
        }
    }
}

@Composable
fun SoftSnackbarHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    val colors = Soft.colors
    SnackbarHost(state, modifier) { data ->
        val actionColor = softSnackbarAction(colors)
        Snackbar(
            modifier = Modifier.padding(12.dp),
            action = data.visuals.actionLabel?.let { label ->
                {
                    Box(
                        Modifier
                            .minimumInteractiveComponentSize()
                            .clip(SoftTokens.ControlCorner)
                            .clickable(
                                interactionSource = null,
                                indication = SoftIndication(colors.ground.copy(alpha = 0.14f)),
                                role = Role.Button,
                                onClick = data::performAction,
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = Soft.type.control, color = actionColor)
                    }
                }
            },
            shape = SoftTokens.TileCorner,
            containerColor = colors.ink,
            contentColor = colors.ground,
            actionContentColor = actionColor,
        ) {
            Text(data.visuals.message)
        }
    }
}

fun softSnackbarAction(colors: SoftColors): Color = if (colors.isDark) SoftLight.accent else colors.thumb
