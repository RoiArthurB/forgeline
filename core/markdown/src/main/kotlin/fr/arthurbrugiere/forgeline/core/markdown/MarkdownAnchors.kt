package fr.arthurbrugiere.forgeline.core.markdown

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import java.net.URLDecoder
import java.util.WeakHashMap

class MarkdownScroller(private val scroll: ScrollableState, private val marginPx: Float = 0f) {
    internal var viewport: LayoutCoordinates? = null

    internal suspend fun bringToTop(target: LayoutCoordinates): Boolean {
        val view = viewport?.takeIf { it.isAttached } ?: return false
        if (!target.isAttached) return false
        scroll.animateScrollBy(view.localPositionOf(target, Offset.Zero).y - marginPx)
        return true
    }
}

@Composable
fun rememberMarkdownScroller(scroll: ScrollableState): MarkdownScroller {
    val density = LocalDensity.current
    val margin = WindowInsets.statusBars.getTop(density) + with(density) { HEADING_MARGIN.toPx() }
    return remember(scroll, margin) { MarkdownScroller(scroll, margin) }
}

private val HEADING_MARGIN = 12.dp

fun Modifier.markdownViewport(scroller: MarkdownScroller): Modifier = onPlaced { scroller.viewport = it }

val LocalMarkdownScroller = staticCompositionLocalOf<MarkdownScroller?> { null }

internal class HeadingAnchors {
    val placed = HashMap<String, LayoutCoordinates>()

    fun find(link: String): LayoutCoordinates? {
        val wanted = runCatching { URLDecoder.decode(link.removePrefix("#"), Charsets.UTF_8) }.getOrDefault(link.removePrefix("#")).lowercase()
        return placed[wanted] ?: placed[wanted.removePrefix(USER_CONTENT)]
    }

    private companion object {
        const val USER_CONTENT = "user-content-"
    }
}

internal val LocalHeadingAnchors = staticCompositionLocalOf<HeadingAnchors?> { null }

object HeadingSlugs {
    private val headings = setOf(
        MarkdownElementTypes.ATX_1, MarkdownElementTypes.ATX_2, MarkdownElementTypes.ATX_3,
        MarkdownElementTypes.ATX_4, MarkdownElementTypes.ATX_5, MarkdownElementTypes.ATX_6,
        MarkdownElementTypes.SETEXT_1, MarkdownElementTypes.SETEXT_2,
    )
    private val image = Regex("""!\[[^\]]*]\([^)]*\)""")
    private val link = Regex("""\[([^\]]*)]\([^)]*\)""")
    private val tag = Regex("""<[^>]+>""")
    private val dropped = Regex("""[^\p{L}\p{M}\p{N}\p{Pc} -]""")

    private val cache = WeakHashMap<ASTNode, Map<Int, String>>()

    fun slug(text: String): String = text
        .replace(image, "")
        .replace(link, "$1")
        .replace(tag, "")
        .trim()
        .lowercase()
        .replace(dropped, "")
        .replace(' ', '-')

    fun of(content: String, root: ASTNode): Map<Int, String> {
        val seen = HashMap<String, Int>()
        val slugs = LinkedHashMap<Int, String>()
        fun visit(node: ASTNode) {
            if (node.type in headings) {
                val base = slug(headingText(content, node))
                val count = seen[base]
                seen[base] = (count ?: 0) + 1
                slugs[node.startOffset] = if (count == null) base else "$base-$count"
                return
            }
            node.children.forEach(::visit)
        }
        visit(root)
        return slugs
    }

    internal fun slugOf(content: String, node: ASTNode): String? {
        val root = generateSequence(node) { it.parent }.last()
        val slugs = synchronized(cache) { cache.getOrPut(root) { of(content, root) } }
        return slugs[node.startOffset]?.takeIf { it.isNotEmpty() }
    }

    private fun headingText(content: String, node: ASTNode): String {
        val text = node.children.firstOrNull { it.type == MarkdownTokenTypes.ATX_CONTENT || it.type == MarkdownTokenTypes.SETEXT_CONTENT } ?: return ""
        return content.substring(text.startOffset, text.endOffset).trim().trimEnd('#').trim()
    }
}
