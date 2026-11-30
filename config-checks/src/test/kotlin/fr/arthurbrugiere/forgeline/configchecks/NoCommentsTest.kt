package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.jetbrains.kotlin.lexer.KotlinLexer
import org.jetbrains.kotlin.lexer.KtTokens
import org.junit.Test
import java.io.File

class NoCommentsTest {
    private val advice = "Forgeline keeps no comments. Say it in a name or a type; make the mistake impossible; " +
        "or write a test that fails when it is made again. A fact about a forge goes in that forge's docs/ page."

    private fun found(text: String, extension: String): List<Int> = when (extension) {
        "kt", "kts" -> kotlin(text)
        "xml", "html" -> Regex("""<!--[\s\S]*?-->""").findAll(text).filterNot { credit.containsMatchIn(it.value) }.map { lineAt(text, it.range.first) }.toList()
        "css" -> Regex("""/\*""").findAll(text).map { lineAt(text, it.range.first) }.toList()
        "js" -> matching(text, Regex("""^\s*(//|/\*)"""))
        else -> matching(text, Regex("""^\s*#(?!!)""")) + matching(text, Regex("""^\s*[^\s#"'].*\s#\s(?!v\d+(\.\d+)*$)""")).filter { extension == "yml" }
    }

    private val credit = Regex("Simple Icons|Material Symbols")

    private fun matching(text: String, comment: Regex) = text.lines().mapIndexedNotNull { i, line -> (i + 1).takeIf { comment.containsMatchIn(line) } }

    private fun lineAt(text: String, offset: Int) = text.substring(0, offset).count { it == '\n' } + 1

    private fun kotlin(text: String): List<Int> = buildList {
        val lexer = KotlinLexer()
        lexer.start(text)
        while (lexer.tokenType != null) {
            if (KtTokens.COMMENTS.contains(lexer.tokenType) && lexer.tokenType != KtTokens.SHEBANG_COMMENT) add(lineAt(text, lexer.tokenStart))
            lexer.advance()
        }
    }

    private val checked = setOf("kt", "kts", "xml", "yml", "toml", "properties", "pro", "graphql", "sh", "py", "js", "css", "html")
    private val left = Regex("""(^|/)(src/(test|androidTest|liveTest)/resources|generated|\.idea|\.gradle|\.kotlin)/|^local\.properties$|^gradle/(gradle-daemon-jvm|wrapper/)""")

    @Test
    fun no_file_holds_a_comment() {
        val comments = Repo.root.walkTopDown()
            .onEnter { it.name !in setOf("build", ".gradle", ".git", ".kotlin", ".idea", ".claude") }
            .filter { it.isFile && it.extension in checked }
            .map { it to it.relativeTo(Repo.root).invariantSeparatorsPath }
            .filterNot { (_, path) -> left.containsMatchIn(path) }
            .flatMap { (file: File, path) -> found(file.readText(), file.extension).map { "$path:$it" } }
            .toList()

        assertWithMessage(advice).that(comments).isEmpty()
    }

    @Test
    fun a_comment_is_told_from_what_only_looks_like_one() {
        assertThat(found("val a = \"https://x\" // why\n/** Doc */\nval b = \"\"\"/* no */ \${1 /* yes */}\"\"\"", "kt")).containsExactly(1, 2, 3)
        assertThat(found("val a = \"// no\"\nval b = '\"'\nval c = \"/* no */\"", "kt")).isEmpty()
        assertThat(found("# why\na: b\nuses: x/y@abc # v1.2.3\napi: [1] # why\n  run: echo \"a # b\"", "yml")).containsAtLeast(1, 4)
        assertThat(found("uses: x/y@abc # v1.2.3\n- uses: x/y@abc # v4", "yml")).isEmpty()
        assertThat(found("#!/usr/bin/env bash\nexit 0", "sh")).isEmpty()
        assertThat(found("<a/>\n<!-- why -->", "xml")).containsExactly(2)
        assertThat(found("<!-- Codeberg logo from Simple Icons 16.33.0 -->", "xml")).isEmpty()
    }
}
