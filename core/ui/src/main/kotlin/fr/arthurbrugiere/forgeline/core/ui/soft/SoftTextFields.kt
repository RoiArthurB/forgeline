package fr.arthurbrugiere.forgeline.core.ui.soft

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.input.then
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun SoftTextField(
    state: TextFieldState,
    placeholder: String,
    modifier: Modifier = Modifier,
    background: Color = Soft.colors.raised,
    error: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    inputTransformation: InputTransformation? = null,
    outputTransformation: OutputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    readOnly: Boolean = false,
    label: String? = null,
) {
    val colors = Soft.colors
    SoftFieldColumn(label, error, modifier) {
        BasicTextField(
            state = state,
            readOnly = readOnly,
            inputTransformation = inputTransformation,
            textStyle = Soft.type.lead.copy(color = colors.ink),
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(minLines, maxLines),
            cursorBrush = SolidColor(colors.accent),
            outputTransformation = outputTransformation,
            modifier = Modifier.fillMaxWidth().labelled(label).failing(error),
            decorator = softFieldDecorator(state, placeholder, background, singleLine, leading, trailing),
        )
    }
}

@Composable
fun SoftTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    background: Color = Soft.colors.raised,
    error: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    inputTransformation: InputTransformation? = null,
    outputTransformation: OutputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onKeyboardAction: KeyboardActionHandler? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    readOnly: Boolean = false,
    label: String? = null,
) {
    val hoisted = rememberHoistedText(value, onValueChange)
    SoftTextField(
        state = hoisted.state,
        placeholder = placeholder,
        modifier = modifier,
        background = background,
        error = error,
        leading = leading,
        trailing = trailing,
        inputTransformation = inputTransformation?.then(hoisted.reporting) ?: hoisted.reporting,
        outputTransformation = outputTransformation,
        keyboardOptions = keyboardOptions,
        onKeyboardAction = onKeyboardAction,
        singleLine = singleLine,
        minLines = minLines,
        maxLines = maxLines,
        readOnly = readOnly,
        label = label,
    )
}

@Composable
fun SoftSecureTextField(
    state: TextFieldState,
    placeholder: String,
    showLabel: String,
    hideLabel: String,
    modifier: Modifier = Modifier,
    background: Color = Soft.colors.raised,
    error: String? = null,
    inputTransformation: InputTransformation? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
    onKeyboardAction: KeyboardActionHandler? = null,
    readOnly: Boolean = false,
    label: String? = null,
) {
    val colors = Soft.colors
    var revealed by rememberSaveable { mutableStateOf(false) }
    val reveal: @Composable () -> Unit = {
        val description = if (revealed) hideLabel else showLabel
        SoftIconButton(onClick = { revealed = !revealed }, modifier = Modifier.semantics { contentDescription = description }) {
            Icon(
                if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = null,
                tint = colors.inkMuted,
            )
        }
    }
    SoftFieldColumn(label, error, modifier) {
        BasicSecureTextField(
            state = state,
            readOnly = readOnly,
            inputTransformation = inputTransformation,
            textStyle = Soft.type.lead.copy(color = colors.ink),
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            cursorBrush = SolidColor(colors.accent),
            textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            modifier = Modifier.fillMaxWidth().labelled(label).failing(error),
            decorator = softFieldDecorator(state, placeholder, background, singleLine = true, leading = null, trailing = reveal),
        )
    }
}

@Stable
class HoistedText internal constructor(
    val state: TextFieldState,
    private val echoes: TypedEchoes,
    private val onValueChange: State<(String) -> Unit>,
) {
    val reporting: InputTransformation = InputTransformation { report(asCharSequence().toString()) }

    internal fun report(text: String) {
        if (echoes.typed(text)) onValueChange.value(text)
    }

    internal fun owned(value: String): Boolean = echoes.owned(value)
}

@Composable
fun rememberHoistedText(value: String, onValueChange: (String) -> Unit): HoistedText {
    val state = rememberTextFieldState(initialText = value)
    val latestOnValueChange = rememberUpdatedState(onValueChange)
    val hoisted = remember(state) { HoistedText(state, TypedEchoes(value), latestOnValueChange) }
    LaunchedEffect(hoisted) {
        snapshotFlow { state.text.toString() }.collect { text -> if (text == state.text.toString()) hoisted.report(text) }
    }
    LaunchedEffect(hoisted, value) {
        if (hoisted.owned(value) && state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    return hoisted
}

internal class TypedEchoes(private var owner: String) {
    private val pending = ArrayDeque<String>()

    fun typed(text: String): Boolean {
        if (text == (pending.lastOrNull() ?: owner)) return false
        pending.addLast(text)
        while (pending.size > MAX_PENDING) pending.removeFirst()
        return true
    }

    fun owned(value: String): Boolean {
        if (value == owner && pending.isEmpty()) return false
        val echo = pending.indexOf(value)
        owner = value
        if (echo >= 0) {
            repeat(echo + 1) { pending.removeFirst() }
            return false
        }
        pending.clear()
        return true
    }

    private companion object {
        const val MAX_PENDING = 64
    }
}

@Composable
private fun SoftFieldColumn(label: String?, error: String?, modifier: Modifier, field: @Composable () -> Unit) {
    val colors = Soft.colors
    Column(modifier) {
        if (label != null) {
            Text(label, style = Soft.type.label, color = colors.ink, modifier = Modifier.padding(bottom = 6.dp).clearAndSetSemantics {})
        }
        field()
        if (error != null) {
            Text(
                error,
                style = Soft.type.secondary,
                color = colors.accent,
                modifier = Modifier.padding(start = 14.dp, top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private fun Modifier.labelled(label: String?): Modifier =
    if (label != null) semantics { contentDescription = label } else this

private fun Modifier.failing(error: String?): Modifier =
    if (error != null) semantics { error(error) } else this

private fun softFieldDecorator(
    state: TextFieldState,
    placeholder: String,
    background: Color,
    singleLine: Boolean,
    leading: (@Composable () -> Unit)?,
    trailing: (@Composable () -> Unit)?,
) = TextFieldDecorator { field ->
    SoftFieldBox(state.text.isEmpty(), placeholder, background, singleLine, leading, trailing, field)
}

@Composable
private fun SoftFieldBox(
    isEmpty: Boolean,
    placeholder: String,
    background: Color,
    singleLine: Boolean,
    leading: (@Composable () -> Unit)?,
    trailing: (@Composable () -> Unit)?,
    field: @Composable () -> Unit,
) {
    val colors = Soft.colors
    Row(
        Modifier
            .fillMaxWidth()
            .clip(SoftTokens.ControlCorner)
            .background(background)
            .border(1.dp, colors.hairline, SoftTokens.ControlCorner)
            .heightIn(min = 48.dp)
            .padding(start = if (leading != null) 12.dp else 14.dp, end = if (trailing != null) 4.dp else 14.dp)
            .padding(vertical = if (singleLine) 0.dp else 12.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Box(Modifier.weight(1f)) {
            if (isEmpty) {
                Text(placeholder, style = Soft.type.lead, color = colors.inkMuted, maxLines = 1)
            }
            field()
        }
        trailing?.invoke()
    }
}
