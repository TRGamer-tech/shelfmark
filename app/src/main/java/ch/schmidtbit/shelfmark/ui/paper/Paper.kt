package ch.schmidtbit.shelfmark.ui.paper

import androidx.annotation.DrawableRes
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.components.LocalOnWall
import ch.schmidtbit.shelfmark.ui.components.mix
import ch.schmidtbit.shelfmark.ui.theme.LocalShelfColors
import ch.schmidtbit.shelfmark.ui.theme.Sans
import ch.schmidtbit.shelfmark.ui.theme.Serif
import ch.schmidtbit.shelfmark.ui.theme.ThemePresets

// The pages are things out of a library: papers on a desk and furniture in front of the wall, and no
// bar anywhere (see tools/render/reference/PAGES.md, which also has the pictures). This file is about
// light and ink: whether it is day or night, what papers and inks look like then, the colour of the
// binding, and the hands and machines that write. The website has the same parts under the same names.
// All measures are dp on a screen 360 wide.

// ---- day and night ----

/** Whether the pieces and the inks of the night are used: with a dark theme they are, by the same rule as the wood of the shelves. */
@Composable
@ReadOnlyComposable
fun byNight(): Boolean = LocalShelfColors.current.dark

// ---- papers ----

/** The grey pictures a paper is made of. They get multiplied with its colour and close on every side after 360 by 400 dp. */
enum class Texture(@param:DrawableRes internal val picture: Int) {
    /** Fibres, for slips and cards. */
    FINE(R.drawable.lib_paper_fine),

    /** The same with the back of the page shining through, for pages of books. */
    BOOK(R.drawable.lib_paper_book),

    /** The brown card that pockets are folded from. */
    ROUGH(R.drawable.lib_paper_rough),
}

/** The papers there are, their colour by day and at night under a lamp, and how round their corners are. */
enum class Paper(val day: Color, val night: Color, val texture: Texture, val corner: Dp) {
    WHITE(Color(0xFFF9F6EE), Color(0xFFD4C199), Texture.FINE, 2.dp),
    BOOK(Color(0xFFF5EEDC), Color(0xFFD0BB8D), Texture.BOOK, 2.dp),
    CARD(Color(0xFFF3E8CE), Color(0xFFCFB684), Texture.FINE, 9.dp),
    MANILA(Color(0xFFDEBE8A), Color(0xFFBD9559), Texture.ROUGH, 2.dp),
    ;

    fun colour(night: Boolean): Color = if (night) this.night else day
}

// ---- inks ----

/** The inks of a page. Each is dark enough on every paper it is used on, by day and at night, when the paper is darker. */
@Immutable
class Inks internal constructor(
    /** Print. */
    val ink: Color,
    /** A second line. */
    val soft: Color,
    /** Small headings and labels. */
    val faint: Color,
    /** Headings and icons on cards. */
    val cardHead: Color,
    /** Written with a pen, and the same a year ago. */
    val hand: Color,
    val handOld: Color,
    /** Words to tap, and things to mind. */
    val red: Color,
    /** Circles, ticks and underlines. A pencil lets some of the paper through. */
    val pencil: Color,
    /** Titles of printed forms. */
    val green: Color,
    /** Rubber stamps. */
    val stamp: Color,
    val stampRed: Color,
    val stampBlue: Color,
    /** Notes in pencil. */
    val lead: Color,
    /** What is written on the wood itself, and the edge that makes it look pressed in. */
    val onWood: Color,
    val woodEdge: Edge,
) {
    /** The lines of ruled paper, and the one in red that something new begins under. */
    val rule: Color = Color(74, 110, 150)
    val ruleRed: Color = Color(190, 70, 58)
}

/** An edge of something pressed in: its shape once more under it, [dy] dp further down (or up, below zero), in [colour]. */
@Immutable
data class Edge(val dy: Float, val colour: Color)

