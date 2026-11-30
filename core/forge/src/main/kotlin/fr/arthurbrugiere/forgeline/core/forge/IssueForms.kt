package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.ContactLink
import fr.arthurbrugiere.forgeline.core.model.FormAnswer
import fr.arthurbrugiere.forgeline.core.model.FormField
import fr.arthurbrugiere.forgeline.core.model.IssueChooser
import fr.arthurbrugiere.forgeline.core.model.IssueTemplate
import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings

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
                else -> field.value?.trim()?.takeIf { it.isNotEmpty() }?.let { append(it).append("\n") }
            }
        }
    }

fun parseIssueForm(key: String, yaml: String): IssueTemplate? {
    val form = runCatching { Load(LoadSettings.builder().build()).loadFromString(yaml) }.getOrNull() as? Map<*, *> ?: return null
    val name = form["name"]?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val body = form["body"] as? List<*> ?: return null
    val fields = body.mapNotNull { element ->
        val field = element as? Map<*, *> ?: return@mapNotNull null
        val type = field["type"]?.toString() ?: return@mapNotNull null
        val attributes = field["attributes"] as? Map<*, *> ?: emptyMap<Any, Any>()
        val validations = field["validations"] as? Map<*, *> ?: emptyMap<Any, Any>()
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
    val labels = when (val said = form["labels"]) {
        is List<*> -> said.mapNotNull { it?.toString() }
        is String -> said.split(',')
        else -> emptyList()
    }.map { it.trim() }.filter { it.isNotEmpty() }
    return IssueTemplate(key, name, form["description"]?.toString()?.trim()?.ifBlank { null }, form["title"]?.toString().orEmpty(), issueFormText(fields), labels, fields)
}

fun startingAnswers(fields: List<FormField>): List<FormAnswer> = fields.map { field ->
    when (field.type) {
        "input", "textarea" -> FormAnswer(text = field.value.orEmpty())
        "dropdown" -> FormAnswer(picked = setOfNotNull(field.default))
        else -> FormAnswer()
    }
}

fun FormField.isAnswered(answer: FormAnswer): Boolean = when (type) {
    "input", "textarea" -> !required || answer.text.isNotBlank()
    "dropdown" -> !required || answer.picked.isNotEmpty()
    "checkboxes" -> answer.picked.containsAll(requiredOptions)
    else -> true
}

fun formIsAnswered(fields: List<FormField>, answers: List<FormAnswer>): Boolean =
    fields.withIndex().all { (index, field) -> field.isAnswered(answers.getOrElse(index) { FormAnswer() }) }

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

const val NO_RESPONSE = "_No response_"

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
