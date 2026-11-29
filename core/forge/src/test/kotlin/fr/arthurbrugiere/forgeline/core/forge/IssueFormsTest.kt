package fr.arthurbrugiere.forgeline.core.forge

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.ContactLink
import fr.arthurbrugiere.forgeline.core.model.FormAnswer
import fr.arthurbrugiere.forgeline.core.model.FormField
import fr.arthurbrugiere.forgeline.core.model.IssueChooser
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import org.junit.Test

class IssueFormsTest {
    /** Cut down from facebook/react's `.github/ISSUE_TEMPLATE/compiler_bug_report.yml`, read on 2026-10-25. */
    private val compilerForm = """
        name: "⚛️ ✨ Compiler bug report"
        description: "Report a problem with React Compiler."
        title: "[Compiler Bug]: "
        labels: ["Component: Optimizing Compiler", "Type: Bug", "Status: Unconfirmed"]
        body:
        - type: markdown
          attributes:
            value: Thanks for taking the time to fill out this form.
        - type: checkboxes
          attributes:
            label: What kind of issue is this?
            description: |
              Please indicate if this issue affects the following tools.
            options:
              - label: React Compiler core
              - label: babel-plugin-react-compiler
        - type: input
          attributes:
            label: Link to repro
            placeholder: |
              e.g. public GitHub repo, or Playground link
          validations:
            required: true
        - type: dropdown
          attributes:
            label: How often does this bug happen?
            options:
              - Every time
              - Only once
        - type: textarea
          attributes:
            label: Anything else?
            value: |
              Nothing yet.
    """.trimIndent()

    @Test
    fun a_github_issue_form_is_a_template_whose_body_is_what_the_form_writes() {
        assertThat(parseIssueForm("compiler_bug_report.yml", compilerForm)).isEqualTo(
            IssueTemplate(
                key = "compiler_bug_report.yml",
                name = "⚛️ ✨ Compiler bug report",
                about = "Report a problem with React Compiler.",
                title = "[Compiler Bug]: ",
                // The form's own words stay beside the form; a placeholder only shows in an empty field.
                body = """
                    ### What kind of issue is this?

                    <!-- Please indicate if this issue affects the following tools. -->
                    - [ ] React Compiler core
                    - [ ] babel-plugin-react-compiler

                    ### Link to repro


                    ### How often does this bug happen?

                    - Every time
                    - Only once

                    ### Anything else?

                    Nothing yet.

                """.trimIndent(),
                labels = listOf("Component: Optimizing Compiler", "Type: Bug", "Status: Unconfirmed"),
                fields = compilerFields,
            ),
        )
    }

    private val compilerFields = listOf(
        FormField("markdown", value = "Thanks for taking the time to fill out this form."),
        FormField("checkboxes", "What kind of issue is this?", "Please indicate if this issue affects the following tools.\n", options = listOf("React Compiler core", "babel-plugin-react-compiler")),
        FormField("input", "Link to repro", placeholder = "e.g. public GitHub repo, or Playground link\n", required = true),
        FormField("dropdown", "How often does this bug happen?", options = listOf("Every time", "Only once")),
        FormField("textarea", "Anything else?", value = "Nothing yet.\n"),
    )

    @Test
    fun a_form_says_what_each_field_requires_offers_and_starts_with() {
        val form = parseIssueForm(
            "bug.yml",
            """
                name: Bug
                body:
                - type: dropdown
                  id: platforms
                  attributes:
                    label: Platforms
                    multiple: true
                    default: 1
                    options: [Android, iOS, Web]
                  validations:
                    required: true
                - type: textarea
                  id: logs
                  attributes:
                    label: Logs
                    render: shell
                - type: checkboxes
                  attributes:
                    label: Before you send
                    options:
                      - label: I searched the existing issues
                        required: true
                      - label: I'd like to fix it
                - type: dropdown
                  attributes:
                    label: Out of range
                    default: 9
                    options: [One]
            """.trimIndent(),
        )!!

        assertThat(form.fields[0]).isEqualTo(FormField("dropdown", "Platforms", options = listOf("Android", "iOS", "Web"), id = "platforms", required = true, multiple = true, default = 1))
        assertThat(form.fields[1].render).isEqualTo("shell")
        assertThat(form.fields[2].requiredOptions).containsExactly(0)
        // A default that isn't one of the options picks nothing.
        assertThat(form.fields[3].default).isNull()
    }

    @Test
    fun a_form_starts_with_its_values_and_its_dropdowns_defaults() {
        val fields = listOf(
            FormField("markdown", value = "Hello"),
            FormField("input", "Version", value = "1.0"),
            FormField("dropdown", "Often", options = listOf("Always", "Once"), default = 1),
            FormField("checkboxes", "Checks", options = listOf("A")),
        )

        assertThat(startingAnswers(fields)).containsExactly(FormAnswer(), FormAnswer(text = "1.0"), FormAnswer(picked = setOf(1)), FormAnswer()).inOrder()
    }

