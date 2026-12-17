package fr.arthurbrugiere.forgeline.configchecks

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DesignSystemTest {
    private val screens = Repo.sources(Regex("""^(app|core/ui|core/markdown)/src/main/.*\.kt$""")).toList()

    private fun offenders(pattern: Regex, except: Set<String> = emptySet()) = screens
        .flatMap { file ->
            val path = file.relativeTo(Repo.root).invariantSeparatorsPath
            file.readLines().mapIndexedNotNull { index, line -> "$path:${index + 1}".takeIf { pattern.containsMatchIn(line) } }
        }
        .filterNot { it.substringBeforeLast(':') in except }

    @Test
    fun nothing_pressable_answers_with_material_s_ripple() {
        assertThat(offenders(Regex("""\b(Filled|FilledTonal|Outlined)?Icon(Toggle)?Button\("""))).isEmpty()
    }

    @Test
    fun menus_snackbars_and_buttons_come_from_the_soft_layer_not_material() {
        val rippling = Regex(
            """^import androidx\.compose\.material3\.(DropdownMenu|DropdownMenuItem|TextButton|Button|OutlinedButton|ElevatedButton|FilledTonalButton|""" +
                """FilterChip|AssistChip|InputChip|SuggestionChip|Checkbox|RadioButton|Switch|Tab|LeadingIconTab|NavigationBarItem|NavigationRailItem|""" +
                """FloatingActionButton|ExtendedFloatingActionButton|Card|ElevatedCard|OutlinedCard|Surface|Snackbar)$""",
        )
        val softLayer = setOf(
            "core/ui/src/main/kotlin/fr/arthurbrugiere/forgeline/core/ui/soft/SoftMenu.kt",
            "core/ui/src/main/kotlin/fr/arthurbrugiere/forgeline/core/ui/soft/SoftConfirm.kt",
        )

        assertThat(offenders(rippling, except = softLayer)).isEmpty()
    }

    @Test
    fun the_control_tag_and_tile_corners_come_from_their_tokens() {
        val literal = Regex("""RoundedCornerShape\((5|6|8)\.dp\)""")
        val tokens = setOf("core/ui/src/main/kotlin/fr/arthurbrugiere/forgeline/core/ui/soft/SoftComponents.kt")

        assertThat(offenders(literal, except = tokens)).isEmpty()
    }

    @Test
    fun every_text_takes_its_size_from_the_type_scale() {
        val handSet = Regex("""fontSize\s*=\s*[0-9.]+f?\.sp""")
        val scale = "core/ui/src/main/kotlin/fr/arthurbrugiere/forgeline/core/ui/soft/Soft.kt"
        val reactionGlyphs = setOf(
            "app/src/main/kotlin/fr/arthurbrugiere/forgeline/issue/IssueComment.kt",
            "app/src/main/kotlin/fr/arthurbrugiere/forgeline/ui/Reactions.kt",
        )

        assertThat(offenders(handSet, except = setOf(scale) + reactionGlyphs)).isEmpty()
    }

    @Test
    fun what_a_header_holds_is_drawn_in_the_band_s_palette() {
        val captured = Regex("""(?<![\w.])colors\.""")
        val offenders = screens.flatMap { file ->
            val path = file.relativeTo(Repo.root).invariantSeparatorsPath
            val text = file.readText()
            headerCalls(text).filter { (start, end) -> captured.containsMatchIn(text.substring(start, end)) }
                .map { (start, _) -> "$path:${text.substring(0, start).count { it == '\n' } + 1}" }
        }
        assertThat(offenders).isEmpty()
    }

    @Test
    fun corners_stay_small() {
        val big = Regex("""RoundedCornerShape\((1[3-9]|[2-9][0-9])\.dp\)|RoundedCornerShape\(percent""")
        assertThat(offenders(big)).isEmpty()
    }

    @Test
    fun text_comes_in_geist_s_two_weights() {
        val other = Regex("""FontWeight\.(Thin|ExtraLight|Light|Medium|Bold|ExtraBold|Black)\b""")
        val log = "app/src/main/kotlin/fr/arthurbrugiere/forgeline/actions/Ansi.kt"
        val code = "core/markdown/src/main/kotlin/fr/arthurbrugiere/forgeline/core/markdown/CodeHighlighter.kt"
        assertThat(offenders(other, except = setOf(log, code))).isEmpty()
    }

    private fun headerCalls(text: String): List<Pair<Int, Int>> {
        val calls = mutableListOf<Pair<Int, Int>>()
        var from = 0
        while (true) {
            val start = text.indexOf("SoftHeader(", from).takeIf { it >= 0 } ?: break
            if (text.substring(maxOf(0, start - 4), start).contains("fun ")) { from = start + 1; continue }
            var end = closing(text, start + "SoftHeader".length, '(', ')')
            var next = end
            while (next < text.length && text[next] == ' ') next++
            if (next < text.length && text[next] == '{') end = closing(text, next, '{', '}')
            calls += start to end
            from = end
        }
        return calls
    }

    private fun closing(text: String, open: Int, opening: Char, closingChar: Char): Int {
        var depth = 0
        for (index in open until text.length) {
            when (text[index]) {
                opening -> depth++
                closingChar -> if (--depth == 0) return index + 1
            }
        }
        return text.length
    }

    @Test
    fun the_launcher_icon_and_splash_are_drawn_in_the_band_s_ink_not_the_retired_ember() {
        val res = Repo.root.resolve("app/src/main/res")
        val colors = res.resolve("values/colors.xml").readText()
        assertThat(colors).doesNotContain("9C4221")
        assertThat(colors).contains("""<color name="launcher_ink">#FF16181A</color>""")
        assertThat(res.resolve("mipmap-anydpi/ic_launcher.xml").readText()).contains("@color/launcher_ink")
        assertThat(res.resolve("values/themes.xml").readText()).contains("""<item name="windowSplashScreenBackground">@color/launcher_ink</item>""")
        assertThat(res.resolve("drawable/ic_launcher_foreground.xml").readText()).contains("#FFF5A524")
        assertThat(res.resolve("drawable/ic_launcher_monochrome.xml").readText()).doesNotContain("F5A524")
        val soft = Repo.root.resolve("core/ui/src/main/kotlin/fr/arthurbrugiere/forgeline/core/ui/soft/Soft.kt").readText()
        assertThat(soft).contains("band = Color(0xFF16181A)")
    }
}
