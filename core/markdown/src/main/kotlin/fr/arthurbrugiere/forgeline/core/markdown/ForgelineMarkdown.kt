package fr.arthurbrugiere.forgeline.core.markdown

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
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
import com.mikepenz.markdown.compose.elements.MarkdownImage
import com.mikepenz.markdown.compose.elements.MarkdownInlineImage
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
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode

/**
 * Shows a picture of the text on its own, larger, given its address and what it is said to show. Null where nothing
 * can (a preview, a test): pictures are then only looked at.
 */
val LocalOpenPicture = compositionLocalOf<((url: String, description: String?) -> Unit)?> { null }

/**
 * Whether the picture at an address may be loaded. Asking for one tells its site who reads the text, and when: a
 * README's badges, a comment's pictures, anyone's to point at their own server. The app can keep to the forges' own;
 * every picture loads where nothing says.
 */
val LocalPictureAllowed = staticCompositionLocalOf<(url: String) -> Boolean> { { true } }

/** What a tap on a picture is said to do, to screen readers. */
val LocalOpenPictureLabel = compositionLocalOf<String?> { null }

/** What the button on a code block that copies it is called; null leaves code blocks without one. */
val LocalCopyCodeLabel = compositionLocalOf<String?> { null }

const val MARKDOWN_COPY_CODE_TAG = "markdown-copy-code"

/** Marks the pictures of a text that open larger when tapped. */
const val MARKDOWN_PICTURE_TAG = "markdown-picture"

private val linkTypes = setOf(MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK)

private fun ASTNode.isInLink(): Boolean = generateSequence(parent) { it.parent }.any { it.type in linkTypes }

/** The text the Markdown on screen was parsed from: a picture's own link is read from it. */
private val LocalMarkdownSource = staticCompositionLocalOf<String?> { null }

private fun ASTNode.pictures(): Sequence<ASTNode> =
    if (type == MarkdownElementTypes.IMAGE) sequenceOf(this) else children.asSequence().flatMap { it.pictures() }

/**
 * A picture that opens larger when tapped. One set in a link (a badge, a logo leading to a site) keeps the link's
 * tap: the link is what its author meant it for.
 */
@Composable
private fun TappablePicture(url: String?, description: String?, picture: @Composable () -> Unit) {
    val open = LocalOpenPicture.current
    if (open == null || url == null) {
        picture()
    } else {
        Box(Modifier.testTag(MARKDOWN_PICTURE_TAG).clickable(onClickLabel = LocalOpenPictureLabel.current, role = Role.Image) { open(url, description) }) { picture() }
    }
}

/** A picture standing on its own: the model holds the text and the picture's own node. */
@Composable
private fun BlockPicture(model: MarkdownComponentModel) {
    val handler = LocalReferenceLinkHandler.current
    val link = remember(model.node, model.content) { model.node.resolveImageLink(model.content, handler) }
    val description = remember(model.node, model.content) { model.node.resolveImageAlt(model.content) }
    // Not loaded, and left out as a picture that fails to load is.
    if (link != null && !LocalPictureAllowed.current(link)) return
    TappablePicture(link.takeUnless { model.node.isInLink() }, description) { MarkdownImage(model.content, model.node) }
}

/**
 * A picture in a line of text: the model holds its address and the node of the whole line, not the picture's. The
 * line's pictures at that address are this one; it opens unless one of them is in a link (a logo beside a row of
 * badges opens, the badges keep their links). Where the address can't be matched, it opens only when no picture of
 * the line is a link.
 */