    @Test
    fun a_form_is_answered_once_what_it_requires_is_given() {
        val fields = listOf(
            FormField("input", "Version", required = true),
            FormField("dropdown", "Often", options = listOf("Always", "Once"), required = true),
            FormField("checkboxes", "Checks", options = listOf("Searched", "Will fix"), requiredOptions = setOf(0)),
            FormField("textarea", "More"),
            FormField("markdown", value = "Words"),
        )
        val answered = listOf(FormAnswer(text = "2.1"), FormAnswer(picked = setOf(0)), FormAnswer(picked = setOf(0)), FormAnswer(), FormAnswer())

        assertThat(formIsAnswered(fields, answered)).isTrue()
        assertThat(formIsAnswered(fields, answered.toMutableList().also { it[0] = FormAnswer(text = "  ") })).isFalse()
        assertThat(formIsAnswered(fields, answered.toMutableList().also { it[1] = FormAnswer() })).isFalse()
        // Ticking only the box that isn't required doesn't do.
        assertThat(formIsAnswered(fields, answered.toMutableList().also { it[2] = FormAnswer(picked = setOf(1)) })).isFalse()
    }

    @Test
    fun a_filled_form_writes_the_issue_as_github_does() {
        val fields = listOf(
            FormField("markdown", value = "Thanks for filling this in."),
            FormField("input", "Version"),
            FormField("textarea", "Logs", render = "shell"),
            FormField("textarea", "Steps"),
            FormField("dropdown", "Platforms", options = listOf("Android", "iOS", "Web"), multiple = true),
            FormField("checkboxes", "Checks", options = listOf("Searched", "Will fix")),
            FormField("input", "Left empty"),
            FormField("markdown", value = "Sent from the app.", inIssue = true),
        )
        val answers = listOf(
            FormAnswer(), FormAnswer(text = " 2.1 "), FormAnswer(text = "./gradlew build\nFAILED"), FormAnswer(text = "1. Open it"),
            FormAnswer(picked = setOf(2, 0)), FormAnswer(picked = setOf(0)), FormAnswer(), FormAnswer(),
        )

        assertThat(issueFormBody(fields, answers)).isEqualTo(
            """
                ### Version

                2.1

                ### Logs

                ```shell
                ./gradlew build
                FAILED
                ```

                ### Steps

                1. Open it

                ### Platforms

                Android, Web

                ### Checks

                - [X] Searched
                - [ ] Will fix

                ### Left empty

                _No response_

                Sent from the app.
            """.trimIndent(),
        )
    }

    @Test
    fun an_unanswered_code_field_says_no_response_not_an_empty_block() {
        val body = issueFormBody(listOf(FormField("textarea", "Logs", render = "shell")), listOf(FormAnswer()))

        assertThat(body).isEqualTo("### Logs\n\n_No response_")
    }

    @Test
    fun labels_written_on_one_line_are_split_by_commas() {
        val form = parseIssueForm("bug.yaml", "name: Bug\nlabels: bug, needs triage ,\nbody:\n- type: input\n  attributes:\n    label: Version\n")

        assertThat(form?.labels).containsExactly("bug", "needs triage").inOrder()
        assertThat(form?.title).isEmpty()
        assertThat(form?.about).isNull()
    }

    @Test
    fun what_is_no_form_gives_no_template() {
        // GitHub's config.yml, a form without a name or fields, and YAML that doesn't read.
        assertThat(parseIssueForm("config.yml", "blank_issues_enabled: false\ncontact_links: []\n")).isNull()
        assertThat(parseIssueForm("a.yml", "name: Nothing to fill\nbody: []\n")).isNull()
        assertThat(parseIssueForm("b.yml", "body:\n- type: input\n  attributes:\n    label: Version\n")).isNull()
        assertThat(parseIssueForm("c.yml", "name: [unclosed\n")).isNull()
        assertThat(parseIssueForm("d.yml", "- just\n- a list\n")).isNull()
    }

    @Test
    fun a_form_s_own_words_meant_for_the_issue_are_kept() {
        val text = issueFormText(listOf(FormField("markdown", value = "Filed from the app.\n", inIssue = true), FormField("input", label = "Version", value = "1.0")))

        assertThat(text).isEqualTo("Filed from the app.\n\n### Version\n\n1.0\n")
    }

    @Test
    fun a_config_says_whether_issues_may_start_blank_and_where_else_to_go() {
        // facebook/react's `.github/ISSUE_TEMPLATE/config.yml`, read on 2026-10-25.
        val config = """
            blank_issues_enabled: false
            contact_links:
                - name: 📃 Documentation Issue
                  url: https://github.com/reactjs/react.dev/issues/new/choose
                  about: This issue tracker is not for documentation issues. Please file documentation issues here.
                - name: 🤔 Questions and Help
                  url: https://reactjs.org/community/support.html
                  about: This issue tracker is not for support questions. Please refer to the React community's help and discussion forums.
        """.trimIndent()

        val chooser = parseIssueChooser(config)

        assertThat(chooser.blankIssues).isFalse()
        assertThat(chooser.links.map { it.name to it.url }).containsExactly(
            "📃 Documentation Issue" to "https://github.com/reactjs/react.dev/issues/new/choose",
            "🤔 Questions and Help" to "https://reactjs.org/community/support.html",
        ).inOrder()
        assertThat(chooser.links[0].about).startsWith("This issue tracker is not for documentation issues.")
    }

    @Test
    fun a_config_that_says_nothing_allows_blank_issues_and_a_link_without_an_address_is_left_out() {
        assertThat(parseIssueChooser("contact_links:\n  - name: Chat\n  - name: Forum\n    url: https://forum.example\n")).isEqualTo(
            IssueChooser(blankIssues = true, links = listOf(ContactLink("Forum", "https://forum.example"))),
        )
        assertThat(parseIssueChooser("blank_issues_enabled: [nonsense\n")).isEqualTo(IssueChooser())
        assertThat(parseIssueChooser("")).isEqualTo(IssueChooser())
    }
}
