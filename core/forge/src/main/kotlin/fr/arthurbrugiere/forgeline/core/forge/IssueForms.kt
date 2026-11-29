package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.ContactLink
import fr.arthurbrugiere.forgeline.core.model.FormAnswer
import fr.arthurbrugiere.forgeline.core.model.FormField
import fr.arthurbrugiere.forgeline.core.model.IssueChooser
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings

/**
 * What an issue form writes, as a description to fill in: under a heading per field, what it asks as a comment, then
 * its options to tick or keep one of, or what it starts with.
 */
fun issueFormText(fields: List<FormField>): String = fields
    .filter { it.inIssue }
    .joinToString("\n") { field ->
        if (field.type == "markdown") return@joinToString field.value.orEmpty().trimEnd() + "\n"
        buildString {
            append("### ").append(field.label.orEmpty().trim()).append("\n\n")
            field.description?.trim()?.takeIf { it.isNotEmpty() }?.let { append("<!-- ").append(it.replace("-->", "→")).append(" -->\n") }
            when (field.type) {
                "checkboxes" -> field.options.forEach { append("- [ ] ").append(it).append("\n") }
                "dropdown" -> field.options.forEach { append("- ").append(it).append("\n") }
                // An empty answer is the blank line under its heading.
                else -> field.value?.trim()?.takeIf { it.isNotEmpty() }?.let { append(it).append("\n") }
            }
        }
    }

/**
 * A GitHub issue form, the file [key] of `.github/ISSUE_TEMPLATE` written in YAML, as a template: its [fields][IssueTemplate.fields]
 * to fill one by one, and as its body what the form writes still unanswered ([issueFormText]); null where [yaml]
 * isn't a form: it doesn't read, or has no name or no fields.
 */
fun parseIssueForm(key: String, yaml: String): IssueTemplate? {
    val form = runCatching { Load(LoadSettings.builder().build()).loadFromString(yaml) }.getOrNull() as? Map<*, *> ?: return null
    val name = form["name"]?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val body = form["body"] as? List<*> ?: return null
    val fields = body.mapNotNull { element ->
        val field = element as? Map<*, *> ?: return@mapNotNull null
        val type = field["type"]?.toString() ?: return@mapNotNull null
        val attributes = field["attributes"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val validations = field["validations"] as? Map<*, *> ?: emptyMap<Any, Any>()
        // A dropdown's options are words, checkboxes' each a label of its own, which may have to be ticked.
        val listed = (attributes["options"] as? List<*>).orEmpty()
        val options = listed.mapNotNull { option -> ((option as? Map<*, *>)?.get("label") ?: option)?.toString() }
        val requiredOptions = listed.withIndex().filter { (it.value as? Map<*, *>)?.get("required") == true }.map { it.index }.toSet()
        FormField(
            type,
            attributes["label"]?.toString(),
            attributes["description"]?.toString(),
            attributes["value"]?.toString(),
            options,
            id = field["id"]?.toString(),
            placeholder = attributes["placeholder"]?.toString(),
            required = validations["required"] == true,
            multiple = attributes["multiple"] == true,
            render = attributes["render"]?.toString()?.trim()?.ifBlank { null },
            default = (attributes["default"] as? Number)?.toInt()?.takeIf { it in options.indices },
            requiredOptions = requiredOptions,
        )
    }
    if (fields.isEmpty()) return null
    // Labels come as a list, or as one line split by commas.
    val labels = when (val said = form["labels"]) {
        is List<*> -> said.mapNotNull { it?.toString() }
        is String -> said.split(',')
        else -> emptyList()
    }.map { it.trim() }.filter { it.isNotEmpty() }
    return IssueTemplate(key, name, form["description"]?.toString()?.trim()?.ifBlank { null }, form["title"]?.toString().orEmpty(), issueFormText(fields), labels, fields)
}

/** What each of [fields] starts answered with: the text a field is given, a dropdown's default choice. */
fun startingAnswers(fields: List<FormField>): List<FormAnswer> = fields.map { field ->
    when (field.type) {
        "input", "textarea" -> FormAnswer(text = field.value.orEmpty())
        "dropdown" -> FormAnswer(picked = setOfNotNull(field.default))
        else -> FormAnswer()
    }
}

/** Whether [answer] gives [field] what it requires: some words, a choice, the boxes that must be ticked. */
fun FormField.isAnswered(answer: FormAnswer): Boolean = when (type) {
    "input", "textarea" -> !required || answer.text.isNotBlank()
    "dropdown" -> !required || answer.picked.isNotEmpty()
    "checkboxes" -> answer.picked.containsAll(requiredOptions)
    else -> true
}

/** Whether every one of [fields] is given what it requires by [answers], which go with them in order. */
fun formIsAnswered(fields: List<FormField>, answers: List<FormAnswer>): Boolean =
    fields.withIndex().all { (index, field) -> field.isAnswered(answers.getOrElse(index) { FormAnswer() }) }

/**
 * The description a filled form writes, as GitHub writes it: each field's label as a heading over its answer
 * (`_No response_` where none was given), a dropdown's choices joined by commas, checkboxes ticked or not, a text
 * area that is code in a code block. A form's own words go in only where it says so.
 */
fun issueFormBody(fields: List<FormField>, answers: List<FormAnswer>): String = fields.withIndex()
    .filter { it.value.inIssue }
    .joinToString("\n\n") { (index, field) ->
        val answer = answers.getOrElse(index) { FormAnswer() }
        if (field.type == "markdown") return@joinToString field.value.orEmpty().trim()
        val said = when (field.type) {
            "checkboxes" -> field.options.withIndex().joinToString("\n") { (place, option) -> "- [${if (place in answer.picked) "X" else " "}] $option" }
            "dropdown" -> answer.picked.sorted().mapNotNull { field.options.getOrNull(it) }.joinToString(", ")
            else -> answer.text.trim().let { text -> if (text.isNotEmpty() && field.render != null) "```${field.render}\n$text\n```" else text }
        }
        "### ${field.label.orEmpty().trim()}\n\n${said.ifEmpty { NO_RESPONSE }}"
    }

/** What GitHub writes under a field left unanswered. */
const val NO_RESPONSE = "_No response_"

/**
 * GitHub's `.github/ISSUE_TEMPLATE/config.yml`: blank issues are allowed unless it says otherwise, and a link without a
 * name or an address is left out. YAML that doesn't read says nothing: everything is allowed.
 */
fun parseIssueChooser(yaml: String): IssueChooser {
    val config = runCatching { Load(LoadSettings.builder().build()).loadFromString(yaml) }.getOrNull() as? Map<*, *> ?: return IssueChooser()
    val links = (config["contact_links"] as? List<*>).orEmpty().mapNotNull { element ->
        val link = element as? Map<*, *> ?: return@mapNotNull null
        val name = link["name"]?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val url = link["url"]?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        ContactLink(name, url, link["about"]?.toString()?.trim()?.ifBlank { null })
    }
    return IssueChooser(blankIssues = config["blank_issues_enabled"] != false, links = links)
}