@Composable
private fun InlinePicture(model: MarkdownComponentModel) {
    // Not loaded: a picture in a line of text (most are, alone in their paragraph too) keeps only its badge-high place.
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

/** Parses Markdown into a renderable state. Call off the main thread for large documents. */
fun parseForgeMarkdown(markdown: String): State = parseMarkdown(markdown)

/**
 * Renders parsed Markdown with the app theme, Coil images and highlighted code. Link taps go to
 * [onLinkClick] so the app decides what opens in-app and what goes to a Custom Tab.
 */
@Composable
fun ForgelineMarkdown(
    state: State,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    /**
     * Whether its words can be selected with a long press, to copy a part of them: a README or a file, read on its
     * own. A comment's long press opens its menu instead, which offers the same.
     */
    selectable: Boolean = false,
) {
    val uriHandler = remember(onLinkClick) {
        object : UriHandler {
            override fun openUri(uri: String) = onLinkClick(uri)
        }
    }
    CompositionLocalProvider(LocalUriHandler provides uriHandler, LocalMarkdownSource provides (state as? State.Success)?.content) {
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
        // Code sits on the soft surface; links are ember, in the text face's medium weight (it has no bold).
        colors = markdownColor(
            text = soft.ink,
            codeBackground = soft.surface,
            inlineCodeBackground = soft.surface,
            dividerColor = soft.track.copy(alpha = soft.track.alpha * 2),
            tableBackground = soft.surface.copy(alpha = 0.5f),
        ),
        // Material headline/title scale: the default H1 uses display sizes, too big on a phone.
        typography = markdownTypography(
            h1 = type.headlineMedium,
            h2 = type.headlineSmall,
            h3 = type.titleLarge,
            h4 = type.titleMedium,
            h5 = type.titleSmall,
            h6 = type.labelLarge,
            code = type.bodySmall.copy(fontFamily = FontFamily.Monospace),
            textLink = TextLinkStyles(
                // Told by its color and its line, in the weight of the words around it: Geist has no Medium, which was faked.
                style = SpanStyle(color = soft.accent, textDecoration = TextDecoration.Underline),
            ),
        ),
        imageTransformer = ForgelineImageTransformer,
        components = markdownComponents(
            codeBlock = { MarkdownCodeBlock(it.content, it.node, it.typography.code) { code, language, style -> HighlightedCode(code, language, style) } },
            codeFence = { MarkdownCodeFence(it.content, it.node, it.typography.code) { code, language, style -> HighlightedCode(code, language, style) } },
            image = { BlockPicture(it) },
            inlineImage = { InlinePicture(it) },
        ),
    )
}

/**
 * A code block, colored like the file viewer colors code (see [CodeHighlighter]) for the language its fence names and
 * in the code theme (see [currentCodeColors]). Highlighting runs off the main thread; the plain code shows meanwhile.
 */
@Composable
private fun HighlightedCode(code: String, language: String?, style: TextStyle) {
    val colors = currentCodeColors
    val darkTheme = colors.isDark
    val highlighted by produceState(AnnotatedString(code), code, language, darkTheme) {
        value = withContext(Dispatchers.Default) { CodeHighlighter.highlightFence(code, language, darkTheme) }
    }
    MarkdownCodeBackground(
        // The Markdown's own code ground, unless the Code theme setting shows code in the other theme.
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

/**
 * Copies a code block whole, the command a README says to run being the usual reason to: a finger's target at its
 * corner, on the block's own ground so the code under it doesn't show through.
 */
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

/** What a parse depends on: the text, where it lives (its relative links and images resolve there), and the theme. */
internal data class MarkdownCacheKey(val markdown: String, val context: ReadmeContext, val darkTheme: Boolean)

/**
 * Parsed Markdown kept in memory, so a comment that scrolls back into view or a README gone back to shows at once
 * instead of being parsed again behind a placeholder. The ones read longest ago give way first, once there are more
 * than [MAX_ENTRIES] or their text adds up to more than [MAX_CHARS]: a few long READMEs weigh what many comments do.
 */
internal object MarkdownAstCache {
    const val MAX_ENTRIES = 128

    /** About 4 MB of text, which the parsed trees multiply a few times. */
    const val MAX_CHARS = 2_000_000

    private val lock = Any()
    private val lru = LinkedHashMap<MarkdownCacheKey, State>(MAX_ENTRIES, 0.75f, true)
    private var chars = 0

    fun get(key: MarkdownCacheKey): State? = synchronized(lock) { lru[key] }

    fun put(key: MarkdownCacheKey, state: State) = synchronized(lock) {
        // Larger than everything the cache may hold: keeping it would push all the rest out for one document.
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

/**
 * Preprocesses and parses a README off the main thread; null until ready. What was parsed before is returned at
 * once (see [MarkdownAstCache]). [darkTheme] picks `<picture>` variants, so it should follow the app theme rather
 * than the system one.
 */
@Composable
fun rememberReadmeState(markdown: String, context: ReadmeContext, darkTheme: Boolean): State? {
    val key = remember(markdown, context, darkTheme) { MarkdownCacheKey(markdown, context, darkTheme) }
    // Looked up whenever what is shown changes, not only when the screen first appears: a state produced below keeps
    // its last value across such a change, which showed the previous document in place of one already parsed.
    val cached = remember(key) { MarkdownAstCache.get(key) }
    if (cached != null) return cached
    val state by produceState<State?>(initialValue = null, key) {
        val parsed = withContext(Dispatchers.Default) {
            parseForgeMarkdown(ReadmePreprocessor.prepare(markdown, context, darkTheme))
        }
        MarkdownAstCache.put(key, parsed)
        value = parsed
    }
    return state
}
