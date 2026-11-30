package fr.arthurbrugiere.forgeline.core.ui.soft

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import fr.arthurbrugiere.forgeline.core.model.HeaderStyle
import fr.arthurbrugiere.forgeline.core.ui.R

@Immutable
data class SoftColors(
    val ground: Color,
    val ink: Color,
    val inkMuted: Color,
    val accent: Color,
    val thumb: Color,
    val onThumb: Color,
    val track: Color,
    val surface: Color,
    val raised: Color,
    val hairline: Color,
    val accentSoft: Color,
    val fields: List<Color>,
    val fieldInks: List<Color>,
    val band: Color,
    val isDark: Boolean,
)

val SoftLight = SoftColors(
    ground = Color(0xFFF5F4F6),
    ink = Color(0xFF16181A),
    inkMuted = Color(0xFF606065),
    accent = Color(0xFF8F5600),
    thumb = Color(0xFFF5A524),
    onThumb = Color(0xFF16181A),
    track = Color(0x0F16181A),
    surface = Color(0xFFE8E7EB),
    raised = Color(0xFFFFFFFF),
    hairline = Color(0xFFDCDADF),
    accentSoft = Color(0xFFFCE9C0),
    fields = listOf(Color(0xFFFCE6DE), Color(0xFFE7E4F6), Color(0xFFDDF0E4)),
    fieldInks = listOf(Color(0xFFB42318), Color(0xFF6639BA), Color(0xFF17692E)),
    band = Color(0xFF16181A),
    isDark = false,
)

val SoftDark = SoftColors(
    ground = Color(0xFF111113),
    ink = Color(0xFFEDEDF0),
    inkMuted = Color(0xFF9C9BA3),
    accent = Color(0xFFFFC062),
    thumb = Color(0xFFF5A524),
    onThumb = Color(0xFF16181A),
    track = Color(0x14FFFFFF),
    surface = Color(0xFF1F1F24),
    raised = Color(0xFF1D1D21),
    hairline = Color(0xFF2A2A30),
    accentSoft = Color(0xFF3A2C12),
    fields = listOf(Color(0xFF3A221C), Color(0xFF25233A), Color(0xFF18291F)),
    fieldInks = listOf(Color(0xFFFF8A75), Color(0xFFB79CF0), Color(0xFF5FD38A)),
    band = Color(0xFF24242A),
    isDark = true,
)

fun contrastRatio(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return maxOf(la, lb) / minOf(la, lb)
}

fun readableOn(background: Color): Color =
    if (contrastRatio(Color.Black, background) >= contrastRatio(Color.White, background)) Color.Black else Color.White

fun SoftColors.amoled(): SoftColors =
    copy(ground = Color.Black, surface = Color(0xFF141417), raised = Color(0xFF17171A), hairline = Color(0xFF232327), band = Color(0xFF17171A))

fun SoftColors.withHeader(style: HeaderStyle): SoftColors = when (style) {
    HeaderStyle.INK -> this
    HeaderStyle.BLACK -> copy(band = Color.Black)
    HeaderStyle.WHITE -> copy(band = if (isDark) Color(0xFFEDEDF0) else Color.White)
}

val SoftColors.bandNeedsRule: Boolean get() = contrastRatio(band, ground) < 1.12f

val SoftColors.bandIsDark: Boolean get() = band.luminance() < 0.3f

fun SoftColors.onBand(): SoftColors {
    val dark = bandIsDark
    val base = if (dark) SoftDark else SoftLight
    return base.copy(
        ground = band,
        inkMuted = if (dark) Color(0xFFA6A5AB) else Color(0xFF5E5D63),
        surface = if (dark) Color(0xFF303037) else Color(0xFFDDDCE1),
        hairline = if (dark) Color(0xFF34343B) else Color(0xFFD3D1D7),
        raised = raised,
        band = band,
    )
}

val Geist = FontFamily(
    Font(R.font.geist_regular, FontWeight.Normal),
    Font(R.font.geist_semibold, FontWeight.SemiBold),
)

private fun geist(size: Float, line: Float, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f, tabular: Boolean = false) =
    TextStyle(
        fontFamily = Geist,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = line.sp,
        letterSpacing = tracking.em,
        fontFeatureSettings = if (tabular) "tnum" else null,
    )

@Immutable
data class SoftType(
    val title: TextStyle = geist(28f, 32f, FontWeight.SemiBold, tracking = -0.03f),
    val detailTitle: TextStyle = geist(24f, 29f, FontWeight.SemiBold, tracking = -0.02f),
    val hero: TextStyle = geist(22f, 27f, FontWeight.SemiBold, tracking = -0.02f),
    val version: TextStyle = geist(20f, 24f, FontWeight.SemiBold, tracking = -0.02f),
    val section: TextStyle = geist(14f, 18f, FontWeight.SemiBold),
    val name: TextStyle = geist(16f, 21f, FontWeight.SemiBold, tracking = -0.005f),
    val figure: TextStyle = geist(13f, 18f, FontWeight.SemiBold, tabular = true),
    val control: TextStyle = geist(14f, 20f, FontWeight.SemiBold),
    val body: TextStyle = geist(15f, 22f),
    val secondary: TextStyle = geist(13.5f, 19f),
    val meta: TextStyle = geist(12f, 16f, tabular = true),
    val label: TextStyle = geist(12.5f, 17f, FontWeight.SemiBold),
    val lead: TextStyle = geist(15f, 22f),
    val rowTitle: TextStyle = geist(15f, 20f),
    val tag: TextStyle = geist(11.5f, 16f, FontWeight.SemiBold),
    val code: TextStyle = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 20.sp),
    val codeDense: TextStyle = code.copy(fontSize = 12.sp, lineHeight = 18.sp),
    val gutter: TextStyle = code.copy(fontSize = 11.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum"),
)

fun SoftType.inFamily(family: FontFamily): SoftType {
    fun TextStyle.inIt() = copy(fontFamily = family)
    return copy(
        title = title.inIt(), detailTitle = detailTitle.inIt(), hero = hero.inIt(), version = version.inIt(),
        section = section.inIt(), name = name.inIt(), figure = figure.inIt(), control = control.inIt(), body = body.inIt(),
        secondary = secondary.inIt(), meta = meta.inIt(), label = label.inIt(), lead = lead.inIt(), rowTitle = rowTitle.inIt(),
        tag = tag.inIt(),
    )
}

val LocalSoftColors = staticCompositionLocalOf { SoftLight }
val LocalSoftType = staticCompositionLocalOf { SoftType() }

@Composable
fun SoftTheme(colors: SoftColors, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalSoftColors provides colors,
        LocalContentColor provides colors.ink,
        LocalIndication provides SoftIndication(colors.track),
        content = content,
    )
}

object Soft {
    val colors: SoftColors
        @Composable @ReadOnlyComposable
        get() = LocalSoftColors.current
    val type: SoftType
        @Composable @ReadOnlyComposable
        get() = LocalSoftType.current
}