internal val DayInks = Inks(
    ink = Color(0xFF241C16), soft = Color(0xFF54463A), faint = Color(0xFF75604B), cardHead = Color(0xFF8A5A3C),
    hand = Color(0xFF1F3566), handOld = Color(0xFF59657E),
    red = Color(0xFFA5341F), pencil = Color(0xFFC0352A).copy(alpha = 0.85f), green = Color(0xFF1C5A4B),
    stamp = Color(0xFF5A2D86), stampRed = Color(0xFFC0271D), stampBlue = Color(0xFF2F5D9A), lead = Color(0xFF50505A),
    onWood = Color(0xFF4A280C), woodEdge = Edge(0.8f, Color(255, 240, 215).copy(alpha = 0.75f)),
)

internal val NightInks = Inks(
    ink = Color(0xFF241C16), soft = Color(0xFF514438), faint = Color(0xFF544333), cardHead = Color(0xFF623F29),
    hand = Color(0xFF1F3566), handOld = Color(0xFF414655),
    red = Color(0xFF7F2918), pencil = Color(0xFFA32A20).copy(alpha = 0.9f), green = Color(0xFF1B4F41),
    stamp = Color(0xFF5A2D86), stampRed = Color(0xFF891E15), stampBlue = Color(0xFF284773), lead = Color(0xFF48464E),
    onWood = Color(0xFFFFECD2), woodEdge = Edge(-0.7f, Color(30, 12, 4).copy(alpha = 0.75f)),
)

/** The inks of the time of day that is on. */
@Composable
@ReadOnlyComposable
fun inks(): Inks = if (byNight()) NightInks else DayInks

// ---- the binding ----

private val BindingRed = Color(126, 29, 25)
private val BindingGreen = Color(30, 78, 52)
private val BindingNight = Color(28, 44, 92)
private val BindingBlue = Color(24, 72, 124)
private val BindingPlum = Color(76, 38, 104)
private val BindingCoal = Color(54, 52, 58)

private val Bindings: Map<String, Color> = mapOf(
    "ember" to BindingRed, "paper" to BindingRed, "peach" to BindingRed, "cocoa" to BindingRed, "mocha" to BindingRed, "sand" to BindingRed,
    "forest" to BindingGreen, "sage" to BindingGreen,
    "mint" to Color(14, 84, 78),
    "ocean" to Color(16, 78, 88),
    "midnight" to BindingNight, "deepsea" to BindingNight,
    "sky" to BindingBlue, "slate" to BindingBlue,
    "plum" to BindingPlum, "lavender" to BindingPlum,
    "rose" to Color(134, 32, 66),
    "graphite" to BindingCoal,
)

/** An accent whose channels are closer together than this has no hue to speak of. */
private const val GREY = 0.1f

/** The binding for a theme of one's own, in the hue of its [accent], and coal when that is nearly grey. */
internal fun bindingFor(accent: Color): Color {
    val high = maxOf(accent.red, accent.green, accent.blue)
    val range = high - minOf(accent.red, accent.green, accent.blue)
    if (range < GREY) return BindingCoal
    val hue = 60f * when (high) {
        accent.red -> (accent.green - accent.blue) / range + 6f
        accent.green -> (accent.blue - accent.red) / range + 2f
        else -> (accent.red - accent.green) / range + 4f
    }
    return Color.hsl(hue % 360f, 0.6f, 0.27f)
}

/** The binding of the theme that [scheme] was mixed for. A scheme keeps three of the four colours of its theme as they are (see schemeOf). */
internal fun bindingOf(scheme: ColorScheme): Color {
    val theme = ThemePresets.firstOrNull { it.background == scheme.background && it.card == scheme.surfaceContainer && it.accent == scheme.surfaceTint }
    return Bindings[theme?.key] ?: bindingFor(scheme.surfaceTint)
}

/** The colour of leather and ribbon, once it was worked out. On a paper the colours of the theme are not there to ask. */
private val LocalBinding = compositionLocalOf<Color?> { null }

/**
 * What leather and silk make of the binding: some of the light that falls on them comes back without its colour, more by day than under a lamp.
 * [kept] is how much of the colour stays, [shine] what is added to it.
 */
@Immutable
internal class Finish(private val kept: Float, private val shine: Float) {
    fun of(colour: Color) = Color((colour.red * kept + shine).coerceAtMost(1f), (colour.green * kept + shine).coerceAtMost(1f), (colour.blue * kept + shine).coerceAtMost(1f))

