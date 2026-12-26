package ch.schmidtbit.shelfmark.ui.paper

import android.graphics.Matrix as NativeMatrix
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ch.schmidtbit.shelfmark.R
import ch.schmidtbit.shelfmark.ui.components.LocalMotion
import ch.schmidtbit.shelfmark.ui.components.nextRating
import ch.schmidtbit.shelfmark.ui.components.ratingFor
import ch.schmidtbit.shelfmark.ui.components.scaledToDp
import ch.schmidtbit.shelfmark.ui.formatRating
import kotlin.math.absoluteValue
import kotlin.math.max
import kotlin.math.roundToInt

// What is drawn on paper by hand, stamped or pressed into it: circles, ticks, tally marks, the pen of
// the reader, rubber stamps, foil, and the cut edge of a book as a measure of how far it is read.

// ---- chance ----

/**
 * Chance that falls the same every time, and on the website too: whatever is drawn by hand gets its
 * wobble from the id of what it belongs to.
 */
class Chance(id: Int) {
    constructor(id: String) : this(id.hashCode())

    private var state = id.toLong().absoluteValue % 2147483646L + 1L

    /** The next number, between 0 and 1. */
    fun next(): Float {
        state = state * 16807L % 2147483647L
        return (state / 2147483647.0).toFloat()
    }
}

// ---- red pencil ----

private fun pathOf(data: String): Path = PathParser().parsePathString(data).toPath()

/** This path, drawn in a box, for a box [x] and [y] times as large whose corner is at [left], [top]. */
private fun Path.placed(x: Float, y: Float, left: Float, top: Float): Path =
    android.graphics.Path(asAndroidPath()).apply { transform(NativeMatrix().apply { setScale(x, y); postTranslate(left, top) }) }.asComposePath()

/** A circle drawn by hand, in a box of 82 by 30. */
private val Ring = pathOf("M12 6C28 .5 60 0 73 7c11 6.5 5 16-14 19.5C40 30 10 29.5 4 20-.5 12 12 4.5 34 3.2c9-.6 18-.4 26 .8")
private const val RING_WIDE = 82f
private const val RING_HIGH = 30f

/** A line drawn by hand under a word, in a box of 100 by 6. */
private val Line = pathOf("M1 3.5C17 2.3 35 3.1 53 2.4c16-.6 31-.2 46 .9")

/** A tick, in a box of 19 by 19 with its square. */
private val Tick = pathOf("M3.5 9.5c1.5 1.8 2.6 3.2 3.6 5C9 9.5 12 5 17.5 1.5")

private fun pencil(width: Dp, scope: DrawScope) = with(scope) { Stroke(width.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round) }

/** A circle in red pencil around what is here, 9 to its left and 8 to its right, [high] dp high, while it is [on]. It takes no room. */
@Composable
fun Modifier.circled(on: Boolean = true, high: Dp = 29.dp, colour: Color = inks().pencil): Modifier {
    if (!on) return this
    return drawWithCache {
        val tall = high.toPx()
        val ring = Ring.placed((size.width + 17.dp.toPx()) / RING_WIDE, tall / RING_HIGH, -9.dp.toPx(), (size.height - tall) / 2f)
        onDrawWithContent {
            drawContent()
            drawPath(ring, colour, style = pencil(1.9.dp, this))
        }
    }
}

/** What is chosen: [content] with a circle in red pencil around it while it is [on]. */
@Composable
fun Circled(modifier: Modifier = Modifier, on: Boolean = true, content: @Composable BoxScope.() -> Unit) = Box(modifier.circled(on), content = content)

/** A line under what is here, drawn by hand [below] its lower edge. */
@Composable
fun Modifier.underlined(on: Boolean = true, below: Dp = 0.dp, colour: Color = inks().pencil): Modifier {
    if (!on) return this
    return drawWithCache {
        val line = Line.placed((size.width + 4.dp.toPx()) / 100f, density, -2.dp.toPx(), size.height + below.toPx() - 3.dp.toPx())
        onDrawWithContent {
            drawContent()
            drawPath(line, colour, style = pencil(1.6.dp, this))
        }
    }
}

/** [content] with a line in red pencil under it. */
@Composable
fun Underlined(modifier: Modifier = Modifier, on: Boolean = true, content: @Composable BoxScope.() -> Unit) = Box(modifier.underlined(on), content = content)

/** What can stand in a circle in red pencil. */
enum class PencilSign { PLUS, TICK }

