package fr.arthurbrugiere.forgeline.core.markdown

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.compose.LocalMarkdownColors
import com.mikepenz.markdown.compose.LocalMarkdownDimens
import com.mikepenz.markdown.compose.LocalMarkdownPadding
import com.mikepenz.markdown.compose.LocalReferenceLinkHandler
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownCodeBackground
import com.mikepenz.markdown.compose.elements.MarkdownCodeBlock
import com.mikepenz.markdown.compose.elements.MarkdownCodeFence
import com.mikepenz.markdown.compose.elements.MarkdownHeader
import com.mikepenz.markdown.compose.elements.MarkdownImage
import com.mikepenz.markdown.compose.elements.MarkdownInlineImage
import com.mikepenz.markdown.compose.elements.MarkdownTable
import com.mikepenz.markdown.compose.elements.MarkdownTableHeader
import com.mikepenz.markdown.compose.elements.MarkdownTableRow
import com.mikepenz.markdown.compose.elements.material.MarkdownBasicText
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.State
import com.mikepenz.markdown.model.parseMarkdown
import com.mikepenz.markdown.utils.resolveImageAlt
import com.mikepenz.markdown.utils.resolveImageLink
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.intellij.markdown.IElementType
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode

val LocalOpenPicture = compositionLocalOf<((url: String, description: String?) -> Unit)?> { null }

val LocalPictureAllowed = staticCompositionLocalOf<(url: String) -> Boolean> { { true } }

val LocalOpenPictureLabel = compositionLocalOf<String?> { null }

val LocalCopyCodeLabel = compositionLocalOf<String?> { null }

const val MARKDOWN_COPY_CODE_TAG = "markdown-copy-code"

const val MARKDOWN_DETAILS_TAG = "markdown-details"

data class DetailsLabels(val untitled: String, val expanded: String, val collapsed: String)

val LocalDetailsLabels = staticCompositionLocalOf { DetailsLabels("Details", "Expanded", "Collapsed") }

const val MARKDOWN_PICTURE_TAG = "markdown-picture"

private val linkTypes = setOf(MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK)

private fun ASTNode.isInLink(): Boolean = generateSequence(parent) { it.parent }.any { it.type in linkTypes }

private val LocalMarkdownSource = staticCompositionLocalOf<String?> { null }

private fun ASTNode.pictures(): Sequence<ASTNode> =
    if (type == MarkdownElementTypes.IMAGE) sequenceOf(this) else children.asSequence().flatMap { it.pictures() }

@Composable
private fun TappablePicture(url: String?, description: String?, picture: @Composable () -> Unit) {
    val open = LocalOpenPicture.current
    if (open == null || url == null) {
        picture()
    } else {
        Box(Modifier.testTag(MARKDOWN_PICTURE_TAG).clickable(onClickLabel = LocalOpenPictureLabel.current, role = Role.Image) { open(url, description) }) { picture() }
    }
}

@Composable
private fun BlockPicture(model: MarkdownComponentModel) {
    val handler = LocalReferenceLinkHandler.current
    val link = remember(model.node, model.content) { model.node.resolveImageLink(model.content, handler) }
    val description = remember(model.node, model.content) { model.node.resolveImageAlt(model.content) }
    if (link != null && !LocalPictureAllowed.current(link)) return
    TappablePicture(link.takeUnless { model.node.isInLink() }, description) { MarkdownImage(model.content, model.node) }
}

@Composable
private fun InlinePicture(model: MarkdownComponentModel) {
    if (!LocalPictureAllowed.current(model.content)) return
    val source = LocalMarkdownSource.current
    val handler = LocalReferenceLinkHandler.current
    val free = remember(model.node, model.content, source) {
        val pictures = model.node.pictures().toList()
        val same = source?.let { text -> pictures.filter { it.resolveImageLink(text, handler) == model.content } }.orEmpty()
        when {
            model.node.isInLink() -> false
            same.isNotEmpty() -> same.none { it.isInLink() }
            else -> pictures.none { it.isInLink() }
        }
    }
    TappablePicture(model.content.takeIf { free }, description = null) { MarkdownInlineImage(model.content, model.node) }
}

fun parseForgeMarkdown(markdown: String): State = parseMarkdown(markdown)