    companion object {
        fun leather(night: Boolean) = if (night) Finish(0.534f, 0.070f) else Finish(0.588f, 0.106f)
        fun silk(night: Boolean) = if (night) Finish(0.75f, 0.048f) else Finish(0.835f, 0.080f)
    }
}

/** The colour of the leather and of the ribbon: the binding that goes with the theme. */
@Composable
fun binding(): Color = LocalBinding.current ?: MaterialTheme.colorScheme.let { scheme -> remember(scheme) { bindingOf(scheme) } }

// ---- type ----

private val Garamond = FontFamily(
    Font(R.font.garamond_regular, FontWeight.Normal),
    Font(R.font.garamond_medium, FontWeight.Medium),
    Font(R.font.garamond_semibold, FontWeight.SemiBold),
    Font(R.font.garamond_medium_italic, FontWeight.Medium, FontStyle.Italic),
)
private val Courier = FontFamily(Font(R.font.typed_regular, FontWeight.Normal), Font(R.font.typed_bold, FontWeight.Bold))
private val Caveat = FontFamily(Font(R.font.hand_medium, FontWeight.Medium), Font(R.font.hand_semibold, FontWeight.SemiBold), Font(R.font.hand_bold, FontWeight.Bold))
private val Reenie = FontFamily(Font(R.font.pencil_regular, FontWeight.Normal))

/**
 * A line is as high as it says, with its letters in the middle, as on the website: the first and the last like all others. Compose keeps
 * a first line from being lower than its letters unless it is told to trim it, and one that is higher from being so if it is.
 */
private val HighLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)
private val LowLines = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both, LineHeightStyle.Mode.Tight)

/** Lines are rounded up to whole pixels. A hair less keeps one that already is a whole number from getting one more. */
private const val HAIR = 0.0005f

/**
 * Everything is counted in letters, so that a word that is made smaller keeps its look. The letters stand where they belong and
 * not on whole pixels: many of them are on papers that lie a little askew. In themselves they are [letters] of their size high.
 */
private fun type(family: FontFamily, letters: Float, weight: FontWeight, size: Float, line: Float, spacing: Float, italic: Boolean = false) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
    fontSize = size.sp,
    lineHeight = (line / size - HAIR).em,
    letterSpacing = (spacing / size).em,
    lineHeightStyle = if (line < size * letters) LowLines else HighLines,
    textMotion = TextMotion.Animated,
)

/** Print: what a book or a form says. [line] is how high a line is, [weight] 400, 500 or 600. */
fun Print(size: Float = 17f, line: Float = size * 1.3f, weight: Int = 500, italic: Boolean = false, spacing: Float = 0f): TextStyle =
    type(Garamond, 1.305f, FontWeight(weight), size, line, spacing, italic)

/** What stands on covers, tabs, plates and leather: Playfair. */
fun Cover(size: Float = 16f, line: Float = size * 1.25f, italic: Boolean = false, spacing: Float = 0f): TextStyle =
    type(Serif, 1.333f, FontWeight.Bold, size, line, spacing, italic)

/** What the library fills in, with a typewriter. */
fun Typed(size: Float = 13f, line: Float = size * 1.3f, bold: Boolean = false, spacing: Float = -0.025f * size): TextStyle =
    type(Courier, 1.123f, if (bold) FontWeight.Bold else FontWeight.Normal, size, line, spacing)

/** What the reader writes with a pen. */
fun Hand(size: Float = 21f, line: Float = size * 1.2f, weight: Int = 700): TextStyle = type(Caveat, 1.26f, FontWeight(weight), size, line, 0f)

/** The reader's notes beside a text, in pencil. */
fun Pencil(size: Float = 21f, line: Float = size * 1.05f): TextStyle = type(Reenie, 1f, FontWeight.Normal, size, line, 0f)

/** The smallest print of a form, above a line that is filled in. */
fun Label(size: Float = 9.5f, line: Float = size * 1.26f, bold: Boolean = false, spacing: Float = 0.7f): TextStyle =
    type(Sans, 1.2f, if (bold) FontWeight.Bold else FontWeight.Normal, size, line, spacing)