/** A small circle in red pencil with a sign in it, 38 across: something to add, and that it was. What it is to press is up to the [modifier]. */
@Composable
fun PencilCircle(sign: PencilSign, modifier: Modifier = Modifier) {
    val pencil = inks().pencil
    Spacer(
        modifier.size(38.dp).drawBehind {
            scaledToDp {
                val line = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                drawPath(RoundCircle, pencil, style = line)
                drawPath(if (sign == PencilSign.PLUS) Plus else CircleTick, pencil, style = Stroke(2.3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        },
    )
}

/** Drawn in one go, the end beyond the beginning, as a hand does. */
private val RoundCircle = pathOf("M12.5 6.2C19 2.6 29 4.200 33 11.500c4 7.600 1.200 17.300-6.300 21.300C18.600 37 8.500 34 5 25.800 1.800 18 6.300 7.400 15.500 4.600c3.200-1 6.600-1 9.700-.2")
private val Plus = pathOf("M19.300 11.800c-.3 5 .1 9.800-.1 14.600M11.900 19.400c5-.4 9.800-.2 14.700-.5")
private val CircleTick = pathOf("M12.300 19.600c2 2 3.500 3.900 4.700 6.300 2.300-5 5.400-9.900 10.100-14")

private const val TICK_BOX = 19f
private val HalfTick = pathOf("M4.5 10.4c2.4-.9 5-1.2 7.6-1.3")

/**
 * A box to tick, in place of Material's Checkbox and with its parameters: a square in ink, ticked in red pencil. Without
 * [onCheckedChange] it only shows whether something is on, for a line that is the button itself.
 */
@Composable
fun TickBox(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val toggle = if (onCheckedChange == null) Modifier else Modifier.toggleable(checked, interactionSource = null, indication = null, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
    TickBox(ToggleableState(checked), modifier.then(toggle), enabled)
}

/** The same for a box that can be half ticked, with a stroke: some of what it stands for is, some is not. It only shows it, in place of TriStateCheckbox. */
@Composable
fun TickBox(state: ToggleableState, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val inks = inks()
    Spacer(
        modifier.size(TICK_BOX.dp).drawBehind {
            val strength = if (enabled) 1f else 0.45f
            drawRect(inks.ink, Offset(1.5.dp.toPx(), 3.dp.toPx()), Size(13.5.dp.toPx(), 13.5.dp.toPx()), alpha = 0.8f * strength, style = Stroke(1.1.dp.toPx()))
            val mark = when (state) {
                ToggleableState.On -> Tick
                ToggleableState.Indeterminate -> HalfTick
                ToggleableState.Off -> null
            }
            if (mark != null) scaledToDp { drawPath(mark, inks.pencil, alpha = strength, style = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        },
    )
}

// ---- the pen of the reader ----

/** Up to this many are drawn as marks, more are written as a number. */
const val TALLY_MOST = 30

/** [count] things in tally marks, four strokes and a fifth across them. The wobble comes from [id]. */
@Composable
fun Tally(count: Int, modifier: Modifier = Modifier, id: Int = 0, colour: Color = inks().hand) {
    if (count > TALLY_MOST) {
        Text(count.toString(), modifier, color = colour, style = Hand(21f, 24f, weight = 600))
        return
    }
    val marks = remember(count, id) { tallyMarks(count, id) }
    Spacer(
        modifier.size((marks.second + 4f).dp, 19.dp).semantics { contentDescription = count.toString() }.drawBehind {
            scaledToDp { drawPath(marks.first, colour, style = Stroke(1.5f, cap = StrokeCap.Round)) }
        },
    )
}

/** The strokes for [count] in dp, and how far they go. */
private fun tallyMarks(count: Int, id: Int): Pair<Path, Float> {
    val chance = Chance(id)
    fun r() = chance.next() - 0.5f
    val path = Path()
    var x = 0f
    for (i in 1..count) {
        if (i % 5 == 0) {
            path.moveTo(x - 21f + 2 * r(), 13f + 2 * r())
            path.lineTo(x + 1f + 2 * r(), 4f + 2 * r())
            x += 9f
        } else {
            path.moveTo(x + r(), 2f + 2 * r())
            path.lineTo(x + 2 * r(), 16f + 2 * r())
            x += 5f
        }
    }
    return path to x
}

/** The four highlighters, and the little flags that go with them. */
val Highlighters: List<Pair<Color, Color>> = listOf(
    Color(0xFFFFE24A) to Color(0xFFE8B321),
    Color(0xFFFF9EC4) to Color(0xFFD9477F),
    Color(0xFF8FE0C0) to Color(0xFF2F9D7C),
    Color(0xFFFFBE6B) to Color(0xFFD98324),
)

/** The highlighter and the flag for what has this [id]. */
fun highlighterOf(id: Int): Pair<Color, Color> = Highlighters[(id.toLong().absoluteValue % Highlighters.size).toInt()]

/** How much of the highlighter's colour the paper takes, and once more where the pen stopped. */
private const val MARKER_STRONG = 0.74f
private const val MARKER_END = 0.28f

/**
 * A passage marked with a highlighter: one stroke per line, each a little askew and longer than its words, and darker where the
 * pen stopped. [colour] is one of [Highlighters], the wobble comes from [id].
 */
@Composable
fun Marked(text: String, colour: Color, modifier: Modifier = Modifier, id: Int = text.hashCode(), style: TextStyle = Print(18f, 25f, weight = 400), ink: Color = inks().ink) {
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    BasicText(
        text,
        modifier.drawWithCache {
            val strokes = laid?.let { strokesUnder(it, id, density) }.orEmpty()
            // The colour as the paper takes it, without any of it left to blend: every phone can multiply with that.
            val stroke = lerp(Color.White, colour, MARKER_STRONG)
            val end = lerp(Color.White, colour, MARKER_END)
            onDrawBehind {
                strokes.forEach { (line, stop) ->
                    drawPath(line, stroke, blendMode = BlendMode.Multiply)
                    drawPath(stop, end, blendMode = BlendMode.Multiply)
                }
            }
        },
        style = style.copy(color = ink),
        onTextLayout = { laid = it },
    )
}

/** For every line of [text] the stroke over it and the darker end where the pen stopped, in pixels. */
private fun strokesUnder(text: TextLayoutResult, id: Int, density: Float): List<Pair<Path, Path>> {
    val chance = Chance(id)
    fun r() = chance.next()
    return (0 until text.lineCount).mapNotNull { line ->
        val left = text.getLineLeft(line) / density
        val right = text.getLineRight(line) / density
        if (right <= left) return@mapNotNull null
        // The letters of a line reach from here to there, whatever room the line has.
        val base = text.getLineBaseline(line) / density
        val letters = text.layoutInput.style.fontSize.value * text.layoutInput.density.fontScale
        val y0 = base - 1.007f * letters + 4.2f + r() * 1.2f
        val y1 = base + 0.298f * letters - 3.2f + r() * 1.2f
        val x0 = left - 3f - r() * 4f
        val x1 = right + 3f + r() * 5f
        val askew = (r() - 0.5f) * 1.6f
        val h = y1 - y0
        val stroke = Path().apply {
            moveTo(x0, y0 + 1.5f)
            relativeQuadraticTo(1f, -2f, 4f, -2f)
            lineTo(x1 - 2f, y0 + askew)
            relativeQuadraticTo(2.4f, 1f, 2f, h * 0.5f)
            relativeQuadraticTo(0.4f, h * 0.45f, -3f, h * 0.5f)
            lineTo(x0 + 2f, y1 + askew)
            relativeQuadraticTo(-2.6f, -2f, -2f, -h * 0.5f)
            close()
        }
        val stop = Path().apply {
            moveTo(x1 - 6f - r() * 5f, y0 + askew)
            relativeLineTo(6f, 0f)
            relativeLineTo(0f, h - 0.5f)
            relativeLineTo(-7f, 0f)
            close()
        }
        stroke.placed(density, density, 0f, 0f) to stop.placed(density, density, 0f, 0f)
    }
}

// ---- rubber stamps ----

/** The picture of where a stamp leaves ink closes after this many dp: its worn places are smaller than a letter, or a whole figure of a date could be gone. */
private const val INK_TILE = 64f

/** Where a stamp is worn it is thin, but never gone. */
private const val THINNEST = 0.2f
private val Thin = ColorFilter.colorMatrix(ColorMatrix().apply { this[3, 3] = 1f - THINNEST; this[3, 4] = 255f * THINNEST })

/** The ink of a rubber stamp in [colour] on the paper it is on: it lets the paper darken it, as every ink does. */
@Composable
private fun inkOnPaper(colour: Color): Color {
    val paper = MaterialTheme.colorScheme.surface
    return Color(colour.red * paper.red, colour.green * paper.green, colour.blue * paper.blue)
}

/**
 * [content] as a rubber stamp leaves it: thin in places, missing in a few, turned by [tilt] degrees. It is put together
 * once and kept as a picture. Where it is thin comes from [id].
 */
@Composable
fun Inked(id: String, modifier: Modifier = Modifier, tilt: Float = stampTilt(id), content: @Composable BoxScope.() -> Unit) {
    val resources = LocalContext.current.resources
    val density = LocalDensity.current.density
    val worn = remember(resources, density, id) {
        val picture = ImageBitmap.imageResource(resources, R.drawable.lib_ink)
        val chance = Chance(id)
        val scale = INK_TILE * density / picture.width
        ShaderBrush(ImageShader(picture, TileMode.Repeated, TileMode.Repeated).apply {
            setLocalMatrix(NativeMatrix().apply { setScale(scale, scale); postTranslate(-chance.next() * INK_TILE * density, -chance.next() * INK_TILE * density) })
        })
    }
    Box(
        modifier
            .graphicsLayer {
                rotationZ = tilt
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(worn, colorFilter = Thin, blendMode = BlendMode.DstIn)
            },
        content = content,
    )
}

/** A stamp is never quite straight: 1 to 4 degrees, to one side or the other. */
fun stampTilt(id: String): Float = Chance(id).let { chance -> (1f + 3f * chance.next()) * if (chance.next() < 0.5f) -1f else 1f }

/** A date or a few words from a rubber stamp, [size] large. [boxed] ones are in capitals with a frame around them. */
@Composable
fun Stamp(text: String, modifier: Modifier = Modifier, colour: Color = inks().stamp, size: Float = 14f, tilt: Float = stampTilt(text), boxed: Boolean = false) {
    val ink = inkOnPaper(colour)
    Inked(text, modifier, tilt) {
        if (boxed) {
            Text(
                text.uppercase(), color = ink, style = Label(size, size, bold = true, spacing = 1.6f), maxLines = 1, softWrap = false,
                modifier = Modifier.saidAs(text).border(2.2.dp, ink, RoundedCornerShape(4.dp)).padding(start = 9.dp, end = 9.dp, top = 6.dp, bottom = 5.5.dp),
            )
        } else {
            Text(text.uppercase(), Modifier.saidAs(text), color = ink, style = Typed(size, size * 1.2f, bold = true, spacing = if (size < 14f) -0.3f else 0.2f), maxLines = 1, softWrap = false)
        }
    }
}

/** "Ex Libris" and the reader's [name] in an oval: whose book it is. */
@Composable
fun ExLibris(name: String, modifier: Modifier = Modifier, colour: Color = inks().stampBlue, tilt: Float = -7f) {
    val ink = inkOnPaper(colour)
    Inked("ex libris $name", modifier, tilt) {
        Column(
            Modifier.size(122.dp, 64.dp).drawBehind { drawOval(ink, Offset(1.dp.toPx(), 1.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()), style = Stroke(2.dp.toPx())) }.padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.ex_libris).uppercase(), Modifier.saidAs(stringResource(R.string.ex_libris)), color = ink, style = Print(9.5f, 12f, weight = 600, spacing = 2.4f), maxLines = 1, softWrap = false)
            Text(name, Modifier.fitted(), color = ink, style = Cover(21f, 21f), maxLines = 1)
        }
    }
}

// ---- how far a book is read ----

/** How large a bar of pages is: small on a note, large on the page of a book. */
enum class BarSize(
    internal val high: Float,
    internal val frame: Float,
    internal val ribbonWide: Float,
    internal val ribbonOver: Float,
    internal val ribbonBelow: Float,
    internal val gap: Float,
    internal val shades: Shades,
) {
    SMALL(high = 13f, frame = 1.8f, ribbonWide = 5f, ribbonOver = 2f, ribbonBelow = 8f, gap = 5f, Shades(Color(40, 20, 5), Shade(1f, 3f, 2f, 0.35f))),
    LARGE(high = 25f, frame = 2.5f, ribbonWide = 7f, ribbonOver = 3f, ribbonBelow = 19f, gap = 9f, Shades(Color(40, 20, 5), Shade(1f, 4f, 2.5f, 0.38f))),
}

private const val FILL_UP_MS = 700

/**
 * How far something is along, as the cut edge of a book's pages: framed in the colour of its [cover], the part that is read
 * darker, and a red ribbon hanging out where one is. Under it, beside the ribbon, stands the [label], and [end] at the far end.
 */
@Composable
fun PageBar(progress: Float, modifier: Modifier = Modifier, cover: Color = binding(), size: BarSize = BarSize.SMALL, label: String? = null, end: String? = null) {
    val inks = inks()
    val motion = LocalMotion.current
    val target = progress.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val shown = remember { Animatable(if (motion) 0f else target) }
    LaunchedEffect(target, motion) { if (motion) shown.animateTo(target, tween(FILL_UP_MS, easing = FastOutSlowInEasing)) else shown.snapTo(target) }
    val pages = remember { Pages() }
    Layout(
        contents = listOf(
            {
                Spacer(
                    Modifier
                        .semantics { progressBarRangeInfo = ProgressBarRangeInfo(target, 0f..1f) }
                        .drawBehind { pages.draw(this, shown.value, cover, size) },
                )
            },
            { if (label != null) Text(label, color = if (size == BarSize.SMALL) inks.soft else inks.ink, style = if (size == BarSize.SMALL) Print(13f, 14f) else Print(15f, 18f), maxLines = 1) },
            { if (end != null) Text(end, color = inks.faint, style = if (size == BarSize.SMALL) Print(13f, 14f) else Print(15f, 18f), maxLines = 1) },
        ),
        modifier = modifier,
    ) { (bar, label, end), constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 200.dp.roundToPx()
        val block = bar.first().measure(Constraints.fixed(width, size.high.dp.roundToPx()))
        val last = end.firstOrNull()?.measure(Constraints(maxWidth = width))
        val beside = (width * 0.05f).roundToInt()
        val words = label.firstOrNull()?.measure(Constraints(maxWidth = (width - (last?.width ?: 0) - 2 * beside).coerceAtLeast(0)))
        val text = max(words?.height ?: 0, last?.height ?: 0)
        val at = (target * width).roundToInt()
        // Near the end of a book the ribbon hangs where the last words would stand: then they stand before it.
        val room = if (last == null) width else if (at > width - last.width - beside / 2) (at - beside / 2 - last.width).coerceAtLeast(0) else width - last.width
        // Beside the ribbon: to its right while there is room, else to its left.
        val right = at + beside
        val x = if (words == null) 0 else if (right + words.width <= room - beside / 2) right else minOf(at, room) - beside - words.width
        // Very large letters have room on neither side, and go below its tail.
        val gap = (if (x < 0) size.ribbonBelow + 1f else size.gap).dp.roundToPx()
        layout(width, block.height + if (text > 0) gap + text else size.ribbonBelow.dp.roundToPx()) {
            block.place(0, 0)
            val y = block.height + gap
            last?.place(room, y)
            words?.place(x.coerceAtLeast(0), y)
        }
    }
}

/** The cut edge of the pages of a book, with what it is drawn with. The cover and the ribbon reach beyond it. */
private class Pages {
    private val paper = Brush.verticalGradient(listOf(Color(0xFFF3E8CE), Color(0xFFE2D2AE)))
    private val dark = Color(95, 70, 40).copy(alpha = 0.34f)
    private val light = Color(95, 70, 40).copy(alpha = 0.18f)
    private val before = Color(120, 80, 35)
    private val ribbon = arrayOf(0f to Color(0xFF7F1418), 0.45f to Color(0xFFC22A2C), 1f to Color(0xFF8D181B))
    private val shape = Path()

    /** A round rectangle [by] pixels larger than the pages on every side. */
    private fun DrawScope.around(by: Float, colour: Color, alpha: Float = 1f) =
        drawRoundRect(colour, Offset(-by, -by), Size(size.width + 2 * by, size.height + 2 * by), CornerRadius(1.dp.toPx() + by), alpha = alpha)

    /** The shadow of the book, for the size it was last drawn at. */
    private var shadow: Pair<Size, ShadowPicture>? = null

    private fun DrawScope.shade(frame: Float, bar: BarSize) {
        val w = size.width + 2 * frame
        val h = size.height + 2 * frame
        val (_, picture) = shadow?.takeIf { it.first == size } ?: (size to ShadowPicture.of(bar.shades, Corners(1f + bar.frame), w / density, h / density, density)).also { shadow = it }
        translate(-frame, -frame) { drawIntoCanvas { picture.draw(it.nativeCanvas, w, h) } }
    }

    fun draw(scope: DrawScope, read: Float, cover: Color, bar: BarSize) = with(scope) {
        val w = size.width
        val h = size.height
        val frame = bar.frame.dp.toPx()
        val large = bar == BarSize.LARGE
        // Its shadow, and the cover all around it.
        shade(frame, bar)
        if (large) around(frame + 0.5.dp.toPx(), Color.Black, alpha = 0.35f)
        around(frame, cover)
        drawRect(paper)
        // Leaves lie 1.9 and 3.4 apart in turn.
        var x = 0f
        while (x < w) {
            drawRect(dark, Offset(x, 0f), Size(minOf(0.5.dp.toPx(), w - x), h))
            val second = x + 1.9.dp.toPx()
            if (second < w) drawRect(light, Offset(second, 0f), Size(minOf(0.4.dp.toPx(), w - second), h))
            x += 3.4.dp.toPx()
        }
        val at = w * read
        if (at > 0f) drawRect(Brush.horizontalGradient(listOf(before.copy(alpha = if (large) 0.28f else 0.26f), before.copy(alpha = if (large) 0.16f else 0.26f)), endX = at), size = Size(at, h))
        val left = at - (if (large) 3 else 2).dp.toPx()
        val right = left + bar.ribbonWide.dp.toPx()
        val top = -bar.ribbonOver.dp.toPx()
        val bottom = h + bar.ribbonBelow.dp.toPx()
        shape.rewind()
        shape.moveTo(left, top)
        shape.lineTo(right, top)
        shape.lineTo(right, bottom)
        shape.lineTo((left + right) / 2f, bottom - (if (large) 0.12f else 0.16f) * (bottom - top))
        shape.lineTo(left, bottom)
        shape.close()
        if (large) translate(1.dp.toPx(), 1.5.dp.toPx()) { drawPath(shape, Color(40, 10, 5), alpha = 0.3f) }
        drawPath(shape, Brush.horizontalGradient(*ribbon, startX = left, endX = right))
    }
}

// ---- foil ----

private val Star = pathOf("M12 17.27L18.18 21l-1.64-7.03L22 9.24l-7.19-.61L12 2 9.19 8.63 2 9.24l5.46 4.73L5.82 21z")
private val Chilli = pathOf(
    "M5.2 13.8C7.8 17.6 12.6 20 19 19.6c.5 0 .7-.6.3-.9-3.4-2.2-5.7-5.3-7-9.1-.5-1.5-1.8-2.6-3.5-2.7-2.9-.1-5.2 3.8-3.6 6.9z" +
        "M8.9 6.7C9 5.2 9.9 4 11.4 3.4l.6 1.2c-1 .4-1.6 1.2-1.7 2.2z",
)

/** A shape pressed into the paper: in foil of these colours once it is given, blind before. */
private class Foil(private val shape: Path, vararg colours: Pair<Float, Color>) {
    private val box: Rect = shape.getBounds()
    private val foil = Brush.linearGradient(*colours, start = box.topLeft, end = box.bottomRight)
    private val sheen = Brush.linearGradient(
        0.30f to Color.White.copy(alpha = 0f), 0.44f to Color.White.copy(alpha = 0.85f), 0.56f to Color.White.copy(alpha = 0f),
        start = box.topLeft, end = Offset(box.right, box.top + 0.7f * box.height),
    )
    private val line = Stroke(0.45f)
    private val edge = Stroke(0.35f)

    /** Draws it as large as the place is, [given] of it in foil from the left. */
    fun draw(scope: DrawScope, given: Float) = with(scope) {
        withTransform({ scale(size.width / 24f, size.height / 24f, Offset.Zero) }) {
            if (given < 1f) {
                // Only an outline: light on its lower edge, dark on its upper one.
                translate(0.4f, 0.7f) {
                    drawPath(shape, Color.White, alpha = 0.07f)
                    drawPath(shape, Color.White, alpha = 0.29f, style = line)
                }
                translate(-0.3f, -0.4f) { drawPath(shape, Color(90, 65, 35), alpha = 0.07f, style = line) }
                drawPath(shape, Color(120, 92, 58), alpha = 0.07f)
                drawPath(shape, Color(110, 82, 50), alpha = 0.30f, style = line)
            }
            if (given > 0f) clipRect(left = -2f, top = -2f, right = if (given < 1f) 24f * given else 26f, bottom = 26f) {
                translate(0f, -0.35f) { drawPath(shape, Color(70, 40, 5), alpha = 0.45f) }
                translate(0f, 0.5f) { drawPath(shape, Color.White, alpha = 0.85f) }
                drawPath(shape, foil)
                drawPath(shape, Color(110, 64, 8), alpha = 0.55f, style = edge)
                drawPath(shape, sheen, alpha = 0.55f)
            }
        }
    }
}

private val GoldStar = Foil(Star, 0f to Color(0xFFF7DC8A), 0.38f to Color(0xFFD9A637), 0.62f to Color(0xFFB57D1C), 1f to Color(0xFFEDCA6C))
private val RedChilli = Foil(Chilli, 0f to Color(0xFFD9463A), 1f to Color(0xFF9C1D18))

/** Between two stars, and between two chillies. */
private val FOIL_GAP = 3.dp

/**
 * One to five stars of gold foil with half steps, in place of RatingBar and with its parameters. The empty ones are pressed in blind.
 * Read-only when [onChange] is null.
 *
 * To a screen reader stars that can be changed are one control with a value, which it reads out and can set (as it does with a
 * slider), and each star besides is a button that says what tapping it gives.
 */
@Composable
fun Stars(rating: Float, modifier: Modifier = Modifier, starSize: Dp = 27.dp, onChange: ((Float) -> Unit)? = null) {
    val description = stringResource(R.string.rating_description, formatRating(rating))
    val label = stringResource(R.string.book_section_rating)
    val adjust = if (onChange == null) {
        Modifier.semantics { contentDescription = description }
    } else {
        Modifier.testTag("ratingBar").semantics {
            contentDescription = label
            stateDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo(rating.coerceIn(0f, 5f), 0f..5f, steps = 9)
            setProgress { asked -> onChange(ratingFor(asked)); true }
        }
    }
    Row(modifier.then(adjust), horizontalArrangement = Arrangement.spacedBy(FOIL_GAP), verticalAlignment = Alignment.CenterVertically) {
        for (star in 1..5) {
            val given = (rating - star + 1f).coerceIn(0f, 1f).let { if (it >= 1f) 1f else if (it >= 0.5f) 0.5f else 0f }
            // A tap gives the whole star, then the half one, then none: the button says which.
            val next = nextRating(rating, star)
            val says = if (onChange == null) "" else if (next == 0f) stringResource(R.string.rating_clear) else stringResource(R.string.rating_set, formatRating(next))
            FoilPiece(GoldStar, given, starSize, says, "star$star", if (onChange == null) null else ({ onChange(next) }))
        }
    }
}

/** How hot a book is, from one to five chillies of red foil, in place of SpiceBar and with its parameters. Tapping the current level clears it. */
@Composable
fun Chillies(level: Int, modifier: Modifier = Modifier, size: Dp = 19.dp, onChange: ((Int) -> Unit)? = null) {
    val description = stringResource(R.string.spice_description, level)
    val label = stringResource(R.string.spice_label)
    val adjust = if (onChange == null) {
        Modifier.semantics { contentDescription = description }
    } else {
        // The same two ways in for a screen reader as the stars have.
        Modifier.testTag("spiceBar").semantics {
            contentDescription = label
            stateDescription = description
            progressBarRangeInfo = ProgressBarRangeInfo(level.coerceIn(0, 5).toFloat(), 0f..5f, steps = 4)
            setProgress { asked -> onChange((asked.takeIf { it.isFinite() } ?: 0f).roundToInt().coerceIn(0, 5)); true }
        }
    }
    Row(modifier.then(adjust), horizontalArrangement = Arrangement.spacedBy(FOIL_GAP), verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..5) {
            val next = if (level == i) 0 else i
            val says = if (onChange == null) "" else if (next == 0) stringResource(R.string.spice_clear) else stringResource(R.string.spice_set, next)
            FoilPiece(RedChilli, if (i <= level) 1f else 0f, size, says, "spice$i", if (onChange == null) null else ({ onChange(next) }))
        }
    }
}

/** One star or chilli, [given] of it in foil. One that has just been given swells for a moment, as it is pressed on. */
@Composable
private fun FoilPiece(foil: Foil, given: Float, size: Dp, says: String, tag: String, onClick: (() -> Unit)?) {
    val scale = remember { Animatable(1f) }
    val lively = onClick != null && LocalMotion.current
    val on = given > 0f
    var before by remember { mutableStateOf(on) }
    LaunchedEffect(on) {
        if (on && !before && lively) {
            scale.snapTo(1.35f)
            scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
        before = on
    }
    val tap = if (onClick == null) Modifier else Modifier.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick).semantics { contentDescription = says }.testTag(tag)
    Spacer(
        tap.size(size)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .drawBehind { foil.draw(this, given) },
    )
}

// ---- seals ----

/** How a [tier] is written on its seal: with a thin gap from ten thousand on. */
internal fun tierText(tier: Int): String = if (tier < 10_000) tier.toString() else "${tier / 1000}\u202F${(tier % 1000).toString().padStart(3, '0')}"

/** How large the number on a seal is set, in dp. Long ones are smaller, so that they stay within the rings. */
internal fun sealSize(number: String): Float = when (number.length) {
    0, 1, 2 -> 20f
    3 -> 17f
    4 -> 13.5f
    5, 6 -> 12f
    else -> 10f
}

/** The foil of a seal does not fill its place of 58: a little is free around it. */
private const val SEAL_IN_PLACE = 0.91f

/** A milestone of this [tier]: pressed in gold foil once it is [reached], before that into the paper without any. */
@Composable
fun Seal(tier: Int, reached: Boolean, modifier: Modifier = Modifier, scale: Float = 1f) {
    val says = stringResource(if (reached) R.string.milestone_reached else R.string.milestone_open, tier)
    val text = tierText(tier)
    val size = sealSize(text)
    val place = Parts.getValue("seal").width * scale
    Box(modifier.clearAndSetSemantics { contentDescription = says }.size(place.dp), contentAlignment = Alignment.Center) {
        Piece(if (reached) "seal" else "blind", scale = scale * SEAL_IN_PLACE)
        OnFurniture(scale) {
            Text(
                text, color = if (reached) Color(0xFF5B3507) else Color(110, 92, 70).copy(alpha = 0.62f), style = Cover(size, size * 1.2f), maxLines = 1, softWrap = false,
                modifier = if (reached) Modifier.engraved(Edge(-0.4f, Color(60, 30, 0).copy(alpha = 0.5f)), Edge(0.8f, Color(255, 240, 190).copy(alpha = 0.85f)))
                else Modifier.engraved(Edge(-0.4f, Color(70, 50, 30).copy(alpha = 0.35f)), Edge(0.8f, Color.White.copy(alpha = 0.9f))),
            )
        }
    }
}

// ---- bar codes ----

/** Code 39: for every sign nine lines, dark and light in turn, "w" for a wide one. */
private val Code39: Map<Char, String> = mapOf(
    '0' to "nnnwwnwnn", '1' to "wnnwnnnnw", '2' to "nnwwnnnnw", '3' to "wnwwnnnnn", '4' to "nnnwwnnnw", '5' to "wnnwwnnnn", '6' to "nnwwwnnnn",
    '7' to "nnnwnnwnw", '8' to "wnnwnnwnn", '9' to "nnwwnnwnn", 'A' to "wnnnnwnnw", 'B' to "nnwnnwnnw", 'C' to "wnwnnwnnn", 'D' to "nnnnwwnnw",
    'E' to "wnnnwwnnn", 'F' to "nnwnwwnnn", 'G' to "nnnnnwwnw", 'H' to "wnnnnwwnn", 'I' to "nnwnnwwnn", 'J' to "nnnnwwwnn", 'K' to "wnnnnnnww",
    'L' to "nnwnnnnww", 'M' to "wnwnnnnwn", 'N' to "nnnnwnnww", 'O' to "wnnnwnnwn", 'P' to "nnwnwnnwn", 'Q' to "nnnnnnwww", 'R' to "wnnnnnwwn",
    'S' to "nnwnnnwwn", 'T' to "nnnnwnwwn", 'U' to "wwnnnnnnw", 'V' to "nwwnnnnnw", 'W' to "wwwnnnnnn", 'X' to "nwnnwnnnw", 'Y' to "wwnnwnnnn",
    'Z' to "nwwnwnnnn", '-' to "nwnnnnwnw", '.' to "wwnnnnwnn", ' ' to "nwwnnnwnn", '*' to "nwnnwnwnn",
)

/** The lines of [text] in Code 39, dark and light in turn, each as wide as so many narrow ones: a wide one is two. What it cannot write is left out. */
internal fun code39(text: String): List<Int> = "*${text.uppercase().filter { it in Code39 && it != '*' }}*".flatMapIndexed { i, sign ->
    // Between two signs is a narrow gap.
    (if (i > 0) listOf(1) else emptyList()) + Code39.getValue(sign).map { if (it == 'w') 2 else 1 }
}

/** The narrowest line of a bar code: two pixels on a fine screen, always whole ones, so that a camera can read it off the screen. */
private const val NARROW_DP = 0.64f

/** [text] as a real bar code (Code 39), [high] dp high. A screen reader hears nothing of it: what it says stands beside it. */
@Composable
fun BarCode(text: String, modifier: Modifier = Modifier, high: Dp = 29.dp, colour: Color = Color(0xFF1B1512)) {
    val lines = remember(text) { code39(text) }
    val units = lines.sum()
    val narrow = with(LocalDensity.current) { NARROW_DP.dp.toPx().roundToInt().coerceAtLeast(1) }
    Layout(
        modifier.clearAndSetSemantics { }.drawBehind {
            val unit = (size.width / units).toInt().coerceAtLeast(1)
            var x = 0
            lines.forEachIndexed { i, wide ->
                if (i % 2 == 0) drawRect(colour, Offset(x.toFloat(), 0f), Size((wide * unit).toFloat(), size.height))
                x += wide * unit
            }
        },
    ) { _, constraints ->
        // As wide as it has to be, and narrower by whole pixels where there is no room for that.
        val unit = if (constraints.hasBoundedWidth) minOf(narrow, constraints.maxWidth / units).coerceAtLeast(1) else narrow
        layout((units * unit).coerceIn(constraints.minWidth, constraints.maxWidth), high.roundToPx()) { }
    }
}