@Composable
fun ForgelineMarkdown(
    state: State,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    selectable: Boolean = false,
) {
    val anchors = remember(state) { HeadingAnchors() }
    val scroller = LocalMarkdownScroller.current
    val scope = rememberCoroutineScope()
    val uriHandler = remember(onLinkClick, anchors, scroller, scope) {
        object : UriHandler {
            override fun openUri(uri: String) {
                val heading = if (uri.startsWith("#") && scroller != null) anchors.find(uri) else null
                if (heading == null) onLinkClick(uri) else scope.launch { scroller?.bringToTop(heading) }
            }
        }
    }
    CompositionLocalProvider(
        LocalUriHandler provides uriHandler,
        LocalMarkdownSource provides (state as? State.Success)?.content,
        LocalHeadingAnchors provides anchors.takeIf { scroller != null },
    ) {
        if (selectable) SelectionContainer { Rendered(state, modifier) } else Rendered(state, modifier)
    }
}

@Composable
private fun Rendered(state: State, modifier: Modifier) {
    val type = MaterialTheme.typography
    val soft = Soft.colors
    Markdown(
        state = state,
        modifier = modifier,
        colors = markdownColor(
            text = soft.ink,
            codeBackground = soft.surface,
            inlineCodeBackground = soft.surface,
            dividerColor = soft.track.copy(alpha = soft.track.alpha * 2),
            tableBackground = soft.surface.copy(alpha = 0.5f),
        ),
        typography = markdownTypography(
            h1 = type.headlineMedium,
            h2 = type.headlineSmall,
            h3 = type.titleLarge,
            h4 = type.titleMedium,
            h5 = type.titleSmall,
            h6 = type.labelLarge,
            code = type.bodySmall.copy(fontFamily = FontFamily.Monospace),
            textLink = TextLinkStyles(
                style = SpanStyle(color = soft.accent, textDecoration = TextDecoration.Underline),
            ),
        ),
        imageTransformer = ForgelineImageTransformer,
        components = markdownComponents(
            codeBlock = { MarkdownCodeBlock(it.content, it.node, it.typography.code) { code, language, style -> HighlightedCode(code, language, style) } },
            codeFence = { model ->
                val details = remember(model.node, model.content) { model.node.foldedDetails(model.content) }
                if (details != null) {
                    Details(details)
                } else {
                    MarkdownCodeFence(model.content, model.node, model.typography.code) { code, language, style -> HighlightedCode(code, language, style) }
                }
            },
            heading1 = { AnchoredHeading(it, it.typography.h1) },
            heading2 = { AnchoredHeading(it, it.typography.h2) },
            heading3 = { AnchoredHeading(it, it.typography.h3) },
            heading4 = { AnchoredHeading(it, it.typography.h4) },
            heading5 = { AnchoredHeading(it, it.typography.h5) },
            heading6 = { AnchoredHeading(it, it.typography.h6) },
            setextHeading1 = { AnchoredHeading(it, it.typography.h1, MarkdownTokenTypes.SETEXT_CONTENT) },
            setextHeading2 = { AnchoredHeading(it, it.typography.h2, MarkdownTokenTypes.SETEXT_CONTENT) },
            image = { BlockPicture(it) },
            inlineImage = { InlinePicture(it) },
            table = {
                MarkdownTable(
                    it.content, it.node, it.typography.table,
                    headerBlock = { content, header, width, style -> MarkdownTableHeader(content, header, width, style, maxLines = Int.MAX_VALUE, overflow = TextOverflow.Clip) },
                    rowBlock = { content, row, width, style -> MarkdownTableRow(content, row, width, style, maxLines = Int.MAX_VALUE, overflow = TextOverflow.Clip) },
                )
            },
        ),
    )
}

private fun ASTNode.foldedDetails(content: String): FoldedDetails? {
    val language = children.firstOrNull { it.type == MarkdownTokenTypes.FENCE_LANG }?.getTextInNode(content)?.toString() ?: return null
    val lines = getTextInNode(content).toString().split('\n').drop(1)
    val closed = lines.lastOrNull()?.trim()?.let { it.length >= 3 && it.all { char -> char == '`' } } == true
    return ReadmePreprocessor.unfold((if (closed) lines.dropLast(1) else lines).joinToString("\n"), language)
}