/** The look of a small heading: spaced capitals. */
val SmallHeadingStyle: TextStyle = Print(11.5f, 14f, weight = 600, spacing = 2f)

/** What is printed in capitals is heard, and looked for, as it is written: [text]. It goes before all other modifiers of the words. */
fun Modifier.saidAs(text: String): Modifier = semantics { this.text = AnnotatedString(text) }

/** A small heading on a paper, over what belongs to it. */
@Composable
fun SmallHeading(text: String, modifier: Modifier = Modifier, colour: Color = inks().faint) {
    Text(text.uppercase(), Modifier.saidAs(text).then(modifier).semantics { heading() }, color = colour, style = SmallHeadingStyle)
}

// ---- plain Material on paper ----

/** The sizes of Material as they are printed. */
private val PaperTypography = Typography(
    displayLarge = Cover(40f, 46f), displayMedium = Cover(34f, 40f), displaySmall = Cover(30f, 36f),
    headlineLarge = Cover(28f, 34f), headlineMedium = Cover(25f, 31f), headlineSmall = Cover(22f, 27f),
    titleLarge = Cover(20f, 25f), titleMedium = Print(17f, 21f, weight = 600), titleSmall = Print(15.5f, 20f, weight = 600),
    bodyLarge = Print(17f, 23f), bodyMedium = Print(15.5f, 20f), bodySmall = Print(13.5f, 17f),
    labelLarge = Print(16f, 20f, weight = 600), labelMedium = Print(13.5f, 17f, weight = 600), labelSmall = Print(12f, 15f, weight = 600),
)

/** The colours of Material in ink on [paper]. */
private fun schemeOnPaper(inks: Inks, paper: Color): ColorScheme = lightColorScheme(
    primary = inks.red, onPrimary = paper, primaryContainer = mix(paper, inks.red, 0.16f), onPrimaryContainer = inks.ink, inversePrimary = paper,
    secondary = inks.cardHead, onSecondary = paper, secondaryContainer = mix(paper, inks.hand, 0.14f), onSecondaryContainer = inks.ink,
    tertiary = inks.stampRed, onTertiary = paper, tertiaryContainer = mix(paper, inks.stampRed, 0.14f), onTertiaryContainer = inks.ink,
    background = paper, onBackground = inks.ink, surface = paper, onSurface = inks.ink,
    surfaceVariant = mix(paper, inks.ink, 0.07f), onSurfaceVariant = inks.soft, surfaceTint = paper,
    inverseSurface = inks.ink, inverseOnSurface = paper,
    error = inks.red, onError = paper, errorContainer = mix(paper, inks.red, 0.14f), onErrorContainer = inks.ink,
    outline = inks.faint, outlineVariant = mix(paper, inks.rule, 0.38f), scrim = Color.Black,
    surfaceBright = paper, surfaceDim = mix(paper, inks.ink, 0.07f),
    surfaceContainerLowest = paper, surfaceContainerLow = mix(paper, inks.ink, 0.02f), surfaceContainer = mix(paper, inks.ink, 0.035f),
    surfaceContainerHigh = mix(paper, inks.ink, 0.06f), surfaceContainerHighest = mix(paper, inks.ink, 0.09f),
)

/**
 * Everything in it lies on [paper]: the plain texts, icons, ripples and fields of Material get the
 * colours of ink and the type of print. So whatever stood on a card before can be read on a paper at once.
 */
@Composable
fun PaperTheme(paper: Paper = Paper.WHITE, content: @Composable () -> Unit) {
    val night = byNight()
    val scheme = remember(night, paper) { schemeOnPaper(if (night) NightInks else DayInks, paper.colour(night)) }
    val binding = binding()
    MaterialTheme(colorScheme = scheme, typography = PaperTypography) {
        // Paper is not the wall: words on it need no label of their own.
        CompositionLocalProvider(LocalBinding provides binding, LocalContentColor provides scheme.onSurface, LocalOnWall provides false, content = content)
    }
}
