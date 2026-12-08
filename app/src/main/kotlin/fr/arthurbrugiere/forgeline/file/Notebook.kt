package fr.arthurbrugiere.forgeline.file

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

data class Notebook(val language: String?, val cells: List<NotebookCell>)

sealed interface NotebookCell {
    data class Markdown(val text: String) : NotebookCell

    data class Code(val source: String, val executionCount: Int?, val outputs: List<NotebookOutput>) : NotebookCell

    data class Raw(val text: String) : NotebookCell
}

sealed interface NotebookOutput {
    data class Text(val text: String, val isError: Boolean = false) : NotebookOutput

    data class Markdown(val text: String) : NotebookOutput

    data class Picture(val mime: String, val base64: String) : NotebookOutput {
        val bytes: ByteArray? by lazy {
            try {
                java.util.Base64.getDecoder().decode(base64).takeIf { it.isNotEmpty() }
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
}

object Notebooks {
    private val json = Json { ignoreUnknownKeys = true }
    private val ansi = Regex("""\u001B\[[0-9;?]*[A-Za-z]""")
    private val pictureTypes = listOf("image/png", "image/jpeg", "image/gif", "image/webp")

    fun isNotebook(path: String): Boolean = path.endsWith(".ipynb", ignoreCase = true)

    fun parse(text: String): Notebook? {
        val root = try {
            json.parseToJsonElement(text) as? JsonObject
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } ?: return null
        val cells = root["cells"] as? JsonArray ?: return null
        val metadata = root["metadata"] as? JsonObject
        val language = (metadata?.get("language_info") as? JsonObject)?.string("name")
            ?: (metadata?.get("kernelspec") as? JsonObject)?.string("language")
        return Notebook(language, cells.mapNotNull { (it as? JsonObject)?.cell() })
    }

    private fun JsonObject.cell(): NotebookCell? {
        val source = multiline("source")
        return when (string("cell_type")) {
            "markdown" -> NotebookCell.Markdown(source)
            "code" -> NotebookCell.Code(source, (get("execution_count") as? JsonPrimitive)?.intOrNull, (get("outputs") as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.output() })
            "raw" -> NotebookCell.Raw(source)
            else -> null
        }
    }

    private fun JsonObject.output(): NotebookOutput? = when (string("output_type")) {
        "stream" -> NotebookOutput.Text(multiline("text").withoutAnsi(), isError = string("name") == "stderr")
        "execute_result", "display_data" -> (get("data") as? JsonObject)?.richest()
        "error" -> {
            val trace = (get("traceback") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
            val text = trace.joinToString("\n").ifBlank { "${string("ename").orEmpty()}: ${string("evalue").orEmpty()}" }
            NotebookOutput.Text(text.withoutAnsi(), isError = true)
        }
        else -> null
    }

    private fun JsonObject.richest(): NotebookOutput? {
        pictureTypes.firstNotNullOfOrNull { type -> multiline(type).takeIf { it.isNotBlank() }?.let { NotebookOutput.Picture(type, it.filterNot(Char::isWhitespace)) } }?.let { return it }
        multiline("text/markdown").takeIf { it.isNotBlank() }?.let { return NotebookOutput.Markdown(it) }
        return multiline("text/plain").takeIf { it.isNotEmpty() }?.let { NotebookOutput.Text(it.withoutAnsi()) }
    }

    private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.multiline(key: String): String = when (val value: JsonElement? = get(key)) {
        is JsonArray -> value.joinToString("") { (it as? JsonPrimitive)?.content.orEmpty() }
        is JsonPrimitive -> if (value.isString) value.content else ""
        else -> ""
    }

    private fun String.withoutAnsi(): String = replace(ansi, "")
}
