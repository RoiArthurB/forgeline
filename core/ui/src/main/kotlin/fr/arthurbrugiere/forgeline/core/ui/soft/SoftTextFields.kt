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
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.drop

/**
 * Forgeline's text field. The text lives in [state], which the caller owns: read it with `state.text`,
 * change it with `state.edit { … }` or `state.setTextAndPlaceCursorAtEnd(…)`, and watch it with
 * `snapshotFlow { state.text }`.
 */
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
            modifier = Modifier.fillMaxWidth().labelled(label),
            decorator = softFieldDecorator(state, placeholder, background, singleLine, leading, trailing),
        )
    }
}

/**
 * A [SoftTextField] for text owned somewhere else, such as a ViewModel's state. Typing goes out through
 * [onValueChange], and a [value] that the owner changes by itself (a reset, a template, a saved reply)
 * comes back into the field with the cursor at its end.
 */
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

/**
 * A field for a token or a password. It hides what is typed, keeps it out of the keyboard's
 * suggestions and the clipboard, and offers a button to show it, labelled [showLabel] and [hideLabel].
 */
@Composable
fun SoftSecureTextField(
    state: TextFieldState,
    placeholder: String,
    showLabel: String,
    hideLabel: String,
    modifier: Modifier = Modifier,
    background: Color = Soft.colors.raised,
    error: String? = null,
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
            textStyle = Soft.type.lead.copy(color = colors.ink),
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            cursorBrush = SolidColor(colors.accent),
            textObfuscationMode = if (revealed) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
            modifier = Modifier.fillMaxWidth().labelled(label),
            decorator = softFieldDecorator(state, placeholder, background, singleLine = true, leading = null, trailing = reveal),
        )
    }
}

/**
 * Text owned somewhere else, such as a ViewModel's state, shown in a [TextFieldState]. Give the field
 * [reporting] as its input transformation: each edit the person makes then goes to the owner straight away.
 * Edits made in code, through `state.edit { … }`, reach the owner a moment later.
 */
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

/**
 * Remembers [HoistedText] for a [value] owned elsewhere. What is written in the field goes out through
 * [onValueChange]. When [value] comes back it is recognised as an echo of that, even a frame late, so a slow
 * owner never pulls the field back to older text. Any other [value] is the owner's own change (a reset, a
 * template, a saved reply) and replaces the field's text, with the cursor at its end.
 */
@Composable
fun rememberHoistedText(value: String, onValueChange: (String) -> Unit): HoistedText {
    val state = rememberTextFieldState(initialText = value)
    val latestOnValueChange = rememberUpdatedState(onValueChange)
    val hoisted = remember(state) { HoistedText(state, TypedEchoes(value), latestOnValueChange) }
    LaunchedEffect(hoisted) {
        snapshotFlow { state.text.toString() }.collect { hoisted.report(it) }
    }
    LaunchedEffect(hoisted, value) {
        if (hoisted.owned(value) && state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    return hoisted
}

/** Runs [onEdit] each time the text in [state] changes, but not for the text it starts with. */
@Composable
fun OnTextEdited(state: TextFieldState, onEdit: () -> Unit) {
    val latestOnEdit by rememberUpdatedState(onEdit)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.drop(1).collect { latestOnEdit() }
    }
}

/** What the field sent its owner and has not heard back yet. */
internal class TypedEchoes(private var owner: String) {
    private val pending = ArrayDeque<String>()

    /** Returns true when [text] is new and should go to the owner. */
    fun typed(text: String): Boolean {
        if (text == (pending.lastOrNull() ?: owner)) return false
        pending.addLast(text)
        while (pending.size > MAX_PENDING) pending.removeFirst()
        return true
    }

    /** Returns true when [value] is the owner's own change rather than an echo of typing. */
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
            Text(error, style = Soft.type.secondary, color = colors.accent, modifier = Modifier.padding(start = 14.dp, top = 6.dp))
        }
    }
}

private fun Modifier.labelled(label: String?): Modifier =
    if (label != null) semantics { contentDescription = label } else this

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
            .clip(SoftTokens.Pill)
            .background(background)
            .border(1.dp, colors.hairline, SoftTokens.Pill)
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