@Composable
private fun Details(details: FoldedDetails) {
    val labels = LocalDetailsLabels.current
    var expanded by rememberSaveable(details) { mutableStateOf(details.open) }
    val soft = Soft.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag(MARKDOWN_DETAILS_TAG)) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = if (expanded) labels.expanded else labels.collapsed },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = soft.inkMuted,
                modifier = Modifier.rotate(if (expanded) 90f else 0f),
            )
            Text(
                details.summary.ifBlank { labels.untitled },
                style = MaterialTheme.typography.titleSmall,
                color = soft.ink,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        if (expanded && details.body.isNotBlank()) {
            val state = remember(details.body) { parseForgeMarkdown(details.body) }
            CompositionLocalProvider(LocalMarkdownSource provides details.body) {
                Rendered(state, Modifier.fillMaxWidth().padding(start = 28.dp))
            }
        }
    }
}

@Composable
private fun AnchoredHeading(model: MarkdownComponentModel, style: TextStyle, contentType: IElementType = MarkdownTokenTypes.ATX_CONTENT) {
    val anchors = LocalHeadingAnchors.current
    val slug = if (anchors == null) null else remember(model.node, model.content) { HeadingSlugs.slugOf(model.content, model.node) }
    Box(if (anchors != null && slug != null) Modifier.onPlaced { anchors.placed[slug] = it } else Modifier) {
        MarkdownHeader(model.content, model.node, style, contentChildType = contentType)
    }
}

@Composable
private fun HighlightedCode(code: String, language: String?, style: TextStyle) {
    val colors = currentCodeColors
    val darkTheme = colors.isDark
    val highlighted by produceState(AnnotatedString(code), code, language, darkTheme) {
        value = withContext(Dispatchers.Default) { CodeHighlighter.highlightFence(code, language, darkTheme) }
    }
    MarkdownCodeBackground(
        color = if (colors == Soft.colors) LocalMarkdownColors.current.codeBackground else colors.surface,
        shape = RoundedCornerShape(LocalMarkdownDimens.current.codeBackgroundCornerSize),
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        language = language,
        code = code,
    ) {
        Box {
            MarkdownBasicText(
                text = highlighted,
                style = style,
                color = colors.ink,
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(LocalMarkdownPadding.current.codeBlock),
            )
            LocalCopyCodeLabel.current?.let { label -> CopyCode(code, label, Modifier.align(Alignment.TopEnd)) }
        }
    }
}

@Composable
private fun CopyCode(code: String, label: String, modifier: Modifier = Modifier) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val colors = currentCodeColors
    SoftIconButton(
        onClick = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(label, code))) } },
        modifier = modifier.testTag(MARKDOWN_COPY_CODE_TAG),
    ) {
        Icon(
            Icons.Outlined.ContentCopy,
            contentDescription = label,
            tint = colors.inkMuted,
            modifier = Modifier.background(colors.surface.copy(alpha = 0.9f), CircleShape).padding(6.dp).size(16.dp),
        )
    }
}

internal data class MarkdownCacheKey(val markdown: String, val context: ReadmeContext, val darkTheme: Boolean)

internal object MarkdownAstCache {
    const val MAX_ENTRIES = 128

    const val MAX_CHARS = 2_000_000

    private val lock = Any()
    private val lru = LinkedHashMap<MarkdownCacheKey, State>(MAX_ENTRIES, 0.75f, true)
    private var chars = 0

    fun get(key: MarkdownCacheKey): State? = synchronized(lock) { lru[key] }

    fun put(key: MarkdownCacheKey, state: State) = synchronized(lock) {
        if (key.markdown.length > MAX_CHARS) return@synchronized
        if (lru.put(key, state) == null) chars += key.markdown.length
        val eldest = lru.entries.iterator()
        while ((lru.size > MAX_ENTRIES || chars > MAX_CHARS) && eldest.hasNext()) {
            chars -= eldest.next().key.markdown.length
            eldest.remove()
        }
    }

    fun clear() = synchronized(lock) {
        lru.clear()
        chars = 0
    }
}

@Composable
fun rememberReadmeState(markdown: String, context: ReadmeContext, darkTheme: Boolean): State? {
    val key = remember(markdown, context, darkTheme) { MarkdownCacheKey(markdown, context, darkTheme) }
    val cached = remember(key) { MarkdownAstCache.get(key) }
    if (cached != null) return cached
    val state by produceState<State?>(initialValue = null, key) {
        val parsed = withContext(Dispatchers.Default) {
            val prepared = traced(TraceSections.README_PREPARE) { ReadmePreprocessor.prepare(markdown, context, darkTheme) }
            traced(TraceSections.MARKDOWN_PARSE) { parseForgeMarkdown(prepared) }
        }
        MarkdownAstCache.put(key, parsed)
        value = parsed
    }
    return state
}
