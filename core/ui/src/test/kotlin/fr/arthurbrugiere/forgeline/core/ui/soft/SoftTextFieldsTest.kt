package fr.arthurbrugiere.forgeline.core.ui.soft

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SoftTextFieldsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var owned by mutableStateOf("")
    private val sent = mutableListOf<String>()

    private fun setField(keepsTyping: Boolean = true) = composeRule.setContent {
        SoftTextField(
            value = owned,
            onValueChange = {
                sent += it
                if (keepsTyping) owned = it
            },
            placeholder = "",
            label = "Name",
        )
    }

    private fun field() = composeRule.onNode(hasContentDescription("Name") and hasSetTextAction())

    private fun shown(): String = field().fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test
    fun typing_reaches_the_owner_at_once() {
        setField()

        field().performTextInput("forge")

        assertThat(sent).containsExactly("forge")
        assertThat(owned).isEqualTo("forge")
    }

    @Test
    fun the_owner_s_own_change_replaces_the_text() {
        setField()
        field().performTextInput("draft")
        composeRule.waitForIdle()

        owned = ""
        composeRule.waitForIdle()

        assertThat(shown()).isEmpty()
        assertThat(sent).containsExactly("draft")
    }

    @Test
    fun an_owner_a_step_behind_never_pulls_the_text_back() {
        setField(keepsTyping = false)
        field().performTextInput("a")
        field().performTextInput("b")
        assertThat(sent).containsExactly("a", "ab").inOrder()

        owned = "a"
        composeRule.waitForIdle()
        assertThat(shown()).isEqualTo("ab")

        owned = "ab"
        composeRule.waitForIdle()
        assertThat(shown()).isEqualTo("ab")

        owned = "template"
        composeRule.waitForIdle()
        assertThat(shown()).isEqualTo("template")
    }

    @Test
    fun an_owner_that_changes_what_was_typed_wins() {
        composeRule.setContent {
            SoftTextField(value = owned, onValueChange = { owned = it.lowercase() }, placeholder = "", label = "Name")
        }

        field().performTextReplacement("Forge")
        composeRule.waitForIdle()

        assertThat(shown()).isEqualTo("forge")
    }

    @Test
    fun echoes_of_typing_are_not_the_owner_s_changes() {
        val echoes = TypedEchoes("")

        assertThat(echoes.typed("a")).isTrue()
        assertThat(echoes.typed("a")).isFalse()
        assertThat(echoes.typed("ab")).isTrue()
        assertThat(echoes.owned("a")).isFalse()
        assertThat(echoes.owned("ab")).isFalse()
        assertThat(echoes.owned("ab")).isFalse()
        assertThat(echoes.owned("")).isTrue()
        assertThat(echoes.typed("")).isFalse()
    }
}
